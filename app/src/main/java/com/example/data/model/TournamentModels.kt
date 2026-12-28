package com.example.data.model

// Game modes and formats supported by Arena X
enum class FFMode(val title: String, val badge: String) {
    BATTLE_ROYALE("Battle Royale", "BR"),
    CLASH_SQUAD("Clash Squad", "CS"),
    SOLO_VS_SOLO("Solo vs Solo", "1v1")
}

enum class FFFormat(val label: String) {
    SOLO("Solo"),
    DUO("Duo"),
    SQUAD("Squad"),
    DUO_VS_DUO("Duo Vs Duo"),
    FOUR_VS_FOUR("4 Vs 4"),
    SIX_VS_SIX("6 Vs 6"),
    CS_BO1("Best of 1"),
    CS_BO3("Best of 3"),
    CS_BO5("Best of 5")
}

enum class TournamentStatus(val label: String) {
    UPCOMING("Upcoming"),
    REGISTRATION_OPEN("Registration Open"),
    REGISTRATION_CLOSED("Closed"),
    ROOM_READY("Room Ready"),
    LIVE("Match Live"),
    VERIFYING("Result Pending"),
    COMPLETED("Completed"),
    SUSPENDED("Suspended"),
    CANCELLED("Cancelled")
}

sealed class RegistrationResult {
    data class Success(val registration: Registration, val remainingUsableBalance: Double) : RegistrationResult()
    data class InsufficientBalance(val entryFee: Double, val usableBalance: Double, val shortfall: Double) : RegistrationResult()
    data class SlotsFull(val tournamentTitle: String) : RegistrationResult()
    data class AlreadyRegistered(val existingSlot: Int) : RegistrationResult()
    data class InvalidData(val reason: String) : RegistrationResult()
}

// Main tournament data structure
data class Tournament(
    val id: String,
    val title: String,
    val mode: FFMode,
    val format: FFFormat,
    val mapName: String,
    val entryFee: String = "₹10",
    val perKill: String = "₹7",
    val prizePool: String = "₹100",
    val entryType: String = "Paid Entry",
    val slotsTotal: Int,
    val slotsFilled: Int,
    val scheduledTime: String,
    val roomReleaseTime: String,
    val status: TournamentStatus,
    val roomId: String = "",
    val roomPassword: String = "",
    val rules: List<String> = listOf(
        "No emulators or PC allowed (Handheld Mobile only)",
        "Teaming or hacking leads to permanent ban & prize forfeiture",
        "Room ID & Password auto-release 15 minutes before match schedule",
        "Official Arena X spectator will record stats live in Free Fire MAX",
        "Gun attributes are OFF for 100% competitive fairness"
    ),
    val killPoints: Int = 1,
    val placementPointsText: String = "1st: 12 pts, 2nd: 9 pts, 3rd: 8 pts, 4th: 7 pts",
    val organizer: String = "Arena Admin Staff",
    val spectatorAdmin: String = "Official Spec #1",
    val gunAttributes: Boolean = false,
    val characterSkills: Boolean = true,
    val emulatorAllowed: Boolean = false,
    val limitedAmmo: Boolean = true,
    val revealAtTimestamp: Long = 0L,
    val scheduledTimestamp: Long = 0L,
    val hideAtTimestamp: Long = 0L,
    val credentialsReleased: Boolean = false,
    val suspendReason: String = "",
    val refundIssued: Boolean = false,
    val suspendedAt: Long = 0L
) {
    val entryFeeDouble: Double
        get() = entryFee.replace("₹", "").replace(",", "").trim().toDoubleOrNull() ?: 0.0

    val perKillDouble: Double
        get() = perKill.replace("₹", "").replace(",", "").trim().toDoubleOrNull() ?: 0.0

    val prizePoolDouble: Double
        get() = prizePool.replace("₹", "").replace(",", "").trim().toDoubleOrNull() ?: 0.0

    val matchStartEpochMs: Long
        get() {
            if (scheduledTimestamp > 0L) return scheduledTimestamp
            return try {
                val timePart = scheduledTime.substringAfter(",").trim()
                val parts = timePart.split(" ", ":")
                if (parts.size >= 3) {
                    var hour = parts[0].toIntOrNull() ?: return 0L
                    val minute = parts[1].toIntOrNull() ?: return 0L
                    val amPm = parts[2].uppercase()
                    if (amPm == "PM" && hour < 12) hour += 12
                    if (amPm == "AM" && hour == 12) hour = 0
                    val cal = java.util.Calendar.getInstance().apply {
                        set(java.util.Calendar.HOUR_OF_DAY, hour)
                        set(java.util.Calendar.MINUTE, minute)
                        set(java.util.Calendar.SECOND, 0)
                        set(java.util.Calendar.MILLISECOND, 0)
                        if (scheduledTime.contains("Tomorrow", ignoreCase = true)) {
                            add(java.util.Calendar.DAY_OF_YEAR, 1)
                        }
                    }
                    cal.timeInMillis
                } else 0L
            } catch (e: Exception) {
                0L
            }
        }

    // Effective start time when Room ID & Password unlock for joined players (15 minutes before scheduled match time)
    val effectiveRevealTimestamp: Long
        get() {
            val startMs = matchStartEpochMs
            if (startMs > 0L) return startMs - (15 * 60 * 1000L)
            if (revealAtTimestamp > 0L) return revealAtTimestamp
            return 0L
        }

    // Effective time when room ID & password expire and hide (30 minutes after scheduled match time)
    val effectiveHideTimestamp: Long
        get() {
            if (hideAtTimestamp > 0L) return hideAtTimestamp
            val startMs = matchStartEpochMs
            return if (startMs > 0L) startMs + (30 * 60 * 1000L) else 0L
        }

    fun minutesUntilStart(): Long? {
        val startMs = matchStartEpochMs
        if (startMs > 0L) {
            val diffMs = startMs - System.currentTimeMillis()
            return diffMs / (60 * 1000L)
        }
        if (status == TournamentStatus.ROOM_READY) return 0L
        return null
    }

    // Exact 15-Minute Rule:
    // 1. Even if Admin sets Room ID & Password early in Admin Panel, it stays hidden from joined players until 15m before match time.
    // 2. At 15m before match time (or when credentialsReleased == true), Room ID & Password unlock for joined players only.
    fun areCredentialsReleasedToPlayers(nowEpochMs: Long = System.currentTimeMillis()): Boolean {
        if (status == TournamentStatus.SUSPENDED || status == TournamentStatus.CANCELLED || status == TournamentStatus.COMPLETED || status == TournamentStatus.VERIFYING) {
            return false
        }
        if (roomId.isBlank() || roomPassword.isBlank()) return false
        if (credentialsReleased) return true
        val revealTime = effectiveRevealTimestamp
        if (revealTime > 0L && nowEpochMs < revealTime) {
            return false // Locked in Admin Panel until 15 minutes before match schedule
        }
        val hideTime = effectiveHideTimestamp
        if (hideTime > 0L && nowEpochMs >= hideTime && status != TournamentStatus.LIVE && status != TournamentStatus.ROOM_READY) {
            return false
        }
        return true
    }

    fun isPasswordRevealed(): Boolean = areCredentialsReleasedToPlayers()

    // Has the credential access window expired?
    fun isCredentialsExpired(): Boolean {
        if (status == TournamentStatus.COMPLETED || status == TournamentStatus.VERIFYING || status == TournamentStatus.SUSPENDED || status == TournamentStatus.CANCELLED) {
            return true
        }
        val hideTime = effectiveHideTimestamp
        return (hideTime > 0L && System.currentTimeMillis() >= hideTime && status != TournamentStatus.LIVE)
    }

    fun shouldShowInHomeNextMatch(isRegistered: Boolean): Boolean {
        if (!isRegistered) return false
        if (status == TournamentStatus.COMPLETED || status == TournamentStatus.SUSPENDED || status == TournamentStatus.CANCELLED || isCredentialsExpired()) return false
        if (status == TournamentStatus.ROOM_READY || status == TournamentStatus.LIVE || status == TournamentStatus.VERIFYING) return true

        val mins = minutesUntilStart() ?: return false
        return mins in -20L..60L
    }
}

data class Registration(
    val id: String,
    val tournamentId: String,
    val userId: String,
    val ign: String,
    val ffUid: String,
    val teamName: String? = null,
    val teammates: List<Pair<String, String>> = emptyList(),
    val slotNumber: Int,
    val registeredAt: String,
    val arenaUid: String = "",
    val refunded: Boolean = false
)

data class MatchResult(
    val id: String,
    val tournamentId: String,
    val ign: String,
    val ffUid: String,
    val teamName: String? = null,
    val placement: Int,
    val kills: Int,
    val placementPoints: Int,
    val killPoints: Int,
    val totalPoints: Int,
    val isBooyah: Boolean = false,
    val prizeWon: Double = 0.0
)

// User profile and gaming statistics
data class UserProfile(
    val uid: String,
    val email: String,
    val displayName: String,
    val ffUid: String,
    val ign: String,
    val role: String = "PLAYER",
    val matchesPlayed: Int = 0,
    val totalKills: Int = 0,
    val booyahCount: Int = 0,
    val isVerified: Boolean = true,
    val globalRank: Int = 0,
    val indiaRank: Int = 0,
    val arenaRank: String = "Bronze I",
    val rating: Double = 5.0,
    val arenaUid: String = "",
    val photoUrl: String = "",
    val isBanned: Boolean = false,
    val bannedUntil: Long = 0L,
    val banReason: String = ""
)

enum class TransactionType(val label: String) {
    DEPOSIT("Deposit"),
    WITHDRAWAL("Withdrawal"),
    MATCH_ENTRY("Match Entry Fee"),
    MATCH_PRIZE("Match Prize"),
    BONUS("Bonus Reward"),
    REFERRAL("Referral Reward")
}

enum class TransactionStatus(val label: String) {
    SUCCESS("Success"),
    PENDING("Pending Verification"),
    PROCESSING("Processing"),
    FAILED("Failed")
}

enum class ProofStatus(val label: String) {
    PENDING("Under Review"),
    APPROVED("Approved"),
    REJECTED("Rejected")
}

data class MatchProof(
    val id: String,
    val tournamentId: String,
    val tournamentTitle: String,
    val userId: String,
    val ign: String,
    val ffUid: String,
    val killsClaimed: Int,
    val rankClaimed: Int,
    val imageUri: String,
    val status: ProofStatus = ProofStatus.PENDING,
    val submittedAt: String,
    val reviewNote: String = ""
)

data class WalletTransaction(
    val id: String,
    val title: String,
    val type: TransactionType,
    val amount: Double,
    val isCredit: Boolean,
    val timestamp: String,
    val status: TransactionStatus,
    val referenceId: String
)

enum class ReferralStatus(val label: String) {
    PENDING("Pending"),
    COMPLETED("Completed"),
    REWARDED("Rewarded"),
    REJECTED("Rejected")
}

enum class RewardStatus(val label: String) {
    PENDING("Pending"),
    APPROVED("Approved"),
    PAID("Paid"),
    REJECTED("Rejected")
}

data class ReferralItem(
    val id: String,
    val referrerId: String,
    val referredUserId: String,
    val referredUsername: String,
    val joinDate: String,
    val status: ReferralStatus = ReferralStatus.PENDING,
    val qualifyingAction: String = "Complete 1st Paid Match",
    val depositAmount: Double = 0.0,
    val commissionEarned: Double = 0.0,
    val rewardAmount: Double = 0.0,
    val updatedAt: String = ""
)

data class ReferralRewardHistoryItem(
    val id: String,
    val rewardType: String,
    val date: String,
    val status: RewardStatus = RewardStatus.PAID,
    val amount: Double,
    val referenceUser: String = ""
)

data class ReferralStats(
    val totalInvites: Int,
    val totalDeposited: Double,
    val totalEarning: Double
)

// Referral system configuration
data class ReferralConfig(
    val isEnabled: Boolean = true,
    val referralCodeFormat: String = "6-CHAR ALPHANUMERIC",
    val directCommissionRate: Double = 10.0,
    val organizerBonusRate: Double = 5.0,
    val minimumQualificationAction: String = "Join 1st Paid Tournament",
    val maximumCommissionPerUser: Double = 500.0,
    val campaignLimit: Int = 100
)

data class HomeBanner(
    val id: String,
    val title: String,
    val imageUrl: String,
    val actionRoute: String = "tournaments"
)

data class PromoCodeItem(
    val id: String,
    val code: String,
    val bonusAmount: Double,
    val maxUses: Int = 100,
    val usedCount: Int = 0,
    val active: Boolean = true
)

data class SystemConfig(
    val minVersion: String = "1.0.0",
    val maintenance: Boolean = false,
    val supportHandle: String = "@ArenaXSupport",
    val upiId: String = "",
    val payeeName: String = "ArenaX Official Esports",
    val youpiEnabled: Boolean = true,
    /// Payment-gateway (YouPi) endpoint, used by the engine to verify an order.
    val youpiServerUrl: String = "",
    /// Base URL of the Rust engine that authorises wallet operations. Kept
    /// separate from [youpiServerUrl] so the two never fight over one key.
    val engineUrl: String = ""
)

data class AppNotification(
    val id: String,
    val title: String,
    val body: String,
    val target: String = "ALL",
    val dispatchedAt: Long = 0L
)

