package com.example.data.repository

import android.content.Context
import android.net.Uri
import com.example.data.model.*
import com.example.notification.NotifGate
import com.example.security.SecurityProtectionEngine
import com.example.util.DeviceFingerprintHelper
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.ListenerRegistration
import com.google.firebase.firestore.SetOptions
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.util.UUID
import kotlin.coroutines.resumeWithException

// Server-authoritative repository managing accounts, wallets, YouPI-PG orders, and tournaments via Firebase Firestore
class TournamentRepository(
    private val context: Context? = null,
    private val scope: CoroutineScope = CoroutineScope(Dispatchers.IO + SupervisorJob())
) {
    private val auth: FirebaseAuth? = try {
        FirebaseAuth.getInstance()
    } catch (e: Exception) {
        null
    }

    private val firestore: FirebaseFirestore? = try {
        FirebaseFirestore.getInstance()
    } catch (e: Exception) {
        null
    }

    private val _currentUser = MutableStateFlow<UserProfile?>(null)
    val currentUser: StateFlow<UserProfile?> = _currentUser.asStateFlow()

    private val _allUsers = MutableStateFlow<List<UserProfile>>(emptyList())
    val allUsers: StateFlow<List<UserProfile>> = _allUsers.asStateFlow()

    private val _tournaments = MutableStateFlow<List<Tournament>>(emptyList())
    val tournaments: StateFlow<List<Tournament>> = _tournaments.asStateFlow()

    private val _isTournamentsSyncing = MutableStateFlow(true)
    val isTournamentsSyncing: StateFlow<Boolean> = _isTournamentsSyncing.asStateFlow()

    private val _homeBanners = MutableStateFlow<List<HomeBanner>>(emptyList())
    val homeBanners: StateFlow<List<HomeBanner>> = _homeBanners.asStateFlow()

    private val _registrations = MutableStateFlow<List<Registration>>(emptyList())
    val registrations: StateFlow<List<Registration>> = _registrations.asStateFlow()

    private val _matchResults = MutableStateFlow<Map<String, List<MatchResult>>>(emptyMap())
    val matchResults: StateFlow<Map<String, List<MatchResult>>> = _matchResults.asStateFlow()

    private val _matchProofs = MutableStateFlow<List<MatchProof>>(emptyList())
    val matchProofs: StateFlow<List<MatchProof>> = _matchProofs.asStateFlow()

    private val _walletBalance = MutableStateFlow(0.0)
    val walletBalance: StateFlow<Double> = _walletBalance.asStateFlow()

    private val _usableBalance = MutableStateFlow(0.0)
    val usableBalance: StateFlow<Double> = _usableBalance.asStateFlow()

    private val _bonusBalance = MutableStateFlow(0.0)
    val bonusBalance: StateFlow<Double> = _bonusBalance.asStateFlow()

    private val _referralBalance = MutableStateFlow(0.0)
    val referralBalance: StateFlow<Double> = _referralBalance.asStateFlow()

    private val _transactions = MutableStateFlow<List<WalletTransaction>>(emptyList())
    val transactions: StateFlow<List<WalletTransaction>> = _transactions.asStateFlow()

    private val _claimedPromoCodes = mutableSetOf<String>()
    private val _activePromos = MutableStateFlow<List<PromoCodeItem>>(emptyList())

    private val _systemConfig = MutableStateFlow(SystemConfig())
    val systemConfig: StateFlow<SystemConfig> = _systemConfig.asStateFlow()

    private val _notifications = MutableStateFlow<List<AppNotification>>(emptyList())
    val notifications: StateFlow<List<AppNotification>> = _notifications.asStateFlow()

    private val _referralConfig = MutableStateFlow(
        ReferralConfig(
            isEnabled = true,
            referralCodeFormat = "6-CHAR ALPHANUMERIC",
            directCommissionRate = 10.0,
            organizerBonusRate = 5.0,
            minimumQualificationAction = "Join 1st Paid Tournament",
            maximumCommissionPerUser = 500.0,
            campaignLimit = 100
        )
    )
    val referralConfig: StateFlow<ReferralConfig> = _referralConfig.asStateFlow()

    @androidx.annotation.VisibleForTesting
    fun setCurrentUserForTesting(user: UserProfile, usableBalance: Double = 0.0) {
        _currentUser.value = user
        _usableBalance.value = usableBalance
        _walletBalance.value = usableBalance
    }

    @androidx.annotation.VisibleForTesting
    fun setTournamentsForTesting(list: List<Tournament>) {
        _tournaments.value = list
    }

    private val _referralItems = MutableStateFlow<List<ReferralItem>>(emptyList())
    val referralItems: StateFlow<List<ReferralItem>> = _referralItems.asStateFlow()

    private val _referralRewards = MutableStateFlow<List<ReferralRewardHistoryItem>>(emptyList())
    val referralRewards: StateFlow<List<ReferralRewardHistoryItem>> = _referralRewards.asStateFlow()

    // Live Firestore listeners attached by attachLiveUserSync — tracked so they
    // can be detached on logout (previously they accumulated across logins).
    private val liveListeners = mutableListOf<ListenerRegistration>()
    private var liveSyncUid: String? = null

    // Public (non user-scoped) collection listeners attached by attachPublicSync.
    // Tracked so a re-attach after login, or logout, detaches the old ones: a
    // listener that failed pre-login with PERMISSION_DENIED never retries.
    private val publicListeners = mutableListOf<ListenerRegistration>()

    init {
        restorePersistedUserSession()
        attachPublicSync()
    }

    private fun mapToJsonObject(map: Map<String, Any?>): JSONObject {
        val obj = JSONObject()
        for ((k, v) in map) {
            when (v) {
                null -> obj.put(k, JSONObject.NULL)
                is Map<*, *> -> {
                    @Suppress("UNCHECKED_CAST")
                    obj.put(k, mapToJsonObject(v as Map<String, Any?>))
                }
                is List<*> -> {
                    val arr = org.json.JSONArray()
                    for (item in v) {
                        if (item is Map<*, *>) {
                            @Suppress("UNCHECKED_CAST")
                            arr.put(mapToJsonObject(item as Map<String, Any?>))
                        } else {
                            arr.put(item)
                        }
                    }
                    obj.put(k, arr)
                }
                else -> obj.put(k, v)
            }
        }
        return obj
    }

    private suspend fun currentIdToken(): String? = try {
        auth?.currentUser?.getIdToken(false)?.awaitTask()?.token
    } catch (_: Exception) {
        null
    }

    /**
     * Single-host POST used for the app wallet API. Returns null when the
     * engine is not configured/unreachable (caller falls back to legacy flow).
     */
    private suspend fun appServerPost(
        base: String,
        path: String,
        payload: Map<String, Any?>
    ): Pair<Int, JSONObject?> = withContext(Dispatchers.IO) {
        val cleanBase = base.trim().trimEnd('/')
        val schemeAllowed = cleanBase.startsWith("https://") ||
            (com.example.BuildConfig.DEBUG && cleanBase.startsWith("http://"))
        if (cleanBase.isBlank() || !schemeAllowed) return@withContext Pair(0, null)
        try {
            val conn = (URL("$cleanBase$path").openConnection() as HttpURLConnection).apply {
                requestMethod = "POST"
                connectTimeout = 5000
                readTimeout = 8000
                doOutput = true
                setRequestProperty("Content-Type", "application/json; charset=utf-8")
            }
            conn.outputStream.use { it.write(mapToJsonObject(payload).toString().toByteArray(Charsets.UTF_8)) }
            val stream = if (conn.responseCode in 200..299) conn.inputStream else conn.errorStream
            val body = stream?.bufferedReader()?.use { it.readText() }
            Pair(conn.responseCode, body?.let { runCatching { JSONObject(it) }.getOrNull() })
        } catch (_: Exception) {
            Pair(0, null)
        }
    }

    private fun serverBaseUrl(): String =
        _systemConfig.value.engineUrl.ifBlank { _systemConfig.value.youpiServerUrl }

    private fun saveSessionTokenToPrefs(
        uid: String,
        email: String
    ) {
        val prefs = context?.getSharedPreferences("arena_x_session", Context.MODE_PRIVATE) ?: return
        prefs.edit()
            .putString("saved_uid", uid)
            .putString("saved_email", email)
            .apply()
    }

    fun isBanActive(user: UserProfile, now: Long = System.currentTimeMillis()): Boolean =
        isBanActive(user.isBanned, user.bannedUntil, now)

    fun isBanActive(isBanned: Boolean, bannedUntil: Long, now: Long = System.currentTimeMillis()): Boolean =
        isBanned && (bannedUntil <= 0L || now < bannedUntil)

    fun isUserLoggedIn(): Boolean {
        if (auth != null) return auth.currentUser != null
        if (_currentUser.value != null) return true
        val prefs = context?.getSharedPreferences("arena_x_session", Context.MODE_PRIVATE)
        val savedUid = prefs?.getString("saved_uid", null)
        return !savedUid.isNullOrBlank()
    }

    // Restores cached session and syncs the user profile from Firestore
    private fun restorePersistedUserSession() {
        val prefs = context?.getSharedPreferences("arena_x_session", Context.MODE_PRIVATE)
        val fbUser = auth?.currentUser
        if (auth != null && fbUser == null) return
        val uid = fbUser?.uid ?: prefs?.getString("saved_uid", null) ?: return
        val email = fbUser?.email ?: prefs?.getString("saved_email", "") ?: ""
        val fallbackArenaUid = "AX${(uid.hashCode().toUInt() % 900000u + 100000u)}"

        _claimedPromoCodes.clear()

        if (_currentUser.value == null) {
            val defaultIgn = fbUser?.displayName?.ifBlank { null }
                ?: email.substringBefore("@").ifBlank { "Player" }
            val avatarVault = context?.getSharedPreferences("arena_x_avatar_vault", Context.MODE_PRIVATE)
            val offlineAvatar = avatarVault?.getString("avatar_$uid", null) ?: ""
            _currentUser.value = UserProfile(
                uid = uid,
                email = email,
                displayName = defaultIgn,
                ffUid = "",
                ign = defaultIgn,
                role = "PLAYER",
                matchesPlayed = 0,
                totalKills = 0,
                booyahCount = 0,
                isVerified = true,
                arenaUid = fallbackArenaUid,
                photoUrl = offlineAvatar
            )
        }

        scope.launch {
            try {
                try { fbUser?.reload()?.awaitTask() } catch (_: Exception) {}
                val userDoc = try {
                    firestore?.collection("users")?.document(uid)?.get()?.awaitTask()
                } catch (_: Exception) { null }
                val data = userDoc?.data
                if (data != null) {
                    val isBanned = data["isBanned"] as? Boolean == true
                    val bannedUntil = (data["bannedUntil"] as? Number)?.toLong() ?: 0L
                    val banReason = (data["banReason"] as? String) ?: "Account suspended by Admin."

                    val remotePromos = (data["claimedPromoCodes"] as? List<*>)?.mapNotNull { it as? String } ?: emptyList()
                    _claimedPromoCodes.clear()
                    _claimedPromoCodes.addAll(remotePromos.map { it.uppercase() })

                    val user = userProfileFromFirestoreMap(data) ?: UserProfile(
                        uid = uid,
                        email = email,
                        displayName = data["ign"] as? String ?: email.substringBefore("@"),
                        ffUid = data["ffUid"] as? String ?: "",
                        ign = data["ign"] as? String ?: email.substringBefore("@"),
                        role = data["role"] as? String ?: "PLAYER",
                        isVerified = data["isVerified"] as? Boolean ?: true,
                        arenaUid = data["arenaUid"] as? String ?: fallbackArenaUid
                    )
                    val cachedAvatar = prefs?.getString("local_avatar_$uid", null)
                    val finalPhotoUrl = if (user.photoUrl.isNotBlank()) user.photoUrl else (cachedAvatar ?: "")
                    val updatedUser = user.copy(
                        photoUrl = finalPhotoUrl,
                        isBanned = isBanned,
                        bannedUntil = bannedUntil,
                        banReason = banReason
                    )
                    _currentUser.value = updatedUser.copy(isBanned = isBanActive(updatedUser))
                    _usableBalance.value = (data["usableBalance"] as? Number)?.toDouble() ?: 0.0
                    _bonusBalance.value = (data["bonusBalance"] as? Number)?.toDouble() ?: 0.0
                    _referralBalance.value = (data["referralBalance"] as? Number)?.toDouble() ?: 0.0
                    _walletBalance.value = _usableBalance.value + _bonusBalance.value + _referralBalance.value

                    saveSessionTokenToPrefs(user.uid, user.email)
                }
                attachLiveUserSync(uid)
            } catch (e: Exception) {
                attachLiveUserSync(uid)
            }
        }
    }

    /**
     * Attaches the public (non user-scoped) Firestore snapshot listeners.
     *
     * The banners/promos/notifications rules require authentication. When the
     * listeners are attached before login they fail once with PERMISSION_DENIED
     * and Firestore never retries a terminated listener, so this is re-run
     * after every successful sign-in/sign-up (and from init for a restored
     * session). Detaching first guarantees listeners are never stacked twice.
     */
    private fun attachPublicSync() {
        val db = firestore ?: return
        detachPublicSync()
        try {
            // Tournaments sync
            _isTournamentsSyncing.value = true
            publicListeners.add(db.collection("tournaments").addSnapshotListener { snapshot, error ->
                _isTournamentsSyncing.value = false
                if (error != null) return@addSnapshotListener
                if (snapshot != null) {
                    val list = snapshot.documents.mapNotNull { doc ->
                        val data = doc.data ?: return@mapNotNull null
                        tournamentFromFirestoreMap(data)
                    }
                    _tournaments.value = list
                }
            })

            publicListeners.add(db.collection("banners").addSnapshotListener { snapshot, error ->
                if (error != null) return@addSnapshotListener
                if (snapshot != null) {
                    val list = snapshot.documents.mapNotNull { doc ->
                        val data = doc.data ?: return@mapNotNull null
                        val id = data["id"] as? String ?: doc.id
                        val title = data["title"] as? String ?: ""
                        val imageUrl = data["imageUrl"] as? String ?: ""
                        val actionRoute = data["actionRoute"] as? String ?: "tournaments"
                        if (imageUrl.isNotBlank()) HomeBanner(id, title, imageUrl, actionRoute) else null
                    }
                    _homeBanners.value = list
                }
            })

            publicListeners.add(db.collection("promos").addSnapshotListener { snapshot, error ->
                if (error != null) return@addSnapshotListener
                if (snapshot != null) {
                    val list = snapshot.documents.mapNotNull { doc ->
                        val data = doc.data ?: return@mapNotNull null
                        val code = (data["code"] as? String)?.trim()?.uppercase() ?: return@mapNotNull null
                        val bonus = (data["bonusAmount"] as? Number)?.toDouble() ?: (data["bonus"] as? Number)?.toDouble() ?: 0.0
                        val maxUses = (data["maxUses"] as? Number)?.toInt() ?: 100
                        val usedCount = (data["usedCount"] as? Number)?.toInt() ?: 0
                        val active = (data["active"] as? Boolean) ?: true
                        if (bonus > 0.0) {
                            PromoCodeItem(
                                id = data["id"] as? String ?: doc.id,
                                code = code,
                                bonusAmount = bonus,
                                maxUses = maxUses,
                                usedCount = usedCount,
                                active = active
                            )
                        } else null
                    }
                    _activePromos.value = list
                }
            })

            publicListeners.add(db.collection("match_results").addSnapshotListener { snapshot, error ->
                if (error != null) return@addSnapshotListener
                if (snapshot != null) {
                    val grouped = mutableMapOf<String, MutableList<MatchResult>>()
                    for (doc in snapshot.documents) {
                        val data = doc.data ?: continue
                        val tId = data["tournamentId"] as? String ?: doc.id
                        val rawList = (data["standings"] as? List<*>) ?: (data["results"] as? List<*>)
                        if (rawList != null) {
                            val parsed = rawList.mapNotNull { item ->
                                val m = item as? Map<*, *> ?: return@mapNotNull null
                                MatchResult(
                                    id = m["id"] as? String ?: UUID.randomUUID().toString().take(8),
                                    tournamentId = tId,
                                    ign = m["ign"] as? String ?: "Player",
                                    ffUid = m["ffUid"] as? String ?: "",
                                    teamName = m["teamName"] as? String,
                                    placement = (m["placement"] as? Number)?.toInt() ?: 1,
                                    kills = (m["kills"] as? Number)?.toInt() ?: 0,
                                    placementPoints = (m["placementPoints"] as? Number)?.toInt() ?: 0,
                                    killPoints = (m["killPoints"] as? Number)?.toInt() ?: 0,
                                    totalPoints = (m["totalPoints"] as? Number)?.toInt() ?: 0,
                                    isBooyah = (m["isBooyah"] as? Boolean) ?: ((m["placement"] as? Number)?.toInt() == 1),
                                    prizeWon = (m["prizeWon"] as? Number)?.toDouble() ?: 0.0
                                )
                            }.sortedBy { it.placement }
                            grouped[tId] = parsed.toMutableList()
                        } else {
                            val placement = (data["placement"] as? Number)?.toInt() ?: 1
                            val res = MatchResult(
                                id = data["id"] as? String ?: doc.id,
                                tournamentId = tId,
                                ign = data["ign"] as? String ?: "Player",
                                ffUid = data["ffUid"] as? String ?: "",
                                teamName = data["teamName"] as? String,
                                placement = placement,
                                kills = (data["kills"] as? Number)?.toInt() ?: 0,
                                placementPoints = (data["placementPoints"] as? Number)?.toInt() ?: 0,
                                killPoints = (data["killPoints"] as? Number)?.toInt() ?: 0,
                                totalPoints = (data["totalPoints"] as? Number)?.toInt() ?: 0,
                                isBooyah = (data["isBooyah"] as? Boolean) ?: (placement == 1),
                                prizeWon = (data["prizeWon"] as? Number)?.toDouble() ?: 0.0
                            )
                            grouped.getOrPut(tId) { mutableListOf() }.add(res)
                        }
                    }
                    _matchResults.value = grouped.mapValues { it.value.sortedBy { r -> r.placement } }
                }
            })

            publicListeners.add(db.collection("system_config").document("global").addSnapshotListener { doc, error ->
                if (error != null || doc == null || !doc.exists()) return@addSnapshotListener
                val data = doc.data ?: return@addSnapshotListener
                val safeConfigUpi = (data["upiId"] as? String)?.trim() ?: ""
                _systemConfig.value = SystemConfig(
                    minVersion = (data["minVersion"] as? String)?.ifBlank { null } ?: "1.0.0",
                    maintenance = (data["maintenance"] as? Boolean) ?: false,
                    supportHandle = (data["supportHandle"] as? String) ?: "@ArenaXSupport",
                    upiId = safeConfigUpi,
                    payeeName = (data["payeeName"] as? String)?.ifBlank { null } ?: "ArenaX Official Esports",
                    youpiEnabled = (data["youpiEnabled"] as? Boolean) ?: true,
                    youpiServerUrl = (data["youpiServerUrl"] as? String)?.trim()?.ifBlank { null } ?: "",
                    engineUrl = (data["engineUrl"] as? String)?.trim()?.ifBlank { null } ?: ""
                )
            })

            publicListeners.add(db.collection("referral_config").document("global").addSnapshotListener { doc, error ->
                if (error != null || doc == null || !doc.exists()) return@addSnapshotListener
                val data = doc.data ?: return@addSnapshotListener
                val updated = _referralConfig.value.copy(
                    isEnabled = (data["enabled"] as? Boolean) ?: (data["isEnabled"] as? Boolean) ?: true,
                    directCommissionRate = (data["directRate"] as? Number)?.toDouble()
                        ?: (data["directCommissionRate"] as? Number)?.toDouble() ?: 10.0,
                    organizerBonusRate = (data["organizerRate"] as? Number)?.toDouble()
                        ?: (data["organizerBonusRate"] as? Number)?.toDouble() ?: 5.0
                )
                _referralConfig.value = updated
            })

            // Only announcements dispatched after this device's first launch reach the UI:
            // a fresh install must never replay the whole broadcast history.
            val notificationCutoff = NotifGate.installTs(context)
            publicListeners.add(db.collection("notifications").addSnapshotListener { snapshot, error ->
                if (error != null || snapshot == null) return@addSnapshotListener
                val list = snapshot.documents.mapNotNull { doc ->
                    val data = doc.data ?: return@mapNotNull null
                    val dispatchedAt = (data["dispatchedAt"] as? Number)?.toLong() ?: 0L
                    if (dispatchedAt < notificationCutoff) return@mapNotNull null
                    val title = data["title"] as? String ?: return@mapNotNull null
                    val body = data["body"] as? String ?: return@mapNotNull null
                    AppNotification(
                        id = data["id"] as? String ?: doc.id,
                        title = title,
                        body = body,
                        target = data["target"] as? String ?: "ALL",
                        dispatchedAt = (data["dispatchedAt"] as? Number)?.toLong() ?: 0L
                    )
                }.sortedByDescending { it.dispatchedAt }
                _notifications.value = list
            })
        } catch (_: Exception) {}
    }

    private fun detachPublicSync() {
        for (listener in publicListeners) {
            try { listener.remove() } catch (_: Exception) {}
        }
        publicListeners.clear()
    }

    private fun persistWallet() {
        val user = _currentUser.value ?: return
        saveSessionTokenToPrefs(user.uid, user.email)
        scope.launch {
            try {
                val updateMap = mutableMapOf<String, Any?>(
                    "uid" to user.uid,
                    "email" to user.email,
                    "displayName" to user.displayName,
                    "ign" to user.ign,
                    "ffUid" to user.ffUid,
                    "role" to user.role,
                    "matchesPlayed" to user.matchesPlayed,
                    "totalKills" to user.totalKills,
                    "booyahCount" to user.booyahCount,
                    "isVerified" to user.isVerified,
                    "globalRank" to user.globalRank,
                    "indiaRank" to user.indiaRank,
                    "arenaRank" to user.arenaRank,
                    "rating" to user.rating,
                    "lastSyncAt" to System.currentTimeMillis()
                )
                if (user.arenaUid.isNotBlank()) {
                    updateMap["arenaUid"] = user.arenaUid
                }
                firestore?.collection("users")?.document(user.uid)?.set(updateMap, SetOptions.merge())
            } catch (e: Exception) {
            }
        }
    }

    /**
     * Creates an INITIATED ArenaPay deposit order and returns (orderId, upiIntentUri).
     * The merchant VPA is injected only into the launch URI and masked in Firestore records.
     */
    suspend fun initiateYouPiOrder(amount: Double, method: String): Pair<String, String> {
        val user = _currentUser.value
        val orderId = "AX${System.currentTimeMillis().toString().takeLast(8)}${(100..999).random()}"
        val config = _systemConfig.value
        val merchantVpa = config.upiId.trim()
        val payee = config.payeeName.ifBlank { "ArenaX Official Esports" }
        val safeAmt = String.format(java.util.Locale.US, "%.2f", amount)
        val upiUri = if (merchantVpa.isNotBlank() && merchantVpa.contains("@")) {
            "upi://pay?pa=${Uri.encode(merchantVpa)}&pn=${Uri.encode(payee)}&am=$safeAmt&cu=INR&tr=$orderId&tn=${Uri.encode("ArenaX Order $orderId")}"
        } else ""

        if (user != null) {
            val initDoc = mapOf(
                "id" to orderId,
                "orderId" to orderId,
                "gateway" to "ARENAPAY_UPI",
                "userId" to user.uid,
                "userEmail" to user.email,
                "userIgn" to user.ign,
                "userArenaUid" to user.arenaUid,
                "amount" to amount,
                "method" to method,
                "payeeVpa" to merchantVpa.ifBlank { "ARENAX_MERCHANT" },
                "payeeName" to payee,
                "status" to "INITIATED",
                "requestedAt" to System.currentTimeMillis()
            )
            try {
                firestore?.collection("deposits")?.document(orderId)?.set(initDoc, SetOptions.merge())?.awaitTask()
            } catch (_: Exception) {}
        }

        return Pair(orderId, upiUri)
    }

    /**
     * Live observer for the deposit order status.
     */
    fun observeYouPiOrder(orderId: String, onApproved: (Double) -> Unit): ListenerRegistration? {
        if (orderId.isBlank()) return null
        val db = firestore ?: return null

        return db.collection("deposits").document(orderId)
            .addSnapshotListener { snapshot, error ->
                if (error != null || snapshot == null || !snapshot.exists()) return@addSnapshotListener
                val status = (snapshot.getString("status") ?: "").uppercase()
                if (status == "APPROVED" || status == "PAID" || status == "SUCCESS") {
                    onApproved(snapshot.getDouble("amount") ?: 0.0)
                }
            }
    }

    /**
     * ArenaPay Direct UPI Multi-Gate Verification Engine:
     * Strictly verifies NPCI Status=SUCCESS callback + 10-12 digit numeric UTR + global UTR uniqueness
     * + order ownership & amount binding, then credits wallet balance immediately.
     */
    suspend fun completeAutomaticYouPiPayment(
        amount: Double,
        method: String,
        orderId: String,
        approvalRefNo: String,
        rawResponse: String
    ): Pair<Boolean, String> {
        val user = _currentUser.value ?: return Pair(false, "User not authenticated.")
        if (amount < 10.0) {
            return Pair(false, "Minimum deposit is ₹10.")
        }
        if (orderId.isBlank()) {
            return Pair(false, "Invalid payment order session. Please initiate payment again.")
        }

        val finalOrderId = orderId.trim()
        val cleanRef = approvalRefNo.trim()

        // Gate 1: Strict NPCI callback status check — must explicitly contain Status=SUCCESS
        // and must NOT contain Status=FAILURE or Status=SUBMITTED.
        val hasSuccessStatus = rawResponse.contains("Status=SUCCESS", ignoreCase = true) &&
            !rawResponse.contains("Status=FAILURE", ignoreCase = true) &&
            !rawResponse.contains("Status=SUBMITTED", ignoreCase = true)

        // Gate 2: Strict 10-to-12 digit numeric NPCI bank reference (UTR / RRN).
        // Rejects "AUTO_VERIFIED", empty strings, or non-numeric placeholders.
        val isStrictNumericUtr = cleanRef.length in 10..12 && cleanRef.all { it.isDigit() }
        if (!hasSuccessStatus || !isStrictNumericUtr) {
            return Pair(
                false,
                "Payment was not completed or verified by your UPI app. No amount was deducted or credited."
            )
        }

        val db = firestore ?: return Pair(false, "Database connection unavailable.")

        // Gate 3: Verify the order exists in Firestore, belongs to this user, and read authoritative amount
        // (global UTR uniqueness is enforced server-side by the trusted engine).
        var authoritativeAmount = amount
        try {
            val orderSnap = db.collection("deposits").document(finalOrderId).get().awaitTask()
            if (!orderSnap.exists()) {
                return Pair(false, "Payment order not found.")
            }
            val orderUser = orderSnap.getString("userId") ?: ""
            if (orderUser != user.uid) {
                return Pair(false, "Order ownership mismatch.")
            }
            val orderStatus = (orderSnap.getString("status") ?: "").uppercase()
            if (orderStatus == "APPROVED" || orderStatus == "SUCCESS") {
                return Pair(true, "Payment already verified and credited to your wallet!")
            }
            if (orderStatus != "INITIATED" && orderStatus != "PENDING") {
                return Pair(false, "This order is no longer active.")
            }
            authoritativeAmount = orderSnap.getDouble("amount") ?: amount
        } catch (_: Exception) {}

        // Step A: Try Rust Server API first if configured
        val token = currentIdToken()
        val baseUrl = serverBaseUrl()
        if (token != null && baseUrl.isNotBlank()) {
            val (code, body) = appServerPost(
                baseUrl, "/api/app/wallet/credit-deposit",
                mapOf(
                    "idToken" to token,
                    "order_id" to finalOrderId,
                    "utr" to cleanRef,
                    "amount" to authoritativeAmount,
                    "rawUpiResponse" to rawResponse.take(400)
                )
            )
            if (code in 200..299 && body != null && body.optBoolean("success")) {
                val isPending = body.optBoolean("pending", false)
                if (!isPending) {
                    val credited = body.optDouble("credited", authoritativeAmount)
                    val usable = body.optDouble("usableBalance", _usableBalance.value + credited)
                    _usableBalance.value = usable
                    _walletBalance.value = usable + _bonusBalance.value + _referralBalance.value
                    val successTx = WalletTransaction(
                        id = "tx_dep_$finalOrderId",
                        title = "ArenaPay Instant UPI ($method)",
                        type = TransactionType.DEPOSIT,
                        amount = credited,
                        isCredit = true,
                        timestamp = "Just Now",
                        status = TransactionStatus.SUCCESS,
                        referenceId = cleanRef
                    )
                    _transactions.value = listOf(successTx) + _transactions.value.filterNot { it.id == successTx.id }
                    return Pair(true, "₹${credited.toInt()} added to your wallet instantly!")
                }
            }
        }

        // Step B: No trusted engine is configured. Record the bank reference for
        // manual review. The client deliberately never credits its own wallet:
        // every balance change is written by the trusted engine, so a forged
        // "Status=SUCCESS" bundle can no longer mint money.
        return try {
            if (cleanRef.isNotBlank()) {
                db.collection("deposits").document(finalOrderId)
                    .update("status", "PENDING", "utr", cleanRef)
                    .awaitTask()
            }
            Pair(
                true,
                "Payment submitted for verification. Your wallet is credited once the bank reference is confirmed."
            )
        } catch (e: Exception) {
            Pair(false, "Payment verification error: ${e.localizedMessage ?: "Please contact support with UTR $cleanRef"}")
        }
    }

    suspend fun withdrawCash(amount: Double, destination: String, isUpi: Boolean): Pair<Boolean, String> {
        val user = _currentUser.value ?: return Pair(false, "User not authenticated.")
        if (!SecurityProtectionEngine.validateTransactionAmount(amount) || amount < 50.0) {
            return Pair(false, "Minimum withdrawal is ₹50.")
        }
        if (_usableBalance.value < amount) {
            return Pair(false, "Insufficient usable balance.")
        }

        // SERVER-AUTHORITATIVE PATH: the engine validates balance and deducts atomically.
        val token = currentIdToken()
        if (token != null) {
            val (code, body) = appServerPost(
                serverBaseUrl(), "/api/app/wallet/withdraw",
                mapOf(
                    "idToken" to token,
                    "amount" to amount,
                    "destination" to destination,
                    "is_upi" to isUpi
                )
            )
            if (code != 0 && body != null) {
                return if (code in 200..299 && body.optBoolean("success")) {
                    val remaining = body.optDouble("usableBalance", _usableBalance.value - amount)
                    _usableBalance.value = remaining
                    _walletBalance.value = remaining + _bonusBalance.value + _referralBalance.value
                    val pendingTx = WalletTransaction(
                        id = "tx_wd_${body.optString("withdrawalId", UUID.randomUUID().toString().take(8))}",
                        title = if (isUpi) "UPI Payout ($destination)" else "Bank Transfer ($destination)",
                        type = TransactionType.WITHDRAWAL,
                        amount = amount,
                        isCredit = false,
                        timestamp = "Just Now",
                        status = TransactionStatus.PENDING,
                        referenceId = body.optString("withdrawalId", "")
                    )
                    _transactions.value = listOf(pendingTx) + _transactions.value
                    Pair(true, body.optString("message", "Withdrawal request submitted."))
                } else {
                    Pair(false, body.optString("error", "Withdrawal failed."))
                }
            }
        }

        return Pair(false, "Withdrawals are temporarily unavailable. Please check your internet connection and try again.")
    }

    suspend fun redeemPromoCode(code: String): Pair<Boolean, String> {
        val user = _currentUser.value ?: return Pair(false, "Please login first.")
        val cleanCode = code.trim().uppercase()
        if (cleanCode.isEmpty()) {
            return Pair(false, "Enter a promo code.")
        }
        if (_claimedPromoCodes.contains(cleanCode)) {
            return Pair(false, "Code already redeemed on this account.")
        }

        // SERVER-AUTHORITATIVE PATH: engine validates usage limits and credits atomically.
        val token = currentIdToken()
        if (token != null) {
            val (code2, body) = appServerPost(
                serverBaseUrl(), "/api/app/wallet/redeem-promo",
                mapOf("idToken" to token, "code" to cleanCode)
            )
            if (code2 != 0 && body != null) {
                return if (code2 in 200..299 && body.optBoolean("success")) {
                    val bonus = body.optDouble("bonus", 0.0)
                    _claimedPromoCodes.add(cleanCode)
                    _bonusBalance.value = body.optDouble("bonusBalance", _bonusBalance.value + bonus)
                    _walletBalance.value = body.optDouble("walletBalance", _walletBalance.value + bonus)
                    val newTx = WalletTransaction(
                        id = "tx_${UUID.randomUUID().toString().take(12)}",
                        title = "Promo Code ($cleanCode)",
                        type = TransactionType.BONUS,
                        amount = bonus,
                        isCredit = true,
                        timestamp = "Just Now",
                        status = TransactionStatus.SUCCESS,
                        referenceId = cleanCode
                    )
                    _transactions.value = listOf(newTx) + _transactions.value
                    Pair(true, body.optString("message", "₹${bonus.toInt()} bonus added!"))
                } else {
                    Pair(false, body.optString("error", "Promo redemption failed."))
                }
            }
        }
        return Pair(false, "Promo redemption is temporarily unavailable. Please check your internet connection.")
    }

    fun getTournament(id: String): Tournament? {
        return _tournaments.value.find { it.id == id }
    }

    fun getUserRegistration(tournamentId: String): Registration? {
        val user = _currentUser.value ?: return null
        return _registrations.value.find { it.tournamentId == tournamentId && it.userId == user.uid }
    }

    suspend fun registerForTournament(
        tournamentId: String,
        ign: String,
        ffUid: String,
        teamName: String? = null,
        teammates: List<Pair<String, String>> = emptyList(),
        saveFfUid: Boolean = false
    ): RegistrationResult {
        val user = _currentUser.value ?: return RegistrationResult.InvalidData("Please login to register.")
        val tournament = getTournament(tournamentId) ?: return RegistrationResult.InvalidData("Tournament not found.")

        val cleanIgn = ign.trim()
        val cleanUid = ffUid.trim()

        if (cleanIgn.isEmpty()) {
            return RegistrationResult.InvalidData("Free Fire IGN is required.")
        }
        if (cleanUid.isEmpty() || !cleanUid.all { it.isDigit() }) {
            return RegistrationResult.InvalidData("Valid numeric Free Fire UID is required.")
        }
        if (cleanUid.length < 7) {
            return RegistrationResult.InvalidData("Free Fire UID must be at least 7 digits.")
        }

        // Auto-save player's Free Fire identity if requested
        if (saveFfUid && (user.ffUid != cleanUid || user.ign != cleanIgn)) {
            val updatedUser = user.copy(ffUid = cleanUid, ign = cleanIgn)
            _currentUser.value = updatedUser
            persistWallet()
        }

        if (tournament.status == TournamentStatus.SUSPENDED ||
            tournament.status == TournamentStatus.CANCELLED ||
            tournament.status == TournamentStatus.VERIFYING ||
            tournament.status == TournamentStatus.COMPLETED
        ) {
            return RegistrationResult.InvalidData("This room is no longer accepting registrations.")
        }

        if (tournament.slotsFilled >= tournament.slotsTotal) {
            return RegistrationResult.SlotsFull(tournament.title)
        }

        val existing = getUserRegistration(tournamentId)
        if (existing != null) {
            return RegistrationResult.AlreadyRegistered(existing.slotNumber)
        }

        // SERVER-AUTHORITATIVE PATH: fee deduction, slot assignment and lobby
        // auto-close happen in ONE atomic server commit. If the engine is
        // unreachable, fail closed instead of writing registrations locally.
        val token = currentIdToken()
        if (token != null) {
            val (code, body) = appServerPost(
                serverBaseUrl(), "/api/app/wallet/join",
                mapOf(
                    "idToken" to token,
                    "tournament_id" to tournamentId,
                    "ign" to cleanIgn,
                    "ff_uid" to cleanUid,
                    "team_name" to teamName,
                    "teammates" to teammates.map { mapOf("ign" to it.first, "uid" to it.second) }
                )
            )
            if (code != 0 && body != null) {
                if (code in 200..299 && body.optBoolean("success")) {
                    val regObj = body.optJSONObject("registration")
                    val slot = regObj?.optInt("slotNumber", tournament.slotsFilled + 1)
                        ?: (tournament.slotsFilled + 1)
                    val serverUsable = body.optDouble("usableBalance", _usableBalance.value)
                    val entryFee = tournament.entryFeeDouble
                    if (entryFee > 0) {
                        _usableBalance.value = serverUsable
                        _walletBalance.value = serverUsable + _bonusBalance.value + _referralBalance.value
                    }
                    val reg = Registration(
                        id = regObj?.optString("id", "reg_${UUID.randomUUID().toString().take(8)}") ?: "reg_${UUID.randomUUID().toString().take(8)}",
                        tournamentId = tournamentId,
                        userId = user.uid,
                        ign = cleanIgn,
                        ffUid = cleanUid,
                        teamName = teamName?.trim()?.ifEmpty { null },
                        teammates = teammates,
                        slotNumber = slot,
                        registeredAt = "Just now",
                        arenaUid = user.arenaUid,
                        refunded = false
                    )
                    _registrations.value = listOf(reg) + _registrations.value
                    val newFilled = body.optInt("slotsFilled", tournament.slotsFilled + 1)
                    _tournaments.value = _tournaments.value.map {
                        if (it.id == tournamentId) {
                            it.copy(
                                slotsFilled = newFilled,
                                status = if (newFilled >= it.slotsTotal) TournamentStatus.REGISTRATION_CLOSED else it.status
                            )
                        } else it
                    }
                    return RegistrationResult.Success(reg, _usableBalance.value)
                }
                val err = body.optString("error", "Registration failed.")
                val entryFee = tournament.entryFeeDouble
                return when {
                    err.contains("full", ignoreCase = true) -> RegistrationResult.SlotsFull(tournament.title)
                    err.contains("already registered", ignoreCase = true) -> RegistrationResult.AlreadyRegistered(0)
                    err.contains("Insufficient", ignoreCase = true) ->
                        RegistrationResult.InsufficientBalance(entryFee, _usableBalance.value, entryFee - _usableBalance.value)
                    else -> RegistrationResult.InvalidData(err)
                }
            }
        }

        return RegistrationResult.InvalidData("Registration is temporarily unavailable. Please check your internet connection and try again.")
    }

    fun updateProfile(ign: String, ffUid: String) {
        val current = _currentUser.value ?: return
        val cleanIgn = ign.trim()
        val cleanUid = ffUid.trim()
        _currentUser.value = current.copy(ign = cleanIgn, ffUid = cleanUid)
        persistWallet()
    }

    fun saveFreeFireGameIdentity(ign: String, ffUid: String) {
        updateProfile(ign, ffUid)
    }

    private fun attachLiveUserSync(uid: String) {
        val db = firestore ?: return
        // Deduplicate: never attach a second set of listeners for the same user.
        if (liveSyncUid == uid && liveListeners.isNotEmpty()) return
        detachLiveUserSync()
        try {
            val userListener = db.collection("users").document(uid).addSnapshotListener { snapshot, error ->
                if (error != null) return@addSnapshotListener
                val data = snapshot?.data ?: return@addSnapshotListener

                // Ban Enforcement from Admin Panel (Supports Timed Bans with Live Countdown)
                val isBanned = data["isBanned"] as? Boolean == true
                val bannedUntil = (data["bannedUntil"] as? Number)?.toLong() ?: 0L
                val banReason = (data["banReason"] as? String) ?: "Account suspended by Admin."
                val curBeforeBan = _currentUser.value
                val banProbe = (curBeforeBan ?: UserProfile(
                    uid = uid,
                    email = "",
                    displayName = "Player",
                    ffUid = "",
                    ign = "Player"
                )).copy(
                    isBanned = isBanned,
                    bannedUntil = bannedUntil,
                    banReason = banReason
                )
                if (isBanActive(banProbe)) {
                    _currentUser.value = curBeforeBan?.copy(
                        isBanned = true,
                        bannedUntil = bannedUntil,
                        banReason = banReason
                    )
                } else if (isBanned) {
                    // Ban period has expired, auto-lift local ban
                    _currentUser.value = curBeforeBan?.copy(isBanned = false, bannedUntil = 0L)
                }

                val remotePromos = (data["claimedPromoCodes"] as? List<*>)?.mapNotNull { it as? String } ?: emptyList()
                _claimedPromoCodes.addAll(remotePromos.map { it.uppercase() })

                val usable = (data["usableBalance"] as? Number)?.toDouble() ?: _usableBalance.value
                val bonus = (data["bonusBalance"] as? Number)?.toDouble() ?: _bonusBalance.value
                val referral = (data["referralBalance"] as? Number)?.toDouble() ?: _referralBalance.value
                val isVerified = (data["isVerified"] as? Boolean) ?: true
                val role = (data["role"] as? String) ?: (_currentUser.value?.role ?: "PLAYER")

                _usableBalance.value = usable
                _bonusBalance.value = bonus
                _referralBalance.value = referral
                _walletBalance.value = usable + bonus + referral

                val cur = _currentUser.value
                if (cur != null) {
                    val updatedUser = cur.copy(
                        role = role,
                        isVerified = isVerified,
                        ign = (data["ign"] as? String)?.ifBlank { null } ?: cur.ign,
                        ffUid = (data["ffUid"] as? String)?.ifBlank { null } ?: cur.ffUid,
                        arenaUid = (data["arenaUid"] as? String)?.ifBlank { null } ?: cur.arenaUid,
                        matchesPlayed = (data["matchesPlayed"] as? Number)?.toInt() ?: cur.matchesPlayed,
                        totalKills = (data["totalKills"] as? Number)?.toInt() ?: cur.totalKills,
                        booyahCount = (data["booyahCount"] as? Number)?.toInt() ?: cur.booyahCount,
                        photoUrl = (data["photoUrl"] as? String)?.ifBlank { null } ?: cur.photoUrl
                    )
                    _currentUser.value = updatedUser
                    saveSessionTokenToPrefs(updatedUser.uid, updatedUser.email)
                }
            }

            // Live sync user's personal transactions scoped strictly by userId
            val txListener = db.collection("transactions")
                .whereEqualTo("userId", uid)
                .addSnapshotListener { snapshot, error ->
                    if (error != null) return@addSnapshotListener
                    if (snapshot != null) {
                        val list = snapshot.documents.mapNotNull { doc ->
                            val data = doc.data ?: return@mapNotNull null
                            walletTransactionFromFirestoreMap(data)
                        }
                        _transactions.value = list
                    }
                }

            // Live sync user's referrals from Firestore
            val refListener = db.collection("referrals")
                .whereEqualTo("referrerId", uid)
                .addSnapshotListener { snapshot, error ->
                    if (error != null || snapshot == null) return@addSnapshotListener
                    val items = snapshot.documents.mapNotNull { doc ->
                        val d = doc.data ?: return@mapNotNull null
                        val statusStr = (d["status"] as? String ?: "PENDING").uppercase()
                        val parsedStatus = try {
                            ReferralStatus.valueOf(statusStr)
                        } catch (_: Exception) {
                            ReferralStatus.PENDING
                        }
                        ReferralItem(
                            id = d["id"] as? String ?: doc.id,
                            referrerId = d["referrerId"] as? String ?: uid,
                            referredUserId = d["referredUserId"] as? String ?: "",
                            referredUsername = d["referredUsername"] as? String ?: "Player",
                            joinDate = d["joinDate"] as? String ?: "Recent",
                            status = parsedStatus,
                            qualifyingAction = d["qualifyingAction"] as? String ?: "Awaiting First Deposit",
                            depositAmount = (d["depositAmount"] as? Number)?.toDouble() ?: 0.0,
                            commissionEarned = (d["commissionEarned"] as? Number)?.toDouble() ?: 0.0,
                            rewardAmount = (d["rewardAmount"] as? Number)?.toDouble() ?: 0.0,
                            updatedAt = d["updatedAt"] as? String ?: "Recent"
                        )
                    }
                    _referralItems.value = items
                    _referralRewards.value = items
                        .filter { it.commissionEarned > 0.0 || it.rewardAmount > 0.0 }
                        .map { item ->
                            ReferralRewardHistoryItem(
                                id = "rew_${item.id}",
                                rewardType = "Direct Referral Commission",
                                date = item.updatedAt.ifBlank { item.joinDate },
                                status = RewardStatus.PAID,
                                amount = if (item.commissionEarned > 0.0) item.commissionEarned else item.rewardAmount,
                                referenceUser = item.referredUsername
                            )
                        }
                }

            // Live sync user's own registrations only (per-user filtered)
            val regListener = db.collection("registrations")
                .whereEqualTo("userId", uid)
                .addSnapshotListener { snapshot, error ->
                    if (error != null || snapshot == null) return@addSnapshotListener
                    val list = snapshot.documents.mapNotNull { doc ->
                        val data = doc.data ?: return@mapNotNull null
                        registrationFromFirestoreMap(data)
                    }
                    if (list.isNotEmpty()) {
                        _registrations.value = list
                    }
                }

            liveListeners.addAll(listOf(userListener, txListener, refListener, regListener))
            liveSyncUid = uid
        } catch (e: Exception) {}
    }

    private fun detachLiveUserSync() {
        for (listener in liveListeners) {
            try { listener.remove() } catch (_: Exception) {}
        }
        liveListeners.clear()
        liveSyncUid = null
    }

    /**
     * Generates a cryptographically secure, unique Arena X Platform UID.
     * Format: Prefix "AX" + Numbers + Uppercase Letters (e.g. "AX9K4B2M", "AX7D84Q1").
     * Performs a strict collision check against Firestore & local cache before returning.
     */
    suspend fun generateVerifiedUniqueArenaUid(): String {
        val secureRandom = java.security.SecureRandom()
        val digits = "23456789"
        val letters = "ABCDEFGHJKLMNPQRSTUVWXYZ"

        var attempts = 0
        while (attempts < 50) {
            attempts++
            val partDigits = (1..3).map { digits[secureRandom.nextInt(digits.length)] }.joinToString("")
            val partLetters = (1..3).map { letters[secureRandom.nextInt(letters.length)] }.joinToString("")
            val combined = (partDigits + partLetters).toList().shuffled(java.util.Random(secureRandom.nextLong())).joinToString("")
            val candidateUid = "AX$combined"

            val existsInLocal = _allUsers.value.any { it.arenaUid.equals(candidateUid, ignoreCase = true) }
            if (existsInLocal) continue

            val existsInFirestore = try {
                val query = firestore?.collection("users")
                    ?.whereEqualTo("arenaUid", candidateUid)
                    ?.limit(1)
                    ?.get()
                    ?.awaitTask()
                query != null && !query.isEmpty
            } catch (e: Exception) {
                false
            }

            if (!existsInFirestore) {
                return candidateUid
            }
        }

        val fallbackPart = System.currentTimeMillis().toString(36).uppercase().takeLast(6)
        return "AX$fallbackPart"
    }

    suspend fun registerDirectAndLogin(
        email: String,
        password: String,
        referralCode: String = ""
    ): Pair<Boolean, String?> {
        val cleanEmail = email.trim().lowercase()
        val cleanPassword = password.trim()

        if (cleanEmail.isEmpty()) {
            return Pair(false, "Please enter your email address.")
        }
        if (!cleanEmail.contains("@") || !cleanEmail.contains(".")) {
            return Pair(false, "Please enter a valid email address.")
        }
        if (cleanPassword.length < 6) {
            return Pair(false, "Password must be at least 6 characters.")
        }

        val targetRole = "PLAYER"
        var uid = "user_${cleanEmail.hashCode().toUInt()}"

        if (auth != null) {
            try {
                val authResult = auth.createUserWithEmailAndPassword(cleanEmail, cleanPassword).awaitTask()
                uid = authResult.user?.uid ?: uid
            } catch (e: Exception) {
                val msg = e.message ?: ""
                val isCollision = e is com.google.firebase.auth.FirebaseAuthUserCollisionException ||
                    msg.contains("already in use", ignoreCase = true) ||
                    msg.contains("email-already-in-use", ignoreCase = true) ||
                    msg.contains("already exists", ignoreCase = true)
                if (isCollision) {
                    try {
                        val signInRes = auth.signInWithEmailAndPassword(cleanEmail, cleanPassword).awaitTask()
                        val existingFbUser = signInRes.user
                        if (existingFbUser != null) {
                            uid = existingFbUser.uid
                        } else {
                            return Pair(false, "Email already registered. Please switch to Sign In.")
                        }
                    } catch (_: Exception) {
                        return Pair(false, "Email already registered. Please switch to Sign In.")
                    }
                } else if (msg.contains("weak-password", ignoreCase = true)) {
                    return Pair(false, "Password must be at least 6 characters.")
                } else {
                    // Fail closed: a network/unknown auth error must never leave
                    // the app in a "signed up" state without a Firebase account.
                    return Pair(false, msg.ifBlank { "Could not create account. Please check your internet connection and try again." })
                }
            }
        }

        // Duplicate accounts are rejected by Firebase Auth itself (collision is
        // handled above); no users-by-email lookup: the rules deny reading
        // other users' documents.

        val uniqueArenaUid = generateVerifiedUniqueArenaUid()
        val rawName = cleanEmail.substringBefore("@").replace(Regex("[^a-zA-Z0-9_]"), "_").uppercase()
        val finalIgn = "ARENA_$rawName"
        val finalUid = ""

        // Strict Zero Free Money Policy:
        // New accounts and referral signups receive ₹0.00 direct rupees.
        val cleanRefCode = referralCode.trim().uppercase()
        if (cleanRefCode.isNotBlank() && _referralConfig.value.isEnabled) {
            val deviceFingerprint = context?.let { DeviceFingerprintHelper.getPermanentDeviceFingerprint(it) } ?: "HW_${uid}"
            val alreadyClaimed = DeviceFingerprintHelper.isDeviceReferralAlreadyClaimed(firestore, deviceFingerprint)
            if (!alreadyClaimed) {
                DeviceFingerprintHelper.recordDeviceReferralClaim(firestore, deviceFingerprint, uid, cleanEmail, cleanRefCode)
            }
        }

        val user = UserProfile(
            uid = uid,
            email = cleanEmail,
            displayName = finalIgn,
            ffUid = finalUid,
            ign = finalIgn,
            role = targetRole,
            matchesPlayed = 0,
            totalKills = 0,
            booyahCount = 0,
            isVerified = true,
            globalRank = 0,
            indiaRank = 0,
            arenaRank = "Bronze I",
            rating = 5.0,
            arenaUid = uniqueArenaUid
        )

        _claimedPromoCodes.clear()
        _currentUser.value = user
        _usableBalance.value = 0.0
        _bonusBalance.value = 0.0
        _referralBalance.value = 0.0
        _walletBalance.value = 0.0
        _transactions.value = emptyList()

        saveSessionTokenToPrefs(user.uid, user.email)

        val fullUserMap = user.toFirestoreMap() + mapOf(
            "usableBalance" to 0.0,
            "bonusBalance" to 0.0,
            "referralBalance" to 0.0,
            "walletBalance" to 0.0,
            "claimedPromoCodes" to emptyList<String>(),
            "isBanned" to false,
            "referredByCode" to cleanRefCode,
            "createdAt" to System.currentTimeMillis(),
            "lastSyncAt" to System.currentTimeMillis()
        )

        try {
            firestore?.collection("users")?.document(uid)?.set(fullUserMap, SetOptions.merge())?.awaitTask()
        } catch (_: Exception) {}

        // Referral rows are created and credited by the trusted engine from the
        // referredByCode stored on the user document; the client never writes them.
        attachPublicSync()
        attachLiveUserSync(uid)
        return Pair(true, null)
    }

    suspend fun signInWithEmail(email: String, password: String): Pair<Boolean, String?> {
        val cleanEmail = email.trim().lowercase()
        val cleanPassword = password.trim()

        if (cleanEmail.isEmpty()) {
            return Pair(false, "Please enter your email address.")
        }
        if (!cleanEmail.contains("@") || !cleanEmail.contains(".")) {
            return Pair(false, "Please enter a valid email address.")
        }
        if (cleanPassword.isEmpty()) {
            return Pair(false, "Please enter your password.")
        }


        var firebaseAuthSucceeded = false
        var resolvedUid: String? = null
        var firebaseWrongPassword = false

        if (auth != null) {
            try {
                val authResult = auth.signInWithEmailAndPassword(cleanEmail, cleanPassword).awaitTask()
                firebaseAuthSucceeded = true
                resolvedUid = authResult.user?.uid
            } catch (e: Exception) {
                val msg = e.message ?: ""
                if (
                    e is com.google.firebase.auth.FirebaseAuthInvalidCredentialsException ||
                    msg.contains("wrong-password", ignoreCase = true) ||
                    msg.contains("password is invalid", ignoreCase = true) ||
                    msg.contains("credential is incorrect", ignoreCase = true) ||
                    msg.contains("INVALID_LOGIN_CREDENTIALS", ignoreCase = true)
                ) {
                    firebaseWrongPassword = true
                }
            }
        }

        var userData: Map<String, Any?>? = null

        if (resolvedUid != null) {
            try {
                val doc = firestore?.collection("users")?.document(resolvedUid!!)?.get()?.awaitTask()
                if (doc != null && doc.exists()) {
                    userData = doc.data
                }
            } catch (_: Exception) {}
        }

        if (userData == null && firebaseAuthSucceeded) {
            val fbUser = auth?.currentUser
            if (fbUser != null) {
                try { fbUser.reload().awaitTask() } catch (_: Exception) {}
                val rawName = cleanEmail.substringBefore("@").replace(Regex("[^a-zA-Z0-9_]"), "_").uppercase()
                val ign = fbUser.displayName?.ifBlank { null } ?: "ARENA_$rawName"
                val arenaUid = "AX${(fbUser.uid.hashCode().toUInt() % 900000u + 100000u)}"
                userData = mapOf(
                    "uid" to fbUser.uid,
                    "email" to cleanEmail,
                    "displayName" to ign,
                    "ign" to ign,
                    "ffUid" to "",
                    "role" to "PLAYER",
                    "arenaUid" to arenaUid,
                    "usableBalance" to 0.0,
                    "bonusBalance" to 0.0,
                    "referralBalance" to 0.0,
                    "walletBalance" to 0.0
                )
            }
        }

        if (userData == null && resolvedUid != null) {
            try {
                val doc = firestore?.collection("users")?.document(resolvedUid!!)?.get()?.awaitTask()
                if (doc != null && doc.exists()) {
                    userData = doc.data
                }
            } catch (_: Exception) {}
        }

        if (userData == null && !firebaseAuthSucceeded) {
            return if (firebaseWrongPassword) {
                Pair(false, "Incorrect password or account not found. Please check your credentials.")
            } else {
                Pair(false, "Account not found. Please create an account first.")
            }
        }

        val uid = resolvedUid ?: "user_${cleanEmail.hashCode().toUInt()}"
        val data = userData ?: emptyMap()

        // A timed ban that has already expired must NOT block login.
        if (isBanActive(data["isBanned"] as? Boolean == true, (data["bannedUntil"] as? Number)?.toLong() ?: 0L)) {
            return Pair(false, "Your account has been suspended by Admin.")
        }

        // No offline sign-in fallback: fail closed.
        if (!firebaseAuthSucceeded) {
            return Pair(false, "Secure sign-in unavailable right now. Please check your internet connection and try again.")
        }

        val usable = (data["usableBalance"] as? Number)?.toDouble() ?: 0.0
        val bonus = (data["bonusBalance"] as? Number)?.toDouble() ?: 0.0
        val referral = (data["referralBalance"] as? Number)?.toDouble() ?: 0.0
        val isVerified = (data["isVerified"] as? Boolean) ?: true
        val matchesPlayed = (data["matchesPlayed"] as? Number)?.toInt() ?: 0
        val totalKills = (data["totalKills"] as? Number)?.toInt() ?: 0
        val booyahCount = (data["booyahCount"] as? Number)?.toInt() ?: 0
        val globalRank = (data["globalRank"] as? Number)?.toInt() ?: 0
        val indiaRank = (data["indiaRank"] as? Number)?.toInt() ?: 0
        val arenaRank = (data["arenaRank"] as? String) ?: "Bronze I"
        val rating = (data["rating"] as? Number)?.toDouble() ?: 5.0
        val targetRole = (data["role"] as? String) ?: "PLAYER"

        val remotePromos = (data["claimedPromoCodes"] as? List<*>)?.mapNotNull { it as? String } ?: emptyList()
        _claimedPromoCodes.clear()
        _claimedPromoCodes.addAll(remotePromos.map { it.uppercase() })

        val rawName = cleanEmail.substringBefore("@").replace(Regex("[^a-zA-Z0-9_]"), "_").uppercase()
        val finalIgn = (data["ign"] as? String)?.ifBlank { null } ?: ("ARENA_$rawName")
        val finalUid = (data["ffUid"] as? String) ?: ""
        var arenaUid = (data["arenaUid"] as? String)?.ifBlank { null }
        if (arenaUid == null) {
            arenaUid = generateVerifiedUniqueArenaUid()
        }

        val user = UserProfile(
            uid = uid,
            email = cleanEmail,
            displayName = finalIgn,
            ffUid = finalUid,
            ign = finalIgn,
            role = targetRole,
            matchesPlayed = matchesPlayed,
            totalKills = totalKills,
            booyahCount = booyahCount,
            isVerified = isVerified,
            globalRank = globalRank,
            indiaRank = indiaRank,
            arenaRank = arenaRank,
            rating = rating,
            arenaUid = arenaUid
        )

        _currentUser.value = user
        _usableBalance.value = usable
        _bonusBalance.value = bonus
        _referralBalance.value = referral
        _walletBalance.value = usable + bonus + referral

        saveSessionTokenToPrefs(user.uid, user.email)

        val syncMap = mapOf(
            "uid" to uid,
            "email" to cleanEmail,
            "ign" to finalIgn,
            "displayName" to finalIgn,
            "arenaUid" to arenaUid,
            "usableBalance" to usable,
            "bonusBalance" to bonus,
            "referralBalance" to referral,
            "walletBalance" to (usable + bonus + referral),
            "lastSyncAt" to System.currentTimeMillis()
        )

        scope.launch {
            try {
                firestore?.collection("users")?.document(uid)?.set(syncMap, SetOptions.merge())
            } catch (_: Exception) {}
        }

        attachPublicSync()
        attachLiveUserSync(uid)
        return Pair(true, null)
    }

    fun logout() {
        try {
            auth?.signOut()
        } catch (_: Exception) {}
        detachPublicSync()
        detachLiveUserSync()
        _currentUser.value = null
        _usableBalance.value = 0.0
        _bonusBalance.value = 0.0
        _referralBalance.value = 0.0
        _walletBalance.value = 0.0
        _transactions.value = emptyList()
        _claimedPromoCodes.clear()
        val prefs = context?.getSharedPreferences("arena_x_session", Context.MODE_PRIVATE)
        prefs?.edit()?.clear()?.apply()
    }

    suspend fun updateProfileAvatar(photoUrlOrBase64: String): Pair<Boolean, String> {
        val user = _currentUser.value ?: return Pair(false, "User not authenticated.")
        val uid = user.uid
        val updatedUser = user.copy(photoUrl = photoUrlOrBase64)
        _currentUser.value = updatedUser

        try {
            val avatarVault = context?.getSharedPreferences("arena_x_avatar_vault", Context.MODE_PRIVATE)
            avatarVault?.edit()?.putString("avatar_$uid", photoUrlOrBase64)?.apply()

            if (photoUrlOrBase64.startsWith("data:image")) {
                val pureBase64 = photoUrlOrBase64.substringAfter("base64,")
                val decodedBytes = android.util.Base64.decode(pureBase64, android.util.Base64.DEFAULT)
                context?.let { ctx ->
                    val avatarDir = java.io.File(ctx.filesDir, "avatars").apply { mkdirs() }
                    java.io.File(avatarDir, "current_avatar.jpg").writeBytes(decodedBytes)
                    java.io.File(avatarDir, "avatar_$uid.jpg").writeBytes(decodedBytes)
                }
            }
        } catch (_: Exception) {}

        return try {
            firestore?.collection("users")?.document(uid)?.update("photoUrl", photoUrlOrBase64)?.awaitTask()
            Pair(true, "Profile avatar updated successfully!")
        } catch (e: Exception) {
            Pair(false, e.localizedMessage ?: "Failed to upload avatar to cloud.")
        }
    }

    suspend fun sendPasswordReset(email: String): Pair<Boolean, String> {
        val cleanEmail = email.trim()
        if (cleanEmail.isBlank() || !cleanEmail.contains("@") || !cleanEmail.contains(".")) {
            return Pair(false, "Please enter a valid email address.")
        }
        // No users-by-email lookup here: reading another user's document is
        // denied by the security rules. Firebase Auth handles existence.
        val resetMessage = "If an Arena X account exists for this email, a reset link has been sent. Please check your Inbox and Spam/Junk folder."
        return try {
            val authInstance = auth ?: com.google.firebase.auth.FirebaseAuth.getInstance()
            authInstance.sendPasswordResetEmail(cleanEmail).awaitTask()
            Pair(true, resetMessage)
        } catch (e: Exception) {
            val msg = e.localizedMessage ?: "Failed to dispatch password reset link."
            if (msg.contains("no user record", ignoreCase = true) || msg.contains("user-not-found", ignoreCase = true)) {
                // Same neutral text: never reveal whether the account exists.
                Pair(false, resetMessage)
            } else {
                Pair(false, msg)
            }
        }
    }

    suspend fun signInWithGoogleCredential(
        credential: com.google.firebase.auth.AuthCredential,
        onNewUserCreated: suspend (uid: String, email: String) -> Unit = { _, _ -> }
    ): Pair<Boolean, String> {
        val authInstance = auth ?: com.google.firebase.auth.FirebaseAuth.getInstance()
        return try {
            val res = authInstance.signInWithCredential(credential).awaitTask()
            val fbUser = res.user ?: return Pair(false, "Google Sign-In failed.")
            val uid = fbUser.uid
            val email = fbUser.email ?: "player@arenax.gg"

            val doc = firestore?.collection("users")?.document(uid)?.get()?.awaitTask()
            val isNew = doc == null || !doc.exists()

            if (isNew) {
                val uniqueArenaUid = generateVerifiedUniqueArenaUid()
                val rawName = email.substringBefore("@").replace(Regex("[^a-zA-Z0-9_]"), "_").uppercase()
                val finalIgn = "ARENA_$rawName"
                val photo = fbUser.photoUrl?.toString() ?: ""

                val newUser = UserProfile(
                    uid = uid,
                    email = email,
                    displayName = finalIgn,
                    ffUid = "",
                    ign = finalIgn,
                    role = "PLAYER",
                    matchesPlayed = 0,
                    totalKills = 0,
                    booyahCount = 0,
                    isVerified = true,
                    globalRank = 0,
                    indiaRank = 0,
                    arenaRank = "Bronze I",
                    rating = 5.0,
                    arenaUid = uniqueArenaUid,
                    photoUrl = photo
                )
                val fullMap = newUser.toFirestoreMap() + mapOf(
                    "usableBalance" to 0.0,
                    "bonusBalance" to 0.0,
                    "referralBalance" to 0.0,
                    "walletBalance" to 0.0,
                    "isBanned" to false,
                    "createdAt" to System.currentTimeMillis()
                )
                firestore?.collection("users")?.document(uid)?.set(fullMap)?.awaitTask()
                _currentUser.value = newUser
                _usableBalance.value = 0.0
                _bonusBalance.value = 0.0
                _referralBalance.value = 0.0
                _walletBalance.value = 0.0
                saveSessionTokenToPrefs(uid, email)
                onNewUserCreated(uid, email)
            } else {
                val fallbackArenaUid = "AX${(uid.hashCode().toUInt() % 900000u + 100000u)}"
                val user = userProfileFromFirestoreMap(doc!!.data ?: emptyMap()) ?: UserProfile(
                    uid = uid, email = email, displayName = "Player", ffUid = "", ign = "Player", arenaUid = fallbackArenaUid
                )
                if (user.isBanned) {
                    val now = System.currentTimeMillis()
                    if (user.bannedUntil == 0L || now < user.bannedUntil) {
                        _currentUser.value = user
                        return Pair(false, "Account suspended: ${user.banReason}")
                    }
                }
                _currentUser.value = user
                _usableBalance.value = (doc.getDouble("usableBalance")) ?: 0.0
                _bonusBalance.value = (doc.getDouble("bonusBalance")) ?: 0.0
                _referralBalance.value = (doc.getDouble("referralBalance")) ?: 0.0
                _walletBalance.value = _usableBalance.value + _bonusBalance.value + _referralBalance.value
                saveSessionTokenToPrefs(uid, email)
                attachLiveUserSync(uid)
            }
            attachPublicSync()
            Pair(true, "Signed in with Google successfully!")
        } catch (e: Exception) {
            Pair(false, e.localizedMessage ?: "Google Sign-In failed.")
        }
    }

    suspend fun setupAccountPassword(password: String): Pair<Boolean, String> {
        val fbUser = auth?.currentUser ?: return Pair(false, "User not authenticated.")
        return try {
            fbUser.updatePassword(password).awaitTask()
            Pair(true, "Account password configured! You can now log in using email & password.")
        } catch (e: Exception) {
            Pair(false, e.localizedMessage ?: "Failed to set password.")
        }
    }

    fun getReferralCode(user: UserProfile? = _currentUser.value): String {
        if (user == null) {
            return "AX0000"
        }
        if (user.arenaUid.isNotBlank()) {
            return user.arenaUid.uppercase()
        }
        val seed = (user.uid.hashCode() and 0x7FFFFFFF) % 10000
        val suffix = String.format("%04d", seed)
        val char1 = 'A' + (user.displayName.firstOrNull()?.uppercaseChar()?.code?.rem(26) ?: 0)
        val char2 = 'X'
        return "$char1$char2$suffix".take(6).uppercase()
    }

    fun getReferralLink(code: String = getReferralCode()): String {
        return "https://arenax.esports.app/#ref=$code"
    }

    fun getReferralStats(): ReferralStats {
        val items = _referralItems.value
        val totalInvites = items.size
        val totalDeposited = items.sumOf { it.depositAmount }
        val totalEarning = items.sumOf { it.commissionEarned + it.rewardAmount }
        return ReferralStats(
            totalInvites = totalInvites,
            totalDeposited = totalDeposited,
            totalEarning = totalEarning
        )
    }

    fun hasSeenRoomSuspendPopup(tournamentId: String, suspendedAt: Long): Boolean {
        val uid = _currentUser.value?.uid ?: "guest"
        val prefs = context?.getSharedPreferences("arena_x_suspend_popups", Context.MODE_PRIVATE) ?: return false
        val key = "seen_${uid}_${tournamentId}_${suspendedAt}"
        return prefs.getBoolean(key, false)
    }

    fun markRoomSuspendPopupSeen(tournamentId: String, suspendedAt: Long) {
        val uid = _currentUser.value?.uid ?: "guest"
        val prefs = context?.getSharedPreferences("arena_x_suspend_popups", Context.MODE_PRIVATE) ?: return
        val key = "seen_${uid}_${tournamentId}_${suspendedAt}"
        prefs.edit().putBoolean(key, true).apply()
    }
}

fun Tournament.toFirestoreMap(): Map<String, Any?> = mapOf(
    "id" to id,
    "title" to title,
    "mode" to mode.name,
    "format" to format.name,
    "mapName" to mapName,
    "entryFee" to entryFee,
    "perKill" to perKill,
    "prizePool" to prizePool,
    "entryType" to entryType,
    "slotsTotal" to slotsTotal,
    "slotsFilled" to slotsFilled,
    "scheduledTime" to scheduledTime,
    "roomReleaseTime" to roomReleaseTime,
    "status" to status.name,
    "roomId" to roomId,
    "roomPassword" to roomPassword,
    "killPoints" to killPoints,
    "placementPointsText" to placementPointsText,
    "gunAttributes" to gunAttributes,
    "characterSkills" to characterSkills,
    "emulatorAllowed" to emulatorAllowed,
    "limitedAmmo" to limitedAmmo,
    "revealAtTimestamp" to revealAtTimestamp,
    "scheduledTimestamp" to scheduledTimestamp,
    "hideAtTimestamp" to hideAtTimestamp,
    "credentialsReleased" to credentialsReleased,
    "suspendReason" to suspendReason,
    "refundIssued" to refundIssued,
    "suspendedAt" to suspendedAt
)

fun tournamentFromFirestoreMap(map: Map<String, Any?>): Tournament? {
    val id = map["id"] as? String ?: return null
    val title = map["title"] as? String ?: "Tournament"
    val mode = try { FFMode.valueOf(map["mode"] as? String ?: "BATTLE_ROYALE") } catch (e: Exception) { FFMode.BATTLE_ROYALE }
    val format = try { FFFormat.valueOf(map["format"] as? String ?: "SOLO") } catch (e: Exception) { FFFormat.SOLO }
    val mapName = map["mapName"] as? String ?: "Bermuda"
    val entryFee = map["entryFee"] as? String ?: "₹0"
    val perKill = map["perKill"] as? String ?: "₹0"
    val prizePool = map["prizePool"] as? String ?: "₹0"
    val entryType = map["entryType"] as? String ?: "Paid Entry"
    val slotsTotal = (map["slotsTotal"] as? Number)?.toInt() ?: 48
    val slotsFilled = (map["slotsFilled"] as? Number)?.toInt() ?: 0
    val scheduledTime = map["scheduledTime"] as? String ?: ""
    val roomReleaseTime = map["roomReleaseTime"] as? String ?: ""
    val status = try { TournamentStatus.valueOf(map["status"] as? String ?: "UPCOMING") } catch (e: Exception) { TournamentStatus.UPCOMING }
    val roomId = map["roomId"] as? String ?: ""
    val roomPassword = map["roomPassword"] as? String ?: ""
    val killPoints = (map["killPoints"] as? Number)?.toInt() ?: 1
    val placementPointsText = map["placementPointsText"] as? String ?: ""
    val gunAttributes = map["gunAttributes"] as? Boolean ?: false
    val characterSkills = map["characterSkills"] as? Boolean ?: true
    val emulatorAllowed = map["emulatorAllowed"] as? Boolean ?: false
    val limitedAmmo = map["limitedAmmo"] as? Boolean ?: true
    val revealAtTimestamp = (map["revealAtTimestamp"] as? Number)?.toLong() ?: 0L
    val scheduledTimestamp = (map["scheduledTimestamp"] as? Number)?.toLong() ?: 0L
    val hideAtTimestamp = (map["hideAtTimestamp"] as? Number)?.toLong() ?: 0L
    val credentialsReleased = map["credentialsReleased"] as? Boolean ?: false
    val suspendReason = map["suspendReason"] as? String ?: ""
    val refundIssued = map["refundIssued"] as? Boolean ?: false
    val suspendedAt = (map["suspendedAt"] as? Number)?.toLong() ?: 0L

    return Tournament(
        id = id,
        title = title,
        mode = mode,
        format = format,
        mapName = mapName,
        entryFee = entryFee,
        perKill = perKill,
        prizePool = prizePool,
        entryType = entryType,
        slotsTotal = slotsTotal,
        slotsFilled = slotsFilled,
        scheduledTime = scheduledTime,
        roomReleaseTime = roomReleaseTime,
        status = status,
        roomId = roomId,
        roomPassword = roomPassword,
        killPoints = killPoints,
        placementPointsText = placementPointsText,
        gunAttributes = gunAttributes,
        characterSkills = characterSkills,
        emulatorAllowed = emulatorAllowed,
        limitedAmmo = limitedAmmo,
        revealAtTimestamp = revealAtTimestamp,
        scheduledTimestamp = scheduledTimestamp,
        hideAtTimestamp = hideAtTimestamp,
        credentialsReleased = credentialsReleased,
        suspendReason = suspendReason,
        refundIssued = refundIssued,
        suspendedAt = suspendedAt
    )
}

fun Registration.toFirestoreMap(): Map<String, Any?> = mapOf(
    "id" to id,
    "tournamentId" to tournamentId,
    "userId" to userId,
    "ign" to ign,
    "ffUid" to ffUid,
    "arenaUid" to arenaUid,
    "teamName" to teamName,
    "teammates" to teammates.map { mapOf("ign" to it.first, "uid" to it.second) },
    "slotNumber" to slotNumber,
    "registeredAt" to registeredAt,
    "refunded" to refunded
)

@Suppress("UNCHECKED_CAST")
fun registrationFromFirestoreMap(map: Map<String, Any?>): Registration? {
    val id = map["id"] as? String ?: return null
    val tournamentId = map["tournamentId"] as? String ?: return null
    val userId = map["userId"] as? String ?: return null
    val ign = map["ign"] as? String ?: ""
    val ffUid = map["ffUid"] as? String ?: ""
    val arenaUid = map["arenaUid"] as? String ?: ""
    val teamName = map["teamName"] as? String
    val rawTeammates = map["teammates"] as? List<Map<String, String>> ?: emptyList()
    val teammates = rawTeammates.mapNotNull {
        val tIgn = it["ign"]
        val tUid = it["uid"]
        if (tIgn != null && tUid != null) tIgn to tUid else null
    }
    val slotNumber = (map["slotNumber"] as? Number)?.toInt() ?: 1
    val registeredAt = map["registeredAt"] as? String ?: ""
    val refunded = map["refunded"] as? Boolean ?: false

    return Registration(
        id = id,
        tournamentId = tournamentId,
        userId = userId,
        ign = ign,
        ffUid = ffUid,
        teamName = teamName,
        teammates = teammates,
        slotNumber = slotNumber,
        registeredAt = registeredAt,
        arenaUid = arenaUid,
        refunded = refunded
    )
}

fun WalletTransaction.toFirestoreMap(userId: String = "", userEmail: String = ""): Map<String, Any?> = mapOf(
    "id" to id,
    "userId" to userId,
    "userEmail" to userEmail,
    "title" to title,
    "type" to type.name,
    "amount" to amount,
    "isCredit" to isCredit,
    "timestamp" to timestamp,
    "status" to status.name,
    "referenceId" to referenceId
)

fun walletTransactionFromFirestoreMap(map: Map<String, Any?>): WalletTransaction? {
    val id = map["id"] as? String ?: return null
    val title = map["title"] as? String ?: "Wallet Transaction"
    val typeStr = map["type"] as? String ?: TransactionType.DEPOSIT.name
    val type = try { TransactionType.valueOf(typeStr) } catch (e: Exception) { TransactionType.DEPOSIT }
    val amount = (map["amount"] as? Number)?.toDouble() ?: 0.0
    val isCredit = map["isCredit"] as? Boolean ?: true
    val timestamp = map["timestamp"] as? String ?: "Recent"
    val statusStr = map["status"] as? String ?: TransactionStatus.SUCCESS.name
    val status = try { TransactionStatus.valueOf(statusStr) } catch (e: Exception) { TransactionStatus.SUCCESS }
    val referenceId = map["referenceId"] as? String ?: "TX-${id.takeLast(6)}"

    return WalletTransaction(
        id = id,
        title = title,
        type = type,
        amount = amount,
        isCredit = isCredit,
        timestamp = timestamp,
        status = status,
        referenceId = referenceId
    )
}

fun UserProfile.toFirestoreMap(): Map<String, Any?> = mapOf(
    "uid" to uid,
    "email" to email,
    "displayName" to displayName,
    "ffUid" to ffUid,
    "ign" to ign,
    "role" to role,
    "matchesPlayed" to matchesPlayed,
    "totalKills" to totalKills,
    "booyahCount" to booyahCount,
    "isVerified" to isVerified,
    "globalRank" to globalRank,
    "indiaRank" to indiaRank,
    "arenaRank" to arenaRank,
    "rating" to rating,
    "arenaUid" to arenaUid,
    "photoUrl" to photoUrl,
    "isBanned" to isBanned,
    "bannedUntil" to bannedUntil,
    "banReason" to banReason
)

fun userProfileFromFirestoreMap(map: Map<String, Any?>): UserProfile? {
    val uid = map["uid"] as? String ?: return null
    val email = map["email"] as? String ?: ""
    val displayName = map["displayName"] as? String ?: "Player"
    val ign = map["ign"] as? String ?: displayName
    val ffUid = map["ffUid"] as? String ?: ""
    val arenaUid = map["arenaUid"] as? String ?: ""
    val photoUrl = map["photoUrl"] as? String ?: ""
    val isBanned = (map["isBanned"] as? Boolean) ?: false
    val bannedUntil = (map["bannedUntil"] as? Number)?.toLong() ?: 0L
    val banReason = (map["banReason"] as? String) ?: ""
    val role = (map["role"] as? String) ?: "PLAYER"
    val isVerified = (map["isVerified"] as? Boolean) ?: true
    val matchesPlayed = (map["matchesPlayed"] as? Number)?.toInt() ?: 0
    val totalKills = (map["totalKills"] as? Number)?.toInt() ?: 0
    val booyahCount = (map["booyahCount"] as? Number)?.toInt() ?: 0
    val globalRank = (map["globalRank"] as? Number)?.toInt() ?: 0
    val indiaRank = (map["indiaRank"] as? Number)?.toInt() ?: 0
    val arenaRank = (map["arenaRank"] as? String) ?: "Bronze I"
    val rating = (map["rating"] as? Number)?.toDouble() ?: 5.0

    return UserProfile(
        uid = uid,
        email = email,
        displayName = displayName,
        ffUid = ffUid,
        ign = ign,
        role = role,
        matchesPlayed = matchesPlayed,
        totalKills = totalKills,
        booyahCount = booyahCount,
        isVerified = isVerified,
        globalRank = globalRank,
        indiaRank = indiaRank,
        arenaRank = arenaRank,
        rating = rating,
        arenaUid = arenaUid,
        photoUrl = photoUrl,
        isBanned = isBanned,
        bannedUntil = bannedUntil,
        banReason = banReason
    )
}

suspend fun <T> com.google.android.gms.tasks.Task<T>.awaitTask(): T =
    kotlinx.coroutines.suspendCancellableCoroutine { cont ->
        addOnSuccessListener { result -> cont.resume(result, null) }
        addOnFailureListener { exception -> cont.resumeWithException(exception) }
        addOnCanceledListener { cont.cancel() }
    }

