use std::collections::HashMap;
use std::sync::Arc;
use std::time::{Duration, Instant};
use axum::{
    async_trait,
    extract::FromRequestParts,
    http::{request::Parts, StatusCode},
    response::{IntoResponse, Response},
    Json,
};
use parking_lot::RwLock;
use rand::RngCore;
use serde::{Deserialize, Serialize};
use sha2::{Digest, Sha256};
use subtle::ConstantTimeEq;

use crate::config::{
    LOCKOUT_DURATION_SECONDS, MAX_FAILED_LOGIN_ATTEMPTS, SESSION_TTL_SECONDS,
};

#[derive(Clone, Serialize, Deserialize)]
pub struct AdminSession {
    pub token: String,
    pub email: String,
    pub created_at_unix: u64,
    pub expires_at_unix: u64,
}

struct RateLimitRecord {
    failed_attempts: u32,
    lockout_until: Option<Instant>,
    last_attempt: Instant,
}

/// Upper bound on tracked lockout buckets so a flood of random emails cannot
/// grow the map without limit.
const MAX_TRACKED_RATE_LIMIT_KEYS: usize = 10_000;

/// Longest email slice kept in a bucket key (RFC 5321 max); the submitted email
/// is attacker-controlled, so it must not be able to bloat the map by itself.
const MAX_EMAIL_KEY_CHARS: usize = 320;

#[derive(Clone)]
pub struct AuthEngine {
    sessions: Arc<RwLock<HashMap<String, AdminSession>>>,
    rate_limits: Arc<RwLock<HashMap<String, RateLimitRecord>>>,
    password_hash: Vec<u8>,
    salt: Vec<u8>,
}

#[derive(Deserialize)]
pub struct LoginPayload {
    pub email: String,
    pub password: String,
    #[serde(default)]
    pub totp: Option<String>,
}

#[allow(dead_code)]
#[derive(Serialize)]
pub struct AuthResponse {
    pub success: bool,
    pub message: String,
    pub token: Option<String>,
    pub email: Option<String>,
}

impl AuthEngine {
    pub fn new() -> Self {
        let mut salt = vec![0u8; 32];
        rand::thread_rng().fill_bytes(&mut salt);
        let hash = Self::compute_hash(crate::config::admin_password(), &salt);

        Self {
            sessions: Arc::new(RwLock::new(HashMap::new())),
            rate_limits: Arc::new(RwLock::new(HashMap::new())),
            password_hash: hash,
            salt,
        }
    }

    fn compute_hash(password: &str, salt: &[u8]) -> Vec<u8> {
        let mut hasher = Sha256::new();
        hasher.update(salt);
        hasher.update(password.as_bytes());
        let round1 = hasher.finalize();

        let mut hasher2 = Sha256::new();
        hasher2.update(round1);
        hasher2.update(salt);
        hasher2.finalize().to_vec()
    }

    /// Lockout buckets are keyed by (client IP + submitted email), never by IP
    /// alone: behind a PaaS proxy every request shares the proxy IP, so an
    /// IP-only key would let one attacker lock every admin out. The email is
    /// lowercased so trivial case changes cannot spawn fresh buckets.
    fn rate_limit_key(ip: &str, email: &str) -> String {
        let normalized: String = email
            .trim()
            .to_ascii_lowercase()
            .chars()
            .take(MAX_EMAIL_KEY_CHARS)
            .collect();
        format!("{}|{}", ip, normalized)
    }

    /// Drop expired buckets; if the map is still at the cap, evict the least
    /// recently used one so memory stays bounded under a login flood.
    fn prune_rate_limits(limits: &mut HashMap<String, RateLimitRecord>, now: Instant) {
        let ttl = Duration::from_secs(LOCKOUT_DURATION_SECONDS);
        limits.retain(|_, record| {
            record.lockout_until.is_some_and(|until| until > now)
                || now.saturating_duration_since(record.last_attempt) < ttl
        });

        if limits.len() >= MAX_TRACKED_RATE_LIMIT_KEYS {
            if let Some(oldest) = limits
                .iter()
                .min_by_key(|(_, record)| record.last_attempt)
                .map(|(key, _)| key.clone())
            {
                limits.remove(&oldest);
            }
        }
    }

    /// Count one failed attempt against the (IP, email) bucket and report the
    /// response to send. Called for bad credentials *and* bad 2FA codes so the
    /// 6-digit TOTP space cannot be brute-forced after a password leak.
    fn record_failure(&self, key: &str, now: Instant) -> (StatusCode, &'static str) {
        let mut limits = self.rate_limits.write();
        if !limits.contains_key(key) && limits.len() >= MAX_TRACKED_RATE_LIMIT_KEYS {
            Self::prune_rate_limits(&mut limits, now);
        }

        let record = limits.entry(key.to_string()).or_insert(RateLimitRecord {
            failed_attempts: 0,
            lockout_until: None,
            last_attempt: now,
        });
        record.failed_attempts += 1;
        record.last_attempt = now;

        if record.failed_attempts >= MAX_FAILED_LOGIN_ATTEMPTS {
            record.lockout_until = Some(now + Duration::from_secs(LOCKOUT_DURATION_SECONDS));
            (
                StatusCode::TOO_MANY_REQUESTS,
                "Access frozen. Security lockdown initiated.",
            )
        } else {
            (StatusCode::UNAUTHORIZED, "Invalid admin credentials.")
        }
    }

    pub fn attempt_login(
        &self,
        ip: &str,
        forwarded_for: Option<&str>,
        payload: &LoginPayload,
    ) -> Result<String, (StatusCode, &'static str)> {
        let now = Instant::now();
        let key = Self::rate_limit_key(ip, &payload.email);

        // Check rate limits for this (IP, email) pair.
        {
            let mut limits = self.rate_limits.write();
            if let Some(record) = limits.get_mut(&key) {
                if let Some(locked_until) = record.lockout_until {
                    if now < locked_until {
                        return Err((
                            StatusCode::TOO_MANY_REQUESTS,
                            "System locked down. Too many failed attempts. Try later.",
                        ));
                    } else {
                        record.failed_attempts = 0;
                        record.lockout_until = None;
                    }
                }
            }
        }

        let email_match =
            crate::config::admin_email().as_bytes().ct_eq(payload.email.trim().as_bytes());
        let test_hash = Self::compute_hash(&payload.password, &self.salt);
        let password_match = self.password_hash.ct_eq(&test_hash);

        if email_match.into() && password_match.into() {
            if let Some(secret) = crate::config::admin_totp_secret() {
                let code = payload.totp.as_deref().unwrap_or("").trim();
                if !Self::verify_totp(&secret, code) {
                    println!("🚨 [SECURITY] Invalid 2FA code from IP {}", ip);
                    let (status, message) = self.record_failure(&key, now);
                    if status == StatusCode::TOO_MANY_REQUESTS {
                        return Err((status, message));
                    }
                    return Err((StatusCode::UNAUTHORIZED, "Invalid 2FA code."));
                }
            }

            {
                let mut limits = self.rate_limits.write();
                limits.remove(&key);
            }

            let mut raw_token = [0u8; 32];
            rand::thread_rng().fill_bytes(&mut raw_token);
            let token: String = raw_token.iter().map(|b| format!("{:02x}", b)).collect();

            let now_unix = chrono::Utc::now().timestamp() as u64;
            let session = AdminSession {
                token: token.clone(),
                email: crate::config::admin_email().to_string(),
                created_at_unix: now_unix,
                expires_at_unix: now_unix + SESSION_TTL_SECONDS,
            };

            self.sessions.write().insert(token.clone(), session);
            Ok(token)
        } else {
            // The first X-Forwarded-For hop is logged for triage only. It is
            // attacker-controlled and must never influence the lockout key.
            match forwarded_for {
                Some(xff) => println!(
                    "🚨 [SECURITY] Failed admin login attempt from IP {} (untrusted X-Forwarded-For: {})",
                    ip, xff
                ),
                None => println!("🚨 [SECURITY] Failed admin login attempt from IP {}", ip),
            }
            Err(self.record_failure(&key, now))
        }
    }

    /// RFC 6238 TOTP (30s step, 6 digits, SHA-1) for the optional 2FA gate.
    /// RFC 4648 base32 decode (no padding), used for TOTP secrets.
    fn b32_decode(input: &str) -> Option<Vec<u8>> {
        const ALPHABET: &[u8] = b"ABCDEFGHIJKLMNOPQRSTUVWXYZ234567";
        let mut acc: u32 = 0;
        let mut bits: u32 = 0;
        let mut out = Vec::new();
        for c in input.bytes() {
            let v = ALPHABET.iter().position(|&a| a == c.to_ascii_uppercase())? as u32;
            acc = (acc << 5) | v;
            bits += 5;
            if bits >= 8 {
                bits -= 8;
                out.push((acc >> bits) as u8);
            }
        }
        Some(out)
    }

    fn totp_code(secret_b32: &str, step: u64) -> Option<String> {
        use hmac::Mac;
        let clean: String = secret_b32
            .chars()
            .filter(|c| !c.is_whitespace())
            .map(|c| c.to_ascii_uppercase())
            .collect();
        let key = Self::b32_decode(&clean)?;
        let mut mac = hmac::Hmac::<sha1::Sha1>::new_from_slice(&key).ok()?;
        mac.update(&step.to_be_bytes());
        let digest = mac.finalize().into_bytes();
        let offset = (digest[digest.len() - 1] & 0x0f) as usize;
        let bin = &digest[offset..offset + 4];
        let code = u32::from_be_bytes([bin[0] & 0x7f, bin[1], bin[2], bin[3]]) % 1_000_000;
        Some(format!("{:06}", code))
    }

    fn verify_totp(secret: &str, code: &str) -> bool {
        if code.len() != 6 || !code.chars().all(|c| c.is_ascii_digit()) {
            return false;
        }
        let now = chrono::Utc::now().timestamp() as u64 / 30;
        [now.saturating_sub(1), now, now + 1]
            .iter()
            .any(|step| Self::totp_code(secret, *step).as_deref() == Some(code))
    }

    pub fn validate_session(&self, token: &str) -> Option<AdminSession> {
        let now_unix = chrono::Utc::now().timestamp() as u64;
        let sessions = self.sessions.read();
        if let Some(session) = sessions.get(token) {
            if session.expires_at_unix > now_unix {
                return Some(session.clone());
            }
        }
        None
    }

    pub fn revoke_session(&self, token: &str) {
        self.sessions.write().remove(token);
    }
}

pub struct AuthenticatedAdmin(pub AdminSession);

#[async_trait]
impl<S> FromRequestParts<S> for AuthenticatedAdmin
where
    S: Send + Sync,
{
    type Rejection = Response;

    async fn from_request_parts(parts: &mut Parts, _state: &S) -> Result<Self, Self::Rejection> {
        let token_opt = parts
            .headers
            .get("Authorization")
            .and_then(|h| h.to_str().ok())
            .and_then(|s| s.strip_prefix("Bearer ").or_else(|| s.strip_prefix("bearer ")))
            .or_else(|| {
                parts
                    .headers
                    .get("x-admin-token")
                    .and_then(|h| h.to_str().ok())
            });

        let token = match token_opt {
            Some(t) => t.trim(),
            None => {
                let body = Json(serde_json::json!({
                    "success": false,
                    "error": "Authentication required"
                }));
                return Err((StatusCode::UNAUTHORIZED, body).into_response());
            }
        };

        if let Some(auth) = parts.extensions.get::<AuthEngine>() {
            if let Some(session) = auth.validate_session(token) {
                return Ok(AuthenticatedAdmin(session));
            }
        }

        let body = Json(serde_json::json!({
            "success": false,
            "error": "Session expired or invalid"
        }));
        Err((StatusCode::UNAUTHORIZED, body).into_response())
    }
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn totp_matches_rfc6238_vector() {
        // RFC 6238 SHA-1 test vector: secret "12345678901234567890" (ASCII),
        // T = 59s. The 8-digit code is 94287082 -> 6 digits = 287082.
        let secret_b32 = "GEZDGNBVGY3TQOJQGEZDGNBVGY3TQOJQ";
        let code = AuthEngine::totp_code(secret_b32, 59 / 30).expect("valid secret");
        assert_eq!(code, "287082");
    }

    #[test]
    fn rate_limit_key_normalizes_email_and_ip() {
        let a = AuthEngine::rate_limit_key("1.2.3.4", "  Admin@Example.COM ");
        let b = AuthEngine::rate_limit_key("1.2.3.4", "admin@example.com");
        assert_eq!(a, b);
        assert_ne!(a, AuthEngine::rate_limit_key("5.6.7.8", "admin@example.com"));
    }

    #[test]
    fn rate_limit_key_is_bounded() {
        let key = AuthEngine::rate_limit_key("ip", &"a".repeat(1000));
        assert!(key.len() <= "ip".len() + 1 + MAX_EMAIL_KEY_CHARS);
    }

    #[test]
    fn password_hash_is_salt_dependent() {
        let h1 = AuthEngine::compute_hash("secret", &[1u8; 32]);
        let h2 = AuthEngine::compute_hash("secret", &[2u8; 32]);
        assert_ne!(h1, h2);
        assert_eq!(h1, AuthEngine::compute_hash("secret", &[1u8; 32]));
    }
}
