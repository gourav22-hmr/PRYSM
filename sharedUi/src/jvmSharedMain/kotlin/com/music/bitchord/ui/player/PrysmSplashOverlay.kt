package com.music.bitchord.ui.player

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * PRYSM minimalist crimson-to-obsidian launch splash overlay.
 *
 * Matches the flagship PRYSM icon gradient (#FA2D48 -> deep wine -> #0A0608)
 * with a lightweight 120Hz-friendly fade & rise for "Welcome to PRYSM".
 */
@Composable
fun PrysmSplashOverlay() {
    var visible by remember { mutableStateOf(true) }
    if (!visible) return

    val overlayAlpha = remember { Animatable(1f) }
    val welcomeAlpha = remember { Animatable(0f) }
    val welcomeShift = remember { Animatable(18f) }
    val brandAlpha = remember { Animatable(0f) }
    val brandShift = remember { Animatable(24f) }
    val lineScale = remember { Animatable(0f) }
    val subAlpha = remember { Animatable(0f) }

    LaunchedEffect(Unit) {
        launch {
            delay(80L)
            launch {
                welcomeAlpha.animateTo(1f, tween(520, easing = FastOutSlowInEasing))
            }
            launch {
                welcomeShift.animateTo(0f, tween(600, easing = LinearOutSlowInEasing))
            }
        }
        launch {
            delay(260L)
            launch {
                brandAlpha.animateTo(1f, tween(560, easing = FastOutSlowInEasing))
            }
            launch {
                brandShift.animateTo(0f, tween(640, easing = LinearOutSlowInEasing))
            }
        }
        launch {
            delay(500L)
            launch {
                lineScale.animateTo(1f, tween(480, easing = FastOutSlowInEasing))
            }
            launch {
                subAlpha.animateTo(0.76f, tween(520, easing = FastOutSlowInEasing))
            }
        }

        // Total hold: ~1.85s, then smooth fade out straight into Home
        delay(1850L)
        overlayAlpha.animateTo(0f, tween(480, easing = FastOutSlowInEasing))
        visible = false
    }

    val backgroundBrush = remember {
        Brush.verticalGradient(
            0.00f to Color(0xFFFA2D48),
            0.28f to Color(0xFFAD1031),
            0.60f to Color(0xFF2D0610),
            1.00f to Color(0xFF0A0608),
        )
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .zIndex(100f)
            .alpha(overlayAlpha.value)
            .background(backgroundBrush),
        contentAlignment = Alignment.Center,
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 32.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
        ) {
            Text(
                text = "Welcome to",
                color = Color(0xFFFFF6F7),
                fontSize = 36.sp,
                fontFamily = FontFamily.Serif,
                fontStyle = FontStyle.Italic,
                fontWeight = FontWeight.Medium,
                letterSpacing = 0.5.sp,
                textAlign = TextAlign.Center,
                modifier = Modifier.graphicsLayer {
                    alpha = welcomeAlpha.value
                    translationY = welcomeShift.value
                },
            )

            Spacer(modifier = Modifier.height(6.dp))

            Text(
                text = "PRYSM",
                color = Color.White,
                fontSize = 48.sp,
                fontFamily = FontFamily.SansSerif,
                fontWeight = FontWeight.ExtraBold,
                letterSpacing = 6.sp,
                textAlign = TextAlign.Center,
                modifier = Modifier.graphicsLayer {
                    alpha = brandAlpha.value
                    translationY = brandShift.value
                },
            )

            Spacer(modifier = Modifier.height(14.dp))

            Box(
                modifier = Modifier
                    .width(54.dp)
                    .height(2.5.dp)
                    .graphicsLayer { scaleX = lineScale.value }
                    .clip(RoundedCornerShape(50))
                    .background(Color(0x99FFFFFF)),
            )

            Spacer(modifier = Modifier.height(14.dp))

            Text(
                text = "Pure sound. Built for your rhythm.",
                color = Color(0xFFEBD6DA),
                fontSize = 14.sp,
                fontFamily = FontFamily.SansSerif,
                fontWeight = FontWeight.Normal,
                letterSpacing = 0.4.sp,
                textAlign = TextAlign.Center,
                modifier = Modifier.graphicsLayer { alpha = subAlpha.value },
            )
        }
    }
}
