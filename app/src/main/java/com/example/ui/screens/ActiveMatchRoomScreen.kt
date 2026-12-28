package com.example.ui.screens

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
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
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.example.data.model.Registration
import com.example.data.model.Tournament
import com.example.data.model.TournamentStatus
import com.example.ui.components.StatusBadge
import com.example.ui.theme.*

// Live match room screen displaying custom room credentials and Free Fire MAX launch button
private val RedGlowBorder = Brush.verticalGradient(
    colors = listOf(
        Color(0xFFFF253A),
        Color(0xFF800A16)
    )
)

private val CrimsonButtonGradient = Brush.horizontalGradient(
    colors = listOf(
        Color(0xFFFF253A),
        Color(0xFFDC2626)
    )
)

private val LaunchGameGradient = Brush.horizontalGradient(
    colors = listOf(
        Color(0xFFF59E0B),
        Color(0xFFEA580C)
    )
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ActiveMatchRoomScreen(
    tournament: Tournament,
    registration: Registration?,
    onSubmitProof: (kills: Int, rank: Int, imageUri: String) -> Pair<Boolean, String> = { _, _, _ -> Pair(true, "Submitted") },
    onViewResultsClick: () -> Unit,
    onBackClick: () -> Unit
) {
    val context = LocalContext.current
    val clipboardManager = remember {
        context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
    }

    val hasCredentials = tournament.areCredentialsReleasedToPlayers()

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        text = "Match Room Credentials",
                        color = Color.White,
                        fontSize = 16.sp,
                        fontWeight = FontWeight.Bold
                    )
                },
                navigationIcon = {
                    IconButton(onClick = onBackClick) {
                        Icon(
                            imageVector = Icons.Default.ArrowBack,
                            contentDescription = "Back",
                            tint = Color.White
                        )
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = ObsidianCanvas)
            )
        },
        containerColor = ObsidianCanvas
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 14.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(6.dp))
                    .border(
                        1.dp,
                        if (hasCredentials) Color(0xFFFF253A).copy(alpha = 0.6f) else Color(0xFF374151),
                        RoundedCornerShape(6.dp)
                    ),
                color = ObsidianSurface
            ) {
                Column(modifier = Modifier.padding(12.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = tournament.title,
                            color = Color.White,
                            fontSize = 14.sp,
                            fontWeight = FontWeight.Bold
                        )
                        StatusBadge(status = tournament.status)
                    }

                    Spacer(modifier = Modifier.height(4.dp))

                    Text(
                        text = "${tournament.mode.title} • ${tournament.format.label} • Map: ${tournament.mapName}",
                        color = Color(0xFF9CA3AF),
                        fontSize = 11.sp
                    )

                    if (registration != null) {
                        Spacer(modifier = Modifier.height(8.dp))
                        HorizontalDivider(color = Color(0xFF222838), thickness = 0.6.dp)
                        Spacer(modifier = Modifier.height(8.dp))

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                text = "Your Slot: #${registration.slotNumber}",
                                color = Color(0xFFFF4B5C),
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Bold
                            )
                            Text(
                                text = "IGN: ${registration.ign} (${registration.ffUid})",
                                color = Color(0xFFE5E7EB),
                                fontSize = 11.sp,
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                    }
                }
            }

            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(6.dp))
                    .border(1.dp, RedGlowBorder, RoundedCornerShape(6.dp)),
                color = ObsidianSurface
            ) {
                Column(
                    modifier = Modifier.padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.VpnKey,
                            contentDescription = "Key",
                            tint = Color(0xFFFF253A),
                            modifier = Modifier.size(18.dp)
                        )
                        Text(
                            text = "CUSTOM ROOM CREDENTIALS",
                            color = Color.White,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold,
                            letterSpacing = 0.5.sp
                        )
                    }

                    val isExpired = tournament.isCredentialsExpired()
                    val isPassRevealed = tournament.areCredentialsReleasedToPlayers()

                    if (tournament.status == TournamentStatus.SUSPENDED || tournament.status == TournamentStatus.CANCELLED) {
                        Surface(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(5.dp))
                                .border(0.8.dp, Color(0xFFEF4444).copy(alpha = 0.6f), RoundedCornerShape(5.dp)),
                            color = Color(0xFF1F1315)
                        ) {
                            Column(
                                modifier = Modifier.padding(12.dp),
                                verticalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Text(
                                    text = "🚫 Room Suspended / Cancelled",
                                    color = Color(0xFFFCA5A5),
                                    fontSize = 12.5.sp,
                                    fontWeight = FontWeight.Bold
                                )
                                Text(
                                    text = "Reason: ${tournament.suspendReason.ifBlank { "Cancelled by Admin" }}",
                                    color = Color.White,
                                    fontSize = 11.5.sp
                                )
                                Text(
                                    text = if (tournament.refundIssued) "✅ Exact Entry Fee (${tournament.entryFee}) Refunded to Your Wallet" else "ℹ️ No Entry Fee Refund Issued",
                                    color = if (tournament.refundIssued) Color(0xFF4ADE80) else Color(0xFFFBBF24),
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.SemiBold
                                )
                            }
                        }
                    } else if (tournament.status == TournamentStatus.VERIFYING) {
                        Surface(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(5.dp))
                                .border(0.8.dp, Color(0xFFF59E0B).copy(alpha = 0.6f), RoundedCornerShape(5.dp)),
                            color = Color(0xFF1F1A08)
                        ) {
                            Row(
                                modifier = Modifier.padding(12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Flag,
                                    contentDescription = "Room Done",
                                    tint = Color(0xFFFBBF24),
                                    modifier = Modifier.size(18.dp)
                                )
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = "Room Done • Result Pending",
                                        color = Color(0xFFFDE68A),
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.Bold
                                    )
                                    Spacer(modifier = Modifier.height(2.dp))
                                    Text(
                                        text = "Match has ended. Admin is calculating placements & kills. Winnings will credit to your wallet automatically.",
                                        color = Color(0xFFD1D5DB),
                                        fontSize = 10.5.sp
                                    )
                                }
                            }
                        }
                    } else if (isExpired) {
                        Surface(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(5.dp))
                                .border(0.8.dp, Color(0xFFEF4444).copy(alpha = 0.5f), RoundedCornerShape(5.dp)),
                            color = Color(0xFF1F1315)
                        ) {
                            Row(
                                modifier = Modifier.padding(12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Default.LockClock,
                                    contentDescription = "Expired",
                                    tint = Color(0xFFEF4444),
                                    modifier = Modifier.size(18.dp)
                                )
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = "Room Credentials Expired & Hidden",
                                        color = Color(0xFFFCA5A5),
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.Bold
                                    )
                                    Spacer(modifier = Modifier.height(2.dp))
                                    Text(
                                        text = "Match window has concluded. Check results below once published.",
                                        color = Color(0xFF9CA3AF),
                                        fontSize = 10.sp
                                    )
                                }
                            }
                        }
                    } else if (hasCredentials) {
                        Surface(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(5.dp))
                                .border(0.8.dp, Color(0xFF262C3A), RoundedCornerShape(5.dp)),
                            color = Color(0xFF141722)
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 12.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Column {
                                    Text(text = "ROOM ID", color = Color(0xFF9CA3AF), fontSize = 9.sp, fontWeight = FontWeight.Bold)
                                    Spacer(modifier = Modifier.height(2.dp))
                                    Text(text = tournament.roomId, color = Color.White, fontSize = 16.sp, fontWeight = FontWeight.ExtraBold)
                                }

                                Button(
                                    onClick = {
                                        val clip = ClipData.newPlainText("FF Room ID", tournament.roomId)
                                        clipboardManager.setPrimaryClip(clip)
                                        Toast.makeText(context, "Room ID copied", Toast.LENGTH_SHORT).show()
                                    },
                                    shape = RoundedCornerShape(4.dp),
                                    colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF221115)),
                                    border = BorderStroke(0.8.dp, Color(0xFFFF253A)),
                                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                                    modifier = Modifier.height(30.dp)
                                ) {
                                    Icon(Icons.Default.ContentCopy, contentDescription = "Copy", tint = Color(0xFFFF4B5C), modifier = Modifier.size(12.dp))
                                    Spacer(modifier = Modifier.width(4.dp))
                                    Text(text = "COPY", color = Color(0xFFFF4B5C), fontSize = 10.sp, fontWeight = FontWeight.Bold)
                                }
                            }
                        }

                        Surface(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(5.dp))
                                .border(0.8.dp, Color(0xFF262C3A), RoundedCornerShape(5.dp)),
                            color = Color(0xFF141722)
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 12.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Column {
                                    Text(text = "ROOM PASSWORD", color = Color(0xFF9CA3AF), fontSize = 9.sp, fontWeight = FontWeight.Bold)
                                    Spacer(modifier = Modifier.height(2.dp))
                                    Text(
                                        text = if (isPassRevealed) tournament.roomPassword else "••••••",
                                        color = if (isPassRevealed) Color(0xFFFF253A) else Color(0xFF9CA3AF),
                                        fontSize = 16.sp,
                                        fontWeight = FontWeight.ExtraBold
                                    )
                                    if (!isPassRevealed) {
                                        Text(
                                            text = "Reveals exact at: ${tournament.scheduledTime}",
                                            color = Color(0xFFFBBF24),
                                            fontSize = 9.sp,
                                            fontWeight = FontWeight.Medium
                                        )
                                    } else {
                                        Text(
                                            text = "Active for 15 mins (Hides at match end)",
                                            color = Color(0xFF34D399),
                                            fontSize = 9.sp,
                                            fontWeight = FontWeight.Medium
                                        )
                                    }
                                }

                                Button(
                                    onClick = {
                                        if (isPassRevealed) {
                                            val clip = ClipData.newPlainText("FF Room Password", tournament.roomPassword)
                                            clipboardManager.setPrimaryClip(clip)
                                            Toast.makeText(context, "Room Password copied", Toast.LENGTH_SHORT).show()
                                        } else {
                                            Toast.makeText(context, "Password reveals exact at scheduled time: ${tournament.scheduledTime}", Toast.LENGTH_SHORT).show()
                                        }
                                    },
                                    shape = RoundedCornerShape(4.dp),
                                    colors = ButtonDefaults.buttonColors(
                                        containerColor = if (isPassRevealed) Color.Transparent else Color(0xFF1F2430)
                                    ),
                                    contentPadding = PaddingValues(0.dp),
                                    modifier = Modifier.height(30.dp)
                                ) {
                                    if (isPassRevealed) {
                                        Box(
                                            modifier = Modifier
                                                .fillMaxSize()
                                                .background(CrimsonButtonGradient)
                                                .padding(horizontal = 10.dp),
                                            contentAlignment = Alignment.Center
                                        ) {
                                            Row(
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.spacedBy(4.dp)
                                            ) {
                                                Icon(Icons.Default.ContentCopy, contentDescription = "Copy", tint = Color.White, modifier = Modifier.size(12.dp))
                                                Text(text = "COPY", color = Color.White, fontSize = 10.sp, fontWeight = FontWeight.Bold)
                                            }
                                        }
                                    } else {
                                        Row(
                                            modifier = Modifier.padding(horizontal = 10.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                                        ) {
                                            Icon(Icons.Default.Lock, contentDescription = "Locked", tint = Color(0xFF9CA3AF), modifier = Modifier.size(12.dp))
                                            Text(text = "LOCKED", color = Color(0xFF9CA3AF), fontSize = 10.sp, fontWeight = FontWeight.Bold)
                                        }
                                    }
                                }
                            }
                        }

                        Button(
                            onClick = {
                                val pm = context.packageManager
                                val launchIntent = pm.getLaunchIntentForPackage("com.dts.freefiremax")
                                    ?: pm.getLaunchIntentForPackage("com.dts.freefireth")
                                if (launchIntent != null) {
                                    context.startActivity(launchIntent)
                                } else {
                                    Toast.makeText(context, "Free Fire MAX not found. Opening Play Store...", Toast.LENGTH_SHORT).show()
                                    try {
                                        val marketIntent = Intent(Intent.ACTION_VIEW, Uri.parse("market://details?id=com.dts.freefiremax"))
                                        context.startActivity(marketIntent)
                                    } catch (e: Exception) {
                                        val webIntent = Intent(Intent.ACTION_VIEW, Uri.parse("https://play.google.com/store/apps/details?id=com.dts.freefiremax"))
                                        context.startActivity(webIntent)
                                    }
                                }
                            },
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(44.dp)
                                .clip(RoundedCornerShape(6.dp)),
                            colors = ButtonDefaults.buttonColors(containerColor = Color.Transparent),
                            contentPadding = PaddingValues(0.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .background(LaunchGameGradient),
                                contentAlignment = Alignment.Center
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.SportsEsports,
                                        contentDescription = "Launch Game",
                                        tint = Color.White,
                                        modifier = Modifier.size(18.dp)
                                    )
                                    Text(
                                        text = "LAUNCH FREE FIRE MAX",
                                        color = Color.White,
                                        fontSize = 12.5.sp,
                                        fontWeight = FontWeight.ExtraBold,
                                        letterSpacing = 0.8.sp
                                    )
                                }
                            }
                        }

                    } else {
                        Surface(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(5.dp))
                                .border(0.8.dp, Color(0xFF374151), RoundedCornerShape(5.dp)),
                            color = Color(0xFF141722)
                        ) {
                            Row(
                                modifier = Modifier.padding(12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(8.dp)
                                        .clip(RoundedCornerShape(3.dp))
                                        .background(Color(0xFFF59E0B))
                                )
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = "Locked Until 15 Minutes Before Match",
                                        color = Color.White,
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.SemiBold
                                    )
                                    Spacer(modifier = Modifier.height(2.dp))
                                    Text(
                                        text = "Room ID & Password auto-release to joined players at ${tournament.roomReleaseTime.ifBlank { "15m before start" }} (15 minutes before match schedule).",
                                        color = Color(0xFF9CA3AF),
                                        fontSize = 10.sp
                                    )
                                }
                                Icon(
                                    imageVector = Icons.Default.HourglassEmpty,
                                    contentDescription = "Waiting",
                                    tint = Color(0xFFFBBF24),
                                    modifier = Modifier.size(16.dp)
                                )
                            }
                        }
                    }
                }
            }

            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(6.dp))
                    .border(0.8.dp, Color(0xFF262C3A), RoundedCornerShape(6.dp)),
                color = ObsidianSurface
            ) {
                Column(
                    modifier = Modifier.padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text(
                        text = "HOW TO JOIN IN FREE FIRE MAX",
                        color = Color(0xFFE5E7EB),
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                        letterSpacing = 0.5.sp
                    )
                    Text(
                        text = "1. Copy Room ID and Password above.\n2. Tap 'LAUNCH FREE FIRE MAX' or open game.\n3. In mode selection, tap Custom > Search Room ID > Enter Password.\n4. Join Slot #${registration?.slotNumber ?: 1} immediately. Do not change slots.",
                        color = Color(0xFF9CA3AF),
                        fontSize = 11.sp,
                        lineHeight = 16.sp
                    )
                }
            }

            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(8.dp))
                    .border(0.8.dp, AmberFlame.copy(alpha = 0.5f), RoundedCornerShape(8.dp)),
                color = Color(0xFF140D04)
            ) {
                Column(
                    modifier = Modifier.padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.Shield,
                            contentDescription = "Host Decision",
                            tint = AmberFlame,
                            modifier = Modifier.size(16.dp)
                        )
                        Text(
                            text = "OFFICIAL HOST SCORING & WALLET DEPOSIT",
                            color = AmberFlame,
                            fontSize = 11.5.sp,
                            fontWeight = FontWeight.Bold,
                            letterSpacing = 0.5.sp
                        )
                    }

                    Text(
                        text = "The room host monitors this match live and verifies all Free Fire UIDs in-game. Official standings (Booyah & Kills) and prize payouts are credited directly to your wallet after completion.",
                        color = Color(0xFFD1D5DB),
                        fontSize = 11.sp,
                        lineHeight = 16.sp
                    )

                    Surface(
                        shape = RoundedCornerShape(4.dp),
                        color = if (tournament.status == TournamentStatus.COMPLETED) Color(0xFF042411) else Color(0xFF1F1A05),
                        border = BorderStroke(0.6.dp, if (tournament.status == TournamentStatus.COMPLETED) Color(0xFF10B981) else AmberFlame)
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 5.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(5.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(6.dp)
                                    .clip(CircleShape)
                                    .background(if (tournament.status == TournamentStatus.COMPLETED) Color(0xFF10B981) else AmberFlame)
                            )
                            Text(
                                text = if (tournament.status == TournamentStatus.COMPLETED)
                                    "RESULTS DECLARED • PRIZES CREDITED TO WALLET"
                                else
                                    "AWAITING MATCH COMPLETION & HOST SCORING",
                                color = if (tournament.status == TournamentStatus.COMPLETED) Color(0xFF10B981) else AmberFlame,
                                fontSize = 9.5.sp,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }
                }
            }

            if (tournament.status == TournamentStatus.COMPLETED) {
                Button(
                    onClick = onViewResultsClick,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(44.dp)
                        .clip(RoundedCornerShape(6.dp)),
                    colors = ButtonDefaults.buttonColors(containerColor = Color.Transparent),
                    contentPadding = PaddingValues(0.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(CrimsonButtonGradient),
                        contentAlignment = Alignment.Center
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Icon(Icons.Default.EmojiEvents, contentDescription = null, tint = Color.White, modifier = Modifier.size(16.dp))
                            Text(
                                text = "VIEW MATCH STANDINGS & WINNERS",
                                color = Color.White,
                                fontSize = 12.sp,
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
