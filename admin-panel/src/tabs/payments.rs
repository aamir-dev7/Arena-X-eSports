use axum::{
    extract::{Path, State},
    http::StatusCode,
    response::IntoResponse,
    Json,
};
use chrono::Utc;
use serde::Deserialize;
use serde_json::{json, Map, Value};

use crate::app_api::{doc_path, update_write, with_update_time};
use crate::auth::AuthenticatedAdmin;
use crate::firebase::FirestoreClient;

#[derive(Deserialize)]
pub struct WithdrawalActionPayload {
    #[serde(default)]
    pub payout_ref: String,
    #[serde(default)]
    pub reject_reason: String,
}

/// Attach an "absent" precondition to a ledger write. Combined with the
/// deterministic ledger ids below, a second credit for the same
/// deposit / withdrawal / referral is impossible even if the source document
/// were ever reset to PENDING: the commit is rejected instead of paying twice.
fn create_only(write: &mut Value) {
    if let Some(obj) = write.as_object_mut() {
        obj.insert("currentDocument".into(), json!({ "exists": false }));
    }
}

/// Turn a failed atomic commit into an admin-visible error. Nothing was
/// written when this fires: Firestore commits are all-or-nothing.
fn commit_error(action: &str, target: &str, e: String) -> (StatusCode, Json<Value>) {
    eprintln!("❌ [Payments] {action} failed for {target}: {e}");
    (
        StatusCode::INTERNAL_SERVER_ERROR,
        Json(json!({ "success": false, "error": format!("{action} failed: {e}") })),
    )
}

/// Referral-commission writes for a first deposit, ready to ride in the SAME
/// commit as the deposit credit. Only a LIVE PENDING referral with no
/// commission paid yet qualifies; its updateTime precondition makes a
/// concurrent payout abort this commit instead of paying twice. The referrer
/// balance is credited with an increment transform (server-side atomic).
async fn referral_commission_writes(
    firestore: &FirestoreClient,
    user_id: &str,
    amount: f64,
    project: &str,
    now_iso: &str,
) -> Vec<Value> {
    let referrals = match firestore
        .query_where_eq("referrals", "referredUserId", &json!(user_id))
        .await
    {
        Ok(refs) => refs,
        Err(e) => {
            eprintln!(
                "⚠️ [Payments] Referral lookup for {} failed; deposit is credited without commission: {}",
                user_id, e
            );
            return Vec::new();
        }
    };

    for r in referrals {
        let ref_id = r.get("id").and_then(|v| v.as_str()).unwrap_or("");
        if ref_id.is_empty() {
            continue;
        }
        // Re-read LIVE: the query result can be stale and this pays money.
        let (live_ref, live_ref_token) = match firestore.fetch_cloud_doc_meta("referrals", ref_id).await {
            Some(v) => v,
            None => continue,
        };
        let ref_status = live_ref.get("status").and_then(|v| v.as_str()).unwrap_or("PENDING");
        let prev_commission = live_ref.get("commissionEarned").and_then(|v| v.as_f64()).unwrap_or(0.0);
        if !ref_status.eq_ignore_ascii_case("PENDING") || prev_commission > 0.0 {
            continue;
        }
        let referrer_id = live_ref.get("referrerId").and_then(|v| v.as_str()).unwrap_or("");
        if referrer_id.is_empty() || referrer_id == user_id {
            continue;
        }
        // A transform on a missing document would create a half-populated user
        // doc, so never pay commission to a referrer that does not exist.
        if firestore.fetch_cloud_doc("users", referrer_id).await.is_none() {
            eprintln!(
                "⚠️ [Payments] Referral {} points at missing user {}; commission skipped",
                ref_id, referrer_id
            );
            continue;
        }

        let commission = ((amount * 0.10).round()).clamp(1.0, 500.0);
        let referrer_transform = json!({
            "transform": {
                "document": doc_path(project, "users", referrer_id),
                "fieldTransforms": [
                    { "fieldPath": "referralBalance", "increment": { "doubleValue": commission } },
                    { "fieldPath": "walletBalance", "increment": { "doubleValue": commission } }
                ]
            }
        });

        let mut ref_updates = Map::new();
        ref_updates.insert("status".to_string(), json!("COMPLETED"));
        ref_updates.insert("qualifyingAction".to_string(), json!("First Deposit Completed"));
        ref_updates.insert("depositAmount".to_string(), json!(amount));
        ref_updates.insert("commissionEarned".to_string(), json!(commission));
        ref_updates.insert("rewardAmount".to_string(), json!(commission));
        ref_updates.insert("updatedAt".to_string(), json!("Just Now"));

        let ref_tx_id = format!("TX_REF_{ref_id}");
        let mut ref_tx_fields = Map::new();
        ref_tx_fields.insert("id".to_string(), json!(&ref_tx_id));
        ref_tx_fields.insert("userId".to_string(), json!(referrer_id));
        ref_tx_fields.insert("title".to_string(), json!("Referral Commission Reward"));
        ref_tx_fields.insert("type".to_string(), json!("REFERRAL"));
        ref_tx_fields.insert("amount".to_string(), json!(commission));
        ref_tx_fields.insert("isCredit".to_string(), json!(true));
        ref_tx_fields.insert("timestamp".to_string(), json!(now_iso));
        ref_tx_fields.insert("status".to_string(), json!("SUCCESS"));
        ref_tx_fields.insert("referenceId".to_string(), json!(ref_id));

        let mut ref_tx_write = update_write(&doc_path(project, "transactions", &ref_tx_id), &ref_tx_fields);
        create_only(&mut ref_tx_write);

        // Pay at most one referral commission per deposit, even if duplicate
        // referral documents exist for the same user.
        return vec![
            referrer_transform,
            with_update_time(
                update_write(&doc_path(project, "referrals", ref_id), &ref_updates),
                &live_ref_token.unwrap_or_default(),
            ),
            ref_tx_write,
        ];
    }

    Vec::new()
}

pub async fn list_payments_handler(
    _admin: AuthenticatedAdmin,
    State(firestore): State<FirestoreClient>,
) -> impl IntoResponse {
    let deposits = firestore.list_collection("deposits").await;
    let withdrawals = firestore.list_collection("withdrawals").await;

    Json(json!({
        "success": true,
        "deposits": deposits,
        "withdrawals": withdrawals
    }))
}

pub async fn approve_deposit_handler(
    _admin: AuthenticatedAdmin,
    State(firestore): State<FirestoreClient>,
    Path(order_id): Path<String>,
) -> impl IntoResponse {
    // LIVE read: a money decision must never be made from the 10s cache.
    let (deposit, deposit_token) = match firestore.fetch_cloud_doc_meta("deposits", &order_id).await {
        Some(v) => v,
        None => return (StatusCode::NOT_FOUND, Json(json!({ "success": false, "error": "Deposit not found" }))),
    };
    let deposit_token = deposit_token.unwrap_or_default();

    let status = deposit.get("status").and_then(|v| v.as_str()).unwrap_or("");
    if status == "APPROVED" || status == "SUCCESS" {
        return (StatusCode::BAD_REQUEST, Json(json!({ "success": false, "error": "Deposit is already approved" })));
    }

    let user_id = deposit.get("userId").and_then(|v| v.as_str()).unwrap_or("");
    let amount = deposit.get("amount").and_then(|v| v.as_f64()).unwrap_or(0.0);
    if user_id.is_empty() || amount <= 0.0 {
        return (
            StatusCode::BAD_REQUEST,
            Json(json!({ "success": false, "error": "Deposit is missing a user or a valid amount" })),
        );
    }

    // LIVE user read: the credit is computed from the real balance and guarded
    // by the exact version we read.
    let (user_doc, user_token) = match firestore.fetch_cloud_doc_meta("users", user_id).await {
        Some(v) => v,
        None => return (StatusCode::NOT_FOUND, Json(json!({ "success": false, "error": "Deposit user not found" }))),
    };
    let user_token = user_token.unwrap_or_default();
    let cur_usable = user_doc.get("usableBalance").and_then(|v| v.as_f64()).unwrap_or(0.0);
    let cur_wallet = user_doc.get("walletBalance").and_then(|v| v.as_f64()).unwrap_or(0.0);

    let now = Utc::now();
    let now_ms = now.timestamp_millis();
    let now_iso = now.to_rfc3339();
    let project = crate::config::firebase_project_id();

    let mut dep_fields = Map::new();
    dep_fields.insert("status".to_string(), json!("APPROVED"));
    dep_fields.insert("approvedAt".to_string(), json!(now_ms));
    dep_fields.insert("verifiedBy".to_string(), json!("ADMIN_MANUAL"));

    let mut user_updates = Map::new();
    user_updates.insert("usableBalance".to_string(), json!(cur_usable + amount));
    user_updates.insert("walletBalance".to_string(), json!(cur_wallet + amount));

    // Deterministic ledger id: a retried approval can never create a second
    // credit row for this deposit.
    let tx_id = format!("TX_DEP_{order_id}");
    let mut tx_fields = Map::new();
    tx_fields.insert("id".to_string(), json!(&tx_id));
    tx_fields.insert("userId".to_string(), json!(user_id));
    tx_fields.insert("title".to_string(), json!("Wallet Deposit Approved"));
    tx_fields.insert("type".to_string(), json!("DEPOSIT"));
    tx_fields.insert("amount".to_string(), json!(amount));
    tx_fields.insert("isCredit".to_string(), json!(true));
    tx_fields.insert("timestamp".to_string(), json!(&now_iso));
    tx_fields.insert("status".to_string(), json!("SUCCESS"));
    tx_fields.insert("referenceId".to_string(), json!(&order_id));

    let mut tx_write = update_write(&doc_path(project, "transactions", &tx_id), &tx_fields);
    create_only(&mut tx_write);

    // ONE commit: deposit APPROVED + wallet credit + ledger row (+ referral
    // commission). Every write carries the updateTime it was built from, so a
    // concurrent admin click or retry aborts the whole commit instead of
    // paying twice.
    let mut writes = vec![
        with_update_time(
            update_write(&doc_path(project, "deposits", &order_id), &dep_fields),
            &deposit_token,
        ),
        with_update_time(update_write(&doc_path(project, "users", user_id), &user_updates), &user_token),
        tx_write,
    ];
    writes.extend(referral_commission_writes(&firestore, user_id, amount, project, &now_iso).await);

    if let Err(e) = firestore.commit_writes(&writes).await {
        return commit_error("Deposit approval", &order_id, e);
    }

    // Mirror into the cache only after the cloud commit succeeded.
    firestore.cache_patch("deposits", &order_id, &dep_fields);
    firestore.cache_patch("users", user_id, &user_updates);

    firestore.audit_log("DEPOSIT_APPROVED", &order_id, json!({ "amount": amount })).await;

    (StatusCode::OK, Json(json!({ "success": true, "message": "Deposit approved and user balance credited." })))
}

pub async fn reject_deposit_handler(
    _admin: AuthenticatedAdmin,
    State(firestore): State<FirestoreClient>,
    Path(order_id): Path<String>,
) -> impl IntoResponse {
    // LIVE read so the rejection is guarded by the version it is based on.
    let (deposit, deposit_token) = match firestore.fetch_cloud_doc_meta("deposits", &order_id).await {
        Some(v) => v,
        None => return (StatusCode::NOT_FOUND, Json(json!({ "success": false, "error": "Deposit not found" }))),
    };
    let deposit_token = deposit_token.unwrap_or_default();

    let status = deposit.get("status").and_then(|v| v.as_str()).unwrap_or("");
    if status == "APPROVED" || status == "SUCCESS" || status == "REJECTED" {
        return (StatusCode::BAD_REQUEST, Json(json!({ "success": false, "error": "Deposit is already processed" })));
    }

    let mut dep_fields = Map::new();
    dep_fields.insert("status".to_string(), json!("REJECTED"));
    dep_fields.insert("rejectedAt".to_string(), json!(Utc::now().timestamp_millis()));

    let project = crate::config::firebase_project_id();
    let write = with_update_time(
        update_write(&doc_path(project, "deposits", &order_id), &dep_fields),
        &deposit_token,
    );

    // The updateTime precondition means a concurrent approval that already
    // moved money can never be overwritten back to REJECTED.
    if let Err(e) = firestore.commit_writes(&[write]).await {
        return commit_error("Deposit rejection", &order_id, e);
    }
    firestore.cache_patch("deposits", &order_id, &dep_fields);

    (StatusCode::OK, Json(json!({ "success": true, "message": "Deposit marked as rejected." })))
}

pub async fn approve_withdrawal_handler(
    _admin: AuthenticatedAdmin,
    State(firestore): State<FirestoreClient>,
    Path(withdrawal_id): Path<String>,
    Json(payload): Json<WithdrawalActionPayload>,
) -> impl IntoResponse {
    let (wth_doc, wth_token) = match firestore.fetch_cloud_doc_meta("withdrawals", &withdrawal_id).await {
        Some(v) => v,
        None => return (StatusCode::NOT_FOUND, Json(json!({ "success": false, "error": "Withdrawal not found" }))),
    };
    let wth_token = wth_token.unwrap_or_default();

    let status = wth_doc.get("status").and_then(|v| v.as_str()).unwrap_or("");
    if status == "PAID" || status == "SUCCESS" || status == "REJECTED" {
        return (StatusCode::BAD_REQUEST, Json(json!({ "success": false, "error": "Withdrawal is already processed" })));
    }

    if payload.payout_ref.trim().is_empty() {
        return (
            StatusCode::BAD_REQUEST,
            Json(json!({ "success": false, "error": "Payout reference (UTR) is required" })),
        );
    }

    let now_ms = Utc::now().timestamp_millis();
    let project = crate::config::firebase_project_id();

    let mut wth_fields = Map::new();
    wth_fields.insert("status".to_string(), json!("PAID"));
    wth_fields.insert("payoutRef".to_string(), json!(payload.payout_ref.trim()));
    wth_fields.insert("processedAt".to_string(), json!(now_ms));

    let mut writes = vec![with_update_time(
        update_write(&doc_path(project, "withdrawals", &withdrawal_id), &wth_fields),
        &wth_token,
    )];

    // Close the linked ledger transaction too, guarded by its own version, so
    // it never stays PENDING after the payout.
    let tx_id = wth_doc.get("transactionId").and_then(|v| v.as_str()).unwrap_or("");
    if !tx_id.is_empty() {
        let tx_token = match firestore.fetch_cloud_doc_meta("transactions", tx_id).await {
            Some((_tx, token)) => token.unwrap_or_default(),
            None => {
                eprintln!(
                    "❌ [Payments] Withdrawal {} links to missing transaction {}",
                    withdrawal_id, tx_id
                );
                return (
                    StatusCode::INTERNAL_SERVER_ERROR,
                    Json(json!({
                        "success": false,
                        "error": format!("Linked transaction {tx_id} not found; withdrawal was not marked paid.")
                    })),
                );
            }
        };
        let mut tx_fields = Map::new();
        tx_fields.insert("status".to_string(), json!("SUCCESS"));
        tx_fields.insert("updatedAt".to_string(), json!(now_ms));
        writes.push(with_update_time(
            update_write(&doc_path(project, "transactions", tx_id), &tx_fields),
            &tx_token,
        ));
    }

    if let Err(e) = firestore.commit_writes(&writes).await {
        return commit_error("Withdrawal approval", &withdrawal_id, e);
    }
    firestore.cache_patch("withdrawals", &withdrawal_id, &wth_fields);

    (StatusCode::OK, Json(json!({ "success": true, "message": "Withdrawal marked as successfully paid." })))
}

pub async fn reject_withdrawal_handler(
    _admin: AuthenticatedAdmin,
    State(firestore): State<FirestoreClient>,
    Path(withdrawal_id): Path<String>,
    Json(payload): Json<WithdrawalActionPayload>,
) -> impl IntoResponse {
    // LIVE read first: rejecting refunds real money.
    let (wth_doc, wth_token) = match firestore.fetch_cloud_doc_meta("withdrawals", &withdrawal_id).await {
        Some(v) => v,
        None => return (StatusCode::NOT_FOUND, Json(json!({ "success": false, "error": "Withdrawal not found" }))),
    };
    let wth_token = wth_token.unwrap_or_default();

    // Idempotency guard: refund only once - rejecting an already-processed
    // withdrawal must never credit the wallet a second time.
    let status = wth_doc.get("status").and_then(|v| v.as_str()).unwrap_or("");
    if status == "PAID" || status == "SUCCESS" || status == "REJECTED" {
        return (StatusCode::BAD_REQUEST, Json(json!({ "success": false, "error": "Withdrawal is already processed" })));
    }

    let user_id = wth_doc.get("userId").and_then(|v| v.as_str()).unwrap_or("");
    let amount = wth_doc.get("amount").and_then(|v| v.as_f64()).unwrap_or(0.0);
    let now = Utc::now();
    let now_ms = now.timestamp_millis();
    let now_iso = now.to_rfc3339();
    let project = crate::config::firebase_project_id();

    let mut writes = Vec::new();
    let mut user_updates = Map::new();

    // Refund the deducted funds, guarded by the live user version.
    if !user_id.is_empty() && amount > 0.0 {
        let (user_doc, user_token) = match firestore.fetch_cloud_doc_meta("users", user_id).await {
            Some(v) => v,
            None => {
                return (
                    StatusCode::NOT_FOUND,
                    Json(json!({ "success": false, "error": "Withdrawal user not found; nothing was refunded" })),
                );
            }
        };
        let cur_usable = user_doc.get("usableBalance").and_then(|v| v.as_f64()).unwrap_or(0.0);
        let cur_wallet = user_doc.get("walletBalance").and_then(|v| v.as_f64()).unwrap_or(0.0);
        user_updates.insert("usableBalance".to_string(), json!(cur_usable + amount));
        user_updates.insert("walletBalance".to_string(), json!(cur_wallet + amount));
        writes.push(with_update_time(
            update_write(&doc_path(project, "users", user_id), &user_updates),
            &user_token.unwrap_or_default(),
        ));

        // Deterministic refund ledger id + absent precondition: even a second
        // rejection can never write a second refund row.
        let tx_id = format!("TX_WD_REF_{withdrawal_id}");
        let mut tx_fields = Map::new();
        tx_fields.insert("id".to_string(), json!(&tx_id));
        tx_fields.insert("userId".to_string(), json!(user_id));
        tx_fields.insert("title".to_string(), json!("Withdrawal Cancelled / Refunded"));
        tx_fields.insert("type".to_string(), json!("WITHDRAWAL"));
        tx_fields.insert("amount".to_string(), json!(amount));
        tx_fields.insert("isCredit".to_string(), json!(true));
        tx_fields.insert("timestamp".to_string(), json!(&now_iso));
        tx_fields.insert("status".to_string(), json!("SUCCESS"));
        tx_fields.insert("referenceId".to_string(), json!(&withdrawal_id));
        let mut tx_write = update_write(&doc_path(project, "transactions", &tx_id), &tx_fields);
        create_only(&mut tx_write);
        writes.push(tx_write);
    }

    let mut wth_fields = Map::new();
    wth_fields.insert("status".to_string(), json!("REJECTED"));
    wth_fields.insert("rejectReason".to_string(), json!(payload.reject_reason.trim()));
    wth_fields.insert("rejectionReason".to_string(), json!(payload.reject_reason.trim()));
    wth_fields.insert("rejectedAt".to_string(), json!(now_ms));

    // ONE commit: refund + withdrawal REJECTED + refund ledger row. The
    // withdrawal precondition stops a refund after a concurrent payout, the
    // user precondition stops a stale balance overwrite.
    writes.push(with_update_time(
        update_write(&doc_path(project, "withdrawals", &withdrawal_id), &wth_fields),
        &wth_token,
    ));

    if let Err(e) = firestore.commit_writes(&writes).await {
        return commit_error("Withdrawal rejection", &withdrawal_id, e);
    }

    if !user_updates.is_empty() {
        firestore.cache_patch("users", user_id, &user_updates);
    }
    firestore.cache_patch("withdrawals", &withdrawal_id, &wth_fields);

    firestore.audit_log("WITHDRAWAL_REJECTED", &withdrawal_id, json!({ "refunded": amount })).await;

    (StatusCode::OK, Json(json!({ "success": true, "message": "Withdrawal rejected and amount restored to user wallet." })))
}
