package com.example.ui.components

import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.draw.scale
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.cos
import kotlin.math.sin

/**
 * Ultra-premium Esports HUD Cyber Loader with animated open and close transitions.
 * Features counter-rotating cyber rings, pulsing Arena 'X' hexagonal crest,
 * and glowing status typography. Centered and non-intrusive.
 */
@Composable
fun ArenaCyberLoader(
    visible: Boolean = true,
    title: String = "SYNCHRONIZING ARENA",
    subtitle: String? = "Connecting to high-speed match servers...",
    modifier: Modifier = Modifier,
    size: Dp = 140.dp
) {
    AnimatedVisibility(
        visible = visible,
        enter = fadeIn(animationSpec = tween(220, easing = FastOutSlowInEasing)) +
                scaleIn(initialScale = 0.85f, animationSpec = spring(dampingRatio = Spring.DampingRatioMediumBouncy, stiffness = Spring.StiffnessMediumLow)),
        exit = fadeOut(animationSpec = tween(180, easing = FastOutLinearInEasing)) +
                scaleOut(targetScale = 0.9f, animationSpec = tween(180, easing = FastOutLinearInEasing))
    ) {
        Box(
            modifier = modifier
                .fillMaxWidth()
                .padding(20.dp),
            contentAlignment = Alignment.Center
        ) {
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(16.dp))
                    .background(
                        Brush.verticalGradient(
                            colors = listOf(
                                Color(0xF012070B),
                                Color(0xF50A0507)
                            )
                        )
                    )
                    .border(
                        1.2.dp,
                        Brush.linearGradient(
                            colors = listOf(
                                Color(0xFFFF253A).copy(alpha = 0.65f),
                                Color(0x33FF253A),
                                Color(0x10FFFFFF)
                            )
                        ),
                        RoundedCornerShape(16.dp)
                    )
                    .padding(vertical = 24.dp, horizontal = 28.dp),
                contentAlignment = Alignment.Center
            ) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center
                ) {
                    CyberRingsVisual(size = 72.dp)

                    Spacer(modifier = Modifier.height(16.dp))

                    Text(
                        text = title.uppercase(),
                        color = Color(0xFFF3F4F6),
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Black,
                        letterSpacing = 1.2.sp
                    )

                    if (!subtitle.isNullOrBlank()) {
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            text = subtitle,
                            color = Color(0xFF9CA3AF),
                            fontSize = 10.5.sp,
                            fontWeight = FontWeight.Medium,
                            letterSpacing = 0.3.sp
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun CyberRingsVisual(
    size: Dp = 72.dp,
    primaryColor: Color = Color(0xFFFF253A),
    secondaryColor: Color = Color(0xFFFF6B00)
) {
    val infiniteTransition = rememberInfiniteTransition(label = "cyberRings")

    val outerRotation by infiniteTransition.animateFloat(
        initialValue = 0f,
        targetValue = 360f,
        animationSpec = infiniteRepeatable(
            animation = tween(1400, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "outerRingRot"
    )

    val innerRotation by infiniteTransition.animateFloat(
        initialValue = 360f,
        targetValue = 0f,
        animationSpec = infiniteRepeatable(
            animation = tween(900, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "innerRingRot"
    )

    val centerScale by infiniteTransition.animateFloat(
        initialValue = 0.88f,
        targetValue = 1.12f,
        animationSpec = infiniteRepeatable(
            animation = tween(700, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "centerPulse"
    )

    Box(
        modifier = Modifier.size(size),
        contentAlignment = Alignment.Center
    ) {
        Canvas(
            modifier = Modifier
                .fillMaxSize()
                .rotate(outerRotation)
        ) {
            val strokeW = 2.5.dp.toPx()
            val radius = (size.toPx() - strokeW) / 2f
            val center = Offset(size.toPx() / 2f, size.toPx() / 2f)

            // Segment 1
            drawArc(
                brush = Brush.sweepGradient(
                    listOf(primaryColor.copy(alpha = 0.1f), primaryColor)
                ),
                startAngle = 0f,
                sweepAngle = 100f,
                useCenter = false,
                topLeft = Offset(center.x - radius, center.y - radius),
                size = androidx.compose.ui.geometry.Size(radius * 2, radius * 2),
                style = Stroke(width = strokeW, cap = StrokeCap.Round)
            )

            // Segment 2
            drawArc(
                brush = Brush.sweepGradient(
                    listOf(secondaryColor.copy(alpha = 0.1f), secondaryColor)
                ),
                startAngle = 180f,
                sweepAngle = 100f,
                useCenter = false,
                topLeft = Offset(center.x - radius, center.y - radius),
                size = androidx.compose.ui.geometry.Size(radius * 2, radius * 2),
                style = Stroke(width = strokeW, cap = StrokeCap.Round)
            )
        }

        // Inner reverse ring
        Canvas(
            modifier = Modifier
                .size(size * 0.72f)
                .rotate(innerRotation)
        ) {
            val innerStrokeW = 2.dp.toPx()
            val innerSizePx = (size * 0.72f).toPx()
            val radius = (innerSizePx - innerStrokeW) / 2f
            val center = Offset(innerSizePx / 2f, innerSizePx / 2f)

            drawArc(
                color = Color.White.copy(alpha = 0.85f),
                startAngle = 45f,
                sweepAngle = 90f,
                useCenter = false,
                topLeft = Offset(center.x - radius, center.y - radius),
                size = androidx.compose.ui.geometry.Size(radius * 2, radius * 2),
                style = Stroke(width = innerStrokeW, cap = StrokeCap.Round)
            )

            drawArc(
                color = primaryColor,
                startAngle = 225f,
                sweepAngle = 90f,
                useCenter = false,
                topLeft = Offset(center.x - radius, center.y - radius),
                size = androidx.compose.ui.geometry.Size(radius * 2, radius * 2),
                style = Stroke(width = innerStrokeW, cap = StrokeCap.Round)
            )
        }

        Canvas(
            modifier = Modifier
                .size(size * 0.38f)
                .scale(centerScale)
        ) {
            val crestSize = (size * 0.38f).toPx()
            val center = Offset(crestSize / 2f, crestSize / 2f)
            val arm = crestSize * 0.38f
            val strokeW = 3.dp.toPx()

            drawLine(
                color = primaryColor,
                start = Offset(center.x - arm, center.y - arm),
                end = Offset(center.x + arm, center.y + arm),
                strokeWidth = strokeW,
                cap = StrokeCap.Round
            )
            drawLine(
                color = primaryColor,
                start = Offset(center.x + arm, center.y - arm),
                end = Offset(center.x - arm, center.y + arm),
                strokeWidth = strokeW,
                cap = StrokeCap.Round
            )

            drawCircle(
                color = Color.White,
                radius = 2.5.dp.toPx(),
                center = center
            )
        }
    }
}
