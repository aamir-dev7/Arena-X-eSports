package com.example.ui.screens

import android.content.Intent
import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.data.model.*
import com.example.ui.components.ArenaBottomNavBar
import com.example.ui.components.ArenaNavTab
import com.example.ui.components.clickableWithBounce
import com.example.ui.theme.*
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

// Screen displaying user referral statistics, invite codes, and commission rewards
private enum class ReferralTabOption {
    INVITED_USERS,
    REWARDS_HISTORY
}

@Composable
fun ReferralScreen(
    referralCode: String,
    referralLink: String,
    stats: ReferralStats,
    config: ReferralConfig,
    referralItems: List<ReferralItem>,
    rewardHistory: List<ReferralRewardHistoryItem>,
    onBackClick: () -> Unit = {},
    onTabSelected: (ArenaNavTab) -> Unit = {},
    showBack: Boolean = false,
    modifier: Modifier = Modifier
) {
    Scaffold(
        topBar = {
            ReferralHeader(showBack = showBack, onBackClick = onBackClick)
        },
        bottomBar = {
            ArenaBottomNavBar(
                selectedTab = ArenaNavTab.REFERRAL,
                onTabSelected = onTabSelected
            )
        },
        containerColor = ObsidianCanvas
    ) { padding ->
        ReferralView(
            referralCode = referralCode,
            referralLink = referralLink,
            stats = stats,
            config = config,
            referralItems = referralItems,
            rewardHistory = rewardHistory,
            modifier = modifier.padding(padding)
        )
    }
}

@Composable
fun ReferralView(
    referralCode: String,
    referralLink: String,
    stats: ReferralStats,
    config: ReferralConfig,
    referralItems: List<ReferralItem>,
    rewardHistory: List<ReferralRewardHistoryItem>,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val clipboardManager = LocalClipboardManager.current
    val scope = rememberCoroutineScope()

    var activeTab by remember { mutableStateOf(ReferralTabOption.INVITED_USERS) }
    var copyFeedbackMessage by remember { mutableStateOf<String?>(null) }

    fun copyReferralLink() {
        clipboardManager.setText(AnnotatedString(referralLink))
        copyFeedbackMessage = "Referral link copied to clipboard!"
        scope.launch {
            delay(2200)
            copyFeedbackMessage = null
        }
    }

    fun shareReferral() {
        val sendIntent = Intent().apply {
            action = Intent.ACTION_SEND
            putExtra(
                Intent.EXTRA_TEXT,
                "Join competitive Free Fire MAX tournaments on Arena X! Use my referral code: $referralCode\nRegister here: $referralLink"
            )
            type = "text/plain"
        }
        val shareIntent = Intent.createChooser(sendIntent, "Share Referral Code")
        context.startActivity(shareIntent)
    }

    Box(
        modifier = modifier.fillMaxSize()
    ) {
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 14.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
            contentPadding = PaddingValues(top = 10.dp, bottom = 24.dp)
        ) {
            item {
                ReferralBannerCard(
                    referralCode = referralCode,
                    onCopyClick = { copyReferralLink() },
                    onShareClick = { shareReferral() }
                )
            }

            item {
                ReferralStatisticsRow(stats = stats)
            }

            item {
                HowItWorksCompactSection()
            }

            item {
                CommissionCardsSection(config = config)
            }

            item {
                ReferralTabsRow(
                    selectedOption = activeTab,
                    onOptionSelected = { activeTab = it },
                    invitedCount = referralItems.size,
                    rewardsCount = rewardHistory.size
                )
            }

            item {
                AnimatedContent(
                    targetState = activeTab,
                    transitionSpec = {
                        (fadeIn(animationSpec = tween(200)) +
                                scaleIn(
                                    initialScale = 0.95f,
                                    animationSpec = spring(
                                        dampingRatio = Spring.DampingRatioMediumBouncy,
                                        stiffness = Spring.StiffnessMedium
                                    )
                                )) togetherWith
                                (fadeOut(animationSpec = tween(140)) +
                                        scaleOut(
                                            targetScale = 1.02f,
                                            animationSpec = tween(140)
                                        ))
                    },
                    label = "ReferralTabContentTransition"
                ) { currentTab ->
                    Column(
                        modifier = Modifier.fillMaxWidth(),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        when (currentTab) {
                            ReferralTabOption.INVITED_USERS -> {
                                if (referralItems.isEmpty()) {
                                    EmptyStateCard(
                                        title = "NO SQUAD OPERATIVES YET",
                                        subtitle = "Share your code to recruit squadmates and earn instant 10% commission on every deposit & tournament match!",
                                        onShareClick = { shareReferral() }
                                    )
                                } else {
                                    referralItems.forEach { item ->
                                        InvitedUserRow(item = item)
                                    }
                                }
                            }
                            ReferralTabOption.REWARDS_HISTORY -> {
                                if (rewardHistory.isEmpty()) {
                                    EmptyStateCard(
                                        title = "NO REWARDS LOGGED YET",
                                        subtitle = "When your invited players participate in tournaments or deposit cash, your real-time earnings ledger will be recorded here.",
                                        onShareClick = { shareReferral() }
                                    )
                                } else {
                                    rewardHistory.forEach { history ->
                                        RewardHistoryRow(history = history)
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

        AnimatedVisibility(
            visible = copyFeedbackMessage != null,
            enter = fadeIn() + slideInVertically(initialOffsetY = { -40 }),
            exit = fadeOut() + slideOutVertically(targetOffsetY = { -40 }),
            modifier = Modifier
                .align(Alignment.TopCenter)
                .padding(top = 12.dp)
        ) {
            copyFeedbackMessage?.let { msg ->
                Surface(
                    color = Color(0xFF130508),
                    shape = RoundedCornerShape(8.dp),
                    border = BorderStroke(1.2.dp, CrimsonNeon),
                    shadowElevation = 12.dp
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 9.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.CheckCircle,
                            contentDescription = null,
                            tint = CrimsonNeon,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = msg,
                            color = TextPrimary,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
            }
        }
    }
}

@Composable
fun ReferralHeader(
    showBack: Boolean = false,
    onBackClick: () -> Unit = {}
) {
    Surface(
        color = ObsidianSurface,
        modifier = Modifier
            .fillMaxWidth()
            .statusBarsPadding(),
        border = BorderStroke(0.8.dp, BorderSubtle)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(50.dp)
                .padding(horizontal = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                if (showBack) {
                    IconButton(
                        onClick = onBackClick,
                        modifier = Modifier.size(36.dp)
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = "Back",
                            tint = TextPrimary,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                }

                Text(
                    text = "REFERRAL & EARN",
                    color = Color.White,
                    fontFamily = RussoOneFont,
                    fontSize = 17.sp,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = 0.8.sp
                )
            }

            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(5.dp),
                modifier = Modifier
                    .clip(RoundedCornerShape(12.dp))
                    .background(Color(0xFF24060B))
                    .border(0.8.dp, CrimsonNeon.copy(alpha = 0.6f), RoundedCornerShape(12.dp))
                    .padding(horizontal = 8.dp, vertical = 4.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(6.dp)
                        .clip(CircleShape)
                        .background(CrimsonNeon)
                )
                Text(
                    text = "10% COMMISSION",
                    color = CrimsonNeon,
                    fontSize = 9.sp,
                    fontWeight = FontWeight.ExtraBold,
                    letterSpacing = 0.5.sp
                )
            }
        }
    }
}

@Composable
private fun ReferralBannerCard(
    referralCode: String,
    onCopyClick: () -> Unit,
    onShareClick: () -> Unit
) {
    val infiniteTransition = rememberInfiniteTransition(label = "bannerShimmer")
    val shimmerOffset by infiniteTransition.animateFloat(
        initialValue = -500f,
        targetValue = 1200f,
        animationSpec = infiniteRepeatable(
            animation = tween(2600, easing = LinearEasing)
        ),
        label = "shimmerOffset"
    )

    val pulsingGlow by infiniteTransition.animateFloat(
        initialValue = 0.5f,
        targetValue = 1.0f,
        animationSpec = infiniteRepeatable(
            animation = tween(800, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "pulsingGlow"
    )

    val borderBrush = Brush.linearGradient(
        colors = listOf(
            Color(0xFFFF253A),
            Color(0xFF8B1220),
            Color(0xFFFF7A88),
            Color(0xFFFF253A)
        ),
        start = Offset(shimmerOffset, 0f),
        end = Offset(shimmerOffset + 450f, 400f)
    )

    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .height(172.dp)
            .clip(RoundedCornerShape(12.dp))
            .border(1.5.dp, borderBrush, RoundedCornerShape(12.dp))
            .shadow(12.dp, RoundedCornerShape(12.dp), spotColor = Color(0xFFFF253A)),
        color = Color(0xFF0F0407)
    ) {
        Box(modifier = Modifier.fillMaxSize()) {
            Image(
                painter = painterResource(id = R.drawable.referral_hero_art),
                contentDescription = "Arena Referral Hero Artwork",
                contentScale = ContentScale.Crop,
                alignment = Alignment.CenterEnd,
                modifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer { alpha = 0.88f }
            )

            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(
                        Brush.horizontalGradient(
                            colors = listOf(
                                Color(0xFF0A0204).copy(alpha = 0.98f),
                                Color(0xFF0A0204).copy(alpha = 0.88f),
                                Color(0xFF0D0306).copy(alpha = 0.35f),
                                Color.Transparent
                            )
                        )
                    )
            )

            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(
                        Brush.verticalGradient(
                            colors = listOf(
                                Color.Transparent,
                                Color(0xFF0A0204).copy(alpha = 0.70f)
                            )
                        )
                    )
            )

            Column(
                modifier = Modifier
                    .fillMaxHeight()
                    .fillMaxWidth(0.68f)
                    .padding(horizontal = 14.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(5.dp),
                    modifier = Modifier
                        .clip(RoundedCornerShape(4.dp))
                        .background(Color(0xFF2E090F))
                        .border(0.8.dp, CrimsonNeon.copy(alpha = pulsingGlow), RoundedCornerShape(4.dp))
                        .padding(horizontal = 6.dp, vertical = 3.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(6.dp)
                            .clip(RoundedCornerShape(1.dp))
                            .background(CrimsonNeon.copy(alpha = pulsingGlow))
                    )
                    Text(
                        text = "10% LIFETIME CASHBACK",
                        color = Color.White,
                        fontSize = 8.5.sp,
                        fontWeight = FontWeight.ExtraBold,
                        letterSpacing = 0.5.sp
                    )
                }

                Column {
                    Text(
                        text = "YOUR REFERRAL CODE",
                        fontSize = 9.sp,
                        fontWeight = FontWeight.Bold,
                        color = Color(0xFF9CA3AF),
                        letterSpacing = 1.sp
                    )

                    Spacer(modifier = Modifier.height(3.dp))

                    Surface(
                        color = Color(0xFF050102).copy(alpha = 0.92f),
                        shape = RoundedCornerShape(6.dp),
                        border = BorderStroke(1.2.dp, CrimsonNeon)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                        ) {
                            Text(
                                text = referralCode,
                                color = Color.White,
                                fontSize = 16.sp,
                                fontWeight = FontWeight.Black,
                                fontFamily = FontFamily.Monospace,
                                letterSpacing = 2.5.sp
                            )
                        }
                    }
                }

                Row(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Surface(
                        shape = RoundedCornerShape(6.dp),
                        color = CrimsonNeon,
                        modifier = Modifier
                            .height(32.dp)
                            .clickableWithBounce(scaleDown = 0.92f) { onCopyClick() }
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                            modifier = Modifier.padding(horizontal = 10.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.ContentCopy,
                                contentDescription = "Copy Link",
                                tint = Color.White,
                                modifier = Modifier.size(13.dp)
                            )
                            Text(
                                text = "Copy Link",
                                color = Color.White,
                                fontSize = 10.5.sp,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }

                    Surface(
                        shape = RoundedCornerShape(6.dp),
                        color = Color(0xFF1B1F2A),
                        border = BorderStroke(1.dp, BorderSubtle),
                        modifier = Modifier
                            .height(32.dp)
                            .clickableWithBounce(scaleDown = 0.92f) { onShareClick() }
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                            modifier = Modifier.padding(horizontal = 10.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.Share,
                                contentDescription = "Share",
                                tint = TextPrimary,
                                modifier = Modifier.size(13.dp)
                            )
                            Text(
                                text = "Share",
                                color = TextPrimary,
                                fontSize = 10.5.sp,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ReferralStatisticsRow(stats: ReferralStats) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        StatItem(
            icon = Icons.Default.GroupAdd,
            label = "Total Invites",
            value = stats.totalInvites.toString(),
            accentColor = CrimsonNeon,
            modifier = Modifier.weight(1f)
        )

        StatItem(
            icon = Icons.Default.AccountBalanceWallet,
            label = "Deposited",
            value = "₹${stats.totalDeposited.toInt()}",
            accentColor = Color(0xFF3B82F6),
            modifier = Modifier.weight(1f)
        )

        StatItem(
            icon = Icons.Default.MonetizationOn,
            label = "Total Earning",
            value = "₹${stats.totalEarning.toInt()}",
            accentColor = Color(0xFF10B981),
            modifier = Modifier.weight(1f)
        )
    }
}

@Composable
private fun StatItem(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    value: String,
    accentColor: Color,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier
            .clip(RoundedCornerShape(8.dp))
            .border(1.dp, accentColor.copy(alpha = 0.35f), RoundedCornerShape(8.dp))
            .clickableWithBounce(scaleDown = 0.94f, hoverScale = 1.04f) {},
        color = Color(0xFF12141C)
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 10.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            Box(
                modifier = Modifier
                    .size(28.dp)
                    .clip(RoundedCornerShape(6.dp))
                    .background(accentColor.copy(alpha = 0.15f)),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = accentColor,
                    modifier = Modifier.size(15.dp)
                )
            }

            Spacer(modifier = Modifier.height(5.dp))

            Text(
                text = label,
                fontSize = 9.5.sp,
                fontWeight = FontWeight.Medium,
                color = TextSecondary,
                maxLines = 1
            )

            Spacer(modifier = Modifier.height(2.dp))

            Text(
                text = value,
                fontSize = 14.sp,
                fontWeight = FontWeight.Black,
                color = Color.White
            )
        }
    }
}

@Composable
private fun HowItWorksCompactSection() {
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(8.dp))
            .border(1.dp, BorderCrimsonSubtle, RoundedCornerShape(8.dp)),
        color = Color(0xFF12141C)
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "HOW REFERRAL WORKS",
                    fontSize = 10.sp,
                    fontWeight = FontWeight.Bold,
                    color = CrimsonNeon,
                    letterSpacing = 0.8.sp
                )
                Text(
                    text = "AUTO CREDITED",
                    fontSize = 8.5.sp,
                    fontWeight = FontWeight.ExtraBold,
                    color = Color(0xFF10B981)
                )
            }

            Spacer(modifier = Modifier.height(8.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                StepItem(number = "1", title = "Share Link")
                StepConnector()
                StepItem(number = "2", title = "Friend Joins")
                StepConnector()
                StepItem(number = "3", title = "Plays Match")
                StepConnector()
                StepItem(number = "4", title = "Earn Cash")
            }
        }
    }
}

@Composable
private fun StepItem(number: String, title: String) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Surface(
            color = Color(0xFF24060B),
            shape = RoundedCornerShape(4.dp),
            border = BorderStroke(1.dp, CrimsonNeon),
            modifier = Modifier.size(20.dp)
        ) {
            Box(contentAlignment = Alignment.Center) {
                Text(
                    text = number,
                    color = CrimsonNeon,
                    fontSize = 10.sp,
                    fontWeight = FontWeight.Black
                )
            }
        }
        Spacer(modifier = Modifier.height(4.dp))
        Text(
            text = title,
            fontSize = 9.sp,
            fontWeight = FontWeight.SemiBold,
            color = Color(0xFFD1D5DB)
        )
    }
}

@Composable
private fun StepConnector() {
    Icon(
        imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
        contentDescription = null,
        tint = CrimsonNeon.copy(alpha = 0.6f),
        modifier = Modifier.size(14.dp)
    )
}

@Composable
private fun CommissionCardsSection(config: ReferralConfig) {
    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Text(
            text = "COMMISSION TIERS",
            fontSize = 10.sp,
            fontWeight = FontWeight.Bold,
            color = Color(0xFF9CA3AF),
            letterSpacing = 0.8.sp
        )

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Surface(
                modifier = Modifier
                    .weight(1f)
                    .clip(RoundedCornerShape(8.dp))
                    .border(1.2.dp, CrimsonNeon.copy(alpha = 0.7f), RoundedCornerShape(8.dp))
                    .clickableWithBounce(scaleDown = 0.95f, hoverScale = 1.03f) {},
                color = Color(0xFF16060A)
            ) {
                Column(
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 10.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "Direct Cut",
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold,
                            color = Color.White
                        )
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(3.dp))
                                .background(CrimsonNeon)
                                .padding(horizontal = 4.dp, vertical = 1.dp)
                        ) {
                            Text(
                                text = "INSTANT",
                                color = Color.White,
                                fontSize = 7.5.sp,
                                fontWeight = FontWeight.Black
                            )
                        }
                    }

                    Spacer(modifier = Modifier.height(3.dp))

                    Text(
                        text = "${config.directCommissionRate.toInt()}%",
                        fontSize = 20.sp,
                        fontWeight = FontWeight.Black,
                        color = CrimsonNeon
                    )

                    Spacer(modifier = Modifier.height(2.dp))

                    Text(
                        text = "On player entry & cash deposit",
                        fontSize = 8.5.sp,
                        color = Color(0xFF9CA3AF)
                    )
                }
            }

            Surface(
                modifier = Modifier
                    .weight(1f)
                    .clip(RoundedCornerShape(8.dp))
                    .border(1.dp, BorderSubtle, RoundedCornerShape(8.dp))
                    .clickableWithBounce(scaleDown = 0.95f, hoverScale = 1.03f) {},
                color = Color(0xFF12141C)
            ) {
                Column(
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 10.dp)
                ) {
                    Text(
                        text = "Milestone Bonus",
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                        color = Color.White
                    )

                    Spacer(modifier = Modifier.height(3.dp))

                    Text(
                        text = "${config.organizerBonusRate.toInt()}%",
                        fontSize = 20.sp,
                        fontWeight = FontWeight.Black,
                        color = Color(0xFF38BDF8)
                    )

                    Spacer(modifier = Modifier.height(2.dp))

                    Text(
                        text = "Tournament qualifier bonus",
                        fontSize = 8.5.sp,
                        color = Color(0xFF9CA3AF)
                    )
                }
            }
        }
    }
}

@Composable
private fun ReferralTabsRow(
    selectedOption: ReferralTabOption,
    onOptionSelected: (ReferralTabOption) -> Unit,
    invitedCount: Int,
    rewardsCount: Int
) {
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(8.dp))
            .border(1.dp, BorderSubtle, RoundedCornerShape(8.dp)),
        color = Color(0xFF0F1117)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(4.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            val isInvitedSelected = selectedOption == ReferralTabOption.INVITED_USERS
            Surface(
                modifier = Modifier
                    .weight(1f)
                    .clickableWithBounce(scaleDown = 0.94f) { onOptionSelected(ReferralTabOption.INVITED_USERS) },
                color = if (isInvitedSelected) CrimsonNeon else Color.Transparent,
                shape = RoundedCornerShape(6.dp)
            ) {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier.padding(vertical = 8.dp)
                ) {
                    Text(
                        text = "Invited Users ($invitedCount)",
                        fontSize = 11.5.sp,
                        fontWeight = if (isInvitedSelected) FontWeight.ExtraBold else FontWeight.Medium,
                        color = if (isInvitedSelected) Color.White else TextSecondary
                    )
                }
            }

            val isRewardsSelected = selectedOption == ReferralTabOption.REWARDS_HISTORY
            Surface(
                modifier = Modifier
                    .weight(1f)
                    .clickableWithBounce(scaleDown = 0.94f) { onOptionSelected(ReferralTabOption.REWARDS_HISTORY) },
                color = if (isRewardsSelected) CrimsonNeon else Color.Transparent,
                shape = RoundedCornerShape(6.dp)
            ) {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier.padding(vertical = 8.dp)
                ) {
                    Text(
                        text = "Rewards History ($rewardsCount)",
                        fontSize = 11.5.sp,
                        fontWeight = if (isRewardsSelected) FontWeight.ExtraBold else FontWeight.Medium,
                        color = if (isRewardsSelected) Color.White else TextSecondary
                    )
                }
            }
        }
    }
}

@Composable
private fun InvitedUserRow(item: ReferralItem) {
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(8.dp))
            .border(1.dp, BorderCrimsonSubtle, RoundedCornerShape(8.dp)),
        color = Color(0xFF13151E)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Surface(
                color = Color(0xFF22080D),
                shape = RoundedCornerShape(6.dp),
                border = BorderStroke(1.dp, CrimsonNeon.copy(alpha = 0.5f)),
                modifier = Modifier.size(34.dp)
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = Icons.Default.Person,
                        contentDescription = null,
                        tint = CrimsonNeon,
                        modifier = Modifier.size(17.dp)
                    )
                }
            }

            Spacer(modifier = Modifier.width(10.dp))

            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = item.referredUsername,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Bold,
                    color = Color.White
                )
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = "${item.joinDate} • ${item.qualifyingAction}",
                    fontSize = 9.sp,
                    color = Color(0xFF9CA3AF),
                    maxLines = 1
                )
            }

            Spacer(modifier = Modifier.width(8.dp))

            Column(horizontalAlignment = Alignment.End) {
                val (statusBg, statusFg) = when (item.status) {
                    ReferralStatus.REWARDED -> Color(0xFF0F3A22) to Color(0xFF10B981)
                    ReferralStatus.COMPLETED -> Color(0xFF0D2847) to Color(0xFF3B82F6)
                    ReferralStatus.PENDING -> Color(0xFF38260D) to Color(0xFFF59E0B)
                    ReferralStatus.REJECTED -> Color(0xFF3A1116) to Color(0xFFEF4444)
                }

                Surface(
                    color = statusBg,
                    shape = RoundedCornerShape(4.dp)
                ) {
                    Text(
                        text = item.status.label,
                        color = statusFg,
                        fontSize = 8.5.sp,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                    )
                }

                val totalRowReward = item.commissionEarned + item.rewardAmount
                if (totalRowReward > 0.0) {
                    Spacer(modifier = Modifier.height(2.dp))
                    Text(
                        text = "+₹${totalRowReward.toInt()}",
                        color = CrimsonNeon,
                        fontSize = 11.5.sp,
                        fontWeight = FontWeight.Black
                    )
                }
            }

            Spacer(modifier = Modifier.width(4.dp))

            Icon(
                imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                contentDescription = null,
                tint = Color(0xFF6B7280),
                modifier = Modifier.size(14.dp)
            )
        }
    }
}

@Composable
private fun RewardHistoryRow(history: ReferralRewardHistoryItem) {
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(8.dp))
            .border(1.dp, BorderCrimsonSubtle, RoundedCornerShape(8.dp)),
        color = Color(0xFF13151E)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Surface(
                color = Color(0xFF0F2C1E),
                shape = RoundedCornerShape(6.dp),
                border = BorderStroke(1.dp, Color(0xFF10B981).copy(alpha = 0.5f)),
                modifier = Modifier.size(34.dp)
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = Icons.Default.Paid,
                        contentDescription = null,
                        tint = Color(0xFF10B981),
                        modifier = Modifier.size(17.dp)
                    )
                }
            }

            Spacer(modifier = Modifier.width(10.dp))

            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = history.rewardType,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Bold,
                    color = Color.White
                )
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = "${history.date} • ${history.referenceUser}",
                    fontSize = 9.sp,
                    color = Color(0xFF9CA3AF)
                )
            }

            Spacer(modifier = Modifier.width(8.dp))

            Column(horizontalAlignment = Alignment.End) {
                val (statusBg, statusFg) = when (history.status) {
                    RewardStatus.PAID -> Color(0xFF0F3A22) to Color(0xFF10B981)
                    RewardStatus.APPROVED -> Color(0xFF0D2847) to Color(0xFF3B82F6)
                    RewardStatus.PENDING -> Color(0xFF38260D) to Color(0xFFF59E0B)
                    RewardStatus.REJECTED -> Color(0xFF3A1116) to Color(0xFFEF4444)
                }

                Surface(
                    color = statusBg,
                    shape = RoundedCornerShape(4.dp)
                ) {
                    Text(
                        text = history.status.label,
                        color = statusFg,
                        fontSize = 8.5.sp,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                    )
                }

                Spacer(modifier = Modifier.height(2.dp))

                Text(
                    text = "+₹${history.amount.toInt()}",
                    color = Color(0xFF10B981),
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Black
                )
            }
        }
    }
}

@Composable
private fun EmptyStateCard(
    title: String,
    subtitle: String,
    onShareClick: () -> Unit
) {
    val infiniteTransition = rememberInfiniteTransition(label = "emptyRadar")
    val pulseScale by infiniteTransition.animateFloat(
        initialValue = 0.85f,
        targetValue = 1.15f,
        animationSpec = infiniteRepeatable(
            animation = tween(1400, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "radarPulse"
    )

    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .border(1.dp, BorderCrimsonSubtle, RoundedCornerShape(10.dp)),
        color = Color(0xFF11131B)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 24.dp, horizontal = 18.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            Box(
                modifier = Modifier
                    .size(52.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(Color(0xFF26080E))
                    .border(1.dp, CrimsonNeon.copy(alpha = 0.6f), RoundedCornerShape(10.dp)),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Default.Share,
                    contentDescription = null,
                    tint = CrimsonNeon,
                    modifier = Modifier.size(22.dp)
                )
            }

            Spacer(modifier = Modifier.height(14.dp))

            Text(
                text = title,
                color = Color.White,
                fontSize = 13.sp,
                fontWeight = FontWeight.Bold,
                letterSpacing = 0.6.sp
            )

            Spacer(modifier = Modifier.height(5.dp))

            Text(
                text = subtitle,
                color = Color(0xFF9CA3AF),
                fontSize = 10.5.sp,
                lineHeight = 15.sp,
                textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                modifier = Modifier.padding(horizontal = 8.dp)
            )

            Spacer(modifier = Modifier.height(14.dp))

            Surface(
                shape = RoundedCornerShape(6.dp),
                color = CrimsonNeon,
                modifier = Modifier
                    .height(34.dp)
                    .clickableWithBounce { onShareClick() }
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    modifier = Modifier.padding(horizontal = 14.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.Share,
                        contentDescription = "Share",
                        tint = Color.White,
                        modifier = Modifier.size(13.dp)
                    )
                    Text(
                        text = "INVITE FRIENDS NOW",
                        color = Color.White,
                        fontSize = 10.5.sp,
                        fontWeight = FontWeight.Black,
                        letterSpacing = 0.5.sp
                    )
                }
            }
        }
    }
}
