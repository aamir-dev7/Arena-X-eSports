use std::collections::HashSet;

use axum::{
    extract::{Path, State},
    http::StatusCode,
    response::IntoResponse,
    Json,
};
use chrono::Utc;
use serde::{Deserialize, Serialize};
use serde_json::{json, Map, Value};

use crate::auth::AuthenticatedAdmin;
use crate::firebase::FirestoreClient;

#[derive(Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct CreateTournamentPayload {
    pub title: String,
    pub mode: String,      // BATTLE_ROYALE, CLASH_SQUAD, SOLO_VS_SOLO
    pub format: String,    // SOLO, DUO, SQUAD, FOUR_VS_FOUR, etc.
    pub map_name: String,
    pub slots_total: i64,
    pub entry_fee: String, // e.g. "₹20" or "20"
    pub per_kill: String,  // e.g. "₹10"
    pub prize_pool: String,
    pub scheduled_timestamp: i64, // Epoch millis
    pub scheduled_time_str: String,
    #[serde(default)]
    pub room_id: String,
    #[serde(default)]
    pub room_password: String,
}

#[derive(Deserialize)]
pub struct CredentialsPayload {
    pub room_id: String,
    pub room_password: String,
}

#[derive(Deserialize)]
pub struct SuspendPayload {
    pub reason: String,
    pub issue_refund: bool,
}

#[derive(Deserialize, Serialize, Clone)]
#[serde(rename_all = "camelCase")]
pub struct PlayerResultInput {
    pub user_id: String,
    pub ign: String,
    pub ff_uid: String,
    pub placement: i64,
    pub kills: i64,
    pub prize_won: f64,
}

#[derive(Deserialize)]
pub struct PublishResultsPayload {
    pub results: Vec<PlayerResultInput>,
}

// Handlers

pub async fn list_tournaments_handler(
    _admin: AuthenticatedAdmin,
    State(firestore): State<FirestoreClient>,
) -> impl IntoResponse {
    let docs = firestore.list_collection("tournaments").await;
    Json(json!({
        "success": true,
        "tournaments": docs
    }))
}

pub async fn create_tournament_handler(
    _admin: AuthenticatedAdmin,
    State(firestore): State<FirestoreClient>,
    Json(payload): Json<CreateTournamentPayload>,
) -> impl IntoResponse {
    let now_ms = Utc::now().timestamp_millis();

    // 1. Strict Schedule Validation (Notebook Rule: No past time, No next 20 mins)
    let min_allowed_ms = now_ms + (20 * 60 * 1000); // at least 20 minutes in future
    if payload.scheduled_timestamp < min_allowed_ms {
        return (
            StatusCode::BAD_REQUEST,
            Json(json!({
                "success": false,
                "error": "Tournament schedule must be at least 20 minutes in the future."
            })),
        );
    }

    // 2. Strict Mode to Format Validation Matrix
    let mode_upper = payload.mode.to_uppercase();
    let format_upper = payload.format.to_uppercase();

    match mode_upper.as_str() {
        "SOLO_VS_SOLO" => {
            if format_upper != "SOLO" && format_upper != "CS_BO1" && format_upper != "CS_BO3" {
                return (
                    StatusCode::BAD_REQUEST,
                    Json(json!({
                        "success": false,
                        "error": "1v1 (Solo vs Solo) mode allows ONLY Solo format! Duo or 6v6 are strictly blocked."
                    })),
                );
            }
        }
        "CLASH_SQUAD" => {
            if format_upper != "FOUR_VS_FOUR"
                && format_upper != "DUO_VS_DUO"
                && format_upper != "SIX_VS_SIX"
                && format_upper != "CS_BO1"
                && format_upper != "CS_BO3"
                && format_upper != "CS_BO5"
            {
                return (
                    StatusCode::BAD_REQUEST,
                    Json(json!({
                        "success": false,
                        "error": "Clash Squad mode requires 4v4, 2v2, 6v6, or BO1/BO3/BO5 format."
                    })),
                );
            }
        }
        "BATTLE_ROYALE"
            if format_upper != "SOLO" && format_upper != "DUO" && format_upper != "SQUAD" =>
        {
            return (
                StatusCode::BAD_REQUEST,
                Json(json!({
                    "success": false,
                    "error": "Battle Royale mode allows only Solo, Duo, or Squad format."
                })),
            );
        }
        _ => {}
    }

    // 3. Format Entry Fee, Per Kill, Prize Pool with currency symbol
    let fmt_fee = if payload.entry_fee.starts_with('₹') { payload.entry_fee.clone() } else { format!("₹{}", payload.entry_fee) };
    let fmt_kill = if payload.per_kill.starts_with('₹') { payload.per_kill.clone() } else { format!("₹{}", payload.per_kill) };
    let fmt_pool = if payload.prize_pool.starts_with('₹') { payload.prize_pool.clone() } else { format!("₹{}", payload.prize_pool) };

    // 15-minute reveal calculation
    let reveal_ms = payload.scheduled_timestamp - (15 * 60 * 1000);
    // Millisecond modulus alone collides every ~16.7 minutes — add sub-second
    // entropy so two tournaments can never overwrite each other.
    let tour_id = format!("AX{}{:04x}", now_ms, Utc::now().timestamp_subsec_micros() & 0xFFFF);

    let doc = json!({
        "id": tour_id,
        "title": payload.title.trim(),
        "mode": mode_upper,
        "format": format_upper,
        "mapName": payload.map_name.trim(),
        "entryFee": fmt_fee,
        "perKill": fmt_kill,
        "prizePool": fmt_pool,
        "entryType": "Paid Entry",
        "slotsTotal": payload.slots_total,
        "slotsFilled": 0,
        "status": "UPCOMING",
        "scheduledTime": payload.scheduled_time_str,
        "roomReleaseTime": "15 Mins Before",
        // Credentials entered at build time go to the private room_secrets
        // store below - the public document never carries them before release.
        "roomId": "",
        "roomPassword": "",
        "scheduledTimestamp": payload.scheduled_timestamp,
        "revealAtTimestamp": reveal_ms,
        "credentialsReleased": false,
        "suspendReason": "",
        "refundIssued": false,
        "suspendedAt": 0,
        "organizer": "Arena Admin Staff",
        "spectatorAdmin": "Official Spec #1",
        "gunAttributes": false,
        "characterSkills": true,
        "limitedAmmo": true
    });

    if let Err(e) = firestore.write_document("tournaments", &tour_id, &doc).await {
        return (
            StatusCode::INTERNAL_SERVER_ERROR,
            Json(json!({ "success": false, "error": e })),
        );
    }

    // Optional build-time credentials live in the private store only; the
    // scheduler copies them into the public document at release time.
    let room_id = payload.room_id.trim();
    let room_password = payload.room_password.trim();
    if !room_id.is_empty() || !room_password.is_empty() {
        let secret = json!({
            "roomId": room_id,
            "roomPassword": room_password,
            "updatedAt": now_ms,
            "updatedBy": "admin"
        });
        if let Err(e) = firestore.write_document("room_secrets", &tour_id, &secret).await {
            return (
                StatusCode::INTERNAL_SERVER_ERROR,
                Json(json!({
                    "success": false,
                    "error": format!("Tournament created but room credentials could not be saved: {e}. Set them from the Operations tab.")
                })),
            );
        }
    }

    (StatusCode::OK, Json(json!({ "success": true, "tournament": doc })))
}

pub async fn set_credentials_handler(
    _admin: AuthenticatedAdmin,
    State(firestore): State<FirestoreClient>,
    Path(tour_id): Path<String>,
    Json(payload): Json<CredentialsPayload>,
) -> impl IntoResponse {
    let mut room_id = payload.room_id.trim().to_string();
    let mut room_password = payload.room_password.trim().to_string();

    // A blank field means "keep current": when the console cannot prefill the
    // modal (GET failed) it shows a "leave blank to keep current" placeholder.
    if room_id.is_empty() || room_password.is_empty() {
        if let Some(existing) = firestore.fetch_cloud_doc("room_secrets", &tour_id).await {
            if room_id.is_empty() {
                room_id = existing.get("roomId").and_then(|v| v.as_str()).unwrap_or("").to_string();
            }
            if room_password.is_empty() {
                room_password = existing.get("roomPassword").and_then(|v| v.as_str()).unwrap_or("").to_string();
            }
        }
    }

    // Credentials only ever live in the private store (service-account access).
    let secret = json!({
        "roomId": room_id,
        "roomPassword": room_password,
        "updatedAt": Utc::now().timestamp_millis(),
        "updatedBy": "admin"
    });
    if let Err(e) = firestore.write_document("room_secrets", &tour_id, &secret).await {
        return (StatusCode::INTERNAL_SERVER_ERROR, Json(json!({ "success": false, "error": e })));
    }

    // The public tournament document must never keep a copy before release.
    let mut clear_public = Map::new();
    clear_public.insert("roomId".to_string(), json!(""));
    clear_public.insert("roomPassword".to_string(), json!(""));
    if let Err(e) = firestore.update_document_fields("tournaments", &tour_id, &clear_public).await {
        return (StatusCode::INTERNAL_SERVER_ERROR, Json(json!({ "success": false, "error": e })));
    }

    (StatusCode::OK, Json(json!({ "success": true, "message": "Credentials updated successfully." })))
}

pub async fn get_tournament_secrets_handler(
    _admin: AuthenticatedAdmin,
    State(firestore): State<FirestoreClient>,
    Path(tour_id): Path<String>,
) -> impl IntoResponse {
    // LIVE read: the admin must see exactly what the scheduler will see, not a
    // 10-second-old cached copy.
    let secrets = firestore.fetch_cloud_doc("room_secrets", &tour_id).await;
    let room_id = secrets
        .as_ref()
        .and_then(|d| d.get("roomId"))
        .and_then(|v| v.as_str())
        .unwrap_or("");
    let room_password = secrets
        .as_ref()
        .and_then(|d| d.get("roomPassword"))
        .and_then(|v| v.as_str())
        .unwrap_or("");

    (
        StatusCode::OK,
        Json(json!({
            "success": true,
            "roomId": room_id,
            "roomPassword": room_password
        })),
    )
}

pub async fn suspend_tournament_handler(
    _admin: AuthenticatedAdmin,
    State(firestore): State<FirestoreClient>,
    Path(tour_id): Path<String>,
    Json(payload): Json<SuspendPayload>,
) -> impl IntoResponse {
    let now_ms = Utc::now().timestamp_millis();
    // LIVE read: the fee decides how much money moves, so never take it from the 10s cache.
    let tour_doc = match firestore.fetch_cloud_doc_meta("tournaments", &tour_id).await {
        Some((d, _)) => d,
        None => return (StatusCode::NOT_FOUND, Json(json!({ "success": false, "error": "Tournament not found" }))),
    };

    let entry_fee_str = tour_doc.get("entryFee").and_then(|v| v.as_str()).unwrap_or("0");
    // Same digit-recovery approach as the 15m scheduler for corrupted fee strings.
    let digits_only: String = entry_fee_str
        .chars()
        .filter(|c| c.is_ascii_digit() || *c == '.')
        .collect();
    let fee_num: f64 = digits_only.parse().unwrap_or(0.0);
    let tour_title = tour_doc.get("title").and_then(|v| v.as_str()).unwrap_or("Match").to_string();

    // If refund checked, refund every registration of THIS tournament. Query the
    // collection instead of trusting the (capped, up to 10s stale) cache.
    if payload.issue_refund && fee_num > 0.0 {
        let regs = match firestore
            .query_where_eq("registrations", "tournamentId", &json!(tour_id))
            .await
        {
            Ok(regs) => regs,
            Err(e) => {
                eprintln!("[Admin] Refund aborted: could not list registrations for {}: {}", tour_id, e);
                return (
                    StatusCode::INTERNAL_SERVER_ERROR,
                    Json(json!({
                        "success": false,
                        "error": format!("Could not load registrations for refund: {e}")
                    })),
                );
            }
        };

        let project = crate::config::firebase_project_id();
        // Duplicate registration docs for one user must still refund at most once.
        let mut refunded_users: HashSet<String> = HashSet::new();

        for reg in regs {
            let user_id = reg.get("userId").and_then(|v| v.as_str()).unwrap_or("").to_string();
            let reg_id = reg.get("id").and_then(|v| v.as_str()).unwrap_or("").to_string();
            if user_id.is_empty() || reg_id.is_empty() || refunded_users.contains(&user_id) {
                continue;
            }

            // Live reads with version tokens: the query result may be stale.
            let (live_reg, reg_token) = match firestore
                .fetch_cloud_doc_meta("registrations", &reg_id)
                .await
            {
                Some(v) => v,
                None => continue,
            };
            if live_reg.get("refunded").and_then(|v| v.as_bool()).unwrap_or(false) {
                continue; // already refunded (earlier run or the other admin)
            }

            let (user_doc, user_token) = match firestore.fetch_cloud_doc_meta("users", &user_id).await {
                Some(v) => v,
                None => {
                    eprintln!(
                        "[Admin] Refund skipped: user {} not found in Firestore (registration stays refundable)",
                        user_id
                    );
                    continue;
                }
            };

            let current_usable = user_doc.get("usableBalance").and_then(|v| v.as_f64()).unwrap_or(0.0);
            let current_wallet = user_doc.get("walletBalance").and_then(|v| v.as_f64()).unwrap_or(0.0);

            let mut user_update = Map::new();
            user_update.insert("usableBalance".to_string(), json!(current_usable + fee_num));
            user_update.insert("walletBalance".to_string(), json!(current_wallet + fee_num));

            let mut reg_update = Map::new();
            reg_update.insert("refunded".to_string(), json!(true));

            // Deterministic id: a retry can never create a second refund ledger row.
            let tx_id = format!("TX_REF_{}_{}", tour_id, user_id);
            let mut tx_fields = Map::new();
            tx_fields.insert("id".to_string(), json!(tx_id));
            tx_fields.insert("userId".to_string(), json!(user_id));
            tx_fields.insert("title".to_string(), json!(format!("Refund: {}", tour_title)));
            tx_fields.insert("type".to_string(), json!("MATCH_ENTRY"));
            tx_fields.insert("amount".to_string(), json!(fee_num));
            tx_fields.insert("isCredit".to_string(), json!(true));
            tx_fields.insert("timestamp".to_string(), json!(Utc::now().to_rfc3339()));
            tx_fields.insert("status".to_string(), json!("SUCCESS"));
            tx_fields.insert("referenceId".to_string(), json!(tour_id));

            // ONE atomic commit: wallet credit + registration refunded flag + ledger
            // row. Both updateTime preconditions make a concurrent retry or a second
            // admin abort instead of paying the same player twice.
            let writes = vec![
                crate::app_api::with_update_time(
                    crate::app_api::update_write(
                        &crate::app_api::doc_path(project, "users", &user_id),
                        &user_update,
                    ),
                    user_token.as_deref().unwrap_or(""),
                ),
                crate::app_api::with_update_time(
                    crate::app_api::update_write(
                        &crate::app_api::doc_path(project, "registrations", &reg_id),
                        &reg_update,
                    ),
                    reg_token.as_deref().unwrap_or(""),
                ),
                crate::app_api::update_write(
                    &crate::app_api::doc_path(project, "transactions", &tx_id),
                    &tx_fields,
                ),
            ];

            match firestore.commit_writes(&writes).await {
                Ok(_) => {
                    refunded_users.insert(user_id.clone());
                    firestore.cache_patch("users", &user_id, &user_update);
                    firestore.cache_patch("registrations", &reg_id, &reg_update);
                    firestore.cache_put("transactions", &tx_id, &Value::Object(tx_fields));
                }
                Err(e) => eprintln!(
                    "[Admin] Refund failed for {} (registration stays refundable): {}",
                    user_id, e
                ),
            }
        }
    }

    // Update tournament document to SUSPENDED
    let mut updates = Map::new();
    updates.insert("status".to_string(), json!("SUSPENDED"));
    updates.insert("suspendReason".to_string(), json!(payload.reason.trim()));
    updates.insert("refundIssued".to_string(), json!(payload.issue_refund));
    updates.insert("suspendedAt".to_string(), json!(now_ms));

    let _ = firestore.update_document_fields("tournaments", &tour_id, &updates).await;

    (StatusCode::OK, Json(json!({
        "success": true,
        "message": if payload.issue_refund { "Room suspended and entry fees refunded." } else { "Room suspended without refund." }
    })))
}

pub async fn done_tournament_handler(
    _admin: AuthenticatedAdmin,
    State(firestore): State<FirestoreClient>,
    Path(tour_id): Path<String>,
) -> impl IntoResponse {
    let mut updates = Map::new();
    updates.insert("status".to_string(), json!("VERIFYING")); // Moves to "Pending & Results"

    if let Err(e) = firestore.update_document_fields("tournaments", &tour_id, &updates).await {
        return (StatusCode::INTERNAL_SERVER_ERROR, Json(json!({ "success": false, "error": e })));
    }

    (StatusCode::OK, Json(json!({ "success": true, "message": "Match set to Result Pending. Moved to results section." })))
}

pub async fn get_tournament_registrations_handler(
    _admin: AuthenticatedAdmin,
    State(firestore): State<FirestoreClient>,
    Path(tour_id): Path<String>,
) -> impl IntoResponse {
    // Query the collection instead of trusting the (capped, up to 10s stale) cache.
    match firestore
        .query_where_eq("registrations", "tournamentId", &json!(tour_id))
        .await
    {
        Ok(regs) => (
            StatusCode::OK,
            Json(json!({ "success": true, "registrations": regs })),
        ),
        Err(e) => (
            StatusCode::INTERNAL_SERVER_ERROR,
            Json(json!({
                "success": false,
                "error": format!("Failed to load registrations: {e}"),
                "registrations": []
            })),
        ),
    }
}

/// Fields for one `match_results` row. `creditedAt` is written inside the same
/// atomic commit as the wallet credit, so its presence means "money moved".
fn result_fields(
    res_id: &str,
    tour_id: &str,
    res: &PlayerResultInput,
    credited_at: Option<i64>,
) -> Map<String, Value> {
    let mut fields = Map::new();
    fields.insert("id".to_string(), json!(res_id));
    fields.insert("tournamentId".to_string(), json!(tour_id));
    fields.insert("userId".to_string(), json!(res.user_id));
    fields.insert("ign".to_string(), json!(res.ign));
    fields.insert("ffUid".to_string(), json!(res.ff_uid));
    fields.insert("placement".to_string(), json!(res.placement));
    fields.insert("kills".to_string(), json!(res.kills));
    fields.insert("prizeWon".to_string(), json!(res.prize_won));
    fields.insert("isBooyah".to_string(), json!(res.placement == 1));
    if let Some(ts) = credited_at {
        fields.insert("creditedAt".to_string(), json!(ts));
    }
    fields
}

pub async fn publish_results_handler(
    _admin: AuthenticatedAdmin,
    State(firestore): State<FirestoreClient>,
    Path(tour_id): Path<String>,
    Json(payload): Json<PublishResultsPayload>,
) -> impl IntoResponse {
    let tour_doc = match firestore.get_document("tournaments", &tour_id).await {
        Some(d) => d,
        None => return (StatusCode::NOT_FOUND, Json(json!({ "success": false, "error": "Tournament not found" }))),
    };

    // Idempotency guard: publishing twice must never double-credit wallets.
    let tour_status = tour_doc.get("status").and_then(|v| v.as_str()).unwrap_or("");
    if tour_status == "COMPLETED" {
        return (
            StatusCode::BAD_REQUEST,
            Json(json!({ "success": false, "error": "Results for this tournament were already published — wallets were already credited." })),
        );
    }

    let tour_title = tour_doc.get("title").and_then(|v| v.as_str()).unwrap_or("Match").to_string();
    let project = crate::config::firebase_project_id();

    // Deduplicate by user id: the same player twice in one payload must never be paid twice.
    let mut seen_users: HashSet<String> = HashSet::new();
    let results: Vec<PlayerResultInput> = payload
        .results
        .into_iter()
        .filter(|res| seen_users.insert(res.user_id.clone()))
        .collect();
    let results_count = results.len();

    // Track players whose credit could not be applied so we never report a
    // clean success for money that did not actually move.
    let mut credit_failures: Vec<String> = Vec::new();

    for res in results {
        let res_id = format!("RES_{}_{}", tour_id, res.user_id);

        if res.user_id.is_empty() {
            // No wallet to credit; still persist the result row.
            let res_fields = result_fields(&res_id, &tour_id, &res, None);
            if let Err(e) = firestore
                .commit_writes(&[crate::app_api::update_write(
                    &crate::app_api::doc_path(project, "match_results", &res_id),
                    &res_fields,
                )])
                .await
            {
                eprintln!("[Admin] Result row write failed for empty user id: {}", e);
            }
            continue;
        }

        // Order matters: read the user first, then the result doc. A concurrent
        // publish that commits between the two reads is caught either by the
        // creditedAt check or by the now-stale updateTime precondition below.
        let user_meta = firestore.fetch_cloud_doc_meta("users", &res.user_id).await;
        let already_credited = match firestore.fetch_cloud_doc("match_results", &res_id).await {
            Some(doc) => doc.get("creditedAt").is_some(),
            None => false,
        };
        if already_credited {
            // An earlier (partial) publish already paid this player.
            continue;
        }

        let (user_doc, token) = match user_meta {
            Some(v) => v,
            None => {
                eprintln!("[Admin] Prize credit skipped: user {} not found in Firestore", res.user_id);
                credit_failures.push(res.user_id.clone());
                continue;
            }
        };

        let tx_id = if res.prize_won > 0.0 {
            Some(format!("TX_PRZ_{}_{}", tour_id, res.user_id))
        } else {
            None
        };
        // Second idempotency net: the deterministic ledger row only exists if a
        // previous publish already credited this prize.
        if let Some(tx_id) = &tx_id {
            if firestore.fetch_cloud_doc("transactions", tx_id).await.is_some() {
                continue;
            }
        }

        let current_usable = user_doc.get("usableBalance").and_then(|v| v.as_f64()).unwrap_or(0.0);
        let current_wallet = user_doc.get("walletBalance").and_then(|v| v.as_f64()).unwrap_or(0.0);
        let current_kills = user_doc.get("totalKills").and_then(|v| v.as_i64()).unwrap_or(0);
        let current_matches = user_doc.get("matchesPlayed").and_then(|v| v.as_i64()).unwrap_or(0);
        let current_booyahs = user_doc.get("booyahCount").and_then(|v| v.as_i64()).unwrap_or(0);

        let mut user_updates = Map::new();
        user_updates.insert("usableBalance".to_string(), json!(current_usable + res.prize_won));
        user_updates.insert("walletBalance".to_string(), json!(current_wallet + res.prize_won));
        user_updates.insert("totalKills".to_string(), json!(current_kills + res.kills));
        user_updates.insert("matchesPlayed".to_string(), json!(current_matches + 1));
        if res.placement == 1 {
            user_updates.insert("booyahCount".to_string(), json!(current_booyahs + 1));
        }

        let res_fields = result_fields(&res_id, &tour_id, &res, Some(Utc::now().timestamp_millis()));

        // ONE atomic commit per player: result row (with creditedAt) + wallet
        // credit + ledger row. A failure rolls back all three.
        let mut writes = vec![
            crate::app_api::update_write(
                &crate::app_api::doc_path(project, "match_results", &res_id),
                &res_fields,
            ),
            crate::app_api::with_update_time(
                crate::app_api::update_write(
                    &crate::app_api::doc_path(project, "users", &res.user_id),
                    &user_updates,
                ),
                token.as_deref().unwrap_or(""),
            ),
        ];

        if let Some(tx_id) = &tx_id {
            let mut tx_fields = Map::new();
            tx_fields.insert("id".to_string(), json!(tx_id));
            tx_fields.insert("userId".to_string(), json!(res.user_id));
            tx_fields.insert("title".to_string(), json!(format!("Prize: {}", tour_title)));
            tx_fields.insert("type".to_string(), json!("MATCH_PRIZE"));
            tx_fields.insert("amount".to_string(), json!(res.prize_won));
            tx_fields.insert("isCredit".to_string(), json!(true));
            tx_fields.insert("timestamp".to_string(), json!(Utc::now().to_rfc3339()));
            tx_fields.insert("status".to_string(), json!("SUCCESS"));
            tx_fields.insert("referenceId".to_string(), json!(tour_id));
            writes.push(crate::app_api::update_write(
                &crate::app_api::doc_path(project, "transactions", tx_id),
                &tx_fields,
            ));
        }

        match firestore.commit_writes(&writes).await {
            Ok(_) => {
                firestore.cache_put("match_results", &res_id, &Value::Object(res_fields));
                firestore.cache_patch("users", &res.user_id, &user_updates);
            }
            Err(e) => {
                eprintln!(
                    "[Admin] Prize credit failed for {} (commit rolled back): {}",
                    res.user_id, e
                );
                credit_failures.push(res.user_id.clone());
            }
        }
    }

    if !credit_failures.is_empty() {
        firestore
            .audit_log(
                "RESULTS_PARTIAL",
                &tour_id,
                json!({ "results": results_count, "failed": credit_failures }),
            )
            .await;
        return (
            StatusCode::INTERNAL_SERVER_ERROR,
            Json(json!({
                "success": false,
                "error": format!(
                    "Results saved but {} player(s) could not be credited. Room left un-completed - fix and re-publish.",
                    credit_failures.len()
                ),
                "failedUserIds": credit_failures
            })),
        );
    }

    // Set tournament status to COMPLETED
    let mut tour_updates = Map::new();
    tour_updates.insert("status".to_string(), json!("COMPLETED"));
    let _ = firestore.update_document_fields("tournaments", &tour_id, &tour_updates).await;

    firestore.audit_log("RESULTS_PUBLISHED", &tour_id, json!({ "results": results_count })).await;

    (StatusCode::OK, Json(json!({
        "success": true,
        "message": "Results published and player balances credited successfully."
    })))
}
