mod app_api;
mod auth;
mod config;
mod firebase;
mod gcp_auth;
mod scheduler;
mod tabs;

use std::net::SocketAddr;
use axum::{
    extract::{ConnectInfo, Extension, Request},
    http::{header, HeaderMap, HeaderValue, StatusCode},
    middleware::{self, Next},
    response::{IntoResponse, Response},
    routing::{delete, get, post},
    Json, Router,
};
use serde_json::json;
use tower_http::services::ServeDir;
use tower_http::trace::TraceLayer;

use auth::{AuthEngine, AuthenticatedAdmin, LoginPayload};
use config::SERVER_PORT;
use firebase::FirestoreClient;
use scheduler::start_15m_scheduler;

#[tokio::main]
async fn main() {
    println!("⚡ Starting Arena X Rust Admin Engine...");

    let auth_engine = AuthEngine::new();
    let firestore = FirestoreClient::new();

    // Auto-release credentials 15 min before match start
    let scheduler_client = firestore.clone();
    tokio::spawn(async move {
        start_15m_scheduler(scheduler_client).await;
    });

    let api_router = Router::new()
        .route("/auth/login", post(login_handler))
        .route("/auth/logout", post(logout_handler))
        .route("/auth/verify", get(verify_session_handler))
        .route("/analytics", get(tabs::analytics::get_analytics_handler))
        .route("/tournaments", get(tabs::operations::list_tournaments_handler))
        .route("/tournaments/create", post(tabs::operations::create_tournament_handler))
        .route("/tournaments/:id/credentials", post(tabs::operations::set_credentials_handler))
        .route("/tournaments/:id/secrets", get(tabs::operations::get_tournament_secrets_handler))
        .route("/tournaments/:id/suspend", post(tabs::operations::suspend_tournament_handler))
        .route("/tournaments/:id/done", post(tabs::operations::done_tournament_handler))
        .route("/tournaments/:id/registrations", get(tabs::operations::get_tournament_registrations_handler))
        .route("/tournaments/:id/publish-results", post(tabs::operations::publish_results_handler))
        .route("/payments", get(tabs::payments::list_payments_handler))
        .route("/deposits/:id/approve", post(tabs::payments::approve_deposit_handler))
        .route("/deposits/:id/reject", post(tabs::payments::reject_deposit_handler))
        .route("/withdrawals/:id/approve", post(tabs::payments::approve_withdrawal_handler))
        .route("/withdrawals/:id/reject", post(tabs::payments::reject_withdrawal_handler))
        .route("/users", get(tabs::users::list_users_handler))
        .route("/users/:uid", delete(tabs::users::delete_user_handler))
        .route("/users/:uid/credentials", post(tabs::users::update_user_credentials_handler))
        .route("/users/:uid/ban", post(tabs::users::toggle_ban_user_handler))
        .route("/users/:uid/verify", post(tabs::users::toggle_verify_user_handler))
        .route("/users/:uid/adjust-balance", post(tabs::users::adjust_user_balance_handler))
        .route("/settings", get(tabs::settings::get_settings_handler))
        .route("/settings/maintenance", post(tabs::settings::toggle_maintenance_handler))
        .route("/settings/upi", post(tabs::settings::update_upi_config_handler))
        .route("/settings/banners", post(tabs::settings::add_banner_handler))
        .route("/settings/banners/:id", delete(tabs::settings::delete_banner_handler))
        .route("/settings/promos", post(tabs::settings::create_promo_handler))
        .route("/settings/notifications", post(tabs::settings::send_notification_handler))
        .route("/app/wallet/join", post(app_api::app_join_tournament))
        .route("/app/wallet/withdraw", post(app_api::app_withdraw))
        .route("/app/wallet/credit-deposit", post(app_api::app_credit_deposit))
        .route("/app/wallet/redeem-promo", post(app_api::app_redeem_promo))
        .with_state(firestore.clone());

    let static_dir = {
        let cwd_path = std::path::Path::new("admin-web");
        if cwd_path.exists() {
            cwd_path.to_path_buf()
        } else {
            std::path::Path::new(env!("CARGO_MANIFEST_DIR")).join("admin-web")
        }
    };
    let app = Router::new()
        // Unauthenticated liveness probe for the host's health check and any
        // uptime pinger that keeps a free-tier instance warm.
        .route("/health", get(|| async { (StatusCode::OK, "ok") }))
        .nest("/api", api_router)
        .fallback_service(ServeDir::new(static_dir))
        .layer(TraceLayer::new_for_http())
        .layer(Extension(auth_engine.clone()))
        .layer(Extension(firestore.clone()))
        // Outermost layer so the headers land on every response, including
        // static files, 404s and errors.
        .layer(middleware::from_fn(security_headers));

    let host = std::env::var("SERVER_HOST").unwrap_or_else(|_| "0.0.0.0".to_string());
    // PaaS hosts (Railway, Render, Fly, Cloud Run) inject the port to bind.
    let port = std::env::var("PORT")
        .ok()
        .and_then(|p| p.trim().parse::<u16>().ok())
        .unwrap_or(SERVER_PORT);
    let addr: SocketAddr = format!("{}:{}", host, port)
        .parse()
        .unwrap_or_else(|_| SocketAddr::from(([0, 0, 0, 0], port)));
    println!("✅ Arena X Rust Server running on http://{}:{}", host, port);

    let listener = tokio::net::TcpListener::bind(&addr).await.expect("Failed to bind port");
    axum::serve(listener, app.into_make_service_with_connect_info::<SocketAddr>())
        .await
        .expect("Server failure");
}

/// Baseline browser hardening, applied to every response (static + API).
/// `Cache-Control: no-store` is limited to /api so static assets stay cacheable.
const CONTENT_SECURITY_POLICY: &str = "default-src 'self'; script-src 'self'; style-src 'self' 'unsafe-inline'; img-src 'self' data: https:; connect-src 'self'; frame-ancestors 'none'; base-uri 'self'; form-action 'self'";

async fn security_headers(req: Request, next: Next) -> Response {
    let path = req.uri().path().to_string();
    let is_api = path == "/api" || path.starts_with("/api/");
    let mut response = next.run(req).await;
    let headers = response.headers_mut();
    headers.insert(
        header::CONTENT_SECURITY_POLICY,
        HeaderValue::from_static(CONTENT_SECURITY_POLICY),
    );
    headers.insert(
        header::X_CONTENT_TYPE_OPTIONS,
        HeaderValue::from_static("nosniff"),
    );
    headers.insert(header::X_FRAME_OPTIONS, HeaderValue::from_static("DENY"));
    headers.insert(
        header::REFERRER_POLICY,
        HeaderValue::from_static("no-referrer"),
    );
    if is_api {
        headers.insert(header::CACHE_CONTROL, HeaderValue::from_static("no-store"));
    }
    response
}

async fn login_handler(
    Extension(auth): Extension<AuthEngine>,
    ConnectInfo(addr): ConnectInfo<SocketAddr>,
    headers: HeaderMap,
    Json(payload): Json<LoginPayload>,
) -> impl IntoResponse {
    let ip = addr.ip().to_string();
    // X-Forwarded-For is spoofable when the engine is reachable directly, so it
    // is NEVER used for rate limiting - only its first hop is logged for triage.
    let forwarded_for = headers
        .get("x-forwarded-for")
        .and_then(|value| value.to_str().ok())
        .and_then(|value| value.split(',').next())
        .map(|value| value.trim())
        .filter(|value| !value.is_empty());

    match auth.attempt_login(&ip, forwarded_for, &payload) {
        Ok(token) => (
            StatusCode::OK,
            Json(json!({
                "success": true,
                "token": token,
                "email": config::admin_email()
            })),
        ),
        Err((code, msg)) => (
            code,
            Json(json!({
                "success": false,
                "error": msg
            })),
        ),
    }
}

async fn logout_handler(
    Extension(auth): Extension<AuthEngine>,
    admin: AuthenticatedAdmin,
) -> impl IntoResponse {
    auth.revoke_session(&admin.0.token);
    (StatusCode::OK, Json(json!({ "success": true, "message": "Logged out" })))
}

async fn verify_session_handler(admin: AuthenticatedAdmin) -> impl IntoResponse {
    (StatusCode::OK, Json(json!({
        "success": true,
        "email": admin.0.email,
        "expires_at": admin.0.expires_at_unix
    })))
}

#[cfg(test)]
mod tests {
    use super::*;
    use axum::body::Body;
    use axum::http::Request as HttpRequest;
    use tower::ServiceExt;

    fn test_app() -> Router {
        Router::new()
            .route("/api/ping", get(|| async { "pong" }))
            .route("/page", get(|| async { "page" }))
            .layer(middleware::from_fn(security_headers))
    }

    #[tokio::test]
    async fn security_headers_on_api_and_static_responses() {
        let api = test_app()
            .oneshot(HttpRequest::get("/api/ping").body(Body::empty()).unwrap())
            .await
            .unwrap();
        assert!(api.headers().contains_key(header::CONTENT_SECURITY_POLICY));
        assert_eq!(api.headers().get(header::X_CONTENT_TYPE_OPTIONS).unwrap(), "nosniff");
        assert_eq!(api.headers().get(header::X_FRAME_OPTIONS).unwrap(), "DENY");
        assert_eq!(api.headers().get(header::REFERRER_POLICY).unwrap(), "no-referrer");
        assert_eq!(api.headers().get(header::CACHE_CONTROL).unwrap(), "no-store");

        let page = test_app()
            .oneshot(HttpRequest::get("/page").body(Body::empty()).unwrap())
            .await
            .unwrap();
        assert!(page.headers().contains_key(header::CONTENT_SECURITY_POLICY));
        assert_eq!(page.headers().get(header::X_FRAME_OPTIONS).unwrap(), "DENY");
        // Static assets must stay cacheable.
        assert!(page.headers().get(header::CACHE_CONTROL).is_none());
    }
}
