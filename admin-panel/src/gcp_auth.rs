// When `service-account.json` exists in the working directory, every Firestore
// REST call is made with a real OAuth2 bearer token instead of the unauthenticated
// `?key=` web credential. This is the prerequisite for deploying the hardened
// Firestore rules (admin-only writes) without breaking the admin panel.

use base64::engine::general_purpose::URL_SAFE_NO_PAD;
use base64::Engine;
use parking_lot::Mutex;
use rsa::pkcs8::DecodePrivateKey;
use rsa::sha2::{Digest, Sha256};
use rsa::{Pkcs1v15Sign, RsaPrivateKey};
use serde_json::json;

pub struct GcpAuth {
    client_email: String,
    private_key: RsaPrivateKey,
    token_uri: String,
    // (access_token, expires_at_instant)
    cached: Mutex<Option<(String, std::time::Instant)>>,
    http: reqwest::Client,
}

const FIRESTORE_SCOPES: &str =
    "https://www.googleapis.com/auth/datastore https://www.googleapis.com/auth/identitytoolkit";

impl GcpAuth {
    /// Load a Firebase service-account JSON key. Returns None if the file is
    /// missing or malformed so the server can fall back to web-key mode loudly.
    pub fn from_file(path: &std::path::Path) -> Option<Self> {
        Self::from_json_bytes(&std::fs::read(path).ok()?)
    }

    /// Loads the key from `FIREBASE_SERVICE_ACCOUNT_JSON` when no key file exists.
    pub fn from_env() -> Option<Self> {
        let raw = std::env::var(crate::config::SERVICE_ACCOUNT_ENV).ok()?;
        if raw.trim().is_empty() {
            return None;
        }
        Self::from_json_bytes(raw.as_bytes())
    }

    pub fn from_json_bytes(bytes: &[u8]) -> Option<Self> {
        let creds: serde_json::Value = serde_json::from_slice(bytes).ok()?;
        let client_email = creds.get("client_email")?.as_str()?.to_string();
        let private_key_pem = creds.get("private_key")?.as_str()?.to_string();
        let token_uri = creds
            .get("token_uri")
            .and_then(|v| v.as_str())
            .unwrap_or("https://oauth2.googleapis.com/token")
            .to_string();

        let private_key = RsaPrivateKey::from_pkcs8_pem(&private_key_pem).ok()?;

        Some(Self {
            client_email,
            private_key,
            token_uri,
            cached: Mutex::new(None),
            http: reqwest::Client::new(),
        })
    }

    fn b64url(data: &[u8]) -> String {
        URL_SAFE_NO_PAD.encode(data)
    }

    fn make_jwt(&self) -> Result<String, String> {
        let now = chrono::Utc::now().timestamp();
        let header = json!({ "alg": "RS256", "typ": "JWT" });
        let claims = json!({
            "iss": self.client_email,
            "scope": FIRESTORE_SCOPES,
            "aud": self.token_uri,
            "iat": now,
            "exp": now + 3600,
        });
        let signing_input = format!(
            "{}.{}",
            Self::b64url(header.to_string().as_bytes()),
            Self::b64url(claims.to_string().as_bytes())
        );

        let digest = Sha256::digest(signing_input.as_bytes());
        let signature = self
            .private_key
            .sign(Pkcs1v15Sign::new::<Sha256>(), &digest)
            .map_err(|e| format!("JWT signing failed: {e}"))?;

        Ok(format!("{}.{}", signing_input, Self::b64url(&signature)))
    }

    /// Return a valid OAuth2 bearer token, refreshing when older than ~55 min.
    pub async fn bearer_token(&self) -> Result<String, String> {
        if let Some((token, expires_at)) = self.cached.lock().clone() {
            if std::time::Instant::now() < expires_at {
                return Ok(token);
            }
        }

        let jwt = self.make_jwt()?;
        let resp = self
            .http
            .post(&self.token_uri)
            .form(&[
                ("grant_type", "urn:ietf:params:oauth:grant-type:jwt-bearer"),
                ("assertion", jwt.as_str()),
            ])
            .send()
            .await
            .map_err(|e| format!("OAuth token request failed: {e}"))?;

        if !resp.status().is_success() {
            let status = resp.status();
            let body = resp.text().await.unwrap_or_default();
            return Err(format!("OAuth token exchange failed ({status}): {body}"));
        }

        let body: serde_json::Value = resp.json().await.map_err(|e| e.to_string())?;
        let token = body
            .get("access_token")
            .and_then(|v| v.as_str())
            .ok_or("OAuth response missing access_token")?
            .to_string();
        let ttl = body
            .get("expires_in")
            .and_then(|v| v.as_i64())
            .unwrap_or(3600)
            .saturating_sub(300)
            .max(60) as u64;

        *self.cached.lock() = Some((
            token.clone(),
            std::time::Instant::now() + std::time::Duration::from_secs(ttl),
        ));
        Ok(token)
    }
}
