use std::collections::HashMap;
use std::env;
use std::fs;
use std::path::Path;
use std::sync::OnceLock;

pub const SERVER_PORT: u16 = 3000;
pub const SERVICE_ACCOUNT_FILE: &str = "service-account.json";
/// Inline service-account key JSON. Used when no key file is present, so hosts
/// without a writable disk (Railway / Render / Cloud Run) can pass the secret
/// as an environment variable.
pub const SERVICE_ACCOUNT_ENV: &str = "FIREBASE_SERVICE_ACCOUNT_JSON";

pub const SESSION_TTL_SECONDS: u64 = 86400; // 24 hours
pub const MAX_FAILED_LOGIN_ATTEMPTS: u32 = 5;
pub const LOCKOUT_DURATION_SECONDS: u64 = 900; // 15 minutes lockout

struct Secrets {
    admin_email: String,
    admin_password: String,
    firebase_api_key: String,
    admin_totp_secret: Option<String>,
    firebase_project_id: String,
}

fn secrets() -> &'static Secrets {
    static SECRETS: OnceLock<Secrets> = OnceLock::new();
    SECRETS.get_or_init(|| {
        // Parse `admin-panel/.env` (working directory) once at startup.
        // Real environment variables always take precedence over file values.
        let mut file_vars: HashMap<String, String> = HashMap::new();
        if let Ok(content) = fs::read_to_string(Path::new(".env")) {
            for line in content.lines() {
                let line = line.trim();
                if line.is_empty() || line.starts_with('#') {
                    continue;
                }
                if let Some((key, value)) = line.split_once('=') {
                    let value = value.trim().trim_matches('"').trim_matches('\'');
                    file_vars.insert(key.trim().to_string(), value.to_string());
                }
            }
        }

        let required = |key: &str, purpose: &str| -> String {
            env::var(key)
                .ok()
                .map(|v| v.trim().to_string())
                .filter(|v| !v.is_empty())
                .or_else(|| file_vars.get(key).cloned())
                .unwrap_or_else(|| {
                    eprintln!(
                        "❌ Missing required secret `{key}` ({purpose}).\n   Add it to admin-panel/.env (copy .env.example) or export it as an environment variable."
                    );
                    std::process::exit(1);
                })
        };

        Secrets {
            admin_email: required("ADMIN_EMAIL", "admin login email"),
            admin_password: required("ADMIN_PASSWORD", "admin login password"),
            firebase_api_key: required("FIREBASE_API_KEY", "Firebase Web API key"),
            admin_totp_secret: env::var("ADMIN_TOTP_SECRET")
                .ok()
                .map(|v| v.trim().to_string())
                .filter(|v| !v.is_empty())
                .or_else(|| file_vars.get("ADMIN_TOTP_SECRET").cloned()),
            firebase_project_id: required("FIREBASE_PROJECT_ID", "Firebase project ID"),
        }
    })
}

pub fn admin_email() -> &'static str {
    &secrets().admin_email
}

pub fn admin_password() -> &'static str {
    &secrets().admin_password
}

pub fn firebase_api_key() -> &'static str {
    &secrets().firebase_api_key
}

pub fn admin_totp_secret() -> Option<String> {
    secrets().admin_totp_secret.clone()
}

pub fn firebase_project_id() -> &'static str {
    &secrets().firebase_project_id
}
