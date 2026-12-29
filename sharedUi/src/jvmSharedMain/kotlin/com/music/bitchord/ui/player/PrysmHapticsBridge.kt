package com.music.bitchord.ui.player

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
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

    @Volatile
    var onToggleHapticsHook: ((Boolean) -> Unit)? = null

    fun setHapticsEnabled(enabled: Boolean) {
        _hapticsEnabled.value = enabled
        onToggleHapticsHook?.invoke(enabled)
    }

    fun toggleHaptics() = setHapticsEnabled(!_hapticsEnabled.value)

    fun setInstaPunchEnabled(enabled: Boolean) {
        _instaPunchEnabled.value = enabled
    }

    fun toggleInstaPunch() {
        _instaPunchEnabled.value = !_instaPunchEnabled.value
    }
}

@Composable
fun PrysmMusicHapticsPill(modifier: Modifier = Modifier) {
    val active by PrysmHapticsBridge.hapticsEnabled.collectAsState()
    val bg = if (active) Color(0xEBFA2D48) else Color.White.copy(alpha = 0.18f)
    val border = if (active) Color.White.copy(alpha = 0.42f) else Color.White.copy(alpha = 0.20f)
    val fg = Color.White

    Row(
        modifier = modifier
            .wrapContentHeight(align = Alignment.CenterVertically, unbounded = true)
            .height(22.dp)
            .clip(RoundedCornerShape(50))
            .background(bg)
            .border(0.75.dp, border, RoundedCornerShape(50))
            .clickable { PrysmHapticsBridge.toggleHaptics() }
            .padding(horizontal = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(5.dp),
    ) {
        Canvas(modifier = Modifier.size(11.dp)) {
            val w = size.width
            val h = size.height
            val barW = w * 0.18f
            val r = CornerRadius(barW / 2f, barW / 2f)
            drawRoundRect(color = fg, topLeft = Offset(w * 0.08f, h * 0.30f), size = Size(barW, h * 0.40f), cornerRadius = r)
            drawRoundRect(color = fg, topLeft = Offset(w * 0.41f, h * 0.10f), size = Size(barW, h * 0.80f), cornerRadius = r)
            drawRoundRect(color = fg, topLeft = Offset(w * 0.74f, h * 0.25f), size = Size(barW, h * 0.50f), cornerRadius = r)
        }
        Text(
            text = "Music Haptics",
            color = fg,
            fontSize = 10.sp,
            lineHeight = 10.sp,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1,
        )
    }
}
