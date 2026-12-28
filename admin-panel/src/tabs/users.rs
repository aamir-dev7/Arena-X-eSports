use axum::{
    extract::{Path, State},
    http::StatusCode,
    response::IntoResponse,
    Json,
};
use chrono::Utc;
use serde::Deserialize;
use serde_json::{json, Map, Value};

use crate::auth::AuthenticatedAdmin;
use crate::firebase::FirestoreClient;

/// Call an Identity Toolkit admin endpoint. These endpoints (accounts:update,
/// accounts:delete, ...) require an OAuth2 service-account bearer token; the
/// public web API key is not accepted, so web-key mode fails loudly instead of
/// pretending the change happened.
async fn identity_admin_call(
    firestore: &FirestoreClient,
    endpoint: &str,
    body: Value,
) -> Result<(), (StatusCode, String)> {
    let bearer = match firestore.identity_bearer().await {
        Some(token) => token,
        None => {
            return Err((
                StatusCode::PRECONDITION_FAILED,
                "Firebase Auth admin changes require service-account mode. Add service-account.json (or FIREBASE_SERVICE_ACCOUNT_JSON) to the admin panel; the web API key cannot manage Auth accounts.".to_string(),
            ))
        }
    };

    let http = reqwest::Client::new();
    let url = format!("https://identitytoolkit.googleapis.com/v1/{endpoint}");
    let res = http
        .post(&url)
        .bearer_auth(&bearer)
        .json(&body)
        .send()
        .await
        .map_err(|e| (StatusCode::BAD_GATEWAY, format!("Firebase Auth request failed: {e}")))?;

    if !res.status().is_success() {
        let status = res.status();
        let body = res.text().await.unwrap_or_default();
        return Err((
            StatusCode::BAD_GATEWAY,
            format!("Firebase Auth {endpoint} failed ({status}): {body}"),
        ));
    }

    Ok(())
}

#[derive(Deserialize)]
pub struct AdjustBalancePayload {
    pub amount: f64,
    pub is_credit: bool,
    pub balance_type: String, // "usable" or "bonus"
    pub reason: String,
}

#[derive(Deserialize)]
pub struct BanUserPayload {
    pub ban: bool,
    #[serde(default)]
    pub duration_days: Option<i64>,
    #[serde(default)]
    pub reason: Option<String>,
}

#[derive(Deserialize)]
pub struct UpdateUserCredentialsPayload {
    #[serde(default)]
    pub email: Option<String>,
    #[serde(default)]
    pub password: Option<String>,
}

#[derive(Deserialize)]
pub struct VerifyUserPayload {
    pub verified: bool,
}

pub async fn list_users_handler(
    _admin: AuthenticatedAdmin,
    State(firestore): State<FirestoreClient>,
) -> impl IntoResponse {
    let users = firestore.list_collection("users").await;
    Json(json!({
        "success": true,
        "users": users
    }))
}

pub async fn toggle_ban_user_handler(
    _admin: AuthenticatedAdmin,
    State(firestore): State<FirestoreClient>,
    Path(uid): Path<String>,
    Json(payload): Json<BanUserPayload>,
) -> impl IntoResponse {
    // Bans only apply to real users — never create stub docs for unknown UIDs.
    if firestore.get_document("users", &uid).await.is_none() {
        return (
            axum::http::StatusCode::NOT_FOUND,
            Json(json!({ "success": false, "error": "User not found" })),
        );
    }

    let mut updates = Map::new();
    let now = Utc::now().timestamp_millis();
    updates.insert("isBanned".to_string(), json!(payload.ban));
    
    if payload.ban {
        updates.insert("bannedAt".to_string(), json!(now));
        let banned_until = match payload.duration_days {
            Some(days) if days > 0 => now + (days * 24 * 60 * 60 * 1000),
            _ => 0, // 0 = permanent ban
        };
        updates.insert("bannedUntil".to_string(), json!(banned_until));
        let reason = payload.reason.unwrap_or_else(|| "Violation of Arena X Terms of Service / Anti-Cheat Policy".to_string());
        updates.insert("banReason".to_string(), json!(reason));
    } else {
        updates.insert("bannedAt".to_string(), json!(0));
        updates.insert("bannedUntil".to_string(), json!(0));
        updates.insert("banReason".to_string(), json!(""));
    }

    if let Err(e) = firestore.update_document_fields("users", &uid, &updates).await {
        return (StatusCode::INTERNAL_SERVER_ERROR, Json(json!({ "success": false, "error": e })));
    }

    firestore.audit_log(
        if payload.ban { "USER_BANNED" } else { "USER_UNBANNED" },
        &uid,
        json!({ "duration_days": payload.duration_days }),
    ).await;

    (StatusCode::OK, Json(json!({
        "success": true,
        "message": if payload.ban { "Player banned with live countdown timer active on their device." } else { "Player unbanned." }
    })))
}

pub async fn delete_user_handler(
    _admin: AuthenticatedAdmin,
    State(firestore): State<FirestoreClient>,
    Path(uid): Path<String>,
) -> impl IntoResponse {
    // 1. Delete the Firebase Auth account FIRST. While it still exists the
    //    user can simply sign in again, so if this fails we delete NOTHING and
    //    report the error to the admin.
    if let Err((code, msg)) =
        identity_admin_call(&firestore, "accounts:delete", json!({ "localId": uid })).await
    {
        return (code, Json(json!({ "success": false, "error": msg })));
    }

    // 2. Auth account is gone: cascade-delete the Firestore data. Failures
    //    leave orphaned docs (the account can no longer log in), so log them
    //    instead of silently reporting a full purge.
    let mut failed = 0usize;

    if let Err(e) = firestore.delete_document("users", &uid).await {
        failed += 1;
        eprintln!("⚠️ [Delete User] failed to delete users/{uid}: {e}");
    }

    for collection in ["registrations", "deposits", "withdrawals", "transactions"] {
        // Prefer a LIVE query: the cache misses collections (e.g. transactions)
        // that the background sync does not mirror.
        let docs = match firestore.query_where_eq(collection, "userId", &json!(uid)).await {
            Ok(docs) => docs,
            Err(e) => {
                eprintln!("⚠️ [Delete User] live lookup in {collection} failed ({e}); using cache.");
                firestore.list_collection(collection).await
            }
        };
        for doc in docs {
            if doc.get("userId").and_then(|v| v.as_str()) != Some(&uid) {
                continue;
            }
            if let Some(id) = doc.get("id").and_then(|v| v.as_str()) {
                if let Err(e) = firestore.delete_document(collection, id).await {
                    failed += 1;
                    eprintln!("⚠️ [Delete User] failed to delete {collection}/{id}: {e}");
                }
            }
        }
    }

    firestore
        .audit_log("USER_DELETED", &uid, json!({ "purge": "full", "failed_deletes": failed }))
        .await;

    (StatusCode::OK, Json(json!({
        "success": true,
        "message": if failed == 0 {
            "User account and all associated registrations, deposits, and balances permanently purged from Arena X.".to_string()
        } else {
            format!("User Auth account deleted. {failed} Firestore document(s) could not be removed; see server logs.")
        }
    })))
}

pub async fn update_user_credentials_handler(
    _admin: AuthenticatedAdmin,
    State(firestore): State<FirestoreClient>,
    Path(uid): Path<String>,
    Json(payload): Json<UpdateUserCredentialsPayload>,
) -> impl IntoResponse {
    let clean_email = payload.email.as_deref().map(str::trim).filter(|e| !e.is_empty());
    let clean_pw = payload.password.as_deref().map(str::trim).filter(|p| !p.is_empty());

    if clean_email.is_none() && clean_pw.is_none() {
        return (
            StatusCode::BAD_REQUEST,
            Json(json!({ "success": false, "error": "Provide an email and/or password to update." })),
        );
    }

    // 1. Update Firebase Auth FIRST with the service-account bearer token.
    //    If it fails, report the real error and leave the Firestore profile
    //    untouched so it never advertises credentials Auth rejected.
    let mut auth_body = json!({
        "localId": uid,
        "returnSecureToken": false
    });
    if let Some(email) = clean_email {
        auth_body["email"] = json!(email);
    }
    if let Some(pw) = clean_pw {
        auth_body["password"] = json!(pw);
    }

    if let Err((code, msg)) = identity_admin_call(&firestore, "accounts:update", auth_body).await {
        return (code, Json(json!({ "success": false, "error": msg })));
    }

    // 2. Auth accepted the change: mirror the new email into the profile doc.
    if let Some(email) = clean_email {
        let mut updates = Map::new();
        updates.insert("email".to_string(), json!(email));
        if let Err(e) = firestore.update_document_fields("users", &uid, &updates).await {
            eprintln!("⚠️ [Users] Auth updated but Firestore profile sync failed for {uid}: {e}");
            return (
                StatusCode::INTERNAL_SERVER_ERROR,
                Json(json!({
                    "success": false,
                    "error": format!("Firebase Auth updated, but the Firestore profile could not be synced: {e}")
                })),
            );
        }
    }

    (StatusCode::OK, Json(json!({
        "success": true,
        "auth_updated": true,
        "message": "User credentials successfully updated."
    })))
}

pub async fn toggle_verify_user_handler(
    _admin: AuthenticatedAdmin,
    State(firestore): State<FirestoreClient>,
    Path(uid): Path<String>,
    Json(payload): Json<VerifyUserPayload>,
) -> impl IntoResponse {
    let mut updates = Map::new();
    updates.insert("isVerified".to_string(), json!(payload.verified));

    if let Err(e) = firestore.update_document_fields("users", &uid, &updates).await {
        return (StatusCode::INTERNAL_SERVER_ERROR, Json(json!({ "success": false, "error": e })));
    }

    firestore
        .audit_log("USER_VERIFY_TOGGLED", &uid, json!({ "verified": payload.verified }))
        .await;

    (StatusCode::OK, Json(json!({
        "success": true,
        "message": if payload.verified { "Player verified." } else { "Verification revoked." }
    })))
}

pub async fn adjust_user_balance_handler(
    _admin: AuthenticatedAdmin,
    State(firestore): State<FirestoreClient>,
    Path(uid): Path<String>,
    Json(payload): Json<AdjustBalancePayload>,
) -> impl IntoResponse {
    if !payload.amount.is_finite() || payload.amount <= 0.0 {
        return (
            StatusCode::BAD_REQUEST,
            Json(json!({ "success": false, "error": "Amount must be a positive number" })),
        );
    }
    if payload.balance_type != "usable" && payload.balance_type != "bonus" {
        return (
            StatusCode::BAD_REQUEST,
            Json(json!({ "success": false, "error": "balance_type must be 'usable' or 'bonus'" })),
        );
    }

    // Read the user LIVE (never the 10s cache) together with its version token:
    // the write below is a compare-and-set, so a concurrent adjustment aborts
    // instead of overwriting the other admin's result.
    let (user_doc, update_time) = match firestore.fetch_cloud_doc_meta("users", &uid).await {
        Some(d) => d,
        None => {
            return (
                StatusCode::NOT_FOUND,
                Json(json!({ "success": false, "error": "User not found" })),
            )
        }
    };
    let update_time = match update_time {
        Some(t) => t,
        None => {
            return (
                StatusCode::INTERNAL_SERVER_ERROR,
                Json(json!({ "success": false, "error": "Could not read user document version" })),
            )
        }
    };

    let cur_usable = user_doc.get("usableBalance").and_then(|v| v.as_f64()).unwrap_or(0.0);
    let cur_bonus = user_doc.get("bonusBalance").and_then(|v| v.as_f64()).unwrap_or(0.0);
    let cur_referral = user_doc.get("referralBalance").and_then(|v| v.as_f64()).unwrap_or(0.0);

    let delta = if payload.is_credit { payload.amount } else { -payload.amount };

    let mut updates = Map::new();
    if payload.balance_type == "bonus" {
        let new_bonus = (cur_bonus + delta).max(0.0);
        updates.insert("bonusBalance".to_string(), json!(new_bonus));
        updates.insert("walletBalance".to_string(), json!((cur_usable + new_bonus + cur_referral).max(0.0)));
    } else {
        let new_usable = (cur_usable + delta).max(0.0);
        updates.insert("usableBalance".to_string(), json!(new_usable));
        updates.insert("walletBalance".to_string(), json!((new_usable + cur_bonus + cur_referral).max(0.0)));
    }

    let project = crate::config::firebase_project_id();
    let user_path = crate::app_api::doc_path(project, "users", &uid);
    let user_write = crate::app_api::with_update_time(
        crate::app_api::update_write(&user_path, &updates),
        &update_time,
    );

    // Ledger entry rides in the same commit as the balance change: either both
    // are persisted or neither is.
    let tx_id = format!("TX_ADJ_{}_{}", uid, Utc::now().timestamp_millis());
    let mut tx_fields = Map::new();
    tx_fields.insert("id".to_string(), json!(tx_id));
    tx_fields.insert("userId".to_string(), json!(uid));
    tx_fields.insert("title".to_string(), json!(format!("Admin Adjustment: {}", payload.reason)));
    tx_fields.insert(
        "type".to_string(),
        json!(if payload.balance_type == "bonus" { "BONUS" } else { "DEPOSIT" }),
    );
    tx_fields.insert("amount".to_string(), json!(payload.amount));
    tx_fields.insert("isCredit".to_string(), json!(payload.is_credit));
    tx_fields.insert("timestamp".to_string(), json!(Utc::now().to_rfc3339()));
    tx_fields.insert("status".to_string(), json!("SUCCESS"));
    tx_fields.insert("referenceId".to_string(), json!("ADMIN_OVERRIDE"));
    let tx_path = crate::app_api::doc_path(project, "transactions", &tx_id);

    let writes = vec![
        user_write,
        crate::app_api::update_write(&tx_path, &tx_fields),
    ];

    if let Err(e) = firestore.commit_writes(&writes).await {
        eprintln!("⚠️ [Users] balance adjustment for {uid} failed: {e}");
        return (
            StatusCode::INTERNAL_SERVER_ERROR,
            Json(json!({ "success": false, "error": format!("Balance adjustment failed: {e}") })),
        );
    }

    firestore.cache_patch("users", &uid, &updates);
    firestore
        .audit_log(
            "BALANCE_ADJUSTED",
            &uid,
            json!({
                "amount": payload.amount,
                "isCredit": payload.is_credit,
                "balanceType": payload.balance_type,
                "reason": payload.reason,
                "transactionId": tx_id,
            }),
        )
        .await;

    (StatusCode::OK, Json(json!({
        "success": true,
        "message": "User balance adjusted and audit record logged."
    })))
}
