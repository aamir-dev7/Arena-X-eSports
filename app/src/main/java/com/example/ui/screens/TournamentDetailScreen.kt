package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.data.model.*
import com.example.ui.components.*
import com.example.ui.theme.*

private val SoftWhiteText = Color(0xFFF3F4F6)
private val SoftMutedText = Color(0xFF9CA3AF)

// Tournament detail view showing prize distribution, map, and room credentials
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TournamentDetailScreen(
    tournament: Tournament,
    registration: Registration?,
    usableBalance: Double = 0.0,
    user: UserProfile? = null,
    onRegisterConfirm: suspend (ign: String, ffUid: String, teamName: String?, teammates: List<Pair<String, String>>, saveFfUid: Boolean) -> String?,
    onDepositClick: () -> Unit = {},
    onViewRoomClick: () -> Unit,
    onViewResultsClick: () -> Unit,
    onBackClick: () -> Unit
) {
    val isRegistered = registration != null
    val isFull = tournament.slotsFilled >= tournament.slotsTotal
    var showJoinDialog by remember { mutableStateOf(false) }
    val clipboardManager = LocalClipboardManager.current
    var copiedText by remember { mutableStateOf<String?>(null) }

    val heroImageRes = when (tournament.mode) {
        FFMode.BATTLE_ROYALE -> R.drawable.card_battle_royale
        FFMode.CLASH_SQUAD -> R.drawable.card_clash_squad
        FFMode.SOLO_VS_SOLO -> R.drawable.card_solo_vs_solo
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

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        text = "Match Details",
                        color = SoftWhiteText,
                        fontSize = 17.sp,
                        fontWeight = FontWeight.Bold
                    )
                },
                navigationIcon = {
                    IconButton(onClick = onBackClick) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = "Back",
                            tint = SoftWhiteText
                        )
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = CanvasBackground)
            )
        },
        bottomBar = {
            Surface(
                color = Color(0xFF100609),
                border = BorderStroke(1.dp, Color(0xFFFF253A).copy(alpha = 0.3f)),
                modifier = Modifier.fillMaxWidth()
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp)
                ) {
                    val credsReleased = tournament.areCredentialsReleasedToPlayers()
                    when {
                        tournament.status == TournamentStatus.COMPLETED -> {
                            GamingActionButton(
                                text = "VIEW OFFICIAL STANDINGS & RESULTS",
                                icon = Icons.Default.EmojiEvents,
                                onClick = onViewResultsClick,
                                modifier = Modifier.fillMaxWidth()
                            )
                        }

                        tournament.status == TournamentStatus.SUSPENDED || tournament.status == TournamentStatus.CANCELLED -> {
                            GamingActionButton(
                                text = if (tournament.refundIssued) "ROOM SUSPENDED • ENTRY FEE REFUNDED" else "ROOM SUSPENDED BY ADMIN",
                                enabled = false,
                                onClick = {},
                                modifier = Modifier.fillMaxWidth()
                            )
                        }

                        tournament.status == TournamentStatus.VERIFYING -> {
                            GamingActionButton(
                                text = "ROOM DONE • RESULT PENDING",
                                enabled = false,
                                onClick = {},
                                modifier = Modifier.fillMaxWidth()
                            )
                        }

                        isRegistered && credsReleased -> {
                            GamingActionButton(
                                text = "VIEW ROOM ID & PASSWORD",
                                icon = Icons.Default.VpnKey,
                                onClick = onViewRoomClick,
                                modifier = Modifier.fillMaxWidth()
                            )
                        }

                        isRegistered -> {
                            Surface(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(48.dp)
                                    .clip(RoundedCornerShape(AppCornerRadius))
                                    .border(1.2.dp, Color(0xFF22C55E), RoundedCornerShape(AppCornerRadius))
                                    .clickableWithBounce(scaleDown = 0.95f) {
                                        onViewRoomClick()
                                    },
                                color = Color(0xFF0D2518)
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxSize(),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.Center
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.CheckCircle,
                                        contentDescription = "Registered",
                                        tint = Color(0xFF4ADE80),
                                        modifier = Modifier.size(18.dp)
                                    )
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Text(
                                        text = "JOINED (SLOT #${registration.slotNumber}) • TAP FOR ROOM LOBBY",
                                        color = Color(0xFF4ADE80),
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.Bold
                                    )
                                }
                            }
                        }

                        isFull -> {
                            GamingActionButton(
                                text = "SLOTS FULL",
                                enabled = false,
                                onClick = {},
                                modifier = Modifier.fillMaxWidth()
                            )
                        }

                        else -> {
                            GamingActionButton(
                                text = "JOIN MATCH NOW  •  ${tournament.entryFee}",
                                onClick = { showJoinDialog = true },
                                modifier = Modifier.fillMaxWidth()
                            )
                        }
                    }
                }
            }
        },
        containerColor = CanvasBackground
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .aspectRatio(if (tournament.mode == FFMode.SOLO_VS_SOLO) 1915f / 821f else 1672f / 941f),
                color = ObsidianSurface
            ) {
                Box(modifier = Modifier.fillMaxSize()) {
                    Image(
                        painter = painterResource(id = heroImageRes),
                        contentDescription = tournament.mode.title,
                        contentScale = ContentScale.FillBounds,
                        modifier = Modifier.fillMaxSize()
                    )

                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(
                                Brush.verticalGradient(
                                    colors = listOf(
                                        Color.Transparent,
                                        Color(0x2206070B),
                                        Color(0xCC06070B),
                                        Color(0xFA06070B)
                                    ),
                                    startY = 40f
                                )
                            )
                    )

                    Row(
                        modifier = Modifier
                            .align(Alignment.BottomStart)
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 12.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.Bottom
                    ) {
                        Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
                            Text(
                                text = tournament.title,
                                color = SoftWhiteText,
                                fontSize = 16.sp,
                                fontWeight = FontWeight.Bold
                            )
                            Spacer(modifier = Modifier.height(2.dp))
                            Text(
                                text = tournament.scheduledTime,
                                color = Color(0xFFFF99A8),
                                fontSize = 11.5.sp,
                                fontWeight = FontWeight.Medium
                            )
                        }

                        StatusBadge(status = tournament.status)
                    }
                }
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                GlassStatBox(
                    label = "Mode",
                    value = tournament.mode.title,
                    modifier = Modifier.weight(1f)
                )
                GlassStatBox(
                    label = "Players",
                    value = formatLabel,
                    modifier = Modifier.weight(1f)
                )
                GlassStatBox(
                    label = "Map",
                    value = tournament.mapName,
                    modifier = Modifier.weight(1f)
                )
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                GlassStatBox(
                    label = "Entry Fee",
                    value = tournament.entryFee,
                    valueColor = Color(0xFFFF4B5C),
                    modifier = Modifier.weight(1f)
                )
                GlassStatBox(
                    label = "Prize",
                    value = tournament.prizePool,
                    valueColor = Color(0xFF4ADE80),
                    modifier = Modifier.weight(1f)
                )
                GlassStatBox(
                    label = "Per Kill",
                    value = tournament.perKill,
                    valueColor = Color(0xFFFBBF24),
                    modifier = Modifier.weight(1f)
                )
                GlassStatBox(
                    label = "Total Seats",
                    value = "${tournament.slotsFilled}/${tournament.slotsTotal}",
                    modifier = Modifier.weight(1f)
                )
            }

            if (isRegistered) {
                Surface(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 14.dp)
                        .clip(RoundedCornerShape(4.dp))
                        .border(1.2.dp, Color(0xFFFF253A), RoundedCornerShape(4.dp)),
                    color = Color(0xFF1E080D)
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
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
                                    imageVector = Icons.Default.VpnKey,
                                    contentDescription = "Room Credentials",
                                    tint = Color(0xFFFF253A),
                                    modifier = Modifier.size(18.dp)
                                )
                                Text(
                                    text = "ROOM CREDENTIALS",
                                    color = SoftWhiteText,
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.Bold,
                                    letterSpacing = 0.5.sp
                                )
                            }

                            val credsReleased = tournament.areCredentialsReleasedToPlayers()
                            if (credsReleased) {
                                Surface(
                                    shape = RoundedCornerShape(4.dp),
                                    color = Color(0xFF0F2B1B),
                                    border = BorderStroke(0.8.dp, Color(0xFF22C55E))
                                ) {
                                    Text(
                                        text = "RELEASED (15M WINDOW)",
                                        color = Color(0xFF4ADE80),
                                        fontSize = 10.sp,
                                        fontWeight = FontWeight.Bold,
                                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                    )
                                }
                            }
                        }

                        val credsReleased = tournament.areCredentialsReleasedToPlayers()
                        if (credsReleased) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Surface(
                                    modifier = Modifier
                                        .weight(1f)
                                        .clip(RoundedCornerShape(4.dp))
                                        .background(Color(0xFF2B0A11))
                                        .clickable {
                                            clipboardManager.setText(AnnotatedString(tournament.roomId))
                                            copiedText = "Room ID Copied!"
                                        },
                                    color = Color(0xFF2B0A11)
                                ) {
                                    Column(modifier = Modifier.padding(10.dp)) {
                                        Text(text = "Room ID", color = SoftMutedText, fontSize = 11.sp)
                                        Spacer(modifier = Modifier.height(2.dp))
                                        Text(
                                            text = tournament.roomId,
                                            color = Color.White,
                                            fontSize = 16.sp,
                                            fontWeight = FontWeight.Bold
                                        )
                                    }
                                }

                                Surface(
                                    modifier = Modifier
                                        .weight(1f)
                                        .clip(RoundedCornerShape(4.dp))
                                        .background(Color(0xFF2B0A11))
                                        .clickable {
                                            clipboardManager.setText(AnnotatedString(tournament.roomPassword))
                                            copiedText = "Password Copied!"
                                        },
                                    color = Color(0xFF2B0A11)
                                ) {
                                    Column(modifier = Modifier.padding(10.dp)) {
                                        Text(text = "Password", color = SoftMutedText, fontSize = 11.sp)
                                        Spacer(modifier = Modifier.height(2.dp))
                                        Text(
                                            text = tournament.roomPassword,
                                            color = Color.White,
                                            fontSize = 16.sp,
                                            fontWeight = FontWeight.Bold
                                        )
                                    }
                                }
                            }

                            if (copiedText != null) {
                                Text(
                                    text = copiedText ?: "",
                                    color = Color(0xFF4ADE80),
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.Medium
                                )
                            }
                        } else if (tournament.status == TournamentStatus.SUSPENDED || tournament.status == TournamentStatus.CANCELLED) {
                            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                Text(
                                    text = "🚫 Room Suspended: ${tournament.suspendReason.ifBlank { "Match cancelled by Admin" }}",
                                    color = Color(0xFFF87171),
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.Bold
                                )
                                Text(
                                    text = if (tournament.refundIssued) "✅ Refund Status: Exact entry fee (${tournament.entryFee}) refunded to your wallet." else "ℹ️ Refund Status: No entry fee refund issued for this room.",
                                    color = if (tournament.refundIssued) Color(0xFF4ADE80) else Color(0xFFFBBF24),
                                    fontSize = 11.5.sp
                                )
                            }
                        } else if (tournament.status == TournamentStatus.VERIFYING) {
                            Text(
                                text = "🏁 Match Completed! Room is marked Done and Official Results are Pending from Admin.",
                                color = Color(0xFFFBBF24),
                                fontSize = 12.sp,
                                fontWeight = FontWeight.SemiBold
                            )
                        } else if (tournament.status == TournamentStatus.COMPLETED) {
                            Text(
                                text = "🏆 Official Match Standings & Winnings have been published! Tap the button below to view results.",
                                color = Color(0xFF4ADE80),
                                fontSize = 12.sp,
                                fontWeight = FontWeight.SemiBold
                            )
                        } else {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Default.LockClock,
                                    contentDescription = "Time",
                                    tint = Color(0xFFFF99A8),
                                    modifier = Modifier.size(16.dp)
                                )
                                Text(
                                    text = "Room ID & Password will auto-unlock at ${tournament.roomReleaseTime.ifBlank { "15m before start" }} (exactly 15 minutes before match schedule).",
                                    color = Color(0xFFFFCCD3),
                                    fontSize = 12.sp
                                )
                            }
                        }

                        HorizontalDivider(color = Color(0xFFFF253A).copy(alpha = 0.2f), thickness = 0.8.dp)

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "Registered as: ${registration.ign} (UID: ${registration.ffUid})",
                                color = SoftMutedText,
                                fontSize = 11.sp
                            )
                            Text(
                                text = "Slot #${registration.slotNumber}",
                                color = Color(0xFFFF4B5C),
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }
                }
            }

            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp)
                    .clip(RoundedCornerShape(4.dp))
                    .border(1.dp, Color(0xFFFF253A).copy(alpha = 0.3f), RoundedCornerShape(4.dp)),
                color = Color(0xFF14070A)
            ) {
                Column(
                    modifier = Modifier.padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.Scoreboard,
                            contentDescription = "Rules",
                            tint = Color(0xFFFF253A),
                            modifier = Modifier.size(18.dp)
                        )
                        Text(
                            text = "RULES & POINT SYSTEM",
                            color = SoftWhiteText,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }

                    Spacer(modifier = Modifier.height(2.dp))

                    Text(
                        text = "• Per Kill Points: ${tournament.perKill} cash / point per verified kill",
                        color = SoftWhiteText,
                        fontSize = 12.sp
                    )
                    Text(
                        text = "• Placement: ${tournament.placementPointsText}",
                        color = SoftMutedText,
                        fontSize = 12.sp
                    )
                    Text(
                        text = "• No Emulators or PC allowed. Handheld mobile phones only.",
                        color = SoftMutedText,
                        fontSize = 12.sp
                    )
                    Text(
                        text = "• Room host monitors match and verifies player UIDs directly. No screenshot required.",
                        color = SoftMutedText,
                        fontSize = 12.sp
                    )
                }
            }

            Spacer(modifier = Modifier.height(30.dp))
        }
    }

    if (showJoinDialog) {
        MatchRegistrationDialog(
            tournament = tournament,
            initialIgn = user?.ign ?: "",
            initialUid = user?.ffUid ?: "",
            usableBalance = usableBalance,
            onNavigateToDeposit = onDepositClick,
            onConfirm = { ign, ffUid, teamName, teammates, saveFfUid ->
                val err = onRegisterConfirm(ign, ffUid, teamName, teammates, saveFfUid)
                if (err == null) {
                    showJoinDialog = false
                }
                err
            },
            onDismiss = { showJoinDialog = false }
        )
    }
}

/**
 * Small & Premium Glass-Type Red Box
 */
@Composable
private fun GlassStatBox(
    label: String,
    value: String,
    modifier: Modifier = Modifier,
    valueColor: Color = SoftWhiteText
) {
    Surface(
        modifier = modifier
            .clip(RoundedCornerShape(10.dp))
            .border(1.dp, Color(0xFFFF253A).copy(alpha = 0.35f), RoundedCornerShape(10.dp)),
        color = Color(0xFF1C080E).copy(alpha = 0.9f)
    ) {
        Column(
            modifier = Modifier.padding(vertical = 10.dp, horizontal = 6.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            Text(
                text = label,
                color = SoftMutedText,
                fontSize = 10.5.sp,
                fontWeight = FontWeight.Normal,
                maxLines = 1
            )
            Spacer(modifier = Modifier.height(3.dp))
            Text(
                text = value,
                color = valueColor,
                fontSize = 13.sp,
                fontWeight = FontWeight.Bold,
                maxLines = 1
            )
        }
    }
}
