package com.music.bitchord.ui.player

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * PRYSM launch intro overlay (replaces Dial's LaunchWipeView & square splash).
 *
 * - Vivid crimson-coral gradient matching the approved 3D PRYSM icon.
 * - Center-spread animation: both halves of the prism-cut double-beamed music note
 *   emerge softly from the center, gently spread/settle with a slow low-bounce spring,
 *   catch a crisp diagonal pearl-white glint across the prism slice, and reveal the
 *   aesthetic wide-tracked "PRYSM" wordmark underneath (~2.2s total).
 */
@Composable
fun PrysmSplashOverlay() {
    var visible by remember { mutableStateOf(true) }

    val backdropAlpha = remember { Animatable(1f) }
    val scale = remember { Animatable(0.42f) }
    val splitSpread = remember { Animatable(1f) } // 1f = apart in center-spread, 0f = settled
    val noteAlpha = remember { Animatable(0f) }
    val glintProgress = remember { Animatable(0f) }
    val textAlpha = remember { Animatable(0f) }
    val textOffsetY = remember { Animatable(26f) }

    LaunchedEffect(Unit) {
        // Wait one brief frame so Android's cold-start frame finishes cleanly
        delay(80)

        // 1. Center-spread slow emergence with gentle soft bounce
        launch {
            noteAlpha.animateTo(1f, tween(durationMillis = 480, easing = FastOutSlowInEasing))
        }
        launch {
            scale.animateTo(
                targetValue = 1f,
                animationSpec = spring(
                    dampingRatio = 0.62f,
                    stiffness = Spring.StiffnessVeryLow,
                ),
            )
        }
        launch {
            splitSpread.animateTo(
                targetValue = 0f,
                animationSpec = spring(
                    dampingRatio = 0.68f,
                    stiffness = 110f,
                ),
            )
        }

        // 2. Aesthetic "PRYSM" wordmark rises softly below the 3D note
        delay(480)
        launch {
            textAlpha.animateTo(1f, tween(durationMillis = 520, easing = FastOutSlowInEasing))
        }
        launch {
            textOffsetY.animateTo(
                targetValue = 0f,
                animationSpec = spring(
                    dampingRatio = 0.72f,
                    stiffness = Spring.StiffnessLow,
                ),
            )
        }

        // 3. Soft diagonal light-glint sweep across the prism-cut note
        delay(260)
        glintProgress.animateTo(1f, tween(durationMillis = 680, easing = FastOutSlowInEasing))

        // 4. Hold gracefully, then melt cleanly into the app
        delay(460)
        visible = false
    }

    AnimatedVisibility(
        visible = visible,
        exit = fadeOut(animationSpec = tween(durationMillis = 440, easing = FastOutSlowInEasing)),
        modifier = Modifier.zIndex(100f),
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(
                    brush = Brush.linearGradient(
                        colors = listOf(
                            Color(0xFFFA2D48),
                            Color(0xFFE61B3B),
                            Color(0xFFC81030),
                        ),
                        start = Offset(0f, 0f),
                        end = Offset(1080f, 2400f),
                    ),
                )
                .graphicsLayer { alpha = backdropAlpha.value },
            contentAlignment = Alignment.Center,
        ) {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center,
            ) {
                Canvas(
                    modifier = Modifier
                        .size(164.dp)
                        .graphicsLayer {
                            scaleX = scale.value
                            scaleY = scale.value
                            alpha = noteAlpha.value
                        },
                ) {
                    val w = size.width
                    val h = size.height
                    val spread = splitSpread.value * w * 0.14f

                    // Subtle floating shadow under the sculpted pearl-white 3D note
                    val shadowColor = Color(0x3D4A000C)
                    val pearlLight = Color(0xFFFFFFFF)
                    val pearlMid = Color(0xFFF6F2F3)
                    val pearlShade = Color(0xFFE6DDE0)

                    // Helper to build left half (with diagonal prism-refraction cut)
                    val leftHalf = Path().apply {
                        // Top beam (left piece)
                        moveTo(w * 0.31f, h * 0.25f)
                        lineTo(w * 0.57f, h * 0.19f)
                        lineTo(w * 0.45f, h * 0.39f)
                        lineTo(w * 0.31f, h * 0.42f)
                        close()
                        // Lower beam (left piece)
                        moveTo(w * 0.31f, h * 0.45f)
                        lineTo(w * 0.42f, h * 0.425f)
                        lineTo(w * 0.37f, h * 0.505f)
                        lineTo(w * 0.31f, h * 0.52f)
                        close()
                    }

                    // Helper to build right half (with matching diagonal prism cut)
                    val rightHalf = Path().apply {
                        // Top beam (right piece)
                        moveTo(w * 0.625f, h * 0.175f)
                        lineTo(w * 0.77f, h * 0.14f)
                        lineTo(w * 0.77f, h * 0.32f)
                        lineTo(w * 0.52f, h * 0.375f)
                        close()
                        // Lower beam (right piece)
                        moveTo(w * 0.485f, h * 0.41f)
                        lineTo(w * 0.77f, h * 0.35f)
                        lineTo(w * 0.77f, h * 0.42f)
                        lineTo(w * 0.44f, h * 0.49f)
                        close()
                    }

                    val noteBrush = Brush.linearGradient(
                        colors = listOf(pearlLight, pearlMid, pearlShade),
                        start = Offset(w * 0.2f, h * 0.1f),
                        end = Offset(w * 0.8f, h * 0.9f),
                    )

                    // Left note + stem
                    translate(left = -spread, top = spread * 0.45f) {
                        // Drop shadow
                        translate(left = w * 0.018f, top = h * 0.03f) {
                            drawPath(leftHalf, color = shadowColor)
                            drawRect(shadowColor, Offset(w * 0.31f, h * 0.25f), Size(w * 0.085f, h * 0.46f))
                            drawOval(shadowColor, Offset(w * 0.155f, h * 0.64f), Size(w * 0.24f, h * 0.19f))
                        }
                        // Pearl body
                        drawPath(leftHalf, brush = noteBrush)
                        drawRect(noteBrush, Offset(w * 0.31f, h * 0.25f), Size(w * 0.085f, h * 0.46f))
                        drawOval(noteBrush, Offset(w * 0.155f, h * 0.64f), Size(w * 0.24f, h * 0.19f))
                    }

                    // Right note + stem
                    translate(left = spread, top = -spread * 0.45f) {
                        // Drop shadow
                        translate(left = w * 0.018f, top = h * 0.03f) {
                            drawPath(rightHalf, color = shadowColor)
                            drawRect(shadowColor, Offset(w * 0.685f, h * 0.15f), Size(w * 0.085f, h * 0.46f))
                            drawOval(shadowColor, Offset(w * 0.53f, h * 0.545f), Size(w * 0.24f, h * 0.19f))
                        }
                        // Pearl body
                        drawPath(rightHalf, brush = noteBrush)
                        drawRect(noteBrush, Offset(w * 0.685f, h * 0.15f), Size(w * 0.085f, h * 0.46f))
                        drawOval(noteBrush, Offset(w * 0.53f, h * 0.545f), Size(w * 0.24f, h * 0.19f))
                    }

                    // Soft white prism glint sweep
                    val glint = glintProgress.value
                    if (glint in 0.01f..0.99f) {
                        val combined = Path().apply {
                            addPath(leftHalf)
                            addPath(rightHalf)
                        }
                        clipPath(combined) {
                            val cx = w * (-0.3f + glint * 1.6f)
                            drawLine(
                                color = Color.White.copy(alpha = 0.72f * (1f - kotlin.math.abs(glint - 0.5f) * 2f)),
                                start = Offset(cx - w * 0.18f, 0f),
                                end = Offset(cx + w * 0.18f, h),
                                strokeWidth = w * 0.12f,
                            )
                        }
                    }
                }

                Spacer(Modifier.height(18.dp))

                Text(
                    text = "PRYSM",
                    color = Color(0xFFFFFFFF),
                    fontSize = 30.sp,
                    fontWeight = FontWeight.SemiBold,
                    letterSpacing = 12.sp,
                    modifier = Modifier.graphicsLayer {
                        alpha = textAlpha.value
                        translationY = textOffsetY.value
                    },
                )
            }
        }
    }
}
