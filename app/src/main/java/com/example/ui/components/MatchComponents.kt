package com.example.ui.components

import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.R
import com.example.data.model.FFFormat
import com.example.data.model.FFMode
import com.example.data.model.Tournament
import com.example.ui.theme.ObsidianSurface
import kotlinx.coroutines.launch

// Reusable tournament match cards and registration dialogs
val PremiumRedGradient = Brush.linearGradient(
    colors = listOf(
        Color(0xFFFF253A), // Neon Crimson
        Color(0xFFB91C1C), // Deep Ruby Red
        Color(0xFF5A080E)  // Dark Obsidian Crimson
    )
)

val ButtonRedGradient = Brush.horizontalGradient(
    colors = listOf(
        Color(0xFFFF253A),
        Color(0xFFDC2626),
        Color(0xFF991B1B)
    )
)

private val SoftWhiteText = Color(0xFFF3F4F6)
private val SoftMutedText = Color(0xFF9CA3AF)

/**
 * Compact, Professional Match Card with Fix Size (Smaller Height).
 * Left Side: Square Mode Image with corner vignette / depth shadow (fixed size, no UI overlap).
 * Right Side: Clean organized basic details (Title, Schedule, Player/Map, Per Kill, Prize Pool, Seats)
 * and a small, sharp, premium JOIN / VIEW button.
 */
@Composable
fun MatchCard(
    tournament: Tournament,
    isRegistered: Boolean,
    onJoinClick: () -> Unit,
    onDetailsClick: () -> Unit,
    modifier: Modifier = Modifier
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

    Surface(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(8.dp))
            .border(1.dp, Color(0xFFFF253A).copy(alpha = 0.35f), RoundedCornerShape(8.dp))
            .springCardHoverAndBounce(scaleDown = 0.97f, hoverScale = 1.02f) {
                if (isRegistered) onDetailsClick() else onJoinClick()
            },
        color = ObsidianSurface
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(96.dp)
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
                                radius = 130f
                            )
                        )
                )

                Box(
                    modifier = Modifier
                        .matchParentSize()
                        .border(0.8.dp, Color(0xFFFF253A).copy(alpha = 0.4f), RoundedCornerShape(6.dp))
                )
            }

            Spacer(modifier = Modifier.width(11.dp))

            Column(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxHeight(),
                verticalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = tournament.title,
                        color = SoftWhiteText,
                        fontSize = 13.5.sp,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f).padding(end = 6.dp)
                    )

                    Surface(
                        shape = RoundedCornerShape(4.dp),
                        color = Color(0xFF22080D),
                        border = BorderStroke(0.6.dp, Color(0xFFFF253A).copy(alpha = 0.5f))
                    ) {
                        Text(
                            text = "${tournament.slotsFilled}/${tournament.slotsTotal}",
                            color = Color(0xFFFF9AA8),
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.padding(horizontal = 5.dp, vertical = 1.5.dp)
                        )
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth().padding(top = 2.dp),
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
                        color = SoftMutedText,
                        fontSize = 10.5.sp
                    )
                    Text(
                        text = "•",
                        color = Color(0xFF4B5563),
                        fontSize = 10.sp
                    )
                    Text(
                        text = "$formatLabel | ${tournament.mapName}",
                        color = Color(0xFFD1D5DB),
                        fontSize = 10.5.sp,
                        fontWeight = FontWeight.Medium
                    )
                }

                Spacer(modifier = Modifier.height(7.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column {
                            Text(text = "ENTRY", color = SoftMutedText, fontSize = 8.5.sp)
                            Text(
                                text = tournament.entryFee,
                                color = Color(0xFFFF4B5C),
                                fontSize = 12.sp,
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
                            Text(text = "KILL", color = SoftMutedText, fontSize = 8.5.sp)
                            Text(
                                text = tournament.perKill,
                                color = Color(0xFFFBBF24),
                                fontSize = 12.sp,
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
                            Text(text = "PRIZE", color = SoftMutedText, fontSize = 8.5.sp)
                            Text(
                                text = tournament.prizePool,
                                color = Color(0xFF4ADE80),
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }

                    if (isRegistered) {
                        Surface(
                            shape = RoundedCornerShape(4.dp),
                            color = Color(0xFF1E0A10),
                            border = BorderStroke(1.dp, Color(0xFFFF253A)),
                            modifier = Modifier
                                .height(30.dp)
                                .clickable { onDetailsClick() }
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.Center
                            ) {
                                Text(
                                    text = "VIEW",
                                    color = Color.White,
                                    fontSize = 11.5.sp,
                                    fontWeight = FontWeight.Bold,
                                    letterSpacing = 0.5.sp
                                )
                            }
                        }
                    } else {
                        Box(
                            modifier = Modifier
                                .height(30.dp)
                                .clip(RoundedCornerShape(4.dp))
                                .background(ButtonRedGradient)
                                .clickable { onJoinClick() }
                                .padding(horizontal = 14.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = "JOIN",
                                color = Color.White,
                                fontSize = 11.5.sp,
                                fontWeight = FontWeight.Bold,
                                letterSpacing = 0.5.sp
                            )
                        }
                    }
                }
            }
        }
    }
}

/**
 * Super Cool, Smooth, Lightweight Animation Dialog for Match Registration.
 * - Radius 4 for clean, minimal aesthetic.
 * - No cheesy "raistar" placeholders (clean "e.g. GamerTag" or clean UID).
 * - High-level spring scale + subtle slide entry (Zero lag, zero fade-pop junk).
 */
@Composable
fun MatchRegistrationDialog(
    tournament: Tournament,
    initialIgn: String,
    initialUid: String,
    usableBalance: Double = 0.0,
    onNavigateToDeposit: () -> Unit = {},
    onConfirm: suspend (ign: String, ffUid: String, teamName: String?, teammates: List<Pair<String, String>>, saveFfUid: Boolean) -> String?,
    onDismiss: () -> Unit
) {
    var p1Ign by remember { mutableStateOf(initialIgn) }
    var p1Uid by remember { mutableStateOf(initialUid) }
    var saveFfUid by remember { mutableStateOf(true) }

    // For Duo / Squad
    var teamName by remember { mutableStateOf("") }
    var p2Ign by remember { mutableStateOf("") }
    var p2Uid by remember { mutableStateOf("") }

    // For Squad
    var p3Ign by remember { mutableStateOf("") }
    var p3Uid by remember { mutableStateOf("") }
    var p4Ign by remember { mutableStateOf("") }
    var p4Uid by remember { mutableStateOf("") }

    var errorMessage by remember { mutableStateOf<String?>(null) }

    val fee = tournament.entryFeeDouble
    val isInsufficient = fee > 0 && usableBalance < fee

    val isDuo = tournament.format == FFFormat.DUO
    val isSquad = tournament.format == FFFormat.SQUAD || tournament.format == FFFormat.CS_BO1 || tournament.format == FFFormat.CS_BO3

    val scope = rememberCoroutineScope()
    var isVerifying by remember { mutableStateOf(false) }
    var verifyStepText by remember { mutableStateOf("Verifying UID & IGN...") }

    var isVisible by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        isVisible = true
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        AnimatedVisibility(
            visible = isVisible,
            enter = slideInVertically(
                initialOffsetY = { it / 4 },
                animationSpec = spring(dampingRatio = 0.82f, stiffness = Spring.StiffnessMediumLow)
            ) + scaleIn(
                initialScale = 0.94f,
                animationSpec = spring(dampingRatio = 0.82f, stiffness = Spring.StiffnessMediumLow)
            ) + fadeIn(animationSpec = tween(180)),
            exit = slideOutVertically(
                targetOffsetY = { it / 5 },
                animationSpec = tween(150)
            ) + scaleOut(
                targetScale = 0.96f,
                animationSpec = tween(150)
            ) + fadeOut(animationSpec = tween(120))
        ) {
            Surface(
                modifier = Modifier
                    .fillMaxWidth(0.92f)
                    .wrapContentHeight()
                    .clip(RoundedCornerShape(4.dp))
                    .border(1.2.dp, Color(0xFFFF253A).copy(alpha = 0.6f), RoundedCornerShape(4.dp)),
                color = Color(0xFF0F0508)
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp)
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    // Header
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column {
                            Text(
                                text = "MATCH REGISTRATION",
                                color = Color(0xFFFF4B5C),
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Bold,
                                letterSpacing = 1.sp
                            )
                            Text(
                                text = tournament.title,
                                color = SoftWhiteText,
                                fontSize = 14.5.sp,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        IconButton(
                            onClick = onDismiss,
                            modifier = Modifier.size(26.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.Close,
                                contentDescription = "Close",
                                tint = SoftMutedText
                            )
                        }
                    }

                    // Compact Match Info Bar (Radius 4)
                    Surface(
                        shape = RoundedCornerShape(4.dp),
                        color = Color(0xFF1B070C),
                        border = BorderStroke(0.8.dp, Color(0xFFFF253A).copy(alpha = 0.25f)),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 10.dp, vertical = 7.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "Format: ${if (isSquad) "Squad (4v4)" else if (isDuo) "Duo (2v2)" else "Solo"}",
                                color = SoftWhiteText,
                                fontSize = 11.5.sp,
                                fontWeight = FontWeight.SemiBold
                            )
                            Text(
                                text = "Fee: ${tournament.entryFee} | Balance: ₹${usableBalance.toInt()}",
                                color = if (isInsufficient) Color(0xFFFF4B5C) else Color(0xFF4ADE80),
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }

                    if (isVerifying) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 24.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.Center
                        ) {
                            EsportsCyberLoader(
                                title = "LOCKING ARENA SLOT",
                                subtitle = verifyStepText
                            )
                            Spacer(modifier = Modifier.height(4.dp))
                            Text(
                                text = "Validating UID & securing anti-cheat slot...",
                                color = Color(0xFF6B7280),
                                fontSize = 10.5.sp
                            )
                        }
                    } else {
                        if (isInsufficient) {
                            Surface(
                                shape = RoundedCornerShape(4.dp),
                                color = Color(0xFF2A0A10),
                                border = BorderStroke(1.dp, Color(0xFFFF253A)),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable {
                                        onDismiss()
                                        onNavigateToDeposit()
                                    }
                            ) {
                                Row(
                                    modifier = Modifier.padding(10.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.Warning,
                                        contentDescription = null,
                                        tint = Color(0xFFFF4B5C),
                                        modifier = Modifier.size(18.dp)
                                    )
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = "Insufficient Balance (Need ₹${(fee - usableBalance).toInt()} more)",
                                            color = Color(0xFFFF8595),
                                            fontSize = 11.5.sp,
                                            fontWeight = FontWeight.Bold
                                        )
                                        Text(
                                            text = "Tap here to deposit funds into your wallet now →",
                                            color = Color(0xFFFF4B5C),
                                            fontSize = 10.5.sp,
                                            fontWeight = FontWeight.SemiBold
                                        )
                                    }
                                }
                            }
                        }

                        if (errorMessage != null) {
                            Text(
                                text = errorMessage ?: "",
                                color = Color(0xFFFF4B5C),
                                fontSize = 11.5.sp,
                                fontWeight = FontWeight.Medium
                            )
                        }

                        if (isSquad) {
                            CleanPlayerInputField(
                                label = "Squad / Team Name *",
                                value = teamName,
                                onValueChange = { teamName = it; errorMessage = null },
                                placeholder = "Enter team name"
                            )
                        }

                        Text(
                            text = if (isSquad || isDuo) "Player 1 (Team Leader)" else "Player Credentials",
                            color = Color(0xFFFF99A8),
                            fontSize = 11.5.sp,
                            fontWeight = FontWeight.Bold
                        )

                        CleanPlayerInputField(
                            label = "In-Game Name (IGN) *",
                            value = p1Ign,
                            onValueChange = { p1Ign = it; errorMessage = null },
                            placeholder = "In-Game Name",
                            modifier = Modifier.fillMaxWidth()
                        )

                        CleanPlayerInputField(
                            label = "Free Fire UID *",
                            value = p1Uid,
                            onValueChange = { p1Uid = it; errorMessage = null },
                            placeholder = "Numeric Game UID (Min 7 digits)",
                            keyboardType = KeyboardType.Number,
                            modifier = Modifier.fillMaxWidth()
                        )

                        Surface(
                            shape = RoundedCornerShape(4.dp),
                            color = Color(0xFF19070D),
                            border = BorderStroke(0.8.dp, if (saveFfUid) Color(0xFFFF253A).copy(alpha = 0.5f) else Color(0xFF2E131C)),
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { saveFfUid = !saveFfUid }
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Checkbox(
                                    checked = saveFfUid,
                                    onCheckedChange = { saveFfUid = it },
                                    colors = CheckboxDefaults.colors(
                                        checkedColor = Color(0xFFFF253A),
                                        checkmarkColor = Color.White,
                                        uncheckedColor = Color(0xFF6B7280)
                                    ),
                                    modifier = Modifier.size(18.dp)
                                )
                                Text(
                                    text = "Reminder: Auto-fill UID for future matches",
                                    color = if (saveFfUid) Color.White else Color(0xFFD1D5DB),
                                    fontSize = 11.5.sp,
                                    fontWeight = FontWeight.Medium
                                )
                            }
                        }

                        if (isDuo || isSquad) {
                            Text(
                                text = "Player 2",
                                color = Color(0xFFFF99A8),
                                fontSize = 11.5.sp,
                                fontWeight = FontWeight.Bold
                            )
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                CleanPlayerInputField(
                                    label = "Teammate 2 IGN *",
                                    value = p2Ign,
                                    onValueChange = { p2Ign = it; errorMessage = null },
                                    placeholder = "Teammate IGN",
                                    modifier = Modifier.weight(1f)
                                )
                                CleanPlayerInputField(
                                    label = "Teammate 2 UID *",
                                    value = p2Uid,
                                    onValueChange = { p2Uid = it; errorMessage = null },
                                    placeholder = "Teammate UID",
                                    keyboardType = KeyboardType.Number,
                                    modifier = Modifier.weight(1f)
                                )
                            }
                        }

                        if (isSquad) {
                            Text(
                                text = "Player 3",
                                color = Color(0xFFFF99A8),
                                fontSize = 11.5.sp,
                                fontWeight = FontWeight.Bold
                            )
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                CleanPlayerInputField(
                                    label = "Teammate 3 IGN *",
                                    value = p3Ign,
                                    onValueChange = { p3Ign = it; errorMessage = null },
                                    placeholder = "Teammate IGN",
                                    modifier = Modifier.weight(1f)
                                )
                                CleanPlayerInputField(
                                    label = "Teammate 3 UID *",
                                    value = p3Uid,
                                    onValueChange = { p3Uid = it; errorMessage = null },
                                    placeholder = "Teammate UID",
                                    keyboardType = KeyboardType.Number,
                                    modifier = Modifier.weight(1f)
                                )
                            }

                            Text(
                                text = "Player 4",
                                color = Color(0xFFFF99A8),
                                fontSize = 11.5.sp,
                                fontWeight = FontWeight.Bold
                            )
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                CleanPlayerInputField(
                                    label = "Teammate 4 IGN *",
                                    value = p4Ign,
                                    onValueChange = { p4Ign = it; errorMessage = null },
                                    placeholder = "Teammate IGN",
                                    modifier = Modifier.weight(1f)
                                )
                                CleanPlayerInputField(
                                    label = "Teammate 4 UID *",
                                    value = p4Uid,
                                    onValueChange = { p4Uid = it; errorMessage = null },
                                    placeholder = "Teammate UID",
                                    keyboardType = KeyboardType.Number,
                                    modifier = Modifier.weight(1f)
                                )
                            }
                        }

                        Text(
                            text = "Room ID & Password will be provided 15 minutes before the match begins.",
                            color = Color(0xFF9CA3AF),
                            fontSize = 10.5.sp,
                            lineHeight = 13.sp
                        )

                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(42.dp)
                                .clip(RoundedCornerShape(4.dp))
                                .background(ButtonRedGradient)
                                .clickable {
                                    if (isInsufficient) {
                                        onDismiss()
                                        onNavigateToDeposit()
                                        return@clickable
                                    }
                                    if (p1Ign.isBlank() || p1Uid.isBlank()) {
                                        errorMessage = "Please enter Player In-Game Name and UID"
                                        return@clickable
                                    }
                                    if (!p1Uid.all { it.isDigit() }) {
                                        errorMessage = "Player UID must contain numbers only."
                                        return@clickable
                                    }
                                    if (p1Uid.length < 7) {
                                        errorMessage = "Player UID must be at least 7 digits."
                                        return@clickable
                                    }
                                    if (isDuo) {
                                        if (p2Ign.isBlank() || p2Uid.isBlank()) {
                                            errorMessage = "Please enter Teammate 2 In-Game Name and UID"
                                            return@clickable
                                        }
                                        if (!p2Uid.all { it.isDigit() }) {
                                            errorMessage = "Teammate 2 UID must contain numbers only."
                                            return@clickable
                                        }
                                        if (p2Uid.length < 7) {
                                            errorMessage = "Teammate 2 UID must be at least 7 digits."
                                            return@clickable
                                        }
                                    }
                                    if (isSquad) {
                                        if (teamName.isBlank()) {
                                            errorMessage = "Please enter your Squad / Team Name"
                                            return@clickable
                                        }
                                        if (p2Ign.isBlank() || p2Uid.isBlank() || p3Ign.isBlank() || p3Uid.isBlank() || p4Ign.isBlank() || p4Uid.isBlank()) {
                                            errorMessage = "Please enter all 4 Squad players' IGN & UID"
                                            return@clickable
                                        }
                                        val nonDigitUid = listOf(p2Uid, p3Uid, p4Uid).find { !it.all { ch -> ch.isDigit() } }
                                        if (nonDigitUid != null) {
                                            errorMessage = "All Teammate UIDs must contain numbers only."
                                            return@clickable
                                        }
                                        val shortUid = listOf(p2Uid, p3Uid, p4Uid).find { it.length < 7 }
                                        if (shortUid != null) {
                                            errorMessage = "All Teammate UIDs must be at least 7 digits."
                                            return@clickable
                                        }
                                    }

                                    val teammates = mutableListOf<Pair<String, String>>()
                                    if (isDuo) {
                                        teammates.add(p2Ign to p2Uid)
                                    } else if (isSquad) {
                                        teammates.add(p2Ign to p2Uid)
                                        teammates.add(p3Ign to p3Uid)
                                        teammates.add(p4Ign to p4Uid)
                                    }

                                    isVerifying = true
                                    verifyStepText = "Securing Slot & Deducting Entry Fee..."
                                    scope.launch {
                                        val err = onConfirm(
                                            p1Ign,
                                            p1Uid,
                                            if (isSquad) teamName else null,
                                            teammates,
                                            saveFfUid
                                        )
                                        isVerifying = false
                                        if (err != null) {
                                            errorMessage = err
                                        }
                                    }
                                },
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = if (isInsufficient) "ADD MONEY • DEPOSIT ₹${(fee - usableBalance).toInt()}" else "CONFIRM & JOIN MATCH",
                                color = Color.White,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.ExtraBold,
                                letterSpacing = 0.8.sp
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun CleanPlayerInputField(
    label: String,
    value: String,
    onValueChange: (String) -> Unit,
    placeholder: String,
    modifier: Modifier = Modifier,
    keyboardType: KeyboardType = KeyboardType.Text
) {
    Column(modifier = modifier) {
        Text(
            text = label,
            color = SoftMutedText,
            fontSize = 10.5.sp
        )
        Spacer(modifier = Modifier.height(2.dp))
        OutlinedTextField(
            value = value,
            onValueChange = onValueChange,
            placeholder = {
                Text(
                    text = placeholder,
                    color = Color(0xFF555D6C),
                    fontSize = 11.5.sp
                )
            },
            singleLine = true,
            keyboardOptions = KeyboardOptions(keyboardType = keyboardType),
            colors = OutlinedTextFieldDefaults.colors(
                focusedBorderColor = Color(0xFFFF253A),
                unfocusedBorderColor = Color(0xFF2E0F14),
                focusedTextColor = SoftWhiteText,
                unfocusedTextColor = SoftWhiteText,
                focusedContainerColor = Color(0xFF14070A),
                unfocusedContainerColor = Color(0xFF14070A)
            ),
            shape = RoundedCornerShape(4.dp),
            modifier = Modifier.fillMaxWidth()
        )
    }
}

/**
 * Full Screen / Dialog for Tournament Rules & Fairplay Guidelines
 */
@Composable
fun TournamentRulesDialog(
    onDismiss: () -> Unit
) {
    val rules = listOf(
        "No Emulators or PC Allowed" to "Only handheld Android & iOS mobile devices are permitted. Emulator players will be kicked without refund.",
        "Zero Tolerance for Hacks / Scripts" to "Auto-aim, headshot config files, wall hacks, or third-party tools will result in a permanent ban and prize forfeiture.",
        "Strictly No Teaming Up" to "Teaming up with opponent players in Solo or Duo will lead to immediate disqualification and account flag.",
        "Room ID & Password Release" to "Custom Room ID and Password will be provided exactly 15 minutes before match schedule.",
        "Exact Name & UID Verification" to "Ensure you join the custom room with the exact same In-Game Name (IGN) registered in Arena X.",
        "Score & Kill Verification" to "All matches are monitored live by official tournament observers. Screenshots of post-match scoreboard are recommended as proof."
    )

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            modifier = Modifier
                .fillMaxWidth(0.92f)
                .wrapContentHeight()
                .clip(RoundedCornerShape(4.dp))
                .border(1.2.dp, Color(0xFFFF253A).copy(alpha = 0.6f), RoundedCornerShape(4.dp)),
            color = Color(0xFF100609)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(18.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                // Header
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.Gavel,
                            contentDescription = "Rules",
                            tint = Color(0xFFFF253A),
                            modifier = Modifier.size(18.dp)
                        )
                        Text(
                            text = "TOURNAMENT RULES",
                            color = SoftWhiteText,
                            fontSize = 14.5.sp,
                            fontWeight = FontWeight.Bold,
                            letterSpacing = 0.5.sp
                        )
                    }

                    IconButton(
                        onClick = onDismiss,
                        modifier = Modifier.size(24.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.Close,
                            contentDescription = "Close",
                            tint = SoftMutedText
                        )
                    }
                }

                Text(
                    text = "Please read the official Free Fire MAX rules carefully before joining any room.",
                    color = SoftMutedText,
                    fontSize = 11.sp
                )

                HorizontalDivider(color = Color(0xFFFF253A).copy(alpha = 0.25f), thickness = 0.8.dp)

                rules.forEachIndexed { index, (title, desc) ->
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.Top,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(20.dp)
                                .clip(RoundedCornerShape(4.dp))
                                .background(Color(0xFF260A10))
                                .border(0.8.dp, Color(0xFFFF253A).copy(alpha = 0.5f), RoundedCornerShape(4.dp)),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = "${index + 1}",
                                color = Color(0xFFFF4B5C),
                                fontSize = 10.5.sp,
                                fontWeight = FontWeight.Bold
                            )
                        }

                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = title,
                                color = SoftWhiteText,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Bold
                            )
                            Spacer(modifier = Modifier.height(1.dp))
                            Text(
                                text = desc,
                                color = SoftMutedText,
                                fontSize = 11.sp,
                                lineHeight = 14.sp
                            )
                        }
                    }
                }

                Spacer(modifier = Modifier.height(4.dp))

                Button(
                    onClick = onDismiss,
                    shape = RoundedCornerShape(4.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF24080D)),
                    border = BorderStroke(1.dp, Color(0xFFFF253A)),
                    modifier = Modifier.fillMaxWidth().height(38.dp)
                ) {
                    Text(
                        text = "I UNDERSTAND & AGREE",
                        color = Color.White,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold
                    )
                }
            }
        }
    }
}
