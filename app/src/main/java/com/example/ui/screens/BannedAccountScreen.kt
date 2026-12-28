package com.example.ui.screens

import android.content.Intent
import android.net.Uri
import androidx.compose.animation.core.*
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Block
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.SupportAgent
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.model.UserProfile
import kotlinx.coroutines.delay

/**
 * High-security Banned / Suspended Account Screen.
 * Displays live countdown timer for timed bans (days/hours/minutes/seconds)
 * or permanent ban notice with 1-tap WhatsApp appeal and account logout.
 */
@Composable
fun BannedAccountScreen(
    user: UserProfile,
    supportHandle: String = "@ArenaXSupport",
    onLogout: () -> Unit,
    onBanExpired: () -> Unit = {}
) {
    val context = LocalContext.current
    var nowMillis by remember { mutableLongStateOf(System.currentTimeMillis()) }

    LaunchedEffect(Unit) {
        while (true) {
            delay(1000)
            nowMillis = System.currentTimeMillis()
        }
    }

    val isPermanent = user.bannedUntil <= 0L
    val remainingMillis = if (isPermanent) 0L else (user.bannedUntil - nowMillis).coerceAtLeast(0L)
    val isExpired = !isPermanent && remainingMillis <= 0L

    LaunchedEffect(isExpired) {
        if (isExpired) {
            onBanExpired()
        }
    }

    val days = (remainingMillis / (1000 * 60 * 60 * 24)).toInt()
    val hours = ((remainingMillis / (1000 * 60 * 60)) % 24).toInt()
    val minutes = ((remainingMillis / (1000 * 60)) % 60).toInt()
    val seconds = ((remainingMillis / 1000) % 60).toInt()

    val infiniteTransition = rememberInfiniteTransition(label = "banPulse")
    val pulseScale by infiniteTransition.animateFloat(
        initialValue = 0.95f,
        targetValue = 1.05f,
        animationSpec = infiniteRepeatable(
            animation = tween(900, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "pulse"
    )

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color(0xFF090406))
            .padding(20.dp),
        contentAlignment = Alignment.Center
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState()),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(18.dp)
        ) {
            // Glowing Warning Badge
            Box(
                modifier = Modifier
                    .size(86.dp)
                    .scale(pulseScale)
                    .clip(CircleShape)
                    .background(Color(0x28EF4444))
                    .border(1.5.dp, Color(0xFFEF4444), CircleShape),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Default.Block,
                    contentDescription = "Banned",
                    tint = Color(0xFFFF253A),
                    modifier = Modifier.size(46.dp)
                )
            }

            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text(
                    text = "ACCOUNT SUSPENDED",
                    color = Color(0xFFFF253A),
                    fontSize = 20.sp,
                    fontWeight = FontWeight.Black,
                    letterSpacing = 1.2.sp
                )
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = if (isPermanent) "Your Arena X account has been permanently banned."
                    else "Your account access has been temporarily restricted.",
                    color = Color(0xFF9CA3AF),
                    fontSize = 12.sp,
                    textAlign = TextAlign.Center
                )
            }

            // Live Countdown Timer (if timed ban)
            if (!isPermanent) {
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = Color(0xFF16070B),
                    border = BorderStroke(1.dp, Color(0xFFFF253A).copy(alpha = 0.45f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Text(
                            text = "BAN DURATION COUNTDOWN",
                            color = Color(0xFFFF8595),
                            fontSize = 11.sp,
                            fontWeight = FontWeight.ExtraBold,
                            letterSpacing = 0.8.sp
                        )

                        Row(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            TimerDigitCard(value = days.toString().padStart(2, '0'), label = "DAYS")
                            TimerSeparator()
                            TimerDigitCard(value = hours.toString().padStart(2, '0'), label = "HOURS")
                            TimerSeparator()
                            TimerDigitCard(value = minutes.toString().padStart(2, '0'), label = "MINS")
                            TimerSeparator()
                            TimerDigitCard(value = seconds.toString().padStart(2, '0'), label = "SECS")
                        }

                        if (isExpired) {
                            Text(
                                text = "Your ban has expired! Restart app or re-login to access.",
                                color = Color(0xFF34D399),
                                fontSize = 11.5.sp,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }
                }
            }

            // Ban Reason Card
            Surface(
                shape = RoundedCornerShape(10.dp),
                color = Color(0xFF14080D),
                border = BorderStroke(0.8.dp, Color(0xFF3B121B)),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text(
                        text = "VIOLATION DETAILS",
                        color = Color(0xFF9CA3AF),
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Bold,
                        letterSpacing = 0.6.sp
                    )
                    Text(
                        text = user.banReason.ifBlank { "Violation of fair-play rules or tournament integrity standards." },
                        color = Color(0xFFF3F4F6),
                        fontSize = 12.5.sp,
                        lineHeight = 17.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = "Arena UID: AX${user.uid.take(6).uppercase()}",
                        color = Color(0xFFFF4B5C),
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold
                    )
                }
            }

            // Appeal Support Button (WhatsApp)
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(44.dp)
                    .clip(RoundedCornerShape(8.dp))
                    .background(
                        Brush.horizontalGradient(
                            listOf(Color(0xFF059669), Color(0xFF10B981))
                        )
                    )
                    .clickable {
                        val appealMessage = "Hello Arena X Admin, my Arena UID is AX${user.uid.take(6).uppercase()} (Email: ${user.email}). I want to submit an appeal regarding my account suspension."
                        val clean = supportHandle.trim()
                        val digits = clean.filter { it.isDigit() }
                        val intent = when {
                            digits.length >= 10 -> {
                                val phone = if (digits.length == 10) "91$digits" else digits
                                Intent(Intent.ACTION_VIEW, Uri.parse("https://wa.me/$phone?text=${Uri.encode(appealMessage)}"))
                            }
                            clean.startsWith("http://") || clean.startsWith("https://") -> {
                                Intent(Intent.ACTION_VIEW, Uri.parse(clean))
                            }
                            clean.startsWith("@") || clean.startsWith("t.me/") -> {
                                val handle = clean.removePrefix("@").removePrefix("t.me/")
                                Intent(Intent.ACTION_VIEW, Uri.parse("https://t.me/$handle"))
                            }
                            clean.contains("@") && clean.contains(".") -> {
                                Intent(Intent.ACTION_SENDTO, Uri.parse("mailto:$clean?subject=${Uri.encode("Account Suspension Appeal")}&body=${Uri.encode(appealMessage)}"))
                            }
                            else -> null
                        }
                        try {
                            if (intent != null) {
                                context.startActivity(intent)
                            } else {
                                android.widget.Toast.makeText(context, "Support: $clean", android.widget.Toast.LENGTH_LONG).show()
                            }
                        } catch (_: Exception) {
                            android.widget.Toast.makeText(context, "Support: $clean", android.widget.Toast.LENGTH_LONG).show()
                        }
                    },
                contentAlignment = Alignment.Center
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.SupportAgent,
                        contentDescription = "Appeal Support",
                        tint = Color.White,
                        modifier = Modifier.size(20.dp)
                    )
                    Text(
                        text = "APPEAL BAN / CONTACT SUPPORT",
                        color = Color.White,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.ExtraBold,
                        letterSpacing = 0.6.sp
                    )
                }
            }

            // Log Out Button
            Surface(
                shape = RoundedCornerShape(8.dp),
                color = Color(0xFF1C0A10),
                border = BorderStroke(1.dp, Color(0xFF48141F)),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(42.dp)
                    .clickable { onLogout() }
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Text(
                        text = "LOG OUT OF ACCOUNT",
                        color = Color(0xFFD1D5DB),
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold
                    )
                }
            }
        }
    }
}

@Composable
private fun TimerDigitCard(value: String, label: String) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Box(
            modifier = Modifier
                .size(width = 54.dp, height = 46.dp)
                .clip(RoundedCornerShape(6.dp))
                .background(Color(0xFF240A12))
                .border(1.dp, Color(0xFFFF253A).copy(alpha = 0.6f), RoundedCornerShape(6.dp)),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = value,
                color = Color.White,
                fontSize = 19.sp,
                fontWeight = FontWeight.Black,
                letterSpacing = 0.5.sp
            )
        }
        Spacer(modifier = Modifier.height(3.dp))
        Text(
            text = label,
            color = Color(0xFF9CA3AF),
            fontSize = 9.sp,
            fontWeight = FontWeight.Bold,
            letterSpacing = 0.5.sp
        )
    }
}

@Composable
private fun TimerSeparator() {
    Text(
        text = ":",
        color = Color(0xFFFF253A),
        fontSize = 20.sp,
        fontWeight = FontWeight.Black,
        modifier = Modifier.padding(bottom = 12.dp)
    )
}
