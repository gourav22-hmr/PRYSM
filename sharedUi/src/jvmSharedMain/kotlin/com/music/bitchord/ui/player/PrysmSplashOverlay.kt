package com.music.bitchord.ui.player

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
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
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

@Composable
fun PrysmSplashOverlay() {
    var visible by remember { mutableStateOf(true) }
    val noteScale = remember { Animatable(0.55f) }
    val noteAlpha = remember { Animatable(0f) }
    val textAlpha = remember { Animatable(0f) }
    val textOffsetY = remember { Animatable(24f) }

    LaunchedEffect(Unit) {
        launch { noteAlpha.animateTo(1f, tween(260)) }
        launch {
            noteScale.animateTo(
                targetValue = 1f,
                animationSpec = spring(
                    dampingRatio = Spring.DampingRatioMediumBouncy,
                    stiffness = Spring.StiffnessLow,
                ),
            )
        }
        delay(180)
        launch { textAlpha.animateTo(1f, tween(340)) }
        launch {
            textOffsetY.animateTo(
                targetValue = 0f,
                animationSpec = spring(
                    dampingRatio = Spring.DampingRatioLowBouncy,
                    stiffness = Spring.StiffnessMediumLow,
                ),
            )
        }
        delay(780)
        visible = false
    }

    AnimatedVisibility(
        visible = visible,
        exit = fadeOut(animationSpec = tween(320)),
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color.White),
            contentAlignment = Alignment.Center,
        ) {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center,
            ) {
                Canvas(
                    modifier = Modifier
                        .size(116.dp)
                        .graphicsLayer {
                            scaleX = noteScale.value
                            scaleY = noteScale.value
                            alpha = noteAlpha.value
                        },
                ) {
                    val w = size.width
                    val h = size.height
                    val ink = Color.Black

                    val beam = Path().apply {
                        moveTo(w * 0.34f, h * 0.24f)
                        lineTo(w * 0.78f, h * 0.14f)
                        lineTo(w * 0.78f, h * 0.32f)
                        lineTo(w * 0.34f, h * 0.42f)
                        close()
                    }
                    drawPath(beam, color = ink)

                    drawRoundRect(color = ink, topLeft = Offset(w * 0.34f, h * 0.26f), size = Size(w * 0.105f, h * 0.50f), cornerRadius = CornerRadius(w * 0.04f, w * 0.04f))
                    drawRoundRect(color = ink, topLeft = Offset(w * 0.675f, h * 0.16f), size = Size(w * 0.105f, h * 0.52f), cornerRadius = CornerRadius(w * 0.04f, w * 0.04f))
                    drawOval(color = ink, topLeft = Offset(w * 0.16f, h * 0.64f), size = Size(w * 0.285f, h * 0.21f))
                    drawOval(color = ink, topLeft = Offset(w * 0.495f, h * 0.56f), size = Size(w * 0.285f, h * 0.21f))
                }
                Spacer(Modifier.height(14.dp))
                Text(
                    text = "PRYSM",
                    color = Color.Black,
                    fontSize = 36.sp,
                    fontWeight = FontWeight.Black,
                    letterSpacing = 9.sp,
                    modifier = Modifier.graphicsLayer {
                        alpha = textAlpha.value
                        translationY = textOffsetY.value
                    },
                )
            }
        }
    }
}
