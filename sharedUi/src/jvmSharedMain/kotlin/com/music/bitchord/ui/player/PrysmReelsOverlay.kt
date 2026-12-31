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

/**
 * Shared state holder for PRYSM Vertical Reels & Audio Lab overlay.
 * Allows opening Reels cleanly from the player or bottom bar without modifying NavPage.
 */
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

/**
 * Full-screen Liquid Glass-matched Vertical Music Reels overlay + PRYSM Audio Lab sheet.
 * Controls Music Haptics, Haptic Sync Delay (0-350ms), Strength, Insta Punch, Spatial 3D, and Reverb.
 */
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
                            modifier = Modifier
                                .fillMaxSize()
                                .alpha(0.38f),
                        )
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .background(
