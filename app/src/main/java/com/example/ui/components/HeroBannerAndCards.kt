package com.example.ui.components

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.widget.Toast
import androidx.compose.animation.core.*
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.example.R
import com.example.data.model.FFFormat
import com.example.data.model.FFMode
import com.example.data.model.HomeBanner
import com.example.data.model.Tournament
import com.example.data.model.TournamentStatus
import com.example.ui.theme.AmberFlame
import com.example.ui.theme.ObsidianElevated
import com.example.ui.theme.ObsidianSurface

val PremiumRedBorder = Brush.linearGradient(
    colors = listOf(
        Color(0xFFFF253A), // Bright neon crimson
        Color(0xFFB91C1C), // Deep ruby red
        Color(0xFF450A0A)  // Dark esports ember
    )
)

private val SoftWhiteTitle = Color(0xFFF3F4F6)
private val SoftMutedSubtitle = Color(0xFFD1D5DB)

@Composable
fun HomeUserNextMatchCard(
    tournament: Tournament,
    onTournamentClick: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val clipboardManager = remember {
        context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
    }
    val minutesLeft = tournament.minutesUntilStart()
    val hasCredentials = tournament.areCredentialsReleasedToPlayers()

    Surface(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .border(1.2.dp, Color(0xFFFF253A), RoundedCornerShape(10.dp)),
        color = Color(0xFF1E080C)
    ) {
        Column(
            modifier = Modifier.padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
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
                        imageVector = Icons.Default.PlayArrow,
                        contentDescription = "Active Match",
                        tint = Color(0xFFFF253A),
                        modifier = Modifier.size(16.dp)
                    )
                    Text(
                        text = "YOUR REGISTERED MATCH",
                        color = Color(0xFFFF253A),
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                        letterSpacing = 0.6.sp
                    )
                }

                StatusBadge(status = tournament.status)
            }

            Text(
                text = tournament.title,
                color = Color.White,
                fontSize = 15.sp,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )

            Text(
                text = "Starts ${tournament.scheduledTime} • ${tournament.mapName} • ${tournament.mode.title}",
                color = Color(0xFFD1D5DB),
                fontSize = 11.5.sp
            )

            // Live Room Credentials Banner on Home Screen (Instant Reveal)
            if (hasCredentials) {
                Surface(
                    shape = RoundedCornerShape(6.dp),
                    color = Color(0xFF0F060A),
                    border = BorderStroke(0.8.dp, Color(0xFFFF253A).copy(alpha = 0.7f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(10.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column {
                                Text("ROOM ID", color = Color(0xFF9CA3AF), fontSize = 8.5.sp, fontWeight = FontWeight.Bold)
                                Text(tournament.roomId, color = Color.White, fontSize = 15.sp, fontWeight = FontWeight.Black)
                            }
                            Button(
                                onClick = {
                                    val clip = ClipData.newPlainText("FF Room ID", tournament.roomId)
                                    clipboardManager.setPrimaryClip(clip)
                                    Toast.makeText(context, "Room ID Copied: ${tournament.roomId}", Toast.LENGTH_SHORT).show()
                                },
                                shape = RoundedCornerShape(4.dp),
                                colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF2E1016)),
                                border = BorderStroke(0.8.dp, Color(0xFFFF253A)),
                                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp),
                                modifier = Modifier.height(26.dp)
                            ) {
                                Icon(Icons.Default.ContentCopy, contentDescription = null, tint = Color(0xFFFF4B5C), modifier = Modifier.size(11.dp))
                                Spacer(modifier = Modifier.width(3.dp))
                                Text("COPY", color = Color(0xFFFF4B5C), fontSize = 9.sp, fontWeight = FontWeight.Bold)
                            }
                        }

                        if (tournament.roomPassword.isNotBlank()) {
                            val isPasswordRevealed = tournament.isPasswordRevealed()
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column {
                                    Text("PASSWORD", color = Color(0xFF9CA3AF), fontSize = 8.5.sp, fontWeight = FontWeight.Bold)
                                    Text(
                                        if (isPasswordRevealed) tournament.roomPassword else "••••••",
                                        color = if (isPasswordRevealed) AmberFlame else Color(0xFF9CA3AF),
                                        fontSize = 14.sp,
                                        fontWeight = FontWeight.Black
                                    )
                                }
                                Button(
                                    onClick = {
                                        if (isPasswordRevealed) {
                                            val clip = ClipData.newPlainText("FF Room Pass", tournament.roomPassword)
                                            clipboardManager.setPrimaryClip(clip)
                                            Toast.makeText(context, "Password Copied: ${tournament.roomPassword}", Toast.LENGTH_SHORT).show()
                                        } else {
                                            Toast.makeText(context, "Password unlocks at ${tournament.roomReleaseTime}", Toast.LENGTH_SHORT).show()
                                        }
                                    },
                                    shape = RoundedCornerShape(4.dp),
                                    colors = ButtonDefaults.buttonColors(
                                        containerColor = if (isPasswordRevealed) Color(0xFF2A1B04) else Color(0xFF1F2430)
                                    ),
                                    border = BorderStroke(0.8.dp, if (isPasswordRevealed) AmberFlame else Color(0xFF4B5563)),
                                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp),
                                    modifier = Modifier.height(26.dp)
                                ) {
                                    Icon(
                                        imageVector = if (isPasswordRevealed) Icons.Default.ContentCopy else Icons.Default.Lock,
                                        contentDescription = null,
                                        tint = if (isPasswordRevealed) AmberFlame else Color(0xFF9CA3AF),
                                        modifier = Modifier.size(11.dp)
                                    )
                                    Spacer(modifier = Modifier.width(3.dp))
                                    Text(
                                        if (isPasswordRevealed) "COPY" else "LOCKED",
                                        color = if (isPasswordRevealed) AmberFlame else Color(0xFF9CA3AF),
                                        fontSize = 9.sp,
                                        fontWeight = FontWeight.Bold
                                    )
                                }
                            }
                        }
                    }
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = if (hasCredentials)
                        "⚡ Room is READY! Copy details & join."
                    else
                        "⚡ Room details unlock at ${tournament.roomReleaseTime}",
                    color = if (hasCredentials) Color(0xFF34D399) else Color(0xFFFF99A8),
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Medium
                )

                Button(
                    onClick = { onTournamentClick(tournament.id) },
                    shape = RoundedCornerShape(4.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFFF253A)),
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                    modifier = Modifier.height(28.dp)
                ) {
                    Text(
                        text = "ROOM DETAILS →",
                        color = Color.White,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Bold
                    )
                }
            }
        }
    }
}

@Composable
fun HomeFeaturedTournamentSection(
    tournament: Tournament?,
    isRegistered: Boolean,
    onTournamentClick: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    if (tournament == null) return

    val squareImageRes = when (tournament.mode) {
        FFMode.BATTLE_ROYALE -> R.drawable.square_battle_royale
        FFMode.CLASH_SQUAD -> R.drawable.square_clash_squad
        FFMode.SOLO_VS_SOLO -> R.drawable.square_solo_vs_solo
    }

    val slotsTotal = if (tournament.slotsTotal > 0) tournament.slotsTotal else 48
    val slotsFilled = tournament.slotsFilled.coerceIn(0, slotsTotal)
    val slotsFraction = (slotsFilled.toFloat() / slotsTotal.toFloat()).coerceIn(0f, 1f)
    val slotsRemaining = (slotsTotal - slotsFilled).coerceAtLeast(0)

    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(8.dp)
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
                Box(
                    modifier = Modifier
                        .size(8.dp)
                        .clip(CircleShape)
                        .background(Color(0xFFFF253A))
                )
                Text(
                    text = "FEATURED TOURNAMENT",
                    color = Color.White,
                    fontSize = 12.5.sp,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = 0.8.sp
                )
            }

            StatusBadge(status = tournament.status)
        }

        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(12.dp))
                .border(1.2.dp, PremiumRedBorder, RoundedCornerShape(12.dp))
                .springCardHoverAndBounce(scaleDown = 0.97f, hoverScale = 1.02f) { onTournamentClick(tournament.id) },
            color = ObsidianSurface
        ) {
            Column(
                modifier = Modifier.padding(12.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(76.dp)
                            .clip(RoundedCornerShape(8.dp))
                            .background(Color(0xFF1A090D))
                    ) {
                        Image(
                            painter = painterResource(id = squareImageRes),
                            contentDescription = tournament.title,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.fillMaxSize()
                        )
                    }

                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(3.dp)
                    ) {
                        Text(
                            text = tournament.title,
                            color = Color.White,
                            fontSize = 14.5.sp,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )

                        Text(
                            text = "${tournament.mode.title} • ${tournament.mapName}",
                            color = Color(0xFFD1D5DB),
                            fontSize = 11.5.sp
                        )

                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.Timer,
                                contentDescription = "Time",
                                tint = Color(0xFFFF4D5E),
                                modifier = Modifier.size(12.dp)
                            )
                            Text(
                                text = tournament.scheduledTime,
                                color = Color(0xFFFF9EA8),
                                fontSize = 11.sp,
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                    }
                }

                Spacer(modifier = Modifier.height(10.dp))

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(6.dp))
                        .background(Color(0xFF13151D))
                        .padding(horizontal = 8.dp, vertical = 7.dp),
                    horizontalArrangement = Arrangement.SpaceAround,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    MetricMiniItem(label = "PRIZE POOL", value = tournament.prizePool, valueColor = Color(0xFFFBBF24))
                    Box(modifier = Modifier.width(1.dp).height(20.dp).background(Color(0xFF262A38)))
                    MetricMiniItem(label = "PER KILL", value = tournament.perKill, valueColor = Color(0xFF34D399))
                    Box(modifier = Modifier.width(1.dp).height(20.dp).background(Color(0xFF262A38)))
                    MetricMiniItem(label = "ENTRY FEE", value = tournament.entryFee, valueColor = Color(0xFFFF253A))
                }

                Spacer(modifier = Modifier.height(10.dp))

                Column(
                    modifier = Modifier.fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            text = "Seats Filled: $slotsFilled / $slotsTotal",
                            color = Color(0xFF9CA3AF),
                            fontSize = 10.5.sp,
                            fontWeight = FontWeight.Medium
                        )
                        Text(
                            text = if (slotsRemaining == 0) "FULL" else "$slotsRemaining Left",
                            color = if (slotsRemaining <= 5) Color(0xFFFF253A) else Color(0xFFF3F4F6),
                            fontSize = 10.5.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }

                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(4.dp)
                            .clip(RoundedCornerShape(2.dp))
                            .background(Color(0xFF232734))
                    ) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth(slotsFraction)
                                .fillMaxHeight()
                                .clip(RoundedCornerShape(2.dp))
                                .background(
                                    Brush.horizontalGradient(
                                        listOf(Color(0xFFB91C1C), Color(0xFFFF253A))
                                    )
                                )
                        )
                    }
                }

                Spacer(modifier = Modifier.height(10.dp))

                Button(
                    onClick = { onTournamentClick(tournament.id) },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(38.dp),
                    shape = RoundedCornerShape(8.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = if (isRegistered) Color(0xFF1E293B) else Color(0xFFFF253A)
                    ),
                    contentPadding = PaddingValues(0.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        if (isRegistered) {
                            Icon(
                                imageVector = Icons.Default.CheckCircle,
                                contentDescription = "Registered",
                                tint = Color(0xFF34D399),
                                modifier = Modifier.size(16.dp)
                            )
                            Text(
                                text = "ALREADY REGISTERED • VIEW ROOM",
                                color = Color.White,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Bold
                            )
                        } else {
                            Text(
                                text = "ENTER TOURNAMENT • ${tournament.entryFee}",
                                color = Color.White,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Bold
                            )
                            Icon(
                                imageVector = Icons.Default.ArrowForward,
                                contentDescription = "Enter",
                                tint = Color.White,
                                modifier = Modifier.size(14.dp)
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun MetricMiniItem(
    label: String,
    value: String,
    valueColor: Color
) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text(
            text = label,
            color = Color(0xFF9CA3AF),
            fontSize = 9.sp,
            fontWeight = FontWeight.Medium,
            letterSpacing = 0.4.sp
        )
        Text(
            text = value,
            color = valueColor,
            fontSize = 12.sp,
            fontWeight = FontWeight.Bold
        )
    }
}

@Composable
fun HeroBannerCarousel(
    banners: List<HomeBanner> = emptyList(),
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier
            .fillMaxWidth()
            .aspectRatio(1672f / 941f)
            .clip(RoundedCornerShape(12.dp))
            .border(1.2.dp, PremiumRedBorder, RoundedCornerShape(12.dp)),
        color = ObsidianSurface
    ) {
        val activeBanner = banners.firstOrNull()
        if (activeBanner != null && activeBanner.imageUrl.isNotBlank()) {
            AsyncImage(
                model = activeBanner.imageUrl,
                contentDescription = activeBanner.title.ifBlank { "Arena X Live Banner" },
                contentScale = ContentScale.FillBounds,
                modifier = Modifier.fillMaxSize()
            )
        } else {
            Image(
                painter = painterResource(id = R.drawable.banner_hero),
                contentDescription = "Hero Tournament Banner",
                contentScale = ContentScale.FillBounds,
                modifier = Modifier.fillMaxSize()
            )
        }
    }
}

@Composable
fun GameModesGrid(
    onModeClick: (FFMode) -> Unit,
    modifier: Modifier = Modifier
) {
    var clickedMode by androidx.compose.runtime.remember { androidx.compose.runtime.mutableStateOf<FFMode?>(null) }

    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            GameModeCardItem(
                imageRes = R.drawable.card_battle_royale,
                title = "Battle Royale",
                subtitle = "Solo · Duo · Squad",
                aspectRatio = 1672f / 941f,
                isLoading = clickedMode == FFMode.BATTLE_ROYALE,
                onClick = {
                    clickedMode = FFMode.BATTLE_ROYALE
                    onModeClick(FFMode.BATTLE_ROYALE)
                },
                modifier = Modifier.weight(1f)
            )

            GameModeCardItem(
                imageRes = R.drawable.card_clash_squad,
                title = "Clash Squad",
                subtitle = "4v4 Fight",
                aspectRatio = 1672f / 941f,
                isLoading = clickedMode == FFMode.CLASH_SQUAD,
                onClick = {
                    clickedMode = FFMode.CLASH_SQUAD
                    onModeClick(FFMode.CLASH_SQUAD)
                },
                modifier = Modifier.weight(1f)
            )
        }

        GameModeCardItem(
            imageRes = R.drawable.card_solo_vs_solo,
            title = "Solo Vs Solo",
            subtitle = "Intense 1v1 Fight",
            aspectRatio = 1915f / 821f,
            isLengthy = true,
            isLoading = clickedMode == FFMode.SOLO_VS_SOLO,
            onClick = {
                clickedMode = FFMode.SOLO_VS_SOLO
                onModeClick(FFMode.SOLO_VS_SOLO)
            },
            modifier = Modifier.fillMaxWidth()
        )
    }
}

@Composable
private fun GameModeCardItem(
    imageRes: Int,
    title: String,
    subtitle: String,
    aspectRatio: Float,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    isLoading: Boolean = false,
    isLengthy: Boolean = false
) {
    Surface(
        modifier = modifier
            .aspectRatio(aspectRatio)
            .clip(RoundedCornerShape(12.dp))
            .border(
                1.2.dp,
                if (isLoading) Brush.linearGradient(listOf(Color(0xFFFF253A), Color(0xFFFF253A))) else PremiumRedBorder,
                RoundedCornerShape(12.dp)
            )
            .springCardHoverAndBounce(scaleDown = 0.96f, hoverScale = 1.025f) { onClick() },
        color = ObsidianSurface
    ) {
        Box(modifier = Modifier.fillMaxSize()) {
            Image(
                painter = painterResource(id = imageRes),
                contentDescription = title,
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
                                Color(0x22000000),
                                Color(0xAA07080B),
                                Color(0xF207080B)
                            ),
                            startY = 70f
                        )
                    )
            )

            // Top-right loading badge if user clicked this mode
            if (isLoading) {
                Box(
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(8.dp)
                        .clip(RoundedCornerShape(6.dp))
                        .background(Color(0xCC000000))
                        .border(0.8.dp, Color(0xFFFF253A), RoundedCornerShape(6.dp))
                        .padding(horizontal = 7.dp, vertical = 4.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp)
                    ) {
                        ArenaInlineLoader(size = 14.dp)
                        Text(
                            text = "OPENING...",
                            color = Color(0xFFFF4D5E),
                            fontSize = 9.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
            }

            Column(
                modifier = Modifier
                    .align(Alignment.BottomStart)
                    .padding(
                        start = if (isLengthy) 14.dp else 10.dp,
                        end = if (isLengthy) 14.dp else 10.dp,
                        bottom = if (isLengthy) 10.dp else 8.dp
                    ),
                verticalArrangement = Arrangement.spacedBy(1.dp)
            ) {
                Text(
                    text = title,
                    color = SoftWhiteTitle,
                    fontSize = if (isLengthy) 16.sp else 13.5.sp,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = 0.4.sp
                )
                Text(
                    text = subtitle,
                    color = SoftMutedSubtitle,
                    fontSize = if (isLengthy) 11.5.sp else 9.5.sp,
                    fontWeight = FontWeight.Normal,
                    letterSpacing = 0.2.sp
                )
            }
        }
    }
}
