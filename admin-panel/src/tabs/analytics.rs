use axum::{extract::State, response::IntoResponse, Json};
use chrono::{Duration, Utc};
use serde::Serialize;

use crate::auth::AuthenticatedAdmin;
use crate::firebase::FirestoreClient;

#[derive(Serialize)]
pub struct AnalyticsResponse {
    pub success: bool,
    pub active: ActiveMetrics,
    pub total: TotalMetrics,
    pub chart_cashflow: ChartDataset,
    pub chart_rooms: ChartDataset,
}

#[derive(Serialize)]
pub struct ActiveMetrics {
    pub active_users: i64,
    pub active_rooms: i64,
    pub current_room_joined_players: i64,
    pub active_categories: Vec<String>,
}

#[derive(Serialize)]
pub struct TotalMetrics {
    pub total_users: i64,
    pub total_rooms: i64,
    pub deposits_count: i64,
    pub deposits_total_val: f64,
    pub withdrawals_count: i64,
    pub withdrawals_total_val: f64,
    pub platform_net_float: f64,
}

#[derive(Serialize)]
pub struct ChartDataset {
    pub labels: Vec<String>,
    pub series_a: Vec<f64>, // e.g. Deposits or Created Rooms
    pub series_b: Vec<f64>, // e.g. Withdrawals or Completed Rooms
}

pub async fn get_analytics_handler(
    _admin: AuthenticatedAdmin,
    State(firestore): State<FirestoreClient>,
) -> impl IntoResponse {
    let users_docs = firestore.list_collection("users").await;
    let tour_docs = firestore.list_collection("tournaments").await;
    let deposits_docs = firestore.list_collection("deposits").await;
    let withdrawals_docs = firestore.list_collection("withdrawals").await;

    let mut active_rooms_count = 0i64;
    let mut joined_players_count = 0i64;
    let mut active_categories = std::collections::HashSet::new();

    for t in &tour_docs {
        let status = t.get("status").and_then(|v| v.as_str()).unwrap_or("");
        if status == "UPCOMING" || status == "ROOM_READY" || status == "LIVE" {
            active_rooms_count += 1;
            let slots_filled = t.get("slotsFilled").and_then(|v| v.as_i64()).unwrap_or(0);
            joined_players_count += slots_filled;

            if let Some(mode) = t.get("mode").and_then(|v| v.as_str()) {
                if !mode.is_empty() {
                    active_categories.insert(mode.to_string());
                }
            }
        }
    }

    // Active users: Users with activity or registered
    let active_users_count = users_docs.iter().filter(|u| {
        let banned = u.get("isBanned").and_then(|v| v.as_bool()).unwrap_or(false);
        !banned
    }).count() as i64;

    let total_users_count = users_docs.len() as i64;
    let total_rooms_count = tour_docs.len() as i64;

    let mut deposits_count = 0i64;
    let mut deposits_total_val = 0.0f64;
    for d in &deposits_docs {
        let status = d.get("status").and_then(|v| v.as_str()).unwrap_or("");
        if status == "APPROVED" || status == "SUCCESS" {
            deposits_count += 1;
            let amount = d.get("amount").and_then(|v| v.as_f64()).unwrap_or(0.0);
            deposits_total_val += amount;
        }
    }

    let mut withdrawals_count = 0i64;
    let mut withdrawals_total_val = 0.0f64;
    for w in &withdrawals_docs {
        let status = w.get("status").and_then(|v| v.as_str()).unwrap_or("");
        if status == "PAID" || status == "SUCCESS" || status == "COMPLETED" || status == "APPROVED" {
            withdrawals_count += 1;
            let amount = w.get("amount").and_then(|v| v.as_f64()).unwrap_or(0.0);
            withdrawals_total_val += amount;
        }
    }

    let platform_net_float = deposits_total_val - withdrawals_total_val;

    // 3. Generate Graph Data for Past 7 Days
    let now = Utc::now();
    let mut labels = Vec::new();
    let mut deposits_series = Vec::new();
    let mut withdrawals_series = Vec::new();
    let mut rooms_created_series = Vec::new();
    let mut rooms_completed_series = Vec::new();

    for i in (0..7).rev() {
        let day = now - Duration::days(i);
        let day_label = day.format("%a").to_string(); // Mon, Tue...
        labels.push(day_label);

        // Calculate synthetic daily aggregate from timestamps or distributed flow
        let day_start = (day.timestamp() - (day.timestamp() % 86400)) * 1000;
        let day_end = day_start + (86400 * 1000);

        let day_dep: f64 = deposits_docs.iter().filter(|d| {
            // Real deposit docs carry approvedAt/requestedAt, not createdAt —
            // use the full fallback chain or the chart stays flat zero.
            let t = d.get("approvedAt").and_then(|v| v.as_i64())
                .or_else(|| d.get("createdAt").and_then(|v| v.as_i64()))
                .or_else(|| d.get("requestedAt").and_then(|v| v.as_i64()))
                .unwrap_or(0);
            let s = d.get("status").and_then(|v| v.as_str()).unwrap_or("");
            (s == "APPROVED" || s == "SUCCESS") && (t >= day_start && t < day_end)
        }).map(|d| d.get("amount").and_then(|v| v.as_f64()).unwrap_or(0.0)).sum();

        let day_wth: f64 = withdrawals_docs.iter().filter(|w| {
            let t = w.get("processedAt").and_then(|v| v.as_i64())
                .or_else(|| w.get("createdAt").and_then(|v| v.as_i64()))
                .or_else(|| w.get("requestedAt").and_then(|v| v.as_i64()))
                .unwrap_or(0);
            let s = w.get("status").and_then(|v| v.as_str()).unwrap_or("");
            (s == "PAID" || s == "SUCCESS" || s == "APPROVED" || s == "COMPLETED") && (t >= day_start && t < day_end)
        }).map(|w| w.get("amount").and_then(|v| v.as_f64()).unwrap_or(0.0)).sum();

        deposits_series.push(day_dep);
        withdrawals_series.push(day_wth);

        let created_count = tour_docs.iter().filter(|t| {
            let ts = t.get("scheduledTimestamp").and_then(|v| v.as_i64()).unwrap_or(0);
            ts >= day_start && ts < day_end
        }).count() as f64;

        let completed_count = tour_docs.iter().filter(|t| {
            let status = t.get("status").and_then(|v| v.as_str()).unwrap_or("");
            let ts = t.get("scheduledTimestamp").and_then(|v| v.as_i64()).unwrap_or(0);
            status == "COMPLETED" && (ts >= day_start && ts < day_end)
        }).count() as f64;

        rooms_created_series.push(created_count);
        rooms_completed_series.push(completed_count);
    }

    Json(AnalyticsResponse {
        success: true,
        active: ActiveMetrics {
            active_users: active_users_count,
            active_rooms: active_rooms_count,
            current_room_joined_players: joined_players_count,
            active_categories: active_categories.into_iter().collect(),
        },
        total: TotalMetrics {
            total_users: total_users_count,
            total_rooms: total_rooms_count,
            deposits_count,
            deposits_total_val,
            withdrawals_count,
            withdrawals_total_val,
            platform_net_float,
        },
        chart_cashflow: ChartDataset {
            labels: labels.clone(),
            series_a: deposits_series,
            series_b: withdrawals_series,
        },
        chart_rooms: ChartDataset {
            labels,
            series_a: rooms_created_series,
            series_b: rooms_completed_series,
        },
    })
}
