package com.example.ui.screens

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.widget.Toast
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
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.data.model.FFFormat
import com.example.data.model.FFMode
import com.example.data.model.Registration
import com.example.data.model.Tournament
import com.example.data.model.TournamentStatus
import com.example.data.model.UserProfile
import com.example.ui.components.StylizedHandwrittenLoader
import com.example.ui.theme.CrimsonNeon
import com.example.ui.theme.ObsidianSurface
import kotlinx.coroutines.delay

// View showing user's registered tournaments and active room credentials
private val CrimsonButtonGradient = Brush.horizontalGradient(
    colors = listOf(
        Color(0xFFFF253A),
        Color(0xFFDC2626)
    )
)

enum class MyTournamentFilter(val label: String) {
    ALL("All"),
    UPCOMING("Upcoming"),
    ACTIVE("Active / Ready"),
    COMPLETED("Played")
}

/**
 * Ultra-clean, minimal, high-grade My Tournaments Screen.
 * Uses the exact same card format as Battle Royale & Clash Squad join view (Entry, Kill, Prize & View button),
 * and features a hanging credentials tag suspended by animated, organic glowing threads
 * with gentle physics-based swaying where 10-digit Room ID & 10-digit Password fit easily.
 */
@Composable
fun MyTournamentsView(
    user: UserProfile?,
    tournaments: List<Tournament>,
    registrations: List<Registration>,
    onExploreTournamentsClick: () -> Unit,
    onTournamentClick: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val clipboardManager = remember {
        context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
    }

    var selectedFilter by remember { mutableStateOf(MyTournamentFilter.ALL) }
    var nowTick by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(Unit) {
        while (true) {
            delay(1000L)
            nowTick = System.currentTimeMillis()
        }
    }

    val userRegisteredPairs = remember(tournaments, registrations, user, nowTick) {
        if (user == null) emptyList()
        else {
            registrations
                .filter { it.userId == user.uid }
                .mapNotNull { reg ->
                    val t = tournaments.find { it.id == reg.tournamentId }
                    if (t != null) reg to t else null
                }
                .sortedWith(
                    compareBy<Pair<Registration, Tournament>> { (_, t) ->
                        val hasCreds = t.areCredentialsReleasedToPlayers(nowTick)
                        when {
                            hasCreds || t.status == TournamentStatus.ROOM_READY -> 0
                            t.status == TournamentStatus.LIVE -> 1
                            t.status == TournamentStatus.VERIFYING -> 2
                            t.status == TournamentStatus.REGISTRATION_OPEN || t.status == TournamentStatus.REGISTRATION_CLOSED || t.status == TournamentStatus.UPCOMING -> 3
                            t.status == TournamentStatus.COMPLETED -> 4
                            t.status == TournamentStatus.SUSPENDED || t.status == TournamentStatus.CANCELLED -> 5
                            else -> 6
                        }
                    }.thenByDescending { it.first.slotNumber }
                )
        }
    }

    val displayedPairs = remember(userRegisteredPairs, selectedFilter, nowTick) {
        when (selectedFilter) {
            MyTournamentFilter.ALL -> userRegisteredPairs
            MyTournamentFilter.UPCOMING -> userRegisteredPairs.filter { (_, t) ->
                val hasCreds = t.areCredentialsReleasedToPlayers(nowTick)
                !hasCreds &&
                    t.status != TournamentStatus.COMPLETED &&
                    t.status != TournamentStatus.LIVE &&
                    t.status != TournamentStatus.VERIFYING &&
                    t.status != TournamentStatus.SUSPENDED &&
                    t.status != TournamentStatus.CANCELLED
            }
            MyTournamentFilter.ACTIVE -> userRegisteredPairs.filter { (_, t) ->
                val hasCreds = t.areCredentialsReleasedToPlayers(nowTick)
                hasCreds || t.status == TournamentStatus.LIVE || t.status == TournamentStatus.ROOM_READY || t.status == TournamentStatus.VERIFYING
            }
            MyTournamentFilter.COMPLETED -> userRegisteredPairs.filter { (_, t) ->
                t.status == TournamentStatus.COMPLETED || t.status == TournamentStatus.VERIFYING || t.status == TournamentStatus.SUSPENDED || t.status == TournamentStatus.CANCELLED
            }
        }
    }

    if (userRegisteredPairs.isEmpty()) {
        Box(
            modifier = modifier
                .fillMaxSize()
                .padding(horizontal = 16.dp, vertical = 32.dp),
            contentAlignment = Alignment.Center
        ) {
            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(6.dp))
                    .border(1.dp, Color(0xFFFF253A).copy(alpha = 0.25f), RoundedCornerShape(6.dp)),
                color = ObsidianSurface
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 20.dp, vertical = 28.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(44.dp)
                            .clip(RoundedCornerShape(6.dp))
                            .background(Color(0x22FF253A))
                            .border(1.dp, Color(0xFFFF253A).copy(alpha = 0.4f), RoundedCornerShape(6.dp)),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Default.EmojiEvents,
                            contentDescription = "No Registrations",
                            tint = Color(0xFFFF4B5C),
                            modifier = Modifier.size(24.dp)
                        )
                    }

                    Text(
                        text = "No Registered Matches",
                        color = Color.White,
                        fontSize = 15.sp,
                        fontWeight = FontWeight.Bold,
                        letterSpacing = 0.3.sp
                    )

                    Text(
                        text = "You haven't registered for any tournaments yet. Browse upcoming Battle Royale or Clash Squad matches to secure your slot.",
                        color = Color(0xFF9CA3AF),
                        fontSize = 12.sp,
                        lineHeight = 16.sp,
                        textAlign = androidx.compose.ui.text.style.TextAlign.Center
                    )

                    Spacer(modifier = Modifier.height(6.dp))

                    Button(
                        onClick = onExploreTournamentsClick,
                        modifier = Modifier
                            .height(38.dp)
                            .clip(RoundedCornerShape(5.dp)),
                        colors = ButtonDefaults.buttonColors(containerColor = Color.Transparent),
                        contentPadding = PaddingValues(0.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .background(CrimsonButtonGradient)
                                .padding(horizontal = 18.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = "EXPLORE MATCHES",
                                color = Color.White,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Bold,
                                letterSpacing = 0.6.sp
                            )
                        }
                    }
                }
            }
        }
    } else {
        LazyColumn(
            modifier = modifier
                .fillMaxSize()
                .padding(horizontal = 12.dp, vertical = 6.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            item {
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 4.dp, vertical = 2.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(7.dp)
                                    .clip(RoundedCornerShape(2.dp))
                                    .background(Color(0xFFFF253A))
                            )
                            Text(
                                text = "MY MATCHES",
                                color = Color(0xFFE5E7EB),
                                fontSize = 13.sp,
                                fontWeight = FontWeight.ExtraBold,
                                letterSpacing = 0.6.sp
                            )
                        }

                        Text(
                            text = "${userRegisteredPairs.size} Registered",
                            color = Color(0xFFFF4B5C),
                            fontSize = 11.5.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                    }

                    LazyRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        contentPadding = PaddingValues(horizontal = 2.dp)
                    ) {
                        items(MyTournamentFilter.values()) { filter ->
                            val isSelected = selectedFilter == filter
                            val count = when (filter) {
                                MyTournamentFilter.ALL -> userRegisteredPairs.size
                                MyTournamentFilter.UPCOMING -> userRegisteredPairs.count { (_, t) ->
                                    val hasCreds = t.areCredentialsReleasedToPlayers(nowTick)
                                    !hasCreds &&
                                        t.status != TournamentStatus.COMPLETED &&
                                        t.status != TournamentStatus.LIVE &&
                                        t.status != TournamentStatus.VERIFYING &&
                                        t.status != TournamentStatus.SUSPENDED &&
                                        t.status != TournamentStatus.CANCELLED
                                }
                                MyTournamentFilter.ACTIVE -> userRegisteredPairs.count { (_, t) ->
                                    val hasCreds = t.areCredentialsReleasedToPlayers(nowTick)
                                    hasCreds || t.status == TournamentStatus.LIVE || t.status == TournamentStatus.ROOM_READY || t.status == TournamentStatus.VERIFYING
                                }
                                MyTournamentFilter.COMPLETED -> userRegisteredPairs.count { (_, t) ->
                                    t.status == TournamentStatus.COMPLETED || t.status == TournamentStatus.VERIFYING || t.status == TournamentStatus.SUSPENDED || t.status == TournamentStatus.CANCELLED
                                }
                            }

                            Surface(
                                shape = RoundedCornerShape(5.dp),
                                color = if (isSelected) Color(0xFF29080F) else Color(0xFF141720),
                                border = BorderStroke(
                                    0.8.dp,
                                    if (isSelected) Color(0xFFFF253A) else Color(0xFF262D3D)
                                ),
                                modifier = Modifier
                                    .height(28.dp)
                                    .clickable { selectedFilter = filter }
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 10.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    Text(
                                        text = filter.label,
                                        color = if (isSelected) Color.White else Color(0xFF9CA3AF),
                                        fontSize = 11.sp,
                                        fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium
                                    )
                                    if (count > 0) {
                                        Text(
                                            text = "($count)",
                                            color = if (isSelected) Color(0xFFFF4B5C) else Color(0xFF6B7280),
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

            if (displayedPairs.isEmpty()) {
                item {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 32.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = "No tournaments in ${selectedFilter.label.lowercase()} section",
                            color = Color(0xFF9CA3AF),
                            fontSize = 12.sp
                        )
                    }
                }
            } else {
                items(displayedPairs, key = { it.first.id }) { (reg, tournament) ->
                    Column(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        // 1. Main Tournament Card (Entry, Kill, Prize & View button)
                        MyTournamentMatchCard(
                            tournament = tournament,
                            registration = reg,
                            onClick = { onTournamentClick(tournament.id) }
                        )

                        // 2. Animated Hanging Cyber-Threads & Credentials Tag
                        HangingCredentialsTag(
                            tournament = tournament,
                            onCopyText = { label, text ->
                                val clip = ClipData.newPlainText(label, text)
                                clipboardManager.setPrimaryClip(clip)
                                Toast.makeText(context, "Copied", Toast.LENGTH_SHORT).show()
                            }
                        )
                    }
                }
            }

            item {
                Spacer(modifier = Modifier.height(24.dp))
            }
        }
    }
}

/**
 * Tournament Card matching Battle Royale / Clash Squad format exactly:
 * Left square image, Title + Slot #, Time • Map • Status,
 * and Bottom row with ENTRY, KILL, PRIZE and VIEW button.
 */
@Composable
private fun MyTournamentMatchCard(
    tournament: Tournament,
    registration: Registration,
    onClick: () -> Unit
) {
    val squareImageRes = when (tournament.mode) {
        FFMode.BATTLE_ROYALE -> R.drawable.square_battle_royale
        FFMode.CLASH_SQUAD -> R.drawable.square_clash_squad
        FFMode.SOLO_VS_SOLO -> R.drawable.square_solo_vs_solo
    }

    val formatLabel = when (tournament.format) {
        FFFormat.SOLO -> "Solo"
        FFFormat.DUO -> "Duo"
        FFFormat.SQUAD -> "Squad"
        FFFormat.DUO_VS_DUO -> "Duo Vs Duo"
        FFFormat.FOUR_VS_FOUR -> "4 Vs 4"
        FFFormat.SIX_VS_SIX -> "6 Vs 6"
        else -> tournament.format.label
    }

    val hasCredentials = tournament.areCredentialsReleasedToPlayers()

    // Status configuration for the map row indicator
    val (statusLabel, statusColor, statusBg, statusBorder) = when {
        tournament.status == TournamentStatus.SUSPENDED || tournament.status == TournamentStatus.CANCELLED ->
            StatusMeta(
                if (tournament.refundIssued) "SUSPENDED • REFUNDED" else "SUSPENDED",
                Color(0xFFEF4444),
                Color(0x26EF4444),
                Color(0xFFEF4444)
            )
        tournament.status == TournamentStatus.VERIFYING ->
            StatusMeta("ROOM DONE • RESULT PENDING", Color(0xFFF59E0B), Color(0x26F59E0B), Color(0xFFF59E0B))
        tournament.status == TournamentStatus.COMPLETED ->
            StatusMeta("PLAYED • COMPLETED", Color(0xFF10B981), Color(0x2210B981), Color(0xFF10B981))
        tournament.status == TournamentStatus.LIVE ->
            StatusMeta("ACTIVE NOW", Color(0xFF10B981), Color(0x2210B981), Color(0xFF10B981))
        hasCredentials || tournament.status == TournamentStatus.ROOM_READY ->
            StatusMeta("ROOM READY", Color(0xFFFF253A), Color(0x26FF253A), Color(0xFFFF253A))
        tournament.status == TournamentStatus.REGISTRATION_CLOSED ->
            StatusMeta("STARTING SOON", Color(0xFFF59E0B), Color(0x26F59E0B), Color(0xFFF59E0B))
        else ->
            StatusMeta("UPCOMING", Color(0xFF38BDF8), Color(0x260284C7), Color(0xFF0284C7))
    }

    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(6.dp))
            .border(
                1.dp,
                if (hasCredentials) Color(0xFFFF253A).copy(alpha = 0.5f) else Color(0xFFFF253A).copy(alpha = 0.3f),
                RoundedCornerShape(6.dp)
            )
            .clickable { onClick() },
        color = ObsidianSurface
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(104.dp)
                    .clip(RoundedCornerShape(6.dp))
                    .background(Color(0xFF14080C))
            ) {
                Image(
                    painter = painterResource(id = squareImageRes),
                    contentDescription = tournament.title,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize()
                )

                Box(
                    modifier = Modifier
                        .matchParentSize()
                        .background(
                            Brush.radialGradient(
                                colors = listOf(
                                    Color.Transparent,
                                    Color.Transparent,
                                    Color(0x99000000)
                                ),
                                radius = 140f
                            )
                        )
                )

                Box(
                    modifier = Modifier
                        .matchParentSize()
                        .border(0.8.dp, Color(0xFFFF253A).copy(alpha = 0.4f), RoundedCornerShape(6.dp))
                )
            }

            Spacer(modifier = Modifier.width(12.dp))

            Column(
                modifier = Modifier
                    .weight(1f)
                    .height(104.dp),
                verticalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = tournament.title,
                        color = Color(0xFFF3F4F6),
                        fontSize = 14.5.sp,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier
                            .weight(1f)
                            .padding(end = 6.dp)
                    )

                    Surface(
                        shape = RoundedCornerShape(4.dp),
                        color = Color(0xFF22080D),
                        border = BorderStroke(0.6.dp, Color(0xFFFF253A).copy(alpha = 0.5f))
                    ) {
                        Text(
                            text = "SLOT #${registration.slotNumber}",
                            color = Color(0xFFFF9AA8),
                            fontSize = 10.5.sp,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                        )
                    }
                }

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 1.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.Schedule,
                        contentDescription = "Time",
                        tint = Color(0xFFFF4B5C),
                        modifier = Modifier.size(11.dp)
                    )
                    Text(
                        text = tournament.scheduledTime,
                        color = Color(0xFF9CA3AF),
                        fontSize = 11.sp
                    )
                    Text(
                        text = "•",
                        color = Color(0xFF4B5563),
                        fontSize = 11.sp
                    )
                    Text(
                        text = "${tournament.mapName} ($formatLabel)",
                        color = Color(0xFFD1D5DB),
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Medium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false)
                    )

                    Spacer(modifier = Modifier.weight(1f))

                    Surface(
                        shape = RoundedCornerShape(3.dp),
                        color = statusBg,
                        border = BorderStroke(0.6.dp, statusBorder.copy(alpha = 0.7f))
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(3.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(5.dp)
                                    .clip(CircleShape)
                                    .background(statusColor)
                            )
                            Text(
                                text = statusLabel,
                                color = statusColor,
                                fontSize = 8.5.sp,
                                fontWeight = FontWeight.ExtraBold,
                                letterSpacing = 0.3.sp
                            )
                        }
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(7.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column {
                            Text(text = "ENTRY", color = Color(0xFF9CA3AF), fontSize = 8.5.sp)
                            Text(
                                text = tournament.entryFee,
                                color = Color(0xFFFF4B5C),
                                fontSize = 11.5.sp,
                                fontWeight = FontWeight.Bold
                            )
                        }

                        Box(
                            modifier = Modifier
                                .width(0.8.dp)
                                .height(16.dp)
                                .background(Color(0xFF371217))
                        )

                        Column {
                            Text(text = "KILL", color = Color(0xFF9CA3AF), fontSize = 8.5.sp)
                            Text(
                                text = tournament.perKill,
                                color = Color(0xFFFBBF24),
                                fontSize = 11.5.sp,
                                fontWeight = FontWeight.Bold
                            )
                        }

                        Box(
                            modifier = Modifier
                                .width(0.8.dp)
                                .height(16.dp)
                                .background(Color(0xFF371217))
                        )

                        Column {
                            Text(text = "PRIZE", color = Color(0xFF9CA3AF), fontSize = 8.5.sp)
                            Text(
                                text = tournament.prizePool,
                                color = Color(0xFF4ADE80),
                                fontSize = 11.5.sp,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }

                    Button(
                        onClick = onClick,
                        shape = RoundedCornerShape(4.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = Color.Transparent),
                        contentPadding = PaddingValues(0.dp),
                        modifier = Modifier.height(28.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .fillMaxHeight()
                                .background(CrimsonButtonGradient)
                                .padding(horizontal = 14.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = "VIEW",
                                color = Color.White,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.ExtraBold,
                                letterSpacing = 0.5.sp
                            )
                        }
                    }
                }
            }
        }
    }
}

private val THREAD_ANCHORS = floatArrayOf(
    0.14f, 0.16f, -6f,
    0.32f, 0.34f,  5f,
    0.50f, 0.50f, -3f,
    0.68f, 0.66f,  6f,
    0.86f, 0.84f, -5f
)

/**
 * Ultra-smooth, lightweight hanging credentials tag:
 * Consolidated single onDraw Canvas implementation for thread and glow animations.
 * Zero recomposition overhead, zero allocations in draw loop, and GPU-driven graphicsLayer sway.
 * Super compact height with zero fluff text, accommodating 10+ digit Room ID and Passwords.
 */
@Composable
private fun HangingCredentialsTag(
    tournament: Tournament,
    onCopyText: (String, String) -> Unit
) {
    val context = LocalContext.current
    val hasCredentials = tournament.areCredentialsReleasedToPlayers()

    val infiniteTransition = rememberInfiniteTransition(label = "tagSway")

    val swayAngleState = infiniteTransition.animateFloat(
        initialValue = -1.8f,
        targetValue = 1.8f,
        animationSpec = infiniteRepeatable(
            animation = tween(2600, easing = EaseInOutSine),
            repeatMode = RepeatMode.Reverse
        ),
        label = "swayAngle"
    )

    val swayOffsetState = infiniteTransition.animateFloat(
        initialValue = -2.5f,
        targetValue = 2.5f,
        animationSpec = infiniteRepeatable(
            animation = tween(2600, easing = EaseInOutSine),
            repeatMode = RepeatMode.Reverse
        ),
        label = "swayOffset"
    )

    val threadBatchPath = remember { Path() }

    val glowColor = remember { Color(0x47FF253A) }
    val glowStroke = remember { Stroke(width = 2.4f) }
    val coreStroke = remember { Stroke(width = 1.1f) }
    val threadBrush = remember {
        Brush.verticalGradient(
            listOf(Color(0xFFFF4B5C), Color(0xFFDC2626), Color(0xFF7F1D1D))
        )
    }
    val rivetOuterColor = remember { Color(0xFFFF253A) }
    val rivetInnerColor = remember { Color(0xFF14080C) }

    Column(
        modifier = Modifier.fillMaxWidth(),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Canvas(
            modifier = Modifier
                .fillMaxWidth()
                .height(16.dp)
        ) {
            val w = size.width
            val h = size.height
            val offset = swayOffsetState.value

            threadBatchPath.reset()

            val stride = 3
            val count = THREAD_ANCHORS.size / stride
            for (i in 0 until count) {
                val topFactor = THREAD_ANCHORS[i * stride]
                val bottomFactor = THREAD_ANCHORS[i * stride + 1]
                val curveSlack = THREAD_ANCHORS[i * stride + 2]

                val startX = w * topFactor
                val endX = (w * bottomFactor) + (offset * 1.5f)

                threadBatchPath.moveTo(startX, 0f)
                threadBatchPath.cubicTo(
                    startX + curveSlack + (offset * 0.8f), h * 0.45f,
                    endX - (curveSlack * 0.8f), h * 0.75f,
                    endX, h
                )
            }

            // 1. Single draw call for all ambient thread glows
            drawPath(
                path = threadBatchPath,
                color = glowColor,
                style = glowStroke
            )

            // 2. Single draw call for all sharp cyber-threads
            drawPath(
                path = threadBatchPath,
                brush = threadBrush,
                style = coreStroke
            )

            // 3. Anchors / Connection rivets
            for (i in 0 until count) {
                val topFactor = THREAD_ANCHORS[i * stride]
                val bottomFactor = THREAD_ANCHORS[i * stride + 1]
                val startX = w * topFactor
                val endX = (w * bottomFactor) + (offset * 1.5f)

                drawCircle(color = rivetOuterColor, radius = 2.dp.toPx(), center = androidx.compose.ui.geometry.Offset(startX, 0f))
                drawCircle(color = rivetInnerColor, radius = 1.dp.toPx(), center = androidx.compose.ui.geometry.Offset(startX, 0f))

                drawCircle(color = rivetOuterColor, radius = 2.dp.toPx(), center = androidx.compose.ui.geometry.Offset(endX, h))
                drawCircle(color = rivetInnerColor, radius = 1.dp.toPx(), center = androidx.compose.ui.geometry.Offset(endX, h))
            }
        }

        Surface(
            modifier = Modifier
                .fillMaxWidth(0.94f)
                .graphicsLayer {
                    rotationZ = swayAngleState.value
                    transformOrigin = TransformOrigin(0.5f, 0f)
                    translationX = swayOffsetState.value * 1.5f
                }
                .clip(RoundedCornerShape(5.dp))
                .border(
                    width = 0.9.dp,
                    brush = if (hasCredentials) {
                        Brush.horizontalGradient(
                            listOf(
                                Color(0xFFFF253A).copy(alpha = 0.65f),
                                Color(0xFF991424),
                                Color(0xFFFF253A).copy(alpha = 0.65f)
                            )
                        )
                    } else {
                        Brush.horizontalGradient(
                            listOf(
                                Color(0xFFF59E0B).copy(alpha = 0.45f),
                                Color(0xFF2E2414),
                                Color(0xFFF59E0B).copy(alpha = 0.45f)
                            )
                        )
                    },
                    shape = RoundedCornerShape(5.dp)
                ),
            color = Color(0xFF10080D)
        ) {
            if (hasCredentials) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(36.dp)
                        .padding(horizontal = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxHeight()
                            .clip(RoundedCornerShape(4.dp))
                            .background(Color(0xFF190910))
                            .clickable { onCopyText("Room ID", tournament.roomId) }
                            .padding(horizontal = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(5.dp),
                            modifier = Modifier.weight(1f)
                        ) {
                            Text(
                                text = "ID:",
                                color = Color(0xFFFF4B5C),
                                fontSize = 10.sp,
                                fontWeight = FontWeight.Black
                            )
                            Text(
                                text = tournament.roomId,
                                color = Color.White,
                                fontSize = 13.sp,
                                fontWeight = FontWeight.ExtraBold,
                                fontFamily = FontFamily.Monospace,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }

                        Icon(
                            imageVector = Icons.Default.ContentCopy,
                            contentDescription = "Copy Room ID",
                            tint = Color(0xFFFF4B5C),
                            modifier = Modifier.size(12.dp)
                        )
                    }

                    Spacer(modifier = Modifier.width(8.dp))

                    // Room Password Section (Clickable to copy)
                    Row(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxHeight()
                            .clip(RoundedCornerShape(4.dp))
                            .background(Color(0xFF200913))
                            .clickable { onCopyText("Password", tournament.roomPassword) }
                            .padding(horizontal = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(5.dp),
                            modifier = Modifier.weight(1f)
                        ) {
                            Text(
                                text = "PASS:",
                                color = Color(0xFFFF7A88),
                                fontSize = 10.sp,
                                fontWeight = FontWeight.Black
                            )
                            Text(
                                text = tournament.roomPassword,
                                color = Color(0xFFFF6E80),
                                fontSize = 13.sp,
                                fontWeight = FontWeight.ExtraBold,
                                fontFamily = FontFamily.Monospace,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }

                        Icon(
                            imageVector = Icons.Default.Key,
                            contentDescription = "Copy Password",
                            tint = Color(0xFFFF7A88),
                            modifier = Modifier.size(12.dp)
                        )
                    }
                }
            } else if (tournament.status == TournamentStatus.VERIFYING) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(32.dp)
                        .padding(horizontal = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.Center
                ) {
                    Icon(
                        imageVector = Icons.Default.Flag,
                        contentDescription = "Room Done",
                        tint = Color(0xFFFBBF24),
                        modifier = Modifier.size(12.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = "ROOM DONE • RESULT PENDING FROM ADMIN",
                        color = Color(0xFFFBBF24),
                        fontSize = 10.sp,
                        fontWeight = FontWeight.ExtraBold,
                        letterSpacing = 0.4.sp
                    )
                }
            } else if (tournament.status == TournamentStatus.SUSPENDED || tournament.status == TournamentStatus.CANCELLED) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(34.dp)
                        .padding(horizontal = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.Center
                ) {
                    Icon(
                        imageVector = Icons.Default.Block,
                        contentDescription = "Suspended",
                        tint = Color(0xFFF87171),
                        modifier = Modifier.size(12.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = buildString {
                            append("SUSPENDED: ")
                            append(tournament.suspendReason.ifBlank { "Room Cancelled" })
                            if (tournament.refundIssued) append(" • REFUNDED")
                        },
                        color = Color(0xFFF87171),
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            } else if (tournament.status == TournamentStatus.COMPLETED) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(32.dp)
                        .padding(horizontal = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.Center
                ) {
                    Icon(
                        imageVector = Icons.Default.EmojiEvents,
                        contentDescription = "Completed",
                        tint = Color(0xFF4ADE80),
                        modifier = Modifier.size(12.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = "OFFICIAL STANDINGS PUBLISHED • TAP VIEW",
                        color = Color(0xFF4ADE80),
                        fontSize = 10.sp,
                        fontWeight = FontWeight.ExtraBold,
                        letterSpacing = 0.4.sp
                    )
                }
            } else {
                // Ultra-Compact Waiting State (15-Minute Pre-Schedule Lock)
                val releaseLabel = tournament.roomReleaseTime.ifBlank { "15m before start" }
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(32.dp)
                        .clickable {
                            Toast.makeText(
                                context,
                                "Room ID & Password auto-release 15 minutes before match time ($releaseLabel)",
                                Toast.LENGTH_SHORT
                            ).show()
                        }
                        .padding(horizontal = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.Center
                ) {
                    Icon(
                        imageVector = Icons.Default.LockClock,
                        contentDescription = "Locked",
                        tint = Color(0xFFFBBF24),
                        modifier = Modifier.size(12.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = "ROOM ID & PASS UNLOCK AT $releaseLabel",
                        color = Color(0xFFFBBF24),
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Bold,
                        letterSpacing = 0.4.sp
                    )
                    Text(
                        text = " (15m before start)",
                        color = Color(0xFF9CA3AF),
                        fontSize = 9.sp
                    )
                }
            }
        }
    }
}

private data class StatusMeta(
    val label: String,
    val color: Color,
    val background: Color,
    val border: Color
)
