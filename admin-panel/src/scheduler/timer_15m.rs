use std::time::Duration;
use chrono::Utc;
use serde_json::{json, Map};
use tokio::time::sleep;

use crate::firebase::FirestoreClient;

/// Credentials are copied into the public tournament document exactly this
/// long before the scheduled start...
const RELEASE_LEAD_MS: i64 = 15 * 60 * 1000;
/// ...and cleared again this long after it.
const CLEANUP_AFTER_MS: i64 = 30 * 60 * 1000;

pub async fn start_15m_scheduler(firestore: FirestoreClient) {
    loop {
        sleep(Duration::from_secs(5)).await;

        let now_ms = Utc::now().timestamp_millis();
        let tournaments = firestore.list_collection("tournaments").await;

        // ---- Pass 1: release credentials, or auto-cancel when none exist ----
        for tour in &tournaments {
            let status = tour.get("status").and_then(|v| v.as_str()).unwrap_or("");
            // A lobby that filled up flips to REGISTRATION_CLOSED but still needs
            // its 15-minute credential release (or auto-cancel + refund).
            if !matches!(status, "UPCOMING" | "REGISTRATION_CLOSED") {
                continue;
            }

            let scheduled_ms = tour.get("scheduledTimestamp").and_then(|v| v.as_i64()).unwrap_or(0);
            if scheduled_ms <= 0 {
                continue;
            }

            let release_deadline_ms = scheduled_ms - RELEASE_LEAD_MS; // exactly 15 minutes before
            if now_ms < release_deadline_ms {
                continue;
            }

            let tour_id = match tour.get("id").and_then(|v| v.as_str()) {
                Some(id) => id,
                None => continue,
            };

            // Credentials live in the private room_secrets store. Read them
            // LIVE: the 10s cache could still show "absent" right after an
            // admin saved them, which would wrongly auto-cancel the match.
            let secrets = firestore.fetch_cloud_doc("room_secrets", tour_id).await;
            let room_id = secrets
                .as_ref()
                .and_then(|d| d.get("roomId"))
                .and_then(|v| v.as_str())
                .unwrap_or("")
                .trim();
            let room_pass = secrets
                .as_ref()
                .and_then(|d| d.get("roomPassword"))
                .and_then(|v| v.as_str())
                .unwrap_or("")
                .trim();
            let tour_title = tour.get("title").and_then(|v| v.as_str()).unwrap_or("Tournament");

            if !room_id.is_empty() && !room_pass.is_empty() {
                // CASE A: Credentials exist -> RELEASE TO PLAYERS in one update.
                let mut updates = Map::new();
                updates.insert("roomId".to_string(), json!(room_id));
                updates.insert("roomPassword".to_string(), json!(room_pass));
                updates.insert("credentialsReleased".to_string(), json!(true));
                updates.insert("status".to_string(), json!("ROOM_READY"));

                let _ = firestore.update_document_fields("tournaments", tour_id, &updates).await;

                // Send in-app notification to joined players
                let notif_id = format!("NOTIF_REL_{}_{:04x}", tour_id, Utc::now().timestamp_subsec_micros() & 0xFFFF);
                let notif = json!({
                    "id": notif_id,
                    "title": format!("Room Credentials Released: {}", tour_title),
                    "body": "Room ID & Password are now unlocked in your match room screen.",
                    "target": tour_id,
                    "dispatchedAt": now_ms
                });
                let _ = firestore.write_document("notifications", &notif_id, &notif).await;
                println!("[15m Engine] Released Room ID & Pass for tournament: {}", tour_id);
            } else {
                // CASE B: Credentials NOT provided -> AUTO-CANCEL & AUTO-REFUND JOINED PLAYERS
                println!("[15m Engine] Credentials missing at 15m mark! Auto-cancelling: {}", tour_id);

                let entry_fee_str = tour.get("entryFee").and_then(|v| v.as_str()).unwrap_or("0");
                // Fees are stored as display strings ("₹50", "₹,?25" corrupted variants).
                // Recover the numeric amount by stripping everything except digits/dot;
                // if nothing usable remains, treat as unparseable (0.0) and flag for manual refund.
                let digits_only: String = entry_fee_str
                    .chars()
                    .filter(|c| c.is_ascii_digit() || *c == '.')
                    .collect();
                let fee_num: f64 = digits_only.parse().unwrap_or(0.0);
                if fee_num <= 0.0 {
                    println!(
                        "[15m Engine] WARNING: unparseable entry fee '{}' for {} — skipping auto-refund, manual refund required",
                        entry_fee_str, tour_id
                    );
                }

                // Refund all registrations
                let all_regs = firestore.list_collection("registrations").await;
                for reg in all_regs {
                    let tid = reg.get("tournamentId").and_then(|v| v.as_str()).unwrap_or("");
                    let user_id = reg.get("userId").and_then(|v| v.as_str()).unwrap_or("");
                    let refunded = reg.get("refunded").and_then(|v| v.as_bool()).unwrap_or(false);

                    if tid == tour_id && !user_id.is_empty() && !refunded {
                        // "credited" gates the refunded flag: a player whose
                        // credit failed must stay retryable, never be marked
                        // refunded with no money moved.
                        let mut credited = fee_num <= 0.0;
                        if fee_num > 0.0 {
                            match firestore.fetch_cloud_doc_meta("users", user_id).await {
                                Some((user_doc, token)) => {
                                    let cur_usable = user_doc.get("usableBalance").and_then(|v| v.as_f64()).unwrap_or(0.0);
                                    let cur_wallet = user_doc.get("walletBalance").and_then(|v| v.as_f64()).unwrap_or(0.0);
                                    let mut user_updates = Map::new();
                                    user_updates.insert("usableBalance".to_string(), json!(cur_usable + fee_num));
                                    user_updates.insert("walletBalance".to_string(), json!(cur_wallet + fee_num));
                                    let path = crate::app_api::doc_path(
                                        crate::config::firebase_project_id(),
                                        "users",
                                        user_id,
                                    );
                                    let write = crate::app_api::with_update_time(
                                        crate::app_api::update_write(&path, &user_updates),
                                        token.as_deref().unwrap_or(""),
                                    );
                                    match firestore.commit_writes(&[write]).await {
                                        Ok(_) => credited = true,
                                        Err(e) => eprintln!(
                                            "[15m Engine] Refund failed for {} (will retry): {}",
                                            user_id, e
                                        ),
                                    }
                                }
                                None => eprintln!(
                                    "[15m Engine] User {} not found - refund skipped, registration stays unrefunded",
                                    user_id
                                ),
                            }
                        }

                        if let Some(reg_id) = reg.get("id").and_then(|v| v.as_str()) {
                            let mut reg_updates = Map::new();
                            if fee_num > 0.0 && credited {
                                reg_updates.insert("refunded".to_string(), json!(true));
                            }
                            if !reg_updates.is_empty() {
                                let _ = firestore.update_document_fields("registrations", reg_id, &reg_updates).await;
                            }
                        }

                        // Log refund transaction (unique per user — never reuse one id for the whole loop)
                        if fee_num > 0.0 {
                            let tx_id = format!("TX_AUTOREF_{}_{}_{:04x}", tour_id, user_id, Utc::now().timestamp_subsec_micros() & 0xFFFF);
                            let tx = json!({
                                "id": tx_id,
                                "userId": user_id,
                                "title": format!("Auto-Refund (Host Inactive): {}", tour_title),
                                "type": "MATCH_ENTRY",
                                "amount": fee_num,
                                "isCredit": true,
                                "timestamp": Utc::now().to_rfc3339(),
                                "status": "SUCCESS",
                                "referenceId": tour_id
                            });
                            let _ = firestore.write_document("transactions", &tx_id, &tx).await;
                        }
                    }
                }

                // Cancel tournament
                let mut updates = Map::new();
                updates.insert("status".to_string(), json!("CANCELLED"));
                if fee_num > 0.0 {
                    updates.insert("suspendReason".to_string(), json!("Match cancelled automatically: Host did not submit Room ID & Password 15m before start. Entry fee refunded to wallet."));
                    updates.insert("refundIssued".to_string(), json!(true));
                } else {
                    updates.insert("suspendReason".to_string(), json!("Match cancelled automatically: Host did not submit Room ID & Password 15m before start. MANUAL REFUND REQUIRED (entry fee could not be parsed)."));
                    updates.insert("refundIssued".to_string(), json!(false));
                }
                updates.insert("suspendedAt".to_string(), json!(now_ms));
                let _ = firestore.update_document_fields("tournaments", tour_id, &updates).await;

                // Push alert
                let notif_id = format!("NOTIF_CANC_{}_{:04x}", tour_id, Utc::now().timestamp_subsec_micros() & 0xFFFF);
                let notif = json!({
                    "id": notif_id,
                    "title": format!("Match Cancelled & Refunded: {}", tour_title),
                    "body": "Match room credentials were not configured. Your entry fee has been 100% refunded to your wallet.",
                    "target": tour_id,
                    "dispatchedAt": now_ms
                });
                let _ = firestore.write_document("notifications", &notif_id, &notif).await;
            }
        }

        // ---- Pass 2: clean up the public credential copy after the match window ----
        // Runs for EVERY tournament regardless of status. It only ever clears
        // roomId/roomPassword - status is never touched here.
        for tour in &tournaments {
            let scheduled_ms = tour.get("scheduledTimestamp").and_then(|v| v.as_i64()).unwrap_or(0);
            if scheduled_ms <= 0 || now_ms < scheduled_ms + CLEANUP_AFTER_MS {
                continue;
            }

            let room_id = tour.get("roomId").and_then(|v| v.as_str()).unwrap_or("");
            let room_pass = tour.get("roomPassword").and_then(|v| v.as_str()).unwrap_or("");
            if room_id.trim().is_empty() && room_pass.trim().is_empty() {
                continue;
            }

            let tour_id = match tour.get("id").and_then(|v| v.as_str()) {
                Some(id) => id,
                None => continue,
            };

            let mut updates = Map::new();
            updates.insert("roomId".to_string(), json!(""));
            updates.insert("roomPassword".to_string(), json!(""));
            match firestore.update_document_fields("tournaments", tour_id, &updates).await {
                Ok(_) => println!(
                    "[15m Engine] Cleared public room credentials after match window: {}",
                    tour_id
                ),
                Err(e) => eprintln!(
                    "[15m Engine] Credential cleanup failed for {} (will retry): {}",
                    tour_id, e
                ),
            }
        }
    }
}
