# Arena X — Money Flow & Security Model

This document describes the trust boundary between the three moving parts of Arena X and the
invariants the codebase enforces. Read it before touching any wallet, deposit, withdrawal,
tournament-settlement or referral code.

## The three parts

| Part | Path | Rules | Credentials |
| --- | --- | --- | --- |
| Android app | `app/` | Subject to `firestore.rules` | Firebase ID token of the player |
| Rust engine | `admin-panel/` | **Bypasses** `firestore.rules` | Service account |
| Admin console | `admin-panel/admin-web/` | Talks only to the Rust engine | Admin session token |

Both source trees share exactly one backend: the Firestore project plus the Rust engine.
The app and the console never talk to each other; they meet in Firestore.

## Invariants

1. **A player can never change their own balances.** `users/{uid}` updates from a client keep
   every balance field byte-identical to the stored value (`==`, not `<=`). Every credit and
   debit (deposit, prize, refund, entry fee, withdrawal hold, referral commission, promo bonus)
   is committed by the Rust engine under the service account, which bypasses rules.
2. **Every credit is engine-written** and rides in one atomic Firestore commit together with
   its ledger row and a deterministic transaction id.
3. **A client can never approve its own deposit.** A player update of `deposits/{id}` may only
   move `INITIATED|PENDING -> PENDING` and attach a UTR. `APPROVED`, `approvedAt` and
   `verifiedBy` are engine-only, and the engine rejects UTRs it cannot prove from the gateway
   mesh or the bank SMS ledger.
4. **A client can never write the ledger.** `transactions` is engine-only.
5. **One write per document per commit.** Balance changes are a single update carrying
   absolute values plus a `currentDocument.updateTime` precondition taken from a live read.
6. **No marking without moving money.** Refund and prize flows write the credit, the ledger
   row and the `refunded`/`creditedAt` marker in the SAME commit. A failed commit leaves the
   record reprocessable.
7. **Registration ids are deterministic** (`{tournamentId}_{uid}`) and created with an
   `exists: false` precondition, so a double join is impossible even under a race.
8. **One bank reference (UTR) can credit at most one order.** `utr_claims/{utr}` is created in
   the same commit as the credit with an `exists: false` precondition.

## Deposit verification

A payment counts only when the engine can prove it from a source the player cannot forge:

- `(a)` the payment-gateway order record, or
- `(b)` the bank credit SMS ledger (`bank_credits`), matched by UTR or by the order id.

Anything else - including a `Status=SUCCESS` string typed into the app - is queued as
`PENDING` / `awaitingReview` and must be approved by a human in the admin console.

## Room credentials

Room ID and password are stored in `room_secrets/{tournamentId}` (service-account only,
never cached to disk in plaintext). The 15-minute scheduler copies them into the public
tournament document only at the release window and clears them 30 minutes after match start.
The admin console fetches them via the authenticated `GET /api/tournaments/:id/secrets`.

## Operator checklist

1. Deploy `firestore.rules` (`firebase deploy --only firestore:rules`). Without it the client
   hardening is inert. The rules are covered by emulator tests in `firebase-rules-tests/`.
2. Deploy the engine (`admin-panel/`). A `Dockerfile` is included; any container host works.
   Required environment:
   ```
   ADMIN_EMAIL, ADMIN_PASSWORD, FIREBASE_API_KEY
   FIREBASE_SERVICE_ACCOUNT_JSON   raw contents of service-account.json
   PORT                           injected by the host
   ADMIN_TOTP_SECRET              optional 2FA (the login page has a 2FA field)
   ```
   Service-account mode is required for wallet operations, Auth admin actions
   (delete user / change credentials) and the UTR claim ledger.
3. Set the engine URL in **Admin Console -> Settings -> Merchant UPI Details -> Engine URL**
   (`system_config/global.engineUrl`). With no engine URL the app cannot credit anything and
   every deposit falls back to manual review.
4. Keep the service-account JSON only on the engine host.
5. Run the engine with a single replica: admin sessions are in-memory.

## Known residual risks (deliberately not addressed yet)

- **During the release window** the room credentials live in the publicly readable
  `tournaments` collection, so any client with the Firebase API key can read them - not only
  joined players. Fixing this needs an authenticated per-player credential endpoint in the app.
- **Referral device gate is client-side.** The engine pays commission based on the
  `referredByCode` field; it does not consult `device_referrals`. Multi-account referral farming
  is only discouraged, not prevented. `referredByCode` is immutable after signup in the rules.
- **Legacy partial states**: a `match_results` row written by the old engine (credit done but no
  `creditedAt`) is indistinguishable from an unpaid one, so a re-publish could repay it.
- **Publish vs suspend** are not mutually exclusive on the tournament document; an admin doing
  both at once can theoretically pay a prize and a refund. A tournament-level claim would fix it.
- **Background notifications** use a plain Android service (can be killed by the OS). FCM is
  the proper fix. The service no longer leaks listeners across logins.
- **Avatar images** are stored as base64 in the user document (up to 900 KB), which inflates
  every user read. Firebase Storage is the proper home.
- **Email verification** is not enforced before wallet actions.
- The Android release build still requires a real upload keystore via
  `KEYSTORE_PATH`/`STORE_PASSWORD`/`KEY_ALIAS` (the build aborts otherwise - see
  `app/build.gradle.kts`).
