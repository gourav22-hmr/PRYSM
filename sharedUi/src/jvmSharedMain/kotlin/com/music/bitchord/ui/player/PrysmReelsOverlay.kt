package com.music.bitchord.ui.player

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.pager.VerticalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.SkipPrevious
import androidx.compose.material3.Icon
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import coil3.compose.AsyncImage
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

object PrysmReelsBridge {
    data class ReelTrack(
        val id: String,
        val title: String,
        val artist: String,
        val artworkUrl: String? = null,
        val accentHex: Long = 0xFFFA2D48,
    )

    private val _isOpen = MutableStateFlow(false)
    val isOpen: StateFlow<Boolean> = _isOpen.asStateFlow()

    private val _audioLabOpen = MutableStateFlow(false)
    val audioLabOpen: StateFlow<Boolean> = _audioLabOpen.asStateFlow()

    private val _tracks = MutableStateFlow<List<ReelTrack>>(emptyList())
    val tracks: StateFlow<List<ReelTrack>> = _tracks.asStateFlow()

    private val _liveArtworkUrl = MutableStateFlow<String?>(null)
    val liveArtworkUrl: StateFlow<String?> = _liveArtworkUrl.asStateFlow()

    private val _currentIndex = MutableStateFlow(0)
    val currentIndex: StateFlow<Int> = _currentIndex.asStateFlow()

    fun updateQueue(tracks: List<ReelTrack>, activeIndex: Int, artworkUrl: String?) {
        _tracks.value = tracks
        _currentIndex.value = activeIndex.coerceAtLeast(0)
        _liveArtworkUrl.value = artworkUrl
    }

    var onSelectTrack: ((String) -> Unit)? = null
    var onTogglePlayPause: (() -> Unit)? = null
    var onNext: (() -> Unit)? = null
    var onPrevious: (() -> Unit)? = null

    fun open(tracks: List<ReelTrack> = _tracks.value) {
        if (tracks.isNotEmpty()) _tracks.value = tracks
        _isOpen.value = true
    }

    fun close() {
        _audioLabOpen.value = false
        _isOpen.value = false
    }

    fun toggleAudioLab() {
        _audioLabOpen.value = !_audioLabOpen.value
    }
}

@Composable
fun PrysmReelsOverlay(
    currentTitle: String,
    currentArtist: String,
    isPlaying: Boolean,
) {
    val isOpen by PrysmReelsBridge.isOpen.collectAsState()
    val audioLabOpen by PrysmReelsBridge.audioLabOpen.collectAsState()
    val tracks by PrysmReelsBridge.tracks.collectAsState()
    val liveArtworkUrl by PrysmReelsBridge.liveArtworkUrl.collectAsState()
    val activeIndex by PrysmReelsBridge.currentIndex.collectAsState()

    val effectiveTracks = remember(tracks, currentTitle, currentArtist, liveArtworkUrl) {
        tracks.ifEmpty {
            listOf(
                PrysmReelsBridge.ReelTrack(
                    id = "current",
                    title = currentTitle.ifBlank { "PRYSM VIBES" },
                    artist = currentArtist.ifBlank { "Play a song to start your queue" },
                    artworkUrl = liveArtworkUrl,
                ),
            )
        }
    }

    AnimatedVisibility(
        visible = isOpen,
        enter = slideInVertically { it / 2 } + fadeIn(),
        exit = slideOutVertically { it / 2 } + fadeOut(),
        modifier = Modifier.zIndex(90f),
    ) {
        val initialPage = activeIndex.coerceIn(0, (effectiveTracks.size - 1).coerceAtLeast(0))
        val pagerState = rememberPagerState(initialPage = initialPage, pageCount = { effectiveTracks.size })

        LaunchedEffect(activeIndex, effectiveTracks.size, isOpen) {
            if (!isOpen) return@LaunchedEffect
            val target = activeIndex.coerceIn(0, (effectiveTracks.size - 1).coerceAtLeast(0))
            if (pagerState.settledPage != target) {
                pagerState.animateScrollToPage(target)
            }
        }

        LaunchedEffect(pagerState.settledPage) {
            val t = effectiveTracks.getOrNull(pagerState.settledPage)
            if (isOpen && t != null && t.id != "current" && pagerState.settledPage != activeIndex) {
                PrysmReelsBridge.onSelectTrack?.invoke(t.id)
            }
        }

        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(
                    Brush.verticalGradient(
                        listOf(Color(0xFF1F0A10), Color(0xFF0A0A0D), Color(0xFF050507)),
                    ),
                ),
        ) {
            VerticalPager(
                state = pagerState,
                modifier = Modifier.fillMaxSize(),
            ) { page ->
                val track = effectiveTracks[page]
                val artUrl = track.artworkUrl ?: liveArtworkUrl
                Box(modifier = Modifier.fillMaxSize()) {
                    if (!artUrl.isNullOrBlank()) {
                        AsyncImage(
                            model = artUrl,
                            contentDescription = null,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.fillMaxSize().alpha(0.38f),
                        )
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .background(
                                    Brush.verticalGradient(
                                        listOf(Color(0xB30A0608), Color(0x6616070B), Color(0xED060507)),
                                    ),
                                ),
                        )
                    }
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(horizontal = 24.dp)
                            .statusBarsPadding()
                            .navigationBarsPadding(),
                    ) {
                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier
                                .align(Alignment.Center)
                                .padding(bottom = 140.dp)
                                .size(250.dp)
                                .clip(RoundedCornerShape(28.dp))
                                .background(
                                    Brush.linearGradient(
                                        listOf(Color(track.accentHex).copy(alpha = 0.55f), Color(0xFF16080C)),
                                    ),
                                )
                                .border(1.dp, Color.White.copy(alpha = 0.22f), RoundedCornerShape(28.dp))
                                .clickable { PrysmReelsBridge.onTogglePlayPause?.invoke() },
                        ) {
                            if (!artUrl.isNullOrBlank()) {
                                AsyncImage(
                                    model = artUrl,
                                    contentDescription = track.title,
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier.fillMaxSize(),
                                )
                            } else {
                                Icon(
                                    imageVector = if (isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                                    contentDescription = "Play or pause",
                                    tint = Color.White.copy(alpha = 0.92f),
                                    modifier = Modifier.size(64.dp),
                                )
                            }
                        }

                        Column(
                            modifier = Modifier
                                .align(Alignment.BottomCenter)
                                .fillMaxWidth()
                                .padding(bottom = 26.dp),
                            verticalArrangement = Arrangement.spacedBy(14.dp),
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                Box(
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(50))
                                        .background(Color(0x33FFFFFF))
                                        .padding(horizontal = 10.dp, vertical = 4.dp),
                                ) {
                                    Text(
                                        text = "PRYSM VIBES",
                                        color = Color.White.copy(alpha = 0.90f),
                                        fontSize = 10.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        letterSpacing = 1.sp,
                                    )
                                }
                                PrysmMusicHapticsPill()
                            }

                            Text(
                                text = track.title,
                                color = Color.White,
                                fontSize = 24.sp,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Text(
                                text = track.artist,
                                color = Color.White.copy(alpha = 0.72f),
                                fontSize = 14.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Row(
                                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Box(
                                        contentAlignment = Alignment.Center,
                                        modifier = Modifier
                                            .size(44.dp)
                                            .clip(CircleShape)
                                            .background(Color(0x2BFFFFFF))
                                            .clickable { PrysmReelsBridge.onPrevious?.invoke() },
                                    ) {
                                        Icon(Icons.Rounded.SkipPrevious, "Previous", tint = Color.White)
                                    }
                                    Box(
                                        contentAlignment = Alignment.Center,
                                        modifier = Modifier
                                            .size(54.dp)
                                            .clip(CircleShape)
                                            .background(Color(0x47FFFFFF))
                                            .clickable { PrysmReelsBridge.onTogglePlayPause?.invoke() },
                                    ) {
                                        Icon(
                                            imageVector = if (isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                                            contentDescription = "Play/Pause",
                                            tint = Color.White,
                                            modifier = Modifier.size(30.dp),
                                        )
                                    }
                                    Box(
                                        contentAlignment = Alignment.Center,
                                        modifier = Modifier
                                            .size(44.dp)
                                            .clip(CircleShape)
                                            .background(Color(0x2BFFFFFF))
                                            .clickable { PrysmReelsBridge.onNext?.invoke() },
                                    ) {
                                        Icon(Icons.Rounded.SkipNext, "Next", tint = Color.White)
                                    }
                                }

                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(50))
                                        .background(Color(0x33FFFFFF))
                                        .clickable { PrysmReelsBridge.toggleAudioLab() }
                                        .padding(horizontal = 14.dp, vertical = 10.dp),
                                ) {
                                    Icon(Icons.Rounded.GraphicEq, "Audio Lab", tint = Color.White, modifier = Modifier.size(18.dp))
                                    Text("Audio Lab", color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                                }
                            }
                        }
                    }
                }
            }

            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .statusBarsPadding()
                    .padding(top = 14.dp, end = 18.dp)
                    .size(40.dp)
                    .clip(CircleShape)
                    .background(Color(0x33FFFFFF))
                    .clickable { PrysmReelsBridge.close() },
            ) {
                Icon(Icons.Rounded.Close, "Close Vibes", tint = Color.White)
            }

            AnimatedVisibility(
                visible = audioLabOpen,
                enter = slideInVertically { it } + fadeIn(),
                exit = slideOutVertically { it } + fadeOut(),
                modifier = Modifier.align(Alignment.BottomCenter),
            ) {
                PrysmAudioLabSheet(onClose = { PrysmReelsBridge.toggleAudioLab() })
            }
        }
    }
}

@Composable
private fun PrysmAudioLabSheet(onClose: () -> Unit) {
    val haptics by PrysmHapticsBridge.hapticsEnabled.collectAsState()
    val instaPunch by PrysmHapticsBridge.instaPunchEnabled.collectAsState()
    val spatial by PrysmHapticsBridge.spatialEnabled.collectAsState()
    val delayMs by PrysmHapticsBridge.hapticDelayMs.collectAsState()
    val strength by PrysmHapticsBridge.hapticStrength.collectAsState()
    val reverbPreset by PrysmHapticsBridge.reverbPreset.collectAsState()
    val reverbNames = listOf("Off", "Studio", "Hall", "Arena")

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp))
            .background(Color(0xF2151519))
            .navigationBarsPadding()
            .padding(horizontal = 22.dp, vertical = 18.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text("PRYSM Audio Lab", color = Color.White, fontSize = 18.sp, fontWeight = FontWeight.Bold)
            Text(
                text = "Done",
                color = Color(0xFFFA2D48),
                fontSize = 14.sp,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier.clickable { onClose() },
            )
        }

        AudioLabToggleRow("Music Haptics", haptics) { PrysmHapticsBridge.toggleHaptics() }
        AudioLabToggleRow("Insta Punch (Bass Lift)", instaPunch) { PrysmHapticsBridge.toggleInstaPunch() }
        AudioLabToggleRow("Spatial 3D Virtualizer", spatial) { PrysmHapticsBridge.toggleSpatial() }

        Column {
            Text("Haptic Sync Delay: ${delayMs}ms", color = Color.White.copy(alpha = 0.85f), fontSize = 12.sp)
            Slider(
                value = delayMs.toFloat(),
                onValueChange = { PrysmHapticsBridge.setHapticDelayMs(it.toInt()) },
                valueRange = 0f..350f,
                colors = SliderDefaults.colors(thumbColor = Color.White, activeTrackColor = Color(0xFFFA2D48)),
            )
        }

        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("Haptic Intensity", color = Color.White.copy(alpha = 0.85f), fontSize = 12.sp)
            val presets = listOf("Low" to 0.55f, "High" to 0.85f, "Strong" to 1.15f)
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                presets.forEach { (label, value) ->
                    val selected = when (label) {
                        "Low" -> strength <= 0.65f
                        "Strong" -> strength >= 0.95f
                        else -> strength > 0.65f && strength < 0.95f
                    }
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(10.dp))
                            .background(if (selected) Color(0xFFFA2D48) else Color(0x24FFFFFF))
                            .clickable {
                                PrysmHapticsBridge.setHapticStrength(value)
                                PrysmHapticsBridge.onToggleHapticsHook?.invoke(true)
                            }
                            .padding(vertical = 8.dp),
                    ) {
                        Text(label, color = Color.White, fontSize = 12.sp, fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal)
                    }
                }
            }
        }

        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            reverbNames.forEachIndexed { idx, label ->
                val selected = reverbPreset == idx
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(10.dp))
                        .background(if (selected) Color(0xFFFA2D48) else Color(0x24FFFFFF))
                        .clickable { PrysmHapticsBridge.setReverbPreset(idx) }
                        .padding(vertical = 8.dp),
                ) {
                    Text(label, color = Color.White, fontSize = 11.sp, fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal)
                }
            }
        }
    }
}

@Composable
private fun AudioLabToggleRow(label: String, checked: Boolean, onToggle: () -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth().clickable { onToggle() },
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(label, color = Color.White, fontSize = 14.sp, fontWeight = FontWeight.Medium)
        Switch(
            checked = checked,
            onCheckedChange = { onToggle() },
            colors = SwitchDefaults.colors(checkedTrackColor = Color(0xFFFA2D48), checkedThumbColor = Color.White),
        )
    }
}
