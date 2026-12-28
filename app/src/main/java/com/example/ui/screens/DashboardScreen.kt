package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material3.Icon
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import android.content.Context
import androidx.compose.foundation.BorderStroke
import androidx.compose.material.icons.filled.Block
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Info
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.ui.platform.LocalContext
import com.example.data.model.*
import com.example.ui.components.*
import com.example.ui.theme.*
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

@Composable
fun DashboardScreen(
    user: UserProfile?,
    tournaments: List<Tournament>,
    registrations: List<Registration>,
    registeredTournamentIds: Set<String>,
    walletBalance: Double,
    usableBalance: Double,
    bonusBalance: Double,
    referralBalance: Double,
    transactions: List<WalletTransaction>,
    referralCode: String = "",
    referralLink: String = "",
    referralStats: ReferralStats = ReferralStats(0, 0.0, 0.0),
    referralConfig: ReferralConfig = ReferralConfig(),
    referralItems: List<ReferralItem> = emptyList(),
    referralRewards: List<ReferralRewardHistoryItem> = emptyList(),
    homeBanners: List<HomeBanner> = emptyList(),
    notifications: List<AppNotification> = emptyList(),
    systemConfig: SystemConfig = SystemConfig(),
    isSyncing: Boolean = false,
    onModeClick: (FFMode) -> Unit,
    onTournamentClick: (String) -> Unit,
    onDepositClick: () -> Unit,
    onWithdrawClick: () -> Unit,
    onViewTransactionsClick: () -> Unit,
    onRedeemCode: suspend (String) -> Pair<Boolean, String>,
    onClaimGiftCard: suspend (String) -> Pair<Boolean, String>,
    onProfileClick: () -> Unit = {},
    onNotificationsClick: () -> Unit,
    onUpdateProfile: (String, String) -> Unit = { _, _ -> },
    onUpdateAvatar: suspend (String) -> Pair<Boolean, String> = { Pair(true, "") },
    onLogout: () -> Unit = {}
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var showNotificationsSheet by remember { mutableStateOf(false) }
    var suspendPopupDismissGeneration by remember { mutableIntStateOf(0) }

    val suspendPrefs = remember(context) {
        context.getSharedPreferences("arena_x_suspend_popups", Context.MODE_PRIVATE)
    }

    // Find the first room that the current user joined which was SUSPENDED or CANCELLED and hasn't been acknowledged yet
    val pendingSuspendPopupTournament = remember(user, tournaments, registrations, suspendPopupDismissGeneration) {
        if (user == null) null
        else {
            val myJoinedIds = registrations.filter { it.userId == user.uid }.map { it.tournamentId }.toSet()
            tournaments.firstOrNull { t ->
                t.id in myJoinedIds &&
                    (t.status == TournamentStatus.SUSPENDED || t.status == TournamentStatus.CANCELLED) &&
                    !suspendPrefs.getBoolean("seen_${user.uid}_${t.id}_${t.suspendedAt}", false)
            }
        }
    }

    if (pendingSuspendPopupTournament != null && user != null) {
        val suspendedTour = pendingSuspendPopupTournament
        val dismissKey = "seen_${user.uid}_${suspendedTour.id}_${suspendedTour.suspendedAt}"
        androidx.compose.ui.window.Dialog(
            onDismissRequest = {
                suspendPrefs.edit().putBoolean(dismissKey, true).apply()
                suspendPopupDismissGeneration++
            }
        ) {
            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .border(1.2.dp, Color(0xFFEF4444), RoundedCornerShape(12.dp)),
                color = Color(0xFF12070A)
            ) {
                Column(
                    modifier = Modifier.padding(18.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(38.dp)
                                .clip(RoundedCornerShape(8.dp))
                                .background(Color(0x33EF4444))
                                .border(1.dp, Color(0xFFEF4444).copy(alpha = 0.6f), RoundedCornerShape(8.dp)),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Default.Block,
                                contentDescription = "Room Suspended",
                                tint = Color(0xFFF87171),
                                modifier = Modifier.size(22.dp)
                            )
                        }
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = if (suspendedTour.status == TournamentStatus.CANCELLED) "ROOM AUTO-CANCELLED" else "ROOM SUSPENDED BY ADMIN",
                                color = Color(0xFFF87171),
                                fontSize = 13.5.sp,
                                fontWeight = FontWeight.ExtraBold,
                                letterSpacing = 0.5.sp
                            )
                            Text(
                                text = suspendedTour.title,
                                color = Color.White,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }

                    Surface(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(8.dp),
                        color = Color(0xFF1C0B10),
                        border = BorderStroke(0.8.dp, Color(0xFF3F1520))
                    ) {
                        Column(
                            modifier = Modifier.padding(12.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Text(
                                text = "ADMIN SUSPEND REASON",
                                color = Color(0xFF9CA3AF),
                                fontSize = 9.5.sp,
                                fontWeight = FontWeight.Bold,
                                letterSpacing = 0.5.sp
                            )
                            Text(
                                text = suspendedTour.suspendReason.ifBlank { "Match room was suspended by the tournament administrator." },
                                color = Color(0xFFF3F4F6),
                                fontSize = 12.5.sp,
                                fontWeight = FontWeight.SemiBold,
                                lineHeight = 17.sp
                            )
                        }
                    }

                    Surface(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(8.dp),
                        color = if (suspendedTour.refundIssued) Color(0xFF072316) else Color(0xFF231807),
                        border = BorderStroke(
                            0.8.dp,
                            if (suspendedTour.refundIssued) Color(0xFF10B981) else Color(0xFFF59E0B)
                        )
                    ) {
                        Row(
                            modifier = Modifier.padding(12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(
                                imageVector = if (suspendedTour.refundIssued) Icons.Default.CheckCircle else Icons.Default.Info,
                                contentDescription = "Refund Status",
                                tint = if (suspendedTour.refundIssued) Color(0xFF34D399) else Color(0xFFFBBF24),
                                modifier = Modifier.size(18.dp)
                            )
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = if (suspendedTour.refundIssued) "REFUND STATUS: CREDITED TO WALLET" else "REFUND STATUS: NO REFUND ISSUED",
                                    color = if (suspendedTour.refundIssued) Color(0xFF34D399) else Color(0xFFFBBF24),
                                    fontSize = 10.5.sp,
                                    fontWeight = FontWeight.ExtraBold
                                )
                                Text(
                                    text = if (suspendedTour.refundIssued)
                                        "Your exact entry fee (${suspendedTour.entryFee}) has been refunded directly to your usable wallet balance."
                                    else
                                        "No entry fee refund was issued for this room suspension.",
                                    color = Color(0xFFE5E7EB),
                                    fontSize = 11.sp,
                                    lineHeight = 15.sp
                                )
                            }
                        }
                    }

                    Button(
                        onClick = {
                            suspendPrefs.edit().putBoolean(dismissKey, true).apply()
                            suspendPopupDismissGeneration++
                        },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(42.dp),
                        shape = RoundedCornerShape(8.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFFF253A))
                    ) {
                        Text(
                            text = "GOT IT • DISMISS NOTICE",
                            color = Color.White,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.ExtraBold,
                            letterSpacing = 0.6.sp
                        )
                    }
                }
            }
        }
    }

    // Persist tab selection across backstack pops and navigation events
    var selectedTab by rememberSaveable { mutableStateOf(ArenaNavTab.HOME) }

    // Intercept hardware/system back: If in My Tournaments, Wallet, or Profile, go back to Home first instead of exiting
    BackHandler(enabled = selectedTab != ArenaNavTab.HOME) {
        selectedTab = ArenaNavTab.HOME
    }

    if (showNotificationsSheet) {
        androidx.compose.ui.window.Dialog(onDismissRequest = { showNotificationsSheet = false }) {
            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(10.dp))
                    .border(1.dp, Color(0xFF2E131A), RoundedCornerShape(10.dp)),
                color = Color(0xFF0E070B)
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "ARENA NOTIFICATIONS",
                            color = Color.White,
                            fontSize = 14.sp,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = "CLOSE",
                            color = Color(0xFFFF253A),
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.clickable { showNotificationsSheet = false }
                        )
                    }
                    if (notifications.isEmpty()) {
                        Text(
                            text = "No new broadcasts right now.",
                            color = Color(0xFF9CA3AF),
                            fontSize = 12.sp,
                            modifier = Modifier.padding(vertical = 12.dp)
                        )
                    } else {
                        Column(
                            modifier = Modifier
                                .heightIn(max = 320.dp)
                                .verticalScroll(rememberScrollState()),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            notifications.take(15).forEach { item ->
                                Surface(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(6.dp))
                                        .border(0.7.dp, Color(0xFF261016), RoundedCornerShape(6.dp)),
                                    color = Color(0xFF150910)
                                ) {
                                    Column(
                                        modifier = Modifier.padding(10.dp),
                                        verticalArrangement = Arrangement.spacedBy(4.dp)
                                    ) {
                                        Text(
                                            text = item.title,
                                            color = Color(0xFFFF4B5C),
                                            fontSize = 12.sp,
                                            fontWeight = FontWeight.Bold
                                        )
                                        Text(
                                            text = item.body,
                                            color = Color(0xFFE5E7EB),
                                            fontSize = 11.5.sp,
                                            lineHeight = 15.sp
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    Scaffold(
        topBar = {
            AppHeader(
                title = when (selectedTab) {
                    ArenaNavTab.MY_TOURNAMENTS -> "MY MATCHES"
                    ArenaNavTab.REFERRAL -> "REFERRAL"
                    ArenaNavTab.WALLET -> "WALLET"
                    ArenaNavTab.PROFILE -> "ACCOUNT"
                    else -> "ARENA"
                },
                walletBalance = walletBalance.toInt(),
                photoUrl = user?.photoUrl,
                onNotificationsClick = {
                    showNotificationsSheet = true
                    onNotificationsClick()
                },
                onProfileClick = {
                    if (selectedTab != ArenaNavTab.PROFILE) {
                        selectedTab = ArenaNavTab.PROFILE
                    }
                },
                onWalletClick = {
                    if (selectedTab != ArenaNavTab.WALLET) {
                        selectedTab = ArenaNavTab.WALLET
                    }
                }
            )
        },
        bottomBar = {
            ArenaBottomNavBar(
                selectedTab = selectedTab,
                onTabSelected = { tab ->
                    if (tab != selectedTab) {
                        selectedTab = tab
                    }
                }
            )
        },
        containerColor = ObsidianCanvas
    ) { padding ->
        AnimatedContent(
            targetState = selectedTab,
            transitionSpec = {
                val forward = targetState.ordinal > initialState.ordinal
                val slideOffset = 180
                if (forward) {
                    (slideInHorizontally(
                        initialOffsetX = { slideOffset },
                        animationSpec = spring(
                            dampingRatio = Spring.DampingRatioNoBouncy,
                            stiffness = Spring.StiffnessMediumLow
                        )
                    ) + fadeIn(animationSpec = tween(200)) + scaleIn(
                        initialScale = 0.97f,
                        animationSpec = spring(
                            dampingRatio = Spring.DampingRatioNoBouncy,
                            stiffness = Spring.StiffnessMediumLow
                        )
                    )) togetherWith (slideOutHorizontally(
                        targetOffsetX = { -slideOffset / 2 },
                        animationSpec = tween(160)
                    ) + fadeOut(animationSpec = tween(140)))
                } else {
                    (slideInHorizontally(
                        initialOffsetX = { -slideOffset },
                        animationSpec = spring(
                            dampingRatio = Spring.DampingRatioNoBouncy,
                            stiffness = Spring.StiffnessMediumLow
                        )
                    ) + fadeIn(animationSpec = tween(200)) + scaleIn(
                        initialScale = 0.97f,
                        animationSpec = spring(
                            dampingRatio = Spring.DampingRatioNoBouncy,
                            stiffness = Spring.StiffnessMediumLow
                        )
                    )) togetherWith (slideOutHorizontally(
                        targetOffsetX = { slideOffset / 2 },
                        animationSpec = tween(160)
                    ) + fadeOut(animationSpec = tween(140)))
                }
            },
            label = "DashboardTabTransition",
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
        ) { currentTab ->
            when (currentTab) {
                ArenaNavTab.HOME -> {
                    val userNextMatch = tournaments.firstOrNull { tournament ->
                        tournament.shouldShowInHomeNextMatch(tournament.id in registeredTournamentIds)
                    }

                    if (isSyncing && tournaments.isEmpty()) {
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(16.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            EsportsCyberLoader(
                                title = "SYNCHRONIZING ARENA",
                                subtitle = "Connecting to verified match lobbies..."
                            )
                        }
                    } else {
                        Column(
                            modifier = Modifier
                                .fillMaxSize()
                                .verticalScroll(rememberScrollState())
                                .padding(horizontal = 14.dp, vertical = 10.dp),
                            verticalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            if (systemConfig.maintenance) {
                                Surface(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(6.dp))
                                        .border(0.8.dp, Color(0xFFF59E0B), RoundedCornerShape(6.dp)),
                                    color = Color(0xFF1F1404)
                                ) {
                                    Row(
                                        modifier = Modifier.padding(12.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        Icon(
                                            imageVector = Icons.Default.Shield,
                                            contentDescription = "Maintenance",
                                            tint = Color(0xFFFBBF24),
                                            modifier = Modifier.size(18.dp)
                                        )
                                        Text(
                                            text = "Arena Maintenance Mode is active. New tournament entries are paused briefly.",
                                            color = Color(0xFFFDE68A),
                                            fontSize = 11.5.sp,
                                            fontWeight = FontWeight.SemiBold
                                        )
                                    }
                                }
                            }

                            if (userNextMatch != null) {
                                HomeUserNextMatchCard(
                                    tournament = userNextMatch,
                                    onTournamentClick = onTournamentClick
                                )
                            }

                            HeroBannerCarousel(banners = homeBanners)

                            GameModesGrid(
                                onModeClick = onModeClick
                            )

                            Spacer(modifier = Modifier.height(16.dp))
                        }
                    }
                }
                    ArenaNavTab.MY_TOURNAMENTS -> {
                        MyTournamentsView(
                            user = user,
                            tournaments = tournaments,
                            registrations = registrations,
                            onExploreTournamentsClick = {
                                selectedTab = ArenaNavTab.HOME
                            },
                            onTournamentClick = onTournamentClick,
                            modifier = Modifier.fillMaxSize()
                        )
                    }
                    ArenaNavTab.REFERRAL -> {
                        ReferralView(
                            referralCode = referralCode,
                            referralLink = referralLink,
                            stats = referralStats,
                            config = referralConfig,
                            referralItems = referralItems,
                            rewardHistory = referralRewards,
                            modifier = Modifier.fillMaxSize()
                        )
                    }
                    ArenaNavTab.WALLET -> {
                        WalletView(
                            walletBalance = walletBalance,
                            usableBalance = usableBalance,
                            bonusBalance = bonusBalance,
                            referralBalance = referralBalance,
                            transactions = transactions,
                            onDepositClick = onDepositClick,
                            onWithdrawClick = onWithdrawClick,
                            onViewTransactionsClick = onViewTransactionsClick,
                            onRedeemCode = onRedeemCode,
                            onClaimGiftCard = onClaimGiftCard,
                            modifier = Modifier.fillMaxSize()
                        )
                    }
                    ArenaNavTab.PROFILE -> {
                        ProfileView(
                            user = user,
                            onUpdateProfile = onUpdateProfile,
                            onUpdateAvatar = onUpdateAvatar,
                            onLogout = onLogout,
                            modifier = Modifier.fillMaxSize()
                        )
                    }
                }
            }
        }
    }
