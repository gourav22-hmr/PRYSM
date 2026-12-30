package com.music.bitchord.ui.player

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

object PrysmHapticsBridge {
    private val _hapticsEnabled = MutableStateFlow(false)
    val hapticsEnabled: StateFlow<Boolean> = _hapticsEnabled.asStateFlow()

    private val _instaPunchEnabled = MutableStateFlow(false)
    val instaPunchEnabled: StateFlow<Boolean> = _instaPunchEnabled.asStateFlow()

    private val _hapticDelayMs = MutableStateFlow(180)
    val hapticDelayMs: StateFlow<Int> = _hapticDelayMs.asStateFlow()

    private val _hapticStrength = MutableStateFlow(0.90f)
    val hapticStrength: StateFlow<Float> = _hapticStrength.asStateFlow()

    private val _spatialEnabled = MutableStateFlow(false)
    val spatialEnabled: StateFlow<Boolean> = _spatialEnabled.asStateFlow()

    private val _reverbPreset = MutableStateFlow(0)
    val reverbPreset: StateFlow<Int> = _reverbPreset.asStateFlow()

    var onToggleHapticsHook: ((Boolean) -> Unit)? = null
    var onSpatialChangeHook: ((Boolean) -> Unit)? = null
    var onReverbChangeHook: ((Int) -> Unit)? = null

    fun toggleHaptics() {
        val next = !_hapticsEnabled.value
        _hapticsEnabled.value = next
        onToggleHapticsHook?.invoke(next)
    }

    fun setHapticsEnabled(enabled: Boolean) {
        if (_hapticsEnabled.value != enabled) {
            _hapticsEnabled.value = enabled
            onToggleHapticsHook?.invoke(enabled)
        }
    }

    fun toggleInstaPunch() {
        _instaPunchEnabled.value = !_instaPunchEnabled.value
    }

    fun setHapticDelayMs(ms: Int) {
        _hapticDelayMs.value = ms.coerceIn(0, 350)
    }

    fun setHapticStrength(strength: Float) {
        _hapticStrength.value = strength.coerceIn(0.35f, 1.25f)
    }

    fun toggleSpatial() {
        val next = !_spatialEnabled.value
        _spatialEnabled.value = next
        onSpatialChangeHook?.invoke(next)
    }

    fun setReverbPreset(preset: Int) {
        val clamped = preset.coerceIn(0, 3)
        _reverbPreset.value = clamped
        onReverbChangeHook?.invoke(clamped)
    }
}

@Composable
fun PrysmMusicHapticsPill(modifier: Modifier = Modifier) {
    val enabled by PrysmHapticsBridge.hapticsEnabled.collectAsState()

    val bgColor by animateColorAsState(
        targetValue = if (enabled) Color(0x52FFFFFF) else Color(0x28FFFFFF),
        animationSpec = tween(180),
        label = "haptics_pill_bg",
    )
    val contentColor by animateColorAsState(
        targetValue = if (enabled) Color(0xFFFFFFFF) else Color(0xC2FFFFFF),
        animationSpec = tween(180),
        label = "haptics_pill_fg",
    )

    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(5.dp),
        modifier = modifier
            .wrapContentHeight(unbounded = true)
            .height(21.dp)
            .clip(RoundedCornerShape(6.dp))
            .background(bgColor)
            .clickable { PrysmHapticsBridge.toggleHaptics() }
            .padding(horizontal = 8.dp),
    ) {
        Canvas(modifier = Modifier.size(12.dp)) {
            val w = size.width
            val h = size.height
            val stroke = Stroke(width = w * 0.11f, cap = StrokeCap.Round)

            drawPath(
                path = Path().apply {
                    moveTo(w * 0.18f, h * 0.30f)
                    quadraticTo(w * 0.04f, h * 0.52f, w * 0.18f, h * 0.74f)
                },
                color = contentColor,
                style = stroke,
            )
            drawOval(
                color = contentColor,
                topLeft = Offset(w * 0.28f, h * 0.60f),
                size = androidx.compose.ui.geometry.Size(w * 0.32f, h * 0.25f),
            )
            drawLine(
                color = contentColor,
                start = Offset(w * 0.56f, h * 0.68f),
                end = Offset(w * 0.56f, h * 0.20f),
                strokeWidth = w * 0.11f,
                cap = StrokeCap.Round,
            )
            drawPath(
                path = Path().apply {
                    moveTo(w * 0.56f, h * 0.20f)
                    quadraticTo(w * 0.80f, h * 0.24f, w * 0.78f, h * 0.44f)
                },
                color = contentColor,
                style = stroke,
            )
            drawPath(
                path = Path().apply {
                    moveTo(w * 0.86f, h * 0.36f)
                    quadraticTo(w * 0.98f, h * 0.52f, w * 0.86f, h * 0.68f)
                },
                color = contentColor,
                style = stroke,
            )
        }
        Text(
            text = "Music Haptics",
            color = contentColor,
            fontSize = 10.5.sp,
            fontWeight = FontWeight.SemiBold,
            letterSpacing = 0.1.sp,
            maxLines = 1,
        )
    }
}
