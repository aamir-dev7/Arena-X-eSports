package com.example.notification

import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import android.os.IBinder
import androidx.core.app.NotificationCompat
import com.example.R
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.ListenerRegistration

// Background listener for room releases, match cancellations, and financial updates
class ArenaNotificationService : Service() {

    private val db = FirebaseFirestore.getInstance()
    private val auth = FirebaseAuth.getInstance()
    // Tournament room monitors (one per monitored tournament).
    private val listeners = mutableListOf<ListenerRegistration>()
    private val userListeners = mutableListOf<ListenerRegistration>()
    private val monitoredTourIds = mutableSetOf<String>()
    private var attachedUid: String? = null
    private var broadcastListener: ListenerRegistration? = null
    private var authStateListener: FirebaseAuth.AuthStateListener? = null
    private lateinit var prefs: SharedPreferences

    companion object {
        private const val PREFS_NAME = "arena_notif_delivered"

        fun start(context: Context) {
            val intent = Intent(context, ArenaNotificationService::class.java)
            try {
                context.startService(intent)
            } catch (_: Exception) {
                // Background start restriction fallback
            }
        }
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        prefs = getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        ArenaNotificationManager.initNotificationChannels(this)
        attachRealtimeListeners()
    }

    private fun isAlreadyDelivered(key: String): Boolean {
        return prefs.getBoolean(key, false)
    }

    private fun markDelivered(key: String) {
        prefs.edit().putBoolean(key, true).apply()
    }

    private fun attachRealtimeListeners() {
        // NOTE: the admin panel dual-writes each broadcast to BOTH `notifications`
        // and `broadcasts`, but `broadcasts` has no Firestore rules entry
        // (default-deny), so listening there never receives data.
        attachBroadcastListener()

        val currentUid = auth.currentUser?.uid
        if (!currentUid.isNullOrBlank()) {
            attachUserListeners(currentUid)
        }

        val listener = FirebaseAuth.AuthStateListener { firebaseAuth ->
            val uid = firebaseAuth.currentUser?.uid
            if (uid.isNullOrBlank()) {
                // Logged out: stop everything that belonged to the old account.
                detachUserListeners()
                detachTournamentListeners()
            } else {
                attachUserListeners(uid)
                // A listener attached before login fails with PERMISSION_DENIED
                // and never recovers on its own, so re-create it once signed in.
                attachBroadcastListener()
            }
        }
        authStateListener = listener
        auth.addAuthStateListener(listener)
    }

    private fun attachBroadcastListener() {
        // Detach first so we never end up with two broadcast listeners.
        detachBroadcastListener()
        broadcastListener = db.collection("notifications")
            .addSnapshotListener { snapshot, error ->
                if (error != null || snapshot == null) return@addSnapshotListener
                for (doc in snapshot.documents) {
                    val dispatchedAt = doc.getLong("dispatchedAt") ?: 0L
                    // Skip announcements that predate this install (no history replay).
                    if (!NotifGate.isFresh(this, dispatchedAt)) {
                        markDelivered("notif_" + doc.id)
                        continue
                    }
                    val id = doc.id
                    val title = doc.getString("title") ?: "Arena Announcement"
                    val body = doc.getString("body") ?: doc.getString("message") ?: ""
                    val key = "notif_$id"
                    if (body.isNotBlank() && !isAlreadyDelivered(key)) {
                        markDelivered(key)
                        ArenaNotificationManager.sendSystemNotification(
                            this,
                            title = "⚡ $title",
                            body = body,
                            channelId = ArenaNotificationManager.CHANNEL_BROADCASTS
                        )
                    }
                }
            }
    }

    private fun detachBroadcastListener() {
        try { broadcastListener?.remove() } catch (_: Exception) {}
        broadcastListener = null
    }

    private fun attachUserListeners(uid: String) {
        // Deduplicate across auth-state events.
        if (attachedUid == uid) return
        detachUserListeners()
        detachTournamentListeners()
        attachedUid = uid

        // Listen to User's Registered Tournaments
        val regListener = db.collection("registrations")
            .whereEqualTo("userId", uid)
            .addSnapshotListener { regSnapshot, regErr ->
                if (regErr != null || regSnapshot == null) return@addSnapshotListener
                val tournamentIds = regSnapshot.documents.mapNotNull { it.getString("tournamentId") }
                for (tId in tournamentIds) {
                    monitorTournamentRoom(tId)
                }
            }
        userListeners.add(regListener)

        // Listen to User Deposits
        val depositListener = db.collection("deposits")
            .whereEqualTo("userId", uid)
            .addSnapshotListener { depSnapshot, depErr ->
                if (depErr != null || depSnapshot == null) return@addSnapshotListener
                for (doc in depSnapshot.documents) {
                    val status = doc.getString("status") ?: ""
                    val amount = doc.getDouble("amount") ?: 0.0
                    val docId = doc.id
                    val key = "dep_${docId}_$status"
                    if (status.equals("APPROVED", ignoreCase = true) && !isAlreadyDelivered(key)) {
                        markDelivered(key)
                        ArenaNotificationManager.sendSystemNotification(
                            this,
                            title = "💰 Deposit Approved!",
                            body = "₹${amount.toInt()} has been successfully credited to your Arena X usable balance.",
                            channelId = ArenaNotificationManager.CHANNEL_FINANCE_ALERTS
                        )
                    }
                }
            }
        userListeners.add(depositListener)

        // Listen to User Withdrawals. NOTE: the rules/data model mark paid
        // withdrawals as "PAID" (older "COMPLETED" status never occurs).
        val withListener = db.collection("withdrawals")
            .whereEqualTo("userId", uid)
            .addSnapshotListener { withSnapshot, withErr ->
                if (withErr != null || withSnapshot == null) return@addSnapshotListener
                for (doc in withSnapshot.documents) {
                    val status = doc.getString("status") ?: ""
                    val amount = doc.getDouble("amount") ?: 0.0
                    val docId = doc.id
                    val key = "with_${docId}_$status"
                    val isPaid = status.equals("PAID", ignoreCase = true) ||
                        status.equals("SUCCESS", ignoreCase = true) ||
                        status.equals("COMPLETED", ignoreCase = true)
                    if (isPaid && !isAlreadyDelivered(key)) {
                        markDelivered(key)
                        ArenaNotificationManager.sendSystemNotification(
                            this,
                            title = "✅ Withdrawal Successful!",
                            body = "₹${amount.toInt()} payout was sent to your UPI address.",
                            channelId = ArenaNotificationManager.CHANNEL_FINANCE_ALERTS
                        )
                    }
                }
            }
        userListeners.add(withListener)
    }

    private fun detachUserListeners() {
        for (listener in userListeners) {
            try { listener.remove() } catch (_: Exception) {}
        }
        userListeners.clear()
        attachedUid = null
    }

    private fun detachTournamentListeners() {
        for (listener in listeners) {
            try { listener.remove() } catch (_: Exception) {}
        }
        listeners.clear()
        monitoredTourIds.clear()
    }

    private fun monitorTournamentRoom(tournamentId: String) {
        // One listener per tournament.
        if (!monitoredTourIds.add(tournamentId)) return
        val tourListener = db.collection("tournaments").document(tournamentId)
            .addSnapshotListener { doc, error ->
                if (error != null || doc == null || !doc.exists()) return@addSnapshotListener
                val title = doc.getString("title") ?: "Match Room"
                val roomId = doc.getString("roomId") ?: ""
                val roomPass = doc.getString("roomPassword") ?: ""
                val status = doc.getString("status") ?: ""
                val credentialsReleased = doc.getBoolean("credentialsReleased") ?: false
                val revealAt = doc.getLong("revealAtTimestamp") ?: 0L
                val scheduledAt = doc.getLong("scheduledTimestamp") ?: 0L
                val effectiveRevealAt = when {
                    scheduledAt > 0L -> scheduledAt - (15 * 60 * 1000L)
                    revealAt > 0L -> revealAt
                    else -> 0L
                }
                val now = System.currentTimeMillis()
                val isTerminal = status.equals("SUSPENDED", ignoreCase = true) ||
                    status.equals("CANCELLED", ignoreCase = true) ||
                    status.equals("COMPLETED", ignoreCase = true) ||
                    status.equals("VERIFYING", ignoreCase = true)
                val isWindowUnlocked = !isTerminal && (
                    credentialsReleased ||
                    status.equals("ROOM_READY", ignoreCase = true) ||
                    status.equals("LIVE", ignoreCase = true) ||
                    (effectiveRevealAt > 0L && now >= effectiveRevealAt)
                )

                // SECURITY: never put the actual Room ID/Password in the notification
                // body — lock-screen previews would expose them to anyone nearby.
                // Also strictly gate notification until the 15-minute reveal window unlocks.
                if (roomId.isNotBlank() && roomPass.isNotBlank() && isWindowUnlocked) {
                    val key = "creds_${tournamentId}_$roomId"
                    if (!isAlreadyDelivered(key)) {
                        markDelivered(key)
                        ArenaNotificationManager.sendSystemNotification(
                            this,
                            title = "🔑 Room ID & Password Available!",
                            body = "Room for '$title' is ready! Open the Match Room screen in Arena X to view the credentials and join Free Fire now.",
                            channelId = ArenaNotificationManager.CHANNEL_MATCH_ALERTS
                        )
                    }
                }

                if (status.equals("SUSPENDED", ignoreCase = true) || status.equals("CANCELLED", ignoreCase = true)) {
                    val key = "susp_${tournamentId}_$status"
                    if (!isAlreadyDelivered(key)) {
                        markDelivered(key)
                        val reason = doc.getString("suspendReason") ?: "Match cancelled by admin"
                        val refundIssued = doc.getBoolean("refundIssued") ?: true
                        val refundText = if (refundIssued) "Entry fee 100% refunded to your usable balance." else ""
                        ArenaNotificationManager.sendSystemNotification(
                            this,
                            title = "⚠️ Match Room ${status.uppercase()}",
                            body = "'$title' was cancelled: $reason. $refundText",
                            channelId = ArenaNotificationManager.CHANNEL_MATCH_ALERTS
                        )
                    }
                }
            }
        listeners.add(tourListener)
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        return START_STICKY
    }

    override fun onDestroy() {
        authStateListener?.let { auth.removeAuthStateListener(it) }
        authStateListener = null
        detachBroadcastListener()
        detachUserListeners()
        detachTournamentListeners()
        super.onDestroy()
    }
}
