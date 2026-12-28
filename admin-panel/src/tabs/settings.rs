use axum::{
    extract::{Path, State},
    http::StatusCode,
    response::IntoResponse,
    Json,
};
use chrono::Utc;
use serde::Deserialize;
use serde_json::{json, Map};

use crate::auth::AuthenticatedAdmin;
use crate::firebase::FirestoreClient;

#[derive(Deserialize)]
pub struct MaintenancePayload {
    pub maintenance: bool,
}

#[derive(Deserialize)]
pub struct UpiConfigPayload {
    pub upi_id: String,
    pub payee_name: String,
    /// Optional: base URL of the Rust engine the Android app calls for
    /// server-authoritative wallet operations (deposits, withdrawals, join).
    #[serde(default, alias = "youpiServerUrl")]
    pub youpi_server_url: Option<String>,
    /// Base URL of this engine, as the Android app reaches it.
    #[serde(default, alias = "engineUrl")]
    pub engine_url: Option<String>,
}

#[derive(Deserialize)]
pub struct BannerPayload {
    pub title: String,
    pub image_url: String,
    #[serde(default = "default_route")]
    pub action_route: String,
}

fn default_route() -> String { "tournaments".to_string() }

#[derive(Deserialize)]
pub struct PromoPayload {
    pub code: String,
    pub bonus_amount: f64,
    #[serde(default = "default_uses")]
    pub max_uses: i64,
}

fn default_uses() -> i64 { 100 }

#[derive(Deserialize)]
pub struct NotificationPayload {
    pub title: String,
    pub body: String,
    #[serde(default = "default_target")]
    pub target: String, // "ALL" or specific tournament ID
}

fn default_target() -> String { "ALL".to_string() }

pub async fn get_settings_handler(
    _admin: AuthenticatedAdmin,
    State(firestore): State<FirestoreClient>,
) -> impl IntoResponse {
    let system_cfg = firestore.get_document("system_config", "global").await.unwrap_or_else(|| {
        json!({
            "minVersion": "1.0.0",
            "maintenance": false,
            "supportHandle": "@ArenaXSupport",
            "upiId": "",
            "payeeName": "ArenaX Official Esports"
        })
    });

    let banners = firestore.list_collection("banners").await;
    let promos = firestore.list_collection("promos").await;
    let notifications = firestore.list_collection("notifications").await;

    Json(json!({
        "success": true,
        "system_config": system_cfg,
        "banners": banners,
        "promos": promos,
        "notifications": notifications
    }))
}

pub async fn toggle_maintenance_handler(
    _admin: AuthenticatedAdmin,
    State(firestore): State<FirestoreClient>,
    Json(payload): Json<MaintenancePayload>,
) -> impl IntoResponse {
    let mut updates = Map::new();
    updates.insert("maintenance".to_string(), json!(payload.maintenance));

    let _ = firestore.update_document_fields("system_config", "global", &updates).await;

    (StatusCode::OK, Json(json!({
        "success": true,
        "message": if payload.maintenance { "Maintenance mode ACTIVE. App access restricted." } else { "Maintenance mode DEACTIVATED. App normal." }
    })))
}

pub async fn update_upi_config_handler(
    _admin: AuthenticatedAdmin,
    State(firestore): State<FirestoreClient>,
    Json(payload): Json<UpiConfigPayload>,
) -> impl IntoResponse {
    let mut updates = Map::new();
    updates.insert("upiId".to_string(), json!(payload.upi_id.trim()));
    updates.insert("payeeName".to_string(), json!(payload.payee_name.trim()));

    if let Some(url) = payload
        .youpi_server_url
        .as_deref()
        .map(str::trim)
        .filter(|s| !s.is_empty())
    {
        updates.insert("youpiServerUrl".to_string(), json!(url));
    }

    if let Some(url) = payload
        .engine_url
        .as_deref()
        .map(str::trim)
        .filter(|s| !s.is_empty())
    {
        updates.insert("engineUrl".to_string(), json!(url));
    }

    if let Err(e) = firestore.update_document_fields("system_config", "global", &updates).await {
        return (
            StatusCode::INTERNAL_SERVER_ERROR,
            Json(json!({ "success": false, "error": format!("Could not save UPI settings: {e}") })),
        );
    }

    (StatusCode::OK, Json(json!({
        "success": true,
        "message": "Merchant UPI configuration saved."
    })))
}

pub async fn add_banner_handler(
    _admin: AuthenticatedAdmin,
    State(firestore): State<FirestoreClient>,
    Json(payload): Json<BannerPayload>,
) -> impl IntoResponse {
    let banner_id = format!("BNR_{}", Utc::now().timestamp_millis());
    let doc = json!({
        "id": banner_id,
        "title": payload.title.trim(),
        "imageUrl": payload.image_url.trim(),
        "actionRoute": payload.action_route.trim(),
        "createdAt": Utc::now().timestamp_millis()
    });

    let _ = firestore.write_document("banners", &banner_id, &doc).await;

    (StatusCode::OK, Json(json!({ "success": true, "banner": doc })))
}

pub async fn delete_banner_handler(
    _admin: AuthenticatedAdmin,
    State(firestore): State<FirestoreClient>,
    Path(id): Path<String>,
) -> impl IntoResponse {
    let _ = firestore.delete_document("banners", &id).await;
    (StatusCode::OK, Json(json!({ "success": true, "message": "Banner deleted." })))
}

pub async fn create_promo_handler(
    _admin: AuthenticatedAdmin,
    State(firestore): State<FirestoreClient>,
    Json(payload): Json<PromoPayload>,
) -> impl IntoResponse {
    let code_upper = payload.code.trim().to_uppercase();
    let doc = json!({
        "id": code_upper,
        "code": code_upper,
        "bonusAmount": payload.bonus_amount,
        "maxUses": payload.max_uses,
        "usedCount": 0,
        "active": true,
        "createdAt": Utc::now().timestamp_millis()
    });

    let _ = firestore.write_document("promos", &code_upper, &doc).await;

    (StatusCode::OK, Json(json!({ "success": true, "promo": doc })))
}

pub async fn send_notification_handler(
    _admin: AuthenticatedAdmin,
    State(firestore): State<FirestoreClient>,
    Json(payload): Json<NotificationPayload>,
) -> impl IntoResponse {
    let notif_id = format!("NOTIF_{}", Utc::now().timestamp_millis());
    let doc = json!({
        "id": notif_id.clone(),
        "title": payload.title.trim(),
        "body": payload.body.trim(),
        "target": payload.target.trim(),
        "dispatchedAt": Utc::now().timestamp_millis()
    });

    let _ = firestore.write_document("notifications", &notif_id, &doc).await;
    let _ = firestore.write_document("broadcasts", &notif_id, &doc).await;

    (StatusCode::OK, Json(json!({ "success": true, "notification": doc })))
}
