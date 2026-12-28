<div align="center">

<img src="docs/assets/hero-banner.png" alt="Arena X Esports Platform — Native Kotlin Android Client & Rust Authoritative Engine" width="100%" />

<br />
<br />

# ARENA **X** ESPORTS

**A high-performance, server-authoritative esports tournament platform for Free Fire MAX.**  
Native **Kotlin + Jetpack Compose** player client paired with a blazing-fast **Rust (Axum)** engine and obsidian **Web Admin Command Center**.

<br />

[![Release](https://img.shields.io/github/v/release/aamir-dev7/Arena-X-eSports?style=flat-square&color=FF2A44&label=RELEASE)](https://github.com/aamir-dev7/Arena-X-eSports/releases/latest)
[![CI](https://img.shields.io/github/actions/workflow/status/aamir-dev7/Arena-X-eSports/ci.yml?branch=main&style=flat-square&label=CI)](https://github.com/aamir-dev7/Arena-X-eSports/actions)
[![Kotlin](https://img.shields.io/badge/Kotlin-2.0+-7F52FF?style=flat-square&logo=kotlin&logoColor=white)](https://kotlinlang.org)
[![Compose](https://img.shields.io/badge/UI-Jetpack%20Compose-4285F4?style=flat-square&logo=jetpackcompose&logoColor=white)](https://developer.android.com/jetpack/compose)
[![Rust](https://img.shields.io/badge/Backend-Rust%20%7C%20Axum-DEA584?style=flat-square&logo=rust&logoColor=black)](https://www.rust-lang.org)
[![Firebase](https://img.shields.io/badge/Cloud-Firebase%20%7C%20Firestore-FFCA28?style=flat-square&logo=firebase&logoColor=black)](https://firebase.google.com)
[![License: MIT](https://img.shields.io/badge/License-MIT-10B981?style=flat-square)](LICENSE)

<br />

[Download Release](https://github.com/aamir-dev7/Arena-X-eSports/releases/latest) · [Architecture](#-server-authoritative-architecture) · [Quick Start](#-quick-start) · [Security Model](SECURITY.md)

</div>

---

## Preview

<p align="center">
  <img src="docs/assets/platform-showcase.png" alt="Arena X Android Player App & Web Admin Command Center" width="100%" />
</p>

<br />

### Competitive Game Modes

<div align="center">
<table>
  <tr>
    <td align="center" width="33%">
      <img src="app/src/main/res/drawable/card_battle_royale.webp" alt="Battle Royale" width="100%" /><br />
      <strong>Battle Royale</strong><br />
      <sub>Solo · Duo · Squad lobbies</sub>
    </td>
    <td align="center" width="33%">
      <img src="app/src/main/res/drawable/card_clash_squad.webp" alt="Clash Squad" width="100%" /><br />
      <strong>Clash Squad</strong><br />
      <sub>4v4 tactical auto-locked slots</sub>
    </td>
    <td align="center" width="33%">
      <img src="app/src/main/res/drawable/card_solo_vs_solo.webp" alt="Solo vs Solo" width="100%" /><br />
      <strong>Solo vs Solo</strong><br />
      <sub>Intense 1v1 custom duels</sub>
    </td>
  </tr>
</table>
</div>

---

## Why Arena X?

Most mobile esports communities run on manual WhatsApp groups, spreadsheets, or bloated WebView apps that lag when rooms fill up. Fake payment screenshots, leaked room passwords, and multi-account farming ruin fair play.

**Arena X Esports** replaces all of that with real engineering:

| Capability | Typical Paid Scripts | Chat Groups | Arena X Esports |
| :--- | :--- | :--- | :--- |
| **Android Client** | Heavy WebView wrappers | N/A | **Native Kotlin + Jetpack Compose** |
| **Wallet Integrity** | Client-editable state | Manual screenshots | **Server-authoritative Rust + atomic commits** |
| **Room Credentials** | Manual chat posts | Leaked in open rooms | **Automated T−15 min unlock, T+30 min wipe** |
| **Duplicate UTR Fraud** | Manual spreadsheet checks | Easy to spoof | **Atomic `utr_claims` ledger (1 UTR = 1 credit)** |
| **Referral Abuse** | Unlimited alt farming | No controls | **Hardware device-fingerprint gate (best-effort)** |
| **Admin Console** | Slow PHP panels | Chaos | **Lightweight Rust (Axum) + 5-tab obsidian deck** |
| **Offline Safety** | Undefined / broken state | N/A | **Full-screen offline shield blocks stale writes** |
| **Tactile Feedback** | Battery-heavy vibration | Silent | **Low-latency PCM micro-click synthesis** |
| **Source Code** | Closed / ₹10,000+ courses | Third-party lock-in | **100% Open Source (MIT License)** |

---

## Server-Authoritative Architecture

<p align="center">
  <img src="docs/assets/security-architecture.png" alt="Server-Authoritative Architecture: Android Client, Rust Axum Engine, and Cloud Firestore" width="100%" />
</p>

> **Money-flow contract:** The Android client can **never** increase a wallet balance. Deposits, prizes, refunds, entry fees, and referral commissions are validated and committed atomically by the Rust engine under a service account. Read the full trust boundary in [SECURITY.md](SECURITY.md).

### Core Engineering Highlights

- **Atomic Wallet Engine (`admin-panel/src/app_api.rs`)** — Entry fees, withdrawals, promo redemptions, and deposit settlements commit wallet updates, ledger rows, and `utr_claims` inside one Firestore atomic transaction with `updateTime` preconditions.
- **Automated 15-Minute Room Scheduler (`scheduler/timer_15m.rs`)** — Room IDs and passwords stay encrypted/isolated in `room_secrets/{id}` (service-account only). The background daemon reveals them at **T−15 min** and wipes them **T+30 min** after match start.
- **5-Tab Obsidian Admin Command Center (`admin-panel/admin-web/`)** — Live **Analytics** telemetry deck, **Operations** (build 4v4/BR/1v1 rooms, publish results, 1-click payouts), **Payments** dual ledger (approve/reject deposits & withdrawals), **Users** directory (wallet adjustments, bans, credential resets), and **Settings** (maintenance kill switch, UPI rail config, push broadcasts, home banners, promo codes).
- **Hardware Anti-Smurf Fingerprinting** — SHA-256 fingerprint derived from `ANDROID_ID` discourages multi-account referral and promo farming across cache clears and reinstalls.
- **TOTP 2FA & Brute-Force Lockout** — Optional RFC 6238 two-factor authentication on the admin console, paired with per-(IP, email) lockout after repeated failed attempts.
- **Zero-Motor PCM Audio Engine** — Synthesizes ultra-short 4.5 ms / 9 ms tactile clicks in memory via `AudioTrack` for responsive gaming UX without draining the vibration motor.

---

## Downloads & Releases

Grab clean, ready-to-use archives from the [**Latest Release**](https://github.com/aamir-dev7/Arena-X-eSports/releases/latest):

| Package | Contents |
| :--- | :--- |
| **`Arena-X-eSports-Android-App.zip`** | Native Kotlin + Jetpack Compose Android client (`app/` + Gradle wrapper) |
| **`Arena-X-eSports-Admin-Panel.zip`** | Rust (Axum) backend engine + 5-tab Web Admin Command Center (`admin-panel/`) |
| **`Arena-X-eSports-Full-Source.zip`** | Complete combined source (Android + Admin + Firestore Rules + CI + Docs) |
| **`Arena-X-eSports-v1.0.0-debug.apk`** | Debug APK **automatically built & attached by GitHub Actions** on every release tag |

> **Note:** Public releases contain **zero** credentials, API keys, or Firebase configs. Bring your own Firebase project (setup takes ~5 minutes below).

---

## Repository Structure

```text
Arena-X-eSports/
├── app/                                # Native Android Client (Kotlin 2.0 + Compose)
│   ├── google-services.json.example    # Placeholder template (copy your own config)
│   └── src/main/
│       ├── java/com/example/
│       │   ├── MainActivity.kt         # App Check, notifications & offline shield host
│       │   ├── data/                   # Models & real-time Firestore repository
│       │   ├── notification/           # Background alert service & channels
│       │   ├── security/               # Client validation guards
│       │   ├── ui/                     # Screens, navigation, components & theme
│       │   └── util/                   # Fingerprinting, PCM audio & QR helpers
│       └── res/                        # WebP artwork, fonts (Orbitron, Rajdhani) & icons
│
├── admin-panel/                        # Rust Backend Engine & Web Command Center
│   ├── .env.example                    # Environment template (copy to .env)
│   ├── Cargo.toml / Dockerfile         # Rust 2021 + Axum 0.7 + container build
│   ├── src/
│   │   ├── main.rs                     # Server entry point (Port 3000)
│   │   ├── app_api.rs                  # Server-authoritative wallet API
│   │   ├── auth.rs                     # Session auth, lockout & TOTP 2FA
│   │   ├── config.rs                   # Strict env-based secret loader
│   │   ├── gcp_auth.rs                 # Service-account JWT / OAuth2 token client
│   │   ├── firebase/                   # Firestore REST client & typed models
│   │   ├── scheduler/timer_15m.rs      # T−15m credential reveal / T+30m wipe daemon
│   │   └── tabs/                       # Analytics, Ops, Payments, Users & Settings
│   └── admin-web/                      # Responsive dark obsidian admin UI (HTML/CSS/JS)
│
├── firebase-rules-tests/               # Firestore emulator security test suite
├── .github/workflows/                  # CI (Android + Rust + Rules) & Auto Release APK
├── docs/assets/                        # README visuals & architecture diagrams
├── firestore.rules                     # Production Firestore security rules
├── firestore.indexes.json              # Composite query indexes
├── render.yaml                         # One-click Render blueprint for the Rust engine
├── .firebaserc.example                 # Firebase CLI project template
├── SECURITY.md                         # Full trust boundary & operator checklist
└── LICENSE                             # MIT License
```

---

## Quick Start

### 1. Firebase Setup
1. Create a project in the [Firebase Console](https://console.firebase.google.com).
2. Enable **Authentication** (Email/Password and Google Sign-In) and **Cloud Firestore**.
3. Copy `.firebaserc.example` → `.firebaserc` and replace `your-firebase-project-id`.
4. Deploy rules and indexes:
   ```bash
   firebase deploy --only firestore:rules,firestore:indexes
   ```
5. Download your **Service Account JSON** (`Project Settings → Service accounts → Generate new private key`) and place it at `admin-panel/service-account.json` (gitignored — never commit it!).

### 2. Android Client
1. Download your Android `google-services.json` from Firebase Console (package name: `com.dev7.arenax`) and place it at `app/google-services.json`. *(See `app/google-services.json.example`.)*
2. Build the debug APK:
   ```bash
   ./gradlew :app:assembleDebug
   ```
3. Run unit tests:
   ```bash
   ./gradlew :app:testDebugUnitTest
   ```

> Release builds refuse to sign with `debug.keystore`. Export `KEYSTORE_PATH`, `STORE_PASSWORD`, `KEY_ALIAS`, and `KEY_PASSWORD` for your real upload key.

### 3. Rust Engine & Admin Command Center
1. Copy the environment template:
   ```bash
   cd admin-panel
   cp .env.example .env
   ```
2. Fill in the required variables inside `admin-panel/.env`:
   ```env
   ADMIN_EMAIL=admin@yourdomain.com
   ADMIN_PASSWORD=your-strong-password
   FIREBASE_API_KEY=your-firebase-web-api-key
   FIREBASE_PROJECT_ID=your-firebase-project-id
   ADMIN_TOTP_SECRET=            # optional Base32 2FA secret
   FIREBASE_SERVICE_ACCOUNT_JSON= # required only if service-account.json isn't on disk
   ```
3. Run locally:
   ```bash
   cargo run --release
   ```
4. Open **`http://localhost:3000`** and sign in.
5. Set your public engine URL inside **Settings → Merchant UPI & Engine Link → Engine URL** (`system_config/global.engineUrl`).

### One-Click Engine Deploy (Render / Docker)
A ready-to-use `render.yaml` blueprint and `admin-panel/Dockerfile` are included. Push to your fork → Render → **New → Blueprint** → supply the 4 secrets (`ADMIN_EMAIL`, `ADMIN_PASSWORD`, `FIREBASE_API_KEY`, `FIREBASE_PROJECT_ID`, plus `FIREBASE_SERVICE_ACCOUNT_JSON`). Run a **single replica** because admin sessions live in memory.

---

## Tech Stack

| Layer | Technologies |
| :--- | :--- |
| **Android Client** | Kotlin 2.0+, Jetpack Compose (Material 3), Coroutines, StateFlow, Navigation Compose, Coil, Credential Manager |
| **Backend Engine** | Rust 2021, Axum 0.7, Tokio, Reqwest (`rustls-tls`), Serde, HMAC/SHA-1/SHA-2, RSA JWT OAuth2 |
| **Admin Console** | Responsive vanilla HTML/CSS/JS, tabular telemetry deck, SVG charts, mobile drawer |
| **Cloud & Auth** | Cloud Firestore, Firebase Authentication, Firebase App Check (Play Integrity) |
| **Testing & CI** | JUnit, Robolectric, Roborazzi, Rust unit tests + Clippy, Firebase Emulator Rules suite, GitHub Actions |
| **Compatibility** | Android 7.0 – 15 (`minSdk 24`, `targetSdk 36`) |

---

## Security & Responsible Use

- Every secret, keystore, `.env`, `service-account.json`, `google-services.json`, `.firebaserc`, and local cache is strictly excluded via `.gitignore` and `.dockerignore`.
- Read [SECURITY.md](SECURITY.md) for the complete trust boundary, deposit verification model, and operator hardening checklist before deploying with real users.
- Restrict your Android Firebase API key in Google Cloud Console (`com.dev7.arenax` + SHA-1) and enforce Firebase App Check in production.
- **Disclaimer:** This repository is released strictly for educational, learning, and open-source portfolio purposes. It is not affiliated with or endorsed by any game publisher or third-party platform. Follow local laws and each game's fair-play policies.

---

<div align="center">

Built by **[MinatoDev7](https://github.com/aamir-dev7)** · Licensed under **[MIT](LICENSE)**

<sub>If this project helped you, drop a ⭐ on the repo!</sub>

</div>
