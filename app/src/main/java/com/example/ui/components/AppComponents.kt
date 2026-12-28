package com.example.ui.components

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.widget.Toast
import androidx.compose.animation.core.*
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.*
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.material3.ripple
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import com.example.R
import com.example.data.model.FFMode
import com.example.data.model.Tournament
import com.example.data.model.TournamentStatus
import com.example.ui.theme.*
import com.example.util.GamingSoundEngine

@Composable
fun Modifier.clickableWithBounce(
    scaleDown: Float = 0.92f,
    hoverScale: Float = 1.03f,
    onClick: () -> Unit
): Modifier {
    val interactionSource = remember { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()
    val isHovered by interactionSource.collectIsHoveredAsState()

    val targetScale = when {
        isPressed -> scaleDown
        isHovered -> hoverScale
        else -> 1f
    }

    val scale by animateFloatAsState(
        targetValue = targetScale,
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioLowBouncy,
            stiffness = Spring.StiffnessMediumLow
        ),
        label = "bounce"
    )
    return this
        .graphicsLayer {
            scaleX = scale
            scaleY = scale
            alpha = if (isPressed) 0.88f else 1f
        }
        .clickable(
            interactionSource = interactionSource,
            indication = ripple(bounded = true, color = Color(0xFFFF253A).copy(alpha = 0.35f)),
            onClick = {
                GamingSoundEngine.playSoftTap()
                onClick()
            }
        )
}

@Composable
fun Modifier.gamingClickable(
    scaleDown: Float = 0.91f,
    onClick: () -> Unit
): Modifier {
    val interactionSource = remember { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()

    val scale by animateFloatAsState(
        targetValue = if (isPressed) scaleDown else 1f,
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioLowBouncy,
            stiffness = Spring.StiffnessMediumLow
        ),
        label = "gamingClick"
    )
    return this
        .graphicsLayer {
            scaleX = scale
            scaleY = scale
            alpha = if (isPressed) 0.85f else 1f
        }
        .clickable(
            interactionSource = interactionSource,
            indication = ripple(bounded = true, color = Color(0xFFFF253A).copy(alpha = 0.4f)),
            onClick = {
                GamingSoundEngine.playSpecialClick()
                onClick()
            }
        )
}

@Composable
fun Modifier.springCardHoverAndBounce(
    scaleDown: Float = 0.95f,
    hoverScale: Float = 1.025f,
    onClick: () -> Unit
): Modifier {
    val interactionSource = remember { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()
    val isHovered by interactionSource.collectIsHoveredAsState()

    val targetScale = when {
        isPressed -> scaleDown
        isHovered -> hoverScale
        else -> 1f
    }

    val scale by animateFloatAsState(
        targetValue = targetScale,
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioLowBouncy,
            stiffness = Spring.StiffnessMediumLow
        ),
        label = "cardSpring"
    )
    return this
        .graphicsLayer {
            scaleX = scale
            scaleY = scale
            alpha = if (isPressed) 0.92f else 1f
        }
        .clickable(
            interactionSource = interactionSource,
            indication = ripple(bounded = true, color = Color(0xFFFF253A).copy(alpha = 0.3f)),
            onClick = {
                GamingSoundEngine.playSoftTap()
                onClick()
            }
        )
}

@Composable
fun GamingActionButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    isLoading: Boolean = false,
    icon: ImageVector? = null,
    containerColor: Color = Color(0xFFFF253A),
    contentColor: Color = Color.White
) {
    val interactionSource = remember { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()

    val scale by animateFloatAsState(
        targetValue = if (isPressed && enabled && !isLoading) 0.93f else 1f,
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioLowBouncy,
            stiffness = Spring.StiffnessMediumLow
        ),
        label = "gamingBtnScale"
    )

    Surface(
        shape = RoundedCornerShape(6.dp),
        color = if (enabled) containerColor else Color(0xFF261016),
        border = BorderStroke(
            1.dp,
            if (isPressed && enabled) Color.White.copy(alpha = 0.7f)
            else if (enabled) containerColor.copy(alpha = 0.5f)
            else Color(0xFF38151D)
        ),
        modifier = modifier
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            }
            .clickable(
                enabled = enabled && !isLoading,
                interactionSource = interactionSource,
                indication = ripple(bounded = true, color = Color.White.copy(alpha = 0.35f)),
                onClick = {
                    GamingSoundEngine.playSpecialClick()
                    onClick()
                }
            )
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 12.dp, horizontal = 16.dp),
            horizontalArrangement = Arrangement.Center,
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (isLoading) {
                CircularProgressIndicator(
                    color = contentColor,
                    strokeWidth = 2.dp,
                    modifier = Modifier.size(18.dp)
                )
            } else {
                if (icon != null) {
                    Icon(
                        imageVector = icon,
                        contentDescription = null,
                        tint = contentColor,
                        modifier = Modifier.size(17.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                }
                Text(
                    text = text,
                    color = if (enabled) contentColor else Color(0xFF6B7280),
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = 0.5.sp
                )
            }
        }
    }
}

@Composable
fun EsportsCyberLoader(
    title: String? = "SYNCHRONIZING...",
    subtitle: String? = null,
    modifier: Modifier = Modifier,
    size: Dp = 44.dp,
    strokeWidth: Dp = 3.dp,
    accentColor: Color = Color(0xFFFF253A)
) {
    val infiniteTransition = rememberInfiniteTransition(label = "cyberLoader")
    val rotation by infiniteTransition.animateFloat(
        initialValue = 0f,
        targetValue = 360f,
        animationSpec = infiniteRepeatable(
            animation = tween(850, easing = LinearEasing)
        ),
        label = "rot"
    )

    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(vertical = 20.dp, horizontal = 16.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Box(
            modifier = Modifier.size(size),
            contentAlignment = Alignment.Center
        ) {
            CircularProgressIndicator(
                progress = { 1f },
                modifier = Modifier.size(size),
                color = accentColor.copy(alpha = 0.16f),
                strokeWidth = strokeWidth,
                strokeCap = androidx.compose.ui.graphics.StrokeCap.Round
            )
            CircularProgressIndicator(
                modifier = Modifier
                    .size(size)
                    .rotate(rotation),
                color = accentColor,
                strokeWidth = strokeWidth,
                strokeCap = androidx.compose.ui.graphics.StrokeCap.Round
            )
        }

        if (!title.isNullOrBlank()) {
            Spacer(modifier = Modifier.height(12.dp))
            Text(
                text = title,
                color = Color(0xFFF3F4F6),
                fontSize = 12.sp,
                fontWeight = FontWeight.Bold,
                letterSpacing = 0.8.sp
            )
        }

        if (!subtitle.isNullOrBlank()) {
            Spacer(modifier = Modifier.height(3.dp))
            Text(
                text = subtitle,
                color = Color(0xFF9CA3AF),
                fontSize = 10.5.sp,
                letterSpacing = 0.3.sp
            )
        }
    }
}

@Composable
fun StatusBadge(
    status: TournamentStatus,
    modifier: Modifier = Modifier
) {
    val (bgColor, textColor, label) = when (status) {
        TournamentStatus.LIVE -> Triple(StatusLive.copy(alpha = 0.2f), StatusLive, "● LIVE")
        TournamentStatus.ROOM_READY -> Triple(AmberFlame.copy(alpha = 0.2f), AmberFlame, "ROOM READY")
        TournamentStatus.REGISTRATION_OPEN -> Triple(StatusVerified.copy(alpha = 0.2f), StatusVerified, "OPEN")
        TournamentStatus.REGISTRATION_CLOSED -> Triple(Color(0xFF374151), TextSecondary, "CLOSED")
        TournamentStatus.VERIFYING -> Triple(StatusPending.copy(alpha = 0.2f), StatusPending, "RESULT PENDING")
        TournamentStatus.COMPLETED -> Triple(Color(0xFF1F2937), TextMuted, "COMPLETED")
        TournamentStatus.UPCOMING -> Triple(StatusUpcoming.copy(alpha = 0.2f), StatusUpcoming, "UPCOMING")
        TournamentStatus.SUSPENDED -> Triple(Color(0x33EF4444), Color(0xFFF87171), "SUSPENDED")
        TournamentStatus.CANCELLED -> Triple(Color(0x33EF4444), Color(0xFFF87171), "CANCELLED")
    }

    Box(
        modifier = modifier
            .clip(RoundedCornerShape(4.dp))
            .background(bgColor)
            .border(0.8.dp, textColor.copy(alpha = 0.4f), RoundedCornerShape(4.dp))
            .padding(horizontal = 8.dp, vertical = 3.dp)
    ) {
        Text(
            text = label,
            color = textColor,
            fontSize = 10.sp,
            fontWeight = FontWeight.Bold,
            letterSpacing = 0.5.sp
        )
    }
}

@Composable
fun StylizedHandwrittenLoader(
    modifier: Modifier = Modifier,
    color: Color = Color(0xFFFF253A),
    size: Dp = 28.dp
) {
    CircularProgressIndicator(
        modifier = modifier.size(size),
        color = color,
        strokeWidth = 2.5.dp,
        strokeCap = androidx.compose.ui.graphics.StrokeCap.Round
    )
}

@Composable
fun ArenaInlineLoader(
    modifier: Modifier = Modifier,
    size: Dp = 22.dp,
    color: Color = Color(0xFFFF253A)
) {
    CircularProgressIndicator(
        modifier = modifier.size(size),
        color = color,
        strokeWidth = 2.2.dp,
        strokeCap = androidx.compose.ui.graphics.StrokeCap.Round
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AppHeader(
    title: String,
    walletBalance: Int = 240,
    photoUrl: String? = null,
    onNotificationsClick: () -> Unit = {},
    onProfileClick: () -> Unit,
    onWalletClick: () -> Unit = onProfileClick,
    showBack: Boolean = false,
    onBackClick: () -> Unit = {}
) {
    val formattedBalance = remember(walletBalance) {
        java.text.NumberFormat.getIntegerInstance(java.util.Locale("en", "IN")).format(walletBalance)
    }

    TopAppBar(
        title = {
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
                            tint = TextPrimary
                        )
                    }
                }

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(7.dp)
                ) {
                    Image(
                        painter = painterResource(id = R.drawable.app_logo),
                        contentDescription = "Arena X Logo",
                        contentScale = ContentScale.Fit,
                        modifier = Modifier.size(34.dp)
                    )
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(2.dp)
                    ) {
                        Text(
                            text = "ARENA",
                            color = Color(0xFFFFFFFF),
                            fontFamily = RussoOneFont,
                            fontSize = 19.sp,
                            fontWeight = FontWeight.Bold,
                            letterSpacing = 1.2.sp
                        )
                        Text(
                            text = "X",
                            color = Color(0xFFFF253A),
                            fontFamily = RussoOneFont,
                            fontSize = 23.sp,
                            fontWeight = FontWeight.Black,
                            fontStyle = FontStyle.Italic,
                            modifier = Modifier
                                .graphicsLayer(
                                    rotationZ = -7f,
                                    scaleY = 1.05f
                                )
                                .padding(start = 1.dp)
                        )
                    }
                }
            }
        },
        actions = {
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = ObsidianElevated,
                border = BorderStroke(0.8.dp, BorderSubtle),
                modifier = Modifier
                    .wrapContentWidth()
                    .clickableWithBounce(scaleDown = 0.92f) { onWalletClick() }
                    .padding(end = 6.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(5.dp),
                    modifier = Modifier.padding(horizontal = 9.dp, vertical = 4.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.MonetizationOn,
                        contentDescription = "Wallet Coins",
                        tint = GoldAccent,
                        modifier = Modifier.size(15.dp)
                    )
                    Text(
                        text = "₹$formattedBalance",
                        color = Color.White,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1
                    )
                }
            }

            Box(
                modifier = Modifier
                    .size(38.dp)
                    .clickableWithBounce(scaleDown = 0.88f) { onProfileClick() }
                    .padding(end = 6.dp),
                contentAlignment = Alignment.Center
            ) {
                Box(
                    modifier = Modifier
                        .size(32.dp)
                        .clip(CircleShape)
                        .background(Color(0xFF1E0A10))
                        .border(1.2.dp, Color(0xFFFF253A), CircleShape),
                    contentAlignment = Alignment.Center
                ) {
                    AvatarImage(
                        photoUrl = photoUrl,
                        contentDescription = "Profile",
                        modifier = Modifier.fillMaxSize(),
                        placeholderSize = 18.dp
                    )
                }
            }
        },
        colors = TopAppBarDefaults.topAppBarColors(
            containerColor = ObsidianCanvas
        )
    )
}
