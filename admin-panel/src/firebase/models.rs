#![allow(dead_code)]

use serde::{Deserialize, Serialize};

#[derive(Debug, Clone, Serialize, Deserialize, Default)]
#[serde(rename_all = "camelCase")]
pub struct Tournament {
    pub id: String,
    pub title: String,
    pub mode: String,
    pub format: String,
    pub map_name: String,
    pub entry_fee: String,
    pub per_kill: String,
    pub prize_pool: String,
    pub entry_type: String,
    pub slots_total: i64,
    pub slots_filled: i64,
    pub scheduled_time: String,
    pub room_release_time: String,
    pub status: String,
    #[serde(default)]
    pub room_id: String,
    #[serde(default)]
    pub room_password: String,
    #[serde(default)]
    pub scheduled_timestamp: i64,
    #[serde(default)]
    pub reveal_at_timestamp: i64,
    #[serde(default)]
    pub credentials_released: bool,
    #[serde(default)]
    pub suspend_reason: String,
    #[serde(default)]
    pub refund_issued: bool,
    #[serde(default)]
    pub suspended_at: i64,
}

#[derive(Debug, Clone, Serialize, Deserialize, Default)]
#[serde(rename_all = "camelCase")]
pub struct Registration {
    pub id: String,
    pub tournament_id: String,
    pub user_id: String,
    pub ign: String,
    pub ff_uid: String,
    #[serde(default)]
    pub arena_uid: String,
    pub slot_number: i64,
    #[serde(default)]
    pub registered_at: String,
    #[serde(default)]
    pub refunded: bool,
}

#[derive(Debug, Clone, Serialize, Deserialize, Default)]
#[serde(rename_all = "camelCase")]
pub struct UserProfile {
    pub uid: String,
    pub email: String,
    pub display_name: String,
    #[serde(default)]
    pub ign: String,
    #[serde(default)]
    pub ff_uid: String,
    #[serde(default)]
    pub arena_uid: String,
    #[serde(default)]
    pub usable_balance: f64,
    #[serde(default)]
    pub bonus_balance: f64,
    #[serde(default)]
    pub referral_balance: f64,
    #[serde(default)]
    pub wallet_balance: f64,
    #[serde(default)]
    pub is_banned: bool,
    #[serde(default)]
    pub is_verified: bool,
    #[serde(default)]
    pub matches_played: i64,
    #[serde(default)]
    pub total_kills: i64,
    #[serde(default)]
    pub booyah_count: i64,
}

#[derive(Debug, Clone, Serialize, Deserialize, Default)]
#[serde(rename_all = "camelCase")]
pub struct Deposit {
    pub order_id: String,
    pub user_id: String,
    pub amount: f64,
    #[serde(default)]
    pub method: String,
    #[serde(default)]
    pub utr: String,
    #[serde(default)]
    pub status: String,
    #[serde(default)]
    pub created_at: i64,
}

#[derive(Debug, Clone, Serialize, Deserialize, Default)]
#[serde(rename_all = "camelCase")]
pub struct Withdrawal {
    pub id: String,
    pub user_id: String,
    pub amount: f64,
    #[serde(default)]
    pub method: String,
    #[serde(default)]
    pub upi_id: String,
    #[serde(default)]
    pub destination: String,
    #[serde(default)]
    pub is_upi: bool,
    #[serde(default)]
    pub account_number: String,
    #[serde(default)]
    pub ifsc_code: String,
    #[serde(default)]
    pub account_holder_name: String,
    #[serde(default)]
    pub status: String,
    #[serde(default)]
    pub payout_ref: String,
    #[serde(default)]
    pub created_at: i64,
}

#[derive(Debug, Clone, Serialize, Deserialize, Default)]
#[serde(rename_all = "camelCase")]
pub struct MatchResult {
    pub id: String,
    pub tournament_id: String,
    #[serde(default)]
    pub user_id: String,
    pub ign: String,
    pub ff_uid: String,
    pub placement: i64,
    pub kills: i64,
    #[serde(default)]
    pub prize_won: f64,
}

#[derive(Debug, Clone, Serialize, Deserialize, Default)]
#[serde(rename_all = "camelCase")]
pub struct SystemConfig {
    #[serde(default = "default_min_ver")]
    pub min_version: String,
    #[serde(default)]
    pub maintenance: bool,
    #[serde(default = "default_support")]
    pub support_handle: String,
    #[serde(default)]
    pub upi_id: String,
    #[serde(default)]
    pub payee_name: String,
}

fn default_min_ver() -> String { "1.0.0".to_string() }
fn default_support() -> String { "@ArenaXSupport".to_string() }
