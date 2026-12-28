// App wallet endpoints authenticated via Firebase ID token
use axum::{
    extract::State,
    http::StatusCode,
    response::IntoResponse,
    Json,
};
use chrono::Utc;
use serde::Deserialize;
use serde_json::{json, Map, Value};

use crate::config::firebase_api_key;
use crate::firebase::client::FirestoreClient;

async fn verify_app_user(
    http: &reqwest::Client,
    id_token: &str,
) -> Result<(String, String), (StatusCode, &'static str)> {
    let url = format!(
        "https://identitytoolkit.googleapis.com/v1/accounts:lookup?key={}",
        firebase_api_key()
    );
    let resp = http
        .post(&url)
        .json(&json!({ "idToken": id_token }))
        .send()
        .await
        .map_err(|_| (StatusCode::UNAUTHORIZED, "Token verification failed"))?;
    if !resp.status().is_success() {
        return Err((StatusCode::UNAUTHORIZED, "Invalid or expired session token"));
    }
    let body: Value = resp.json().await.map_err(|_| (StatusCode::UNAUTHORIZED, "Invalid token response"))?;
    let user = body
        .get("users")
        .and_then(|u| u.as_array())
        .and_then(|a| a.first())
        .ok_or((StatusCode::UNAUTHORIZED, "Invalid session token"))?;
    let uid = user
        .get("localId")
        .and_then(|v| v.as_str())
        .ok_or((StatusCode::UNAUTHORIZED, "Invalid session token"))?
        .to_string();
    let email = user.get("email").and_then(|v| v.as_str()).unwrap_or("").to_string();
    Ok((uid, email))
}

fn bad(msg: &'static str) -> (StatusCode, Json<Value>) {
    (StatusCode::BAD_REQUEST, Json(json!({ "success": false, "error": msg })))
}

fn ok_json(body: Value) -> (StatusCode, Json<Value>) {
    (StatusCode::OK, Json(body))
}

/// Read a Firestore number that may arrive as integerValue, doubleValue or a
/// numeric string. `bannedUntil` is written as a number, but accepting both
/// integer and double (and a string just in case) keeps old data readable.
fn as_number(v: &Value) -> Option<f64> {
    v.as_f64()
        .or_else(|| v.as_str().and_then(|s| s.trim().parse::<f64>().ok()))
}

/// Reject requests from banned players, or while the arena is in maintenance.
/// Both checks are LIVE Firestore reads (never the 10s cache): a banned player
/// must not be able to spend a cached balance even right after being banned.
async fn ensure_player_active(
    firestore: &FirestoreClient,
    uid: &str,
) -> Result<(), (StatusCode, Json<Value>)> {
    if let Some(cfg) = firestore.fetch_cloud_doc("system_config", "global").await {
        if cfg.get("maintenance").and_then(|v| v.as_bool()).unwrap_or(false) {
            return Err((
                StatusCode::SERVICE_UNAVAILABLE,
                Json(json!({ "success": false, "error": "Arena is under maintenance." })),
            ));
        }
    }
    if let Some(user) = firestore.fetch_cloud_doc("users", uid).await {
        let banned = user.get("isBanned").and_then(|v| v.as_bool()).unwrap_or(false);
        if banned {
            // bannedUntil is epoch millis; 0 (or missing) means permanent.
            let banned_until = user.get("bannedUntil").and_then(as_number).unwrap_or(0.0);
            let now_ms = Utc::now().timestamp_millis() as f64;
            if banned_until <= 0.0 || now_ms < banned_until {
                return Err((
                    StatusCode::FORBIDDEN,
                    Json(json!({
                        "success": false,
                        "error": "Your account is suspended. Contact Arena support."
                    })),
                ));
            }
        }
    }
    Ok(())
}

/// Parse a display-string fee like "₹50" / "₹,?25" into a number.
fn parse_fee(s: &str) -> f64 {
    let digits: String = s.chars().filter(|c| c.is_ascii_digit() || *c == '.').collect();
    digits.parse().unwrap_or(0.0)
}

fn rand_hex(n: usize) -> String {
    use rand::RngCore;
    let mut bytes = vec![0u8; n];
    rand::thread_rng().fill_bytes(&mut bytes);
    bytes.iter().map(|b| format!("{b:02x}")).collect()
}

/// Build a Firestore "update" write for the given doc path.
pub(crate) fn update_write(doc_path: &str, fields: &Map<String, Value>) -> Value {
    json!({
        "update": {
            "name": doc_path,
            "fields": FirestoreClient::json_to_firestore_fields(fields)
        },
        "updateMask": { "fieldPaths": fields.keys().collect::<Vec<_>>() }
    })
}

/// Attach a compare-and-set guard to a write: it applies only if the document
/// is still exactly at the version we read it at. On mismatch Firestore rejects
/// the whole commit (ABORTED), which is what stops two concurrent requests from
/// both spending the same balance or both taking the same slot.
pub(crate) fn with_update_time(mut write: Value, update_time: &str) -> Value {
    if !update_time.is_empty() {
        if let Some(obj) = write.as_object_mut() {
            obj.insert("currentDocument".into(), json!({ "updateTime": update_time }));
        }
    }
    write
}

/// Update write that only applies if the document does not exist yet.
fn create_write_if_absent(doc_path: &str, fields: &Map<String, Value>) -> Value {
    let mut write = update_write(doc_path, fields);
    if let Some(obj) = write.as_object_mut() {
        obj.insert("currentDocument".into(), json!({ "exists": false }));
    }
    write
}

/// Build an arrayUnion (appendMissingElements) transform.
#[allow(dead_code)]
fn array_union_write(doc_path: &str, field: &str, values: &[Value]) -> Value {
    json!({
        "transform": {
            "document": doc_path,
            "fieldTransforms": [
                { "fieldPath": field, "appendMissingElements": { "values": values } }
            ]
        }
    })
}

pub(crate) fn doc_path(project: &str, collection: &str, doc_id: &str) -> String {
    format!("projects/{project}/databases/(default)/documents/{collection}/{doc_id}")
}

#[allow(clippy::too_many_arguments)] // plain ledger-doc builder; a params struct would not make call sites clearer
fn make_tx_doc(
    tx_id: &str,
    uid: &str,
    email: &str,
    title: &str,
    ttype: &str,
    amount: f64,
    is_credit: bool,
    reference: &str,
) -> Value {
    json!({
        "id": tx_id,
        "userId": uid,
        "userEmail": email,
        "title": title,
        "type": ttype,
        "amount": amount,
        "isCredit": is_credit,
        "timestamp": Utc::now().to_rfc3339(),
        "status": "SUCCESS",
        "createdAt": Utc::now().timestamp_millis(),
        "referenceId": reference
    })
}

// Join tournament with atomic fee deduction and slot allocation
#[derive(Deserialize)]
pub struct JoinPayload {
    #[serde(alias = "idToken")]
    pub id_token: String,
    #[serde(alias = "tournamentId")]
    pub tournament_id: String,
    pub ign: String,
    #[serde(alias = "ffUid")]
    pub ff_uid: String,
    #[serde(default, alias = "teamName")]
    pub team_name: Option<String>,
    #[serde(default)]
    pub teammates: Vec<Value>,
}

pub async fn app_join_tournament(
    State(firestore): State<FirestoreClient>,
    Json(payload): Json<JoinPayload>,
) -> impl IntoResponse {
    let http = reqwest::Client::new();
    let (uid, email) = match verify_app_user(&http, &payload.id_token).await {
        Ok(v) => v,
        Err((code, msg)) => return (code, Json(json!({ "success": false, "error": msg }))),
    };
    if let Err(rejection) = ensure_player_active(&firestore, &uid).await {
        return rejection;
    }

    let ign = payload.ign.trim().to_string();
    let ff_uid = payload.ff_uid.trim().to_string();
    if ign.is_empty() || ff_uid.len() < 7 || !ff_uid.chars().all(|c| c.is_ascii_digit()) {
        return bad("Valid IGN and numeric Free Fire UID (min 7 digits) are required.");
    }

    // LIVE reads — never decide money against the 10s cache.
    let (tour, tour_token) = match firestore
        .fetch_cloud_doc_meta("tournaments", &payload.tournament_id)
        .await
    {
        Some(v) => v,
        None => return bad("Tournament not found."),
    };
    let tour_token = tour_token.unwrap_or_default();
    let status = tour.get("status").and_then(|v| v.as_str()).unwrap_or("");
    if !matches!(status, "UPCOMING" | "REGISTRATION_OPEN") {
        return bad("This room is no longer accepting registrations.");
    }
    let slots_total = tour.get("slotsTotal").and_then(|v| v.as_i64()).unwrap_or(0);
    let slots_filled = tour.get("slotsFilled").and_then(|v| v.as_i64()).unwrap_or(0);
    if slots_filled >= slots_total {
        return bad("All slots are full.");
    }

    // Duplicate-registration check
    let existing = firestore
        .query_where_eq("registrations", "tournamentId", &json!(payload.tournament_id))
        .await
        .unwrap_or_default();
    if existing.iter().any(|r| r.get("userId").and_then(|v| v.as_str()) == Some(uid.as_str())) {
        return bad("You are already registered in this room.");
    }

    let (user, user_token) = match firestore.fetch_cloud_doc_meta("users", &uid).await {
        Some(v) => v,
        None => return bad("Player profile not found."),
    };
    let user_token = user_token.unwrap_or_default();
    let usable = user.get("usableBalance").and_then(|v| v.as_f64()).unwrap_or(0.0);
    let wallet = user.get("walletBalance").and_then(|v| v.as_f64()).unwrap_or(0.0);
    let fee = parse_fee(tour.get("entryFee").and_then(|v| v.as_str()).unwrap_or("0"));
    if fee > 0.0 && usable < fee {
        return bad("Insufficient usable balance for the entry fee.");
    }

    // Server-assigned slot: max existing slot + 1
    let next_slot = existing
        .iter()
        .filter_map(|r| r.get("slotNumber").and_then(|v| v.as_i64()))
        .max()
        .unwrap_or(0)
        + 1;
    if next_slot > slots_total {
        return bad("All slots are full.");
    }

    let now_ms = Utc::now().timestamp_millis();
    let reg_id = format!("{}_{}", payload.tournament_id, uid);
    let tx_id = format!("tx_{}_{}", uid, rand_hex(6));
    let project = crate::config::firebase_project_id();
    let user_path = doc_path(project, "users", &uid);
    let tour_path = doc_path(project, "tournaments", &payload.tournament_id);
    let reg_path = doc_path(project, "registrations", &reg_id);

    let mut reg_fields = Map::new();
    reg_fields.insert("id".into(), json!(reg_id));
    reg_fields.insert("tournamentId".into(), json!(payload.tournament_id));
    reg_fields.insert("userId".into(), json!(uid));
    // The admin results UI reads arenaUid from the registration; take it from
    // the live user doc we just fetched.
    reg_fields.insert(
        "arenaUid".into(),
        json!(user.get("arenaUid").and_then(|v| v.as_str()).unwrap_or("")),
    );
    reg_fields.insert("ign".into(), json!(ign));
    reg_fields.insert("ffUid".into(), json!(ff_uid));
    if let Some(tn) = payload.team_name.as_ref() {
        reg_fields.insert("teamName".into(), json!(tn.trim()));
    }
    reg_fields.insert(
        "teammates".into(),
        json!(payload.teammates.to_vec()),
    );
    reg_fields.insert("slotNumber".into(), json!(next_slot));
    reg_fields.insert("registeredAt".into(), json!(now_ms));
    reg_fields.insert("refunded".into(), json!(false));

    // One write per document per commit. Balances are set absolutely from the
    // live snapshot and guarded by its version token - equivalent to a
    // compare-and-set: a concurrent join/withdrawal aborts this whole commit.
    let mut writes = vec![create_write_if_absent(&reg_path, &reg_fields)];
    if fee > 0.0 {
        let mut user_updates = Map::new();
        user_updates.insert("usableBalance".into(), json!(usable - fee));
        user_updates.insert("walletBalance".into(), json!(wallet - fee));
        writes.push(with_update_time(update_write(&user_path, &user_updates), &user_token));
        writes.push(update_write(
            &doc_path(project, "transactions", &tx_id),
            &make_tx_doc(
                &tx_id, &uid, &email, &format!("Entry: {}", tour.get("title").and_then(|v| v.as_str()).unwrap_or("Match")),
                "MATCH_ENTRY", fee, false, &payload.tournament_id,
            )
            .as_object()
            .unwrap()
            .clone(),
        ));
    }
    // A commit may not touch the same document twice, so the slot count and
    // the auto-close flag travel in one guarded write.
    let mut tour_updates = Map::new();
    tour_updates.insert("slotsFilled".into(), json!(slots_filled + 1));
    if slots_filled + 1 >= slots_total {
        tour_updates.insert("status".into(), json!("REGISTRATION_CLOSED"));
    }
    writes.push(with_update_time(update_write(&tour_path, &tour_updates), &tour_token));

    if let Err(e) = firestore.commit_writes(&writes).await {
        return (StatusCode::INTERNAL_SERVER_ERROR, Json(json!({ "success": false, "error": format!("Registration failed: {e}") })));
    }

    // Refresh cache so the admin panel sees it instantly
    let reg_doc = reg_fields;
    firestore.cache_put("registrations", &reg_id, &Value::Object(reg_doc.clone()));
    let mut tour_update = Map::new();
    tour_update.insert("slotsFilled".into(), json!(slots_filled + 1));
    if slots_filled + 1 >= slots_total {
        tour_update.insert("status".into(), json!("REGISTRATION_CLOSED"));
    }
    firestore.cache_patch("tournaments", &payload.tournament_id, &tour_update);
    if fee > 0.0 {
        let mut user_update = Map::new();
        user_update.insert("usableBalance".into(), json!(usable - fee));
        firestore.cache_patch("users", &uid, &user_update);
    }

    ok_json(json!({
        "success": true,
        "registration": reg_doc,
        "slotsFilled": slots_filled + 1,
        "usableBalance": usable - fee
    }))
}

// Withdrawal submission with balance deduction
#[derive(Deserialize)]
pub struct WithdrawPayload {
    #[serde(alias = "idToken")]
    pub id_token: String,
    pub amount: f64,
    pub destination: String,
    #[serde(default = "default_true", alias = "isUpi")]
    pub is_upi: bool,
}

fn default_true() -> bool {
    true
}

pub async fn app_withdraw(
    State(firestore): State<FirestoreClient>,
    Json(payload): Json<WithdrawPayload>,
) -> impl IntoResponse {
    let http = reqwest::Client::new();
    let (uid, email) = match verify_app_user(&http, &payload.id_token).await {
        Ok(v) => v,
        Err((code, msg)) => return (code, Json(json!({ "success": false, "error": msg }))),
    };
    if let Err(rejection) = ensure_player_active(&firestore, &uid).await {
        return rejection;
    }

    if !(payload.amount.is_finite()) || payload.amount < 50.0 {
        return bad("Minimum withdrawal is ₹50.");
    }
    let destination = payload.destination.trim().to_string();
    let destination_len = destination.chars().count();
    if !(5..=100).contains(&destination_len) {
        return bad("Valid UPI ID / bank destination is required (5-100 characters).");
    }
    if payload.is_upi {
        if !destination.contains('@') {
            return bad("Valid UPI ID is required (e.g. name@bank).");
        }
    } else if destination.chars().any(char::is_control) {
        return bad("Bank destination contains invalid characters.");
    }

    let (user, user_token) = match firestore.fetch_cloud_doc_meta("users", &uid).await {
        Some(v) => v,
        None => return bad("Player profile not found."),
    };
    let user_token = user_token.unwrap_or_default();
    let usable = user.get("usableBalance").and_then(|v| v.as_f64()).unwrap_or(0.0);
    let wallet = user.get("walletBalance").and_then(|v| v.as_f64()).unwrap_or(0.0);
    if usable < payload.amount {
        return bad("Insufficient usable balance.");
    }

    let now_ms = Utc::now().timestamp_millis();
    let wd_id = format!("wd_{}", rand_hex(8));
    let tx_id = format!("tx_wd_{}_{}", uid, rand_hex(6));
    let project = crate::config::firebase_project_id();
    let user_path = doc_path(project, "users", &uid);

    let mut wd_fields = Map::new();
    wd_fields.insert("id".into(), json!(wd_id));
    wd_fields.insert("transactionId".into(), json!(tx_id));
    wd_fields.insert("userId".into(), json!(uid));
    wd_fields.insert("userEmail".into(), json!(email));
    wd_fields.insert("amount".into(), json!(payload.amount));
    wd_fields.insert("destination".into(), json!(destination));
    wd_fields.insert("isUpi".into(), json!(payload.is_upi));
    wd_fields.insert("status".into(), json!("PENDING"));
    wd_fields.insert("requestedAt".into(), json!(now_ms));

    let mut tx = make_tx_doc(
        &tx_id, &uid, &email, &format!("Withdrawal to {}", destination), "WITHDRAWAL",
        payload.amount, false, &wd_id,
    )
    .as_object()
    .unwrap()
    .clone();
    tx.insert("status".into(), json!("PENDING"));

    let mut user_updates = Map::new();
    user_updates.insert("usableBalance".into(), json!(usable - payload.amount));
    user_updates.insert("walletBalance".into(), json!(wallet - payload.amount));

    let writes = vec![
        with_update_time(update_write(&user_path, &user_updates), &user_token),
        update_write(&doc_path(project, "withdrawals", &wd_id), &wd_fields),
        update_write(&doc_path(project, "transactions", &tx_id), &tx),
    ];

    if let Err(e) = firestore.commit_writes(&writes).await {
        return (StatusCode::INTERNAL_SERVER_ERROR, Json(json!({ "success": false, "error": format!("Withdrawal failed: {e}") })));
    }

    firestore.cache_put("withdrawals", &wd_id, &Value::Object(wd_fields.clone()));
    let mut user_update = Map::new();
    user_update.insert("usableBalance".into(), json!(usable - payload.amount));
    firestore.cache_patch("users", &uid, &user_update);

    ok_json(json!({
        "success": true,
        "withdrawalId": wd_id,
        "usableBalance": usable - payload.amount,
        "message": "Withdrawal request submitted. Payout is processed by Admin."
    }))
}

// Deposit verification and wallet credit
#[derive(Deserialize)]
pub struct CreditDepositPayload {
    #[serde(alias = "idToken")]
    pub id_token: String,
    #[serde(alias = "orderId")]
    pub order_id: String,
    #[serde(default)]
    pub utr: String,
    #[serde(default)]
    pub amount: f64,
    // Kept for wire compatibility; it is intentionally never trusted as proof.
    #[serde(default, alias = "rawUpiResponse")]
    #[allow(dead_code)]
    pub raw_upi_response: String,
}

pub async fn app_credit_deposit(
    State(firestore): State<FirestoreClient>,
    Json(payload): Json<CreditDepositPayload>,
) -> impl IntoResponse {
    let http = reqwest::Client::new();
    let (uid, email) = match verify_app_user(&http, &payload.id_token).await {
        Ok(v) => v,
        Err((code, msg)) => return (code, Json(json!({ "success": false, "error": msg }))),
    };
    if let Err(rejection) = ensure_player_active(&firestore, &uid).await {
        return rejection;
    }

    let (deposit, deposit_token) = match firestore
        .fetch_cloud_doc_meta("deposits", &payload.order_id)
        .await
    {
        Some(v) => v,
        None => return bad("Deposit order not found."),
    };
    let deposit_token = deposit_token.unwrap_or_default();
    if deposit.get("userId").and_then(|v| v.as_str()) != Some(uid.as_str()) {
        return bad("This order belongs to a different account.");
    }
    let status = deposit.get("status").and_then(|v| v.as_str()).unwrap_or("").to_uppercase();
    if status == "APPROVED" || status == "SUCCESS" {
        // Idempotent: already credited
        return ok_json(json!({ "success": true, "alreadyApproved": true, "message": "Deposit already credited." }));
    }
    if !matches!(status.as_str(), "INITIATED" | "PENDING") {
        return bad("This deposit can no longer be credited.");
    }

    let amount = deposit.get("amount").and_then(|v| v.as_f64()).unwrap_or(payload.amount);
    if !amount.is_finite() || amount < 10.0 {
        return bad("Deposit amount invalid (minimum ₹10).");
    }

    let clean_utr = payload.utr.trim();
    // Global UTR Replay Guard: reject if any APPROVED/SUCCESS deposit already used this UTR
    if !clean_utr.is_empty() {
        if let Ok(dups) = firestore.query_where_eq("deposits", "utr", &json!(clean_utr)).await {
            let already_used = dups.iter().any(|d| {
                d.get("id").and_then(|v| v.as_str()) != Some(payload.order_id.as_str())
                    && matches!(
                        d.get("status").and_then(|v| v.as_str()).unwrap_or("").to_uppercase().as_str(),
                        "APPROVED" | "SUCCESS"
                    )
            });
            if already_used {
                return bad("Duplicate UTR. This bank reference has already been credited.");
            }
        }
    }

    // ---- Verification: gateway mesh → bank_credits ledger → validated NPCI Direct UPI response
    let cfg = firestore.fetch_cloud_doc("system_config", "global").await;
    let mut verified_utr: Option<(String, &'static str)> = None;

    // (a) YouPI-PG mesh confirmation
    if let Some(mesh) = cfg
        .as_ref()
        .and_then(|c| c.get("youpiServerUrl"))
        .and_then(|v| v.as_str())
        .filter(|s| !s.trim().is_empty())
    {
        let endpoint = format!("{}/api/v1/orders/{}", mesh.trim().trim_end_matches('/'), payload.order_id);
        if let Ok(resp) = http.get(&endpoint).send().await {
            if resp.status().is_success() {
                if let Ok(body) = resp.json::<Value>().await {
                    let st = body.get("status").and_then(|v| v.as_str()).unwrap_or("").to_uppercase();
                    let paid = body.get("amount").and_then(|v| v.as_f64()).unwrap_or(amount);
                    let utr = body.get("utr").and_then(|v| v.as_str()).unwrap_or("").to_string();
                    if matches!(st.as_str(), "PAID" | "COMPLETED" | "APPROVED")
                        && (paid - amount).abs() < 0.01
                    {
                        verified_utr = Some((
                            if utr.is_empty() { format!("YOUPI_{}", payload.order_id) } else { utr },
                            "YOUPI_MESH_SERVER",
                        ));
                    }
                }
            }
        }
    }

    // (b) bank_credits ledger (populated by the SMS/webhook forwarder)
    if verified_utr.is_none() {
        if let Ok(credits) = firestore.query_where_eq("bank_credits", "consumed", &json!(false)).await {
            for c in credits {
                let amt = c.get("amount").and_then(|v| v.as_f64()).unwrap_or(0.0);
                // Amount is only a prefilter, never proof on its own: the match
                // below must carry the UTR or the order id.
                if (amt - amount).abs() >= 0.01 {
                    continue;
                }
                let raw = c
                    .get("rawSms")
                    .or_else(|| c.get("message"))
                    .or_else(|| c.get("text"))
                    .and_then(|v| v.as_str())
                    .unwrap_or("");
                let doc_utr = c.get("utr").and_then(|v| v.as_str()).unwrap_or("").to_string();
                let is_credit_sms = raw.is_empty()
                    || raw.to_lowercase().contains("credit")
                    || raw.to_lowercase().contains("received")
                    || raw.to_lowercase().contains("deposited");
                if !is_credit_sms {
                    continue;
                }
                let utr_match = clean_utr.len() >= 10
                    && (doc_utr == clean_utr || raw.to_lowercase().contains(&clean_utr.to_lowercase()));
                let order_match = raw.to_lowercase().contains(&payload.order_id.to_lowercase());
                if utr_match || order_match {
                    verified_utr = Some((
                        if doc_utr.is_empty() { format!("SBI_{}", payload.order_id) } else { doc_utr },
                        "SBI_BANK_SMS_WEBHOOK",
                    ));
                    break;
                }
            }
        }
    }

    // (c) REMOVED: a "Status=SUCCESS" string supplied by the client is not
    // evidence of payment - any user can type it - so it can never authorize a
    // credit. Only the gateway mesh (a) or the bank SMS ledger (b) count.

    // (d) No trusted proof: queue for manual review instead of auto-crediting.
    if verified_utr.is_none() {
        if !clean_utr.is_empty() {
            let mut pending = Map::new();
            pending.insert("status".into(), json!("PENDING"));
            pending.insert("utr".into(), json!(clean_utr));
            pending.insert("awaitingReview".into(), json!(true));
            pending.insert("submittedAt".into(), json!(Utc::now().timestamp_millis()));
            match firestore
                .update_document_fields("deposits", &payload.order_id, &pending)
                .await
            {
                Ok(()) => {}
                Err(e) => eprintln!(
                    "⚠️ [Deposit] could not flag order {} as awaiting review: {}",
                    payload.order_id, e
                ),
            }
        }
        return ok_json(json!({
            "success": true,
            "pending": true,
            "credited": 0.0,
            "message": "Payment submitted for verification. It will be credited once confirmed."
        }));
    }

    let (utr, source) = verified_utr.unwrap();

    // ---- Atomic credit: deposit APPROVED + wallet increment + consumed flag + tx
    let (user, user_token) = match firestore.fetch_cloud_doc_meta("users", &uid).await {
        Some(v) => v,
        None => return bad("Player profile not found."),
    };
    let user_token = user_token.unwrap_or_default();
    let usable = user.get("usableBalance").and_then(|v| v.as_f64()).unwrap_or(0.0);
    let wallet = user.get("walletBalance").and_then(|v| v.as_f64()).unwrap_or(0.0);
    let now_ms = Utc::now().timestamp_millis();
    let tx_id = format!("tx_dep_{}_{}", payload.order_id, rand_hex(4));
    let project = crate::config::firebase_project_id();
    let user_path = doc_path(project, "users", &uid);
    let deposit_path = doc_path(project, "deposits", &payload.order_id);

    // ---- UTR claim binding: one bank reference can only ever credit one order.
    // The claim is created inside the credit commit with an "absent"
    // precondition, so two orders can never both claim the same UTR even when
    // they race on the same bank SMS.
    let claim_path = doc_path(project, "utr_claims", &utr);
    let mut claim_write: Option<Value> = None;
    match firestore.fetch_cloud_doc_meta("utr_claims", &utr).await {
        Some((claim, _)) => {
            let claim_order = claim.get("orderId").and_then(|v| v.as_str()).unwrap_or("");
            if claim_order != payload.order_id {
                return bad("This UPI bank reference (UTR) has already been processed.");
            }
            // Same order: idempotent retry, the claim already belongs to us.
        }
        None => {
            let mut claim_fields = Map::new();
            claim_fields.insert("orderId".into(), json!(payload.order_id));
            claim_fields.insert("userId".into(), json!(uid));
            claim_fields.insert("amount".into(), json!(amount));
            claim_fields.insert("createdAt".into(), json!(now_ms));
            claim_write = Some(create_write_if_absent(&claim_path, &claim_fields));
        }
    }

    let mut dep_fields = Map::new();
    dep_fields.insert("status".into(), json!("APPROVED"));
    dep_fields.insert("utr".into(), json!(utr));
    dep_fields.insert("verifiedBy".into(), json!(source));
    dep_fields.insert("approvedAt".into(), json!(now_ms));

    let mut tx = make_tx_doc(
        &tx_id, &uid, &email, "ArenaPay Instant UPI Deposit", "DEPOSIT", amount, true, &utr,
    )
    .as_object()
    .unwrap()
    .clone();

    let mut user_updates = Map::new();
    user_updates.insert("usableBalance".into(), json!(usable + amount));
    user_updates.insert("walletBalance".into(), json!(wallet + amount));

    let mut writes = vec![
        with_update_time(update_write(&deposit_path, &dep_fields), &deposit_token),
        with_update_time(update_write(&user_path, &user_updates), &user_token),
        update_write(&doc_path(project, "transactions", &tx_id), &tx),
    ];

    // The claim rides in the same commit as the credit: if the UTR was taken
    // between our read and this commit, Firestore fails it with ALREADY_EXISTS
    // and nothing is credited.
    if let Some(claim) = claim_write {
        writes.push(claim);
    }

    // Mark the matched bank credit consumed (when source is the ledger)
    if source == "SBI_BANK_SMS_WEBHOOK" {
        let credits_lookup = firestore.query_where_eq("bank_credits", "utr", &json!(utr)).await;
        if let Err(e) = &credits_lookup {
            eprintln!("⚠️ [Deposit] bank_credits lookup for UTR {} failed: {}", utr, e);
        }
        if let Ok(credits) = credits_lookup {
            if let Some(credit) = credits.first() {
                if let Some(cid) = credit.get("id").and_then(|v| v.as_str()) {
                    let mut consumed = Map::new();
                    consumed.insert("consumed".into(), json!(true));
                    consumed.insert("consumedByOrderId".into(), json!(payload.order_id));
                    consumed.insert("consumedByUserId".into(), json!(uid));
                    consumed.insert("consumedAt".into(), json!(now_ms));
                    writes.push(update_write(&doc_path(project, "bank_credits", cid), &consumed));
                }
            }
        }
    }

    // ---- Automated Referral Commission Credit (if referred user is completing qualifying deposit)
    let referrals_lookup = firestore.query_where_eq("referrals", "referredUserId", &json!(uid)).await;
    // Only a successful lookup that PROVES there is no row may let the engine
    // create one below: on a lookup error we cannot rule out an existing row,
    // and a second row for the same referred user could pay the referrer twice.
    let no_referral_rows = matches!(&referrals_lookup, Ok(refs) if refs.is_empty());
    if let Err(e) = &referrals_lookup {
        eprintln!("⚠️ [Referral] lookup for referred user {} failed: {}", uid, e);
    }
    if let Ok(refs) = referrals_lookup {
        for r in refs {
            let ref_doc_id = r.get("id").and_then(|v| v.as_str()).unwrap_or("").to_string();
            if ref_doc_id.is_empty() {
                continue;
            }
            // Re-read the referral LIVE with its version token: the query
            // result may be stale, and this update pays real money. The
            // updateTime precondition below makes a concurrent payout of the
            // same referral abort this commit instead of paying twice.
            let (live_ref, live_ref_token) = match firestore
                .fetch_cloud_doc_meta("referrals", &ref_doc_id)
                .await
            {
                Some(v) => v,
                None => continue,
            };
            let ref_token = live_ref_token.unwrap_or_default();
            let r_status = live_ref.get("status").and_then(|v| v.as_str()).unwrap_or("PENDING").to_uppercase();
            let prev_comm = live_ref.get("commissionEarned").and_then(|v| v.as_f64()).unwrap_or(0.0);
            if r_status == "PENDING" && prev_comm == 0.0 {
                let referrer_id = live_ref.get("referrerId").and_then(|v| v.as_str()).unwrap_or("").to_string();
                if !referrer_id.is_empty() && referrer_id != uid {
                    let ref_cfg = firestore.fetch_cloud_doc("referral_config", "global").await;
                    let enabled = ref_cfg
                        .as_ref()
                        .and_then(|c| c.get("enabled").or_else(|| c.get("isEnabled")))
                        .and_then(|v| v.as_bool())
                        .unwrap_or(true);
                    let rate = ref_cfg
                        .as_ref()
                        .and_then(|c| c.get("directRate").or_else(|| c.get("directCommissionRate")))
                        .and_then(|v| v.as_f64())
                        .unwrap_or(10.0);
                    if enabled && rate > 0.0 {
                        let commission = ((amount * rate / 100.0).round()).clamp(1.0, 500.0);
                        let referrer_path = doc_path(project, "users", &referrer_id);
                        let ref_item_path = doc_path(project, "referrals", &ref_doc_id);
                        let ref_tx_id = format!("tx_ref_{}_{}", ref_doc_id, rand_hex(4));

                        let mut ref_updates = Map::new();
                        ref_updates.insert("status".into(), json!("COMPLETED"));
                        ref_updates.insert("qualifyingAction".into(), json!("First Deposit Completed"));
                        ref_updates.insert("depositAmount".into(), json!(amount));
                        ref_updates.insert("commissionEarned".into(), json!(commission));
                        ref_updates.insert("rewardAmount".into(), json!(commission));
                        ref_updates.insert("updatedAt".into(), json!("Just Now"));

                        let ref_tx = make_tx_doc(
                            &ref_tx_id,
                            &referrer_id,
                            "",
                            "Referral Commission Reward",
                            "REFERRAL",
                            commission,
                            true,
                            &ref_doc_id,
                        )
                        .as_object()
                        .unwrap()
                        .clone();

                        // One transform carries both increments: a commit may
                        // not write the same document twice.
                        writes.push(json!({
                            "transform": {
                                "document": referrer_path,
                                "fieldTransforms": [
                                    { "fieldPath": "referralBalance", "increment": { "doubleValue": commission } },
                                    { "fieldPath": "walletBalance", "increment": { "doubleValue": commission } }
                                ]
                            }
                        }));
                        writes.push(with_update_time(update_write(&ref_item_path, &ref_updates), &ref_token));
                        writes.push(update_write(&doc_path(project, "transactions", &ref_tx_id), &ref_tx));
                    }
                }
            }
        }
    }

    // ---- Engine-owned referral creation -------------------------------------
    // The Android app no longer writes referral tracking rows. When the
    // referred user's deposit is credited and no row exists yet, the engine
    // derives the referrer from referredByCode (captured at signup) and both
    // creates the row and pays the commission in the SAME commit as the credit.
    if no_referral_rows {
        let referred_by_code = user
            .get("referredByCode")
            .and_then(|v| v.as_str())
            .unwrap_or("")
            .trim()
            .to_uppercase();
        if !referred_by_code.is_empty() {
            let referrer = match firestore
                .query_where_eq("users", "arenaUid", &json!(referred_by_code))
                .await
            {
                Ok(docs) => docs.into_iter().find(|d| {
                    // Never pay a self-referral: skip the depositing user.
                    let doc_uid = d
                        .get("uid")
                        .and_then(|v| v.as_str())
                        .filter(|s| !s.is_empty())
                        .or_else(|| d.get("id").and_then(|v| v.as_str()))
                        .unwrap_or("");
                    !doc_uid.is_empty() && doc_uid != uid
                }),
                Err(e) => {
                    eprintln!(
                        "⚠️ [Referral] referrer lookup for code {} failed: {}",
                        referred_by_code, e
                    );
                    None
                }
            };
            if let Some(referrer) = referrer {
                let referrer_id = referrer.get("id").and_then(|v| v.as_str()).unwrap_or("");
                let ref_cfg = firestore.fetch_cloud_doc("referral_config", "global").await;
                let enabled = ref_cfg
                    .as_ref()
                    .and_then(|c| c.get("enabled").or_else(|| c.get("isEnabled")))
                    .and_then(|v| v.as_bool())
                    .unwrap_or(true);
                let rate = ref_cfg
                    .as_ref()
                    .and_then(|c| c.get("directRate").or_else(|| c.get("directCommissionRate")))
                    .and_then(|v| v.as_f64())
                    .unwrap_or(10.0);
                if !referrer_id.is_empty() && referrer_id != uid && enabled && rate > 0.0 {
                    let commission = ((amount * rate / 100.0).round()).clamp(1.0, 500.0);
                    // Deterministic ids: a retried or concurrent deposit can
                    // never create a second row or a second payout.
                    let ref_row_id = format!("ref_{}_{}", referrer_id, uid);
                    let ref_item_path = doc_path(project, "referrals", &ref_row_id);
                    let ref_tx_id = format!("TX_REF_{}", ref_row_id);
                    let referred_username = user
                        .get("ign")
                        .and_then(|v| v.as_str())
                        .filter(|s| !s.trim().is_empty())
                        .or_else(|| {
                            user.get("displayName")
                                .and_then(|v| v.as_str())
                                .filter(|s| !s.trim().is_empty())
                        })
                        .unwrap_or(&email);

                    let mut ref_fields = Map::new();
                    ref_fields.insert("id".into(), json!(ref_row_id));
                    ref_fields.insert("referrerId".into(), json!(referrer_id));
                    ref_fields.insert("referredUserId".into(), json!(uid));
                    ref_fields.insert("referredUsername".into(), json!(referred_username));
                    ref_fields.insert("joinDate".into(), json!("Just Now"));
                    ref_fields.insert("status".into(), json!("COMPLETED"));
                    ref_fields.insert("qualifyingAction".into(), json!("First Deposit Completed"));
                    ref_fields.insert("depositAmount".into(), json!(amount));
                    ref_fields.insert("commissionEarned".into(), json!(commission));
                    ref_fields.insert("rewardAmount".into(), json!(commission));
                    ref_fields.insert("updatedAt".into(), json!("Just Now"));

                    // A concurrent deposit may have won the race and already
                    // created/paid this row: pay it only while it is still
                    // PENDING and unpaid, guarded by the live updateTime.
                    let mut payable = true;
                    match firestore.fetch_cloud_doc_meta("referrals", &ref_row_id).await {
                        Some((live_ref, live_ref_token)) => {
                            let r_status = live_ref
                                .get("status")
                                .and_then(|v| v.as_str())
                                .unwrap_or("PENDING")
                                .to_uppercase();
                            let prev_comm = live_ref
                                .get("commissionEarned")
                                .and_then(|v| v.as_f64())
                                .unwrap_or(0.0);
                            if r_status == "PENDING" && prev_comm == 0.0 {
                                writes.push(with_update_time(
                                    update_write(&ref_item_path, &ref_fields),
                                    &live_ref_token.unwrap_or_default(),
                                ));
                            } else {
                                payable = false;
                            }
                        }
                        None => writes.push(create_write_if_absent(&ref_item_path, &ref_fields)),
                    }
                    if payable {
                        writes.push(json!({
                            "transform": {
                                "document": doc_path(project, "users", referrer_id),
                                "fieldTransforms": [
                                    { "fieldPath": "referralBalance", "increment": { "doubleValue": commission } },
                                    { "fieldPath": "walletBalance", "increment": { "doubleValue": commission } }
                                ]
                            }
                        }));
                        let ref_tx = make_tx_doc(
                            &ref_tx_id,
                            referrer_id,
                            "",
                            "Referral Commission Reward",
                            "REFERRAL",
                            commission,
                            true,
                            &ref_row_id,
                        )
                        .as_object()
                        .unwrap()
                        .clone();
                        // Deterministic ledger id + create-only: even if the
                        // referral row were ever reset to PENDING, the payout
                        // row can never be written twice.
                        writes.push(create_write_if_absent(
                            &doc_path(project, "transactions", &ref_tx_id),
                            &ref_tx,
                        ));
                    }
                }
            }
        }
    }

    if let Err(e) = firestore.commit_writes(&writes).await {
        // The claim's "absent" precondition failed: another order won the UTR
        // between our read and this commit. Nothing was credited.
        if e.contains("ALREADY_EXISTS") {
            return bad("This UPI bank reference (UTR) has already been processed.");
        }
        return (StatusCode::INTERNAL_SERVER_ERROR, Json(json!({ "success": false, "error": format!("Credit failed: {e}") })));
    }

    firestore.cache_patch("deposits", &payload.order_id, &dep_fields);
    let mut user_update = Map::new();
    user_update.insert("usableBalance".into(), json!(usable + amount));
    firestore.cache_patch("users", &uid, &user_update);
    let _ = tx.remove("createdAt"); // keep tx doc shape identical to ledger writes

    ok_json(json!({
        "success": true,
        "pending": false,
        "usableBalance": usable + amount,
        "credited": amount,
        "utr": utr,
        "verifiedBy": source,
        "message": "Payment verified! Wallet credited instantly."
    }))
}

// Promo code redemption
#[derive(Deserialize)]
pub struct RedeemPayload {
    #[serde(alias = "idToken")]
    pub id_token: String,
    pub code: String,
}

pub async fn app_redeem_promo(
    State(firestore): State<FirestoreClient>,
    Json(payload): Json<RedeemPayload>,
) -> impl IntoResponse {
    let http = reqwest::Client::new();
    let (uid, email) = match verify_app_user(&http, &payload.id_token).await {
        Ok(v) => v,
        Err((code, msg)) => return (code, Json(json!({ "success": false, "error": msg }))),
    };
    if let Err(rejection) = ensure_player_active(&firestore, &uid).await {
        return rejection;
    }

    let code = payload.code.trim().to_uppercase();
    if code.is_empty() {
        return bad("Enter a promo code.");
    }

    let (user, user_token) = match firestore.fetch_cloud_doc_meta("users", &uid).await {
        Some(v) => v,
        None => return bad("Player profile not found."),
    };
    let user_token = user_token.unwrap_or_default();
    let claimed: Vec<String> = user
        .get("claimedPromoCodes")
        .and_then(|v| v.as_array())
        .map(|a| a.iter().filter_map(|s| s.as_str().map(|s| s.to_uppercase())).collect())
        .unwrap_or_default();
    if claimed.contains(&code) {
        return bad("Code already redeemed on this account.");
    }

    // LIVE read with the version token: the promo's usedCount is updated with
    // an updateTime precondition below, so two users cannot both take the
    // last available use.
    let (promo, promo_token) = match firestore.fetch_cloud_doc_meta("promos", &code).await {
        Some(p) => p,
        None => return bad("Invalid or expired promo code."),
    };
    let promo_token = promo_token.unwrap_or_default();
    let active = promo.get("active").and_then(|v| v.as_bool()).unwrap_or(false);
    let used = promo.get("usedCount").and_then(|v| v.as_i64()).unwrap_or(0);
    let max_uses = promo.get("maxUses").and_then(|v| v.as_i64()).unwrap_or(0);
    let bonus = promo
        .get("bonusAmount")
        .and_then(|v| v.as_f64())
        .or_else(|| promo.get("bonus").and_then(|v| v.as_f64()))
        .unwrap_or(0.0);
    if !active || bonus <= 0.0 {
        return bad("Invalid or expired promo code.");
    }
    if used >= max_uses {
        return bad("Promo code redemption limit reached.");
    }

    let usable = user.get("usableBalance").and_then(|v| v.as_f64()).unwrap_or(0.0);
    let bonus_bal = user.get("bonusBalance").and_then(|v| v.as_f64()).unwrap_or(0.0);
    let wallet = user.get("walletBalance").and_then(|v| v.as_f64()).unwrap_or(0.0);
    let tx_id = format!("tx_{}_{}", uid, rand_hex(6));
    let project = crate::config::firebase_project_id();
    let user_path = doc_path(project, "users", &uid);

    let mut tx = make_tx_doc(
        &tx_id, &uid, &email, &format!("Promo Code ({code})"), "BONUS", bonus, true, &code,
    )
    .as_object()
    .unwrap()
    .clone();

    let mut claimed_next = claimed.clone();
    claimed_next.push(code.clone());

    let mut user_updates = Map::new();
    user_updates.insert("bonusBalance".into(), json!(bonus_bal + bonus));
    user_updates.insert("walletBalance".into(), json!(wallet + bonus));
    user_updates.insert("claimedPromoCodes".into(), json!(claimed_next));

    // One write per document: the promo counter is an absolute, preconditioned
    // value (never a blind increment), the user update carries its own
    // updateTime guard, and the ledger entry is append-only.
    let mut promo_updates = Map::new();
    promo_updates.insert("usedCount".into(), json!(used + 1));
    let writes = vec![
        with_update_time(
            update_write(&doc_path(project, "promos", &code), &promo_updates),
            &promo_token,
        ),
        with_update_time(update_write(&user_path, &user_updates), &user_token),
        update_write(&doc_path(project, "transactions", &tx_id), &tx),
    ];

    if let Err(e) = firestore.commit_writes(&writes).await {
        return (StatusCode::INTERNAL_SERVER_ERROR, Json(json!({ "success": false, "error": format!("Redemption failed: {e}") })));
    }

    let mut user_update = Map::new();
    user_update.insert("bonusBalance".into(), json!(bonus_bal + bonus));
    user_update.insert("walletBalance".into(), json!(wallet + bonus));
    firestore.cache_patch("users", &uid, &user_update);
    let _ = usable;
    let _ = tx.remove("createdAt");

    ok_json(json!({
        "success": true,
        "bonus": bonus,
        "bonusBalance": bonus_bal + bonus,
        "walletBalance": wallet + bonus,
        "message": "Promo redeemed!"
    }))
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn parses_display_fee_strings() {
        assert_eq!(parse_fee("\u{20B9}50"), 50.0);
        assert_eq!(parse_fee("\u{20B9}1,000"), 1000.0);
        assert_eq!(parse_fee("25"), 25.0);
        assert_eq!(parse_fee("\u{20B9},?25"), 25.0);
        assert_eq!(parse_fee("12.5"), 12.5);
    }

    #[test]
    fn unparseable_fees_are_zero() {
        assert_eq!(parse_fee(""), 0.0);
        assert_eq!(parse_fee("free"), 0.0);
    }
}
