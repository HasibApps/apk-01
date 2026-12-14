package com.example.ui.components

import android.net.Uri
import android.view.ViewGroup
import android.widget.Toast
import androidx.annotation.OptIn
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MimeTypes
import androidx.media3.common.PlaybackException
import androidx.media3.common.PlaybackParameters
import androidx.media3.common.Player
import androidx.media3.common.TrackSelectionOverride
import androidx.media3.common.Tracks
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.ui.PlayerView
import com.example.util.YtDlpEngine
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.io.File

/**
 * Offline (downloaded file) / direct-stream player. Video surface = Media3 PlayerView with its own
 * controller disabled; ALL controls come from [PlayerControlsOverlay] (full player) or
 * [MiniPlayerOverlay] (floating mini-player), so offline and YouTube playback look/behave the same.
 *
 * Speed state is owned by the caller (VideoPlayerView) so it survives fullscreen & player switches.
 *
 * ── Player lifecycle ─────────────────────────────────────────────────────────────────────────
 *  create  : `remember(filePath)` below builds ONE ExoPlayer for this file.
 *  play    : exoPlayer.play()  / pause: exoPlayer.pause()   (see onPlayPause lambdas)
 *  release : DisposableEffect.onDispose → exoPlayer.stop(); exoPlayer.release()
 *            (called when the player leaves composition = the mini-player ✕ button or the lecture changes)
 *  Minimize / drag / expand only change the *container* modifier in VideoPlayerView, this composable
 *  is not recreated, so playback never reloads or stutters.
 */
@OptIn(UnstableApi::class)
@Composable
fun ExoPlayerView(
    filePath: String,
    modifier: Modifier = Modifier,
    isFullscreen: Boolean = false,
    playbackSpeed: Float = 1.0f,
    boost2x: Boolean = false,
    onSpeedSelected: (Float) -> Unit = {},
    onToggleBoost: () -> Unit = {},
    onToggle2x: () -> Unit = {},
    holdBoost: Boolean = false,
    onHoldBoost: (Boolean) -> Unit = {},
    onSwipeLeft: (() -> Unit)? = null,
    externalSeek: SeekRequest? = null,
    onTimeUpdate: (Float) -> Unit = {},
    onDurationUpdate: (Float) -> Unit = {},
    isNotesOpen: Boolean = false,
    onToggleNotes: (() -> Unit)? = null,
    onToggleFullscreen: (() -> Unit)? = null,
    onFallbackToOnline: (() -> Unit)? = null,
    onReDownload: (() -> Unit)? = null,
    /** শেষ দেখা অবস্থান (ms) — ভিডিও এখান থেকেই শুরু হয় */
    startPositionMs: Long = 0L,
    /** বাংলা CC নামানোর জন্য ভিডিওর আসল (YouTube/অন্য) লিঙ্ক */
    sourceUrl: String = "",
    onSwipeUp: (() -> Unit)? = null,
    onSwipeDown: (() -> Unit)? = null,
    onMinimize: (() -> Unit)? = null,
    // ---- floating mini-player ----
    isMinimized: Boolean = false,
    onMiniClose: () -> Unit = {},
    onMiniExpand: () -> Unit = {},
    onMiniDrag: (Float, Float) -> Unit = { _, _ -> },
    onMiniDragEnd: () -> Unit = {}
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var isPlaying by remember { mutableStateOf(true) }
    var isBuffering by remember { mutableStateOf(false) }
    var playbackError by remember { mutableStateOf<String?>(null) }
    var positionMs by remember { mutableLongStateOf(0L) }
    var durationMs by remember { mutableLongStateOf(0L) }
    var bufferedMs by remember { mutableLongStateOf(0L) }

    // ---- Quality (Settings → Quality) ----
    var qualityOptions by remember { mutableStateOf<List<QualityOption>>(emptyList()) }
    var selectedQuality by remember { mutableStateOf("auto") }
    // ---- Bangla captions (Settings → CC) ----
    var captionsOn by remember { mutableStateOf(false) }
    var captionsAttached by remember { mutableStateOf(false) }
    var captionsLoading by remember { mutableStateOf(false) }

    // ▶ PLAYER INSTANCE — একটাই; filePath বদলালে নতুন তৈরি হয়, আর পুরনোটা onDispose এ release হয়।
    val exoPlayer = remember(filePath) {
        ExoPlayer.Builder(context).build().apply {
            val uri = if (filePath.startsWith("content://") || filePath.startsWith("http")) {
                Uri.parse(filePath)
            } else {
                Uri.fromFile(File(filePath))
            }
            // শেষ দেখা জায়গা থেকে শুরু
            setMediaItem(MediaItem.fromUri(uri), startPositionMs.coerceAtLeast(0L))
            prepare()
            playWhenReady = true
        }
    }

    DisposableEffect(exoPlayer) {
        val listener = object : Player.Listener {
            override fun onIsPlayingChanged(playing: Boolean) {
                isPlaying = playing
            }

            override fun onPlayerError(error: PlaybackException) {
                playbackError = "ভিডিও ফাইলটি চালানো যাচ্ছে না (সম্ভবত ডাউনলোড অসম্পূর্ণ বা ফরম্যাট মিলছে না)।"
            }

            override fun onPlaybackStateChanged(state: Int) {
                isBuffering = state == Player.STATE_BUFFERING
                if (state == Player.STATE_READY) playbackError = null
            }

            // ভিডিওতে থাকা সব রেজোলিউশন (144p … 1080p …) → Quality মেনু
            override fun onTracksChanged(tracks: Tracks) {
                val heights = sortedSetOf<Int>()
                for (g in tracks.groups) {
                    if (g.type != C.TRACK_TYPE_VIDEO) continue
                    for (i in 0 until g.length) {
                        if (!g.isTrackSupported(i)) continue
                        val h = g.getTrackFormat(i).height
                        if (h > 0) heights.add(h)
                    }
                }
                qualityOptions = listOf(QualityOption("auto", "Auto")) +
                    heights.sortedDescending().map { QualityOption(it.toString(), "${it}p") }
            }
        }
        exoPlayer.addListener(listener)
        onDispose {
            // ▶ RELEASE — মেমরি লিক / ডুপ্লিকেট প্লেয়ার ঠেকাতে
            exoPlayer.removeListener(listener)
            exoPlayer.stop()
            exoPlayer.release()
        }
    }

    // State ticker (the overlay decides whether to show this or the scrub position, so no fighting)
    LaunchedEffect(exoPlayer) {
        while (true) {
            positionMs = exoPlayer.currentPosition.coerceAtLeast(0L)
            onTimeUpdate(positionMs / 1000f)
            durationMs = exoPlayer.duration.let { if (it < 0L) 0L else it } // C.TIME_UNSET is negative
            if (durationMs > 0L) onDurationUpdate(durationMs / 1000f)
            bufferedMs = exoPlayer.bufferedPosition.coerceAtLeast(0L)
            delay(250)
        }
    }

    // Menu speed (১.৫x triple-tap সহ) অথবা চেপে ধরলে 2x
    val effectiveSpeed = if (holdBoost) 2.0f else playbackSpeed

    // নোট টাইমলাইনে ট্যাপ → ওই সময় থেকে প্লে
    LaunchedEffect(externalSeek, exoPlayer) {
        externalSeek?.let {
            exoPlayer.seekTo(it.ms)
            positionMs = it.ms
            exoPlayer.play()
        }
    }
    LaunchedEffect(effectiveSpeed, exoPlayer) {
        exoPlayer.playbackParameters = PlaybackParameters(effectiveSpeed)
    }

    // ---- Quality select ----
    val selectQuality: (String) -> Unit = { id ->
        selectedQuality = id
        val params = exoPlayer.trackSelectionParameters.buildUpon()
        if (id == "auto") {
            params.clearOverridesOfType(C.TRACK_TYPE_VIDEO)
        } else {
            val wanted = id.toIntOrNull()
            var done = false
            for (g in exoPlayer.currentTracks.groups) {
                if (g.type != C.TRACK_TYPE_VIDEO) continue
                for (i in 0 until g.length) {
                    if (g.isTrackSupported(i) && g.getTrackFormat(i).height == wanted) {
                        params.setOverrideForType(TrackSelectionOverride(g.mediaTrackGroup, i))
                        done = true
                        break
                    }
                }
                if (done) break
            }
        }
        exoPlayer.trackSelectionParameters = params.build()
    }

    // ---- Bangla captions toggle ----
    val toggleCaptions: () -> Unit = toggle@{
        if (captionsLoading) return@toggle
        if (captionsOn) {
            captionsOn = false
            exoPlayer.trackSelectionParameters = exoPlayer.trackSelectionParameters.buildUpon()
                .setTrackTypeDisabled(C.TRACK_TYPE_TEXT, true)
                .build()
            return@toggle
        }
        if (captionsAttached) {
            captionsOn = true
            exoPlayer.trackSelectionParameters = exoPlayer.trackSelectionParameters.buildUpon()
                .setTrackTypeDisabled(C.TRACK_TYPE_TEXT, false)
                .setPreferredTextLanguage("bn")
                .build()
            return@toggle
        }
        if (sourceUrl.isBlank() || !sourceUrl.startsWith("http")) {
            Toast.makeText(context, "এই ভিডিওর বাংলা ক্যাপশন পাওয়া যায়নি", Toast.LENGTH_SHORT).show()
            return@toggle
        }
        captionsLoading = true
        Toast.makeText(context, "বাংলা ক্যাপশন লোড হচ্ছে…", Toast.LENGTH_SHORT).show()
        scope.launch {
            val file = YtDlpEngine.fetchSubtitle(context, sourceUrl, "bn")
            captionsLoading = false
            if (file == null) {
                Toast.makeText(context, "এই ভিডিওর বাংলা ক্যাপশন পাওয়া যায়নি", Toast.LENGTH_SHORT).show()
                return@launch
            }
            // সাবটাইটেলসহ মিডিয়া আইটেম আবার সেট — বর্তমান অবস্থান ও প্লে/পজ অবস্থা অক্ষুণ্ণ
            val pos = exoPlayer.currentPosition
            val wasPlaying = exoPlayer.playWhenReady
            val sub = MediaItem.SubtitleConfiguration.Builder(Uri.fromFile(file))
                .setMimeType(MimeTypes.TEXT_VTT)
                .setLanguage("bn")
                .setSelectionFlags(C.SELECTION_FLAG_DEFAULT)
                .build()
            val current = exoPlayer.currentMediaItem ?: return@launch
            exoPlayer.setMediaItem(current.buildUpon().setSubtitleConfigurations(listOf(sub)).build(), pos)
            exoPlayer.trackSelectionParameters = exoPlayer.trackSelectionParameters.buildUpon()
                .setTrackTypeDisabled(C.TRACK_TYPE_TEXT, false)
                .setPreferredTextLanguage("bn")
                .build()
            exoPlayer.prepare()
            exoPlayer.playWhenReady = wasPlaying
            captionsAttached = true
            captionsOn = true
        }
    }

    val doPlayPause: () -> Unit = {
        // ▶ PLAY / PAUSE সংযোগ
        if (exoPlayer.playbackState == Player.STATE_ENDED) exoPlayer.seekTo(0L)
        if (exoPlayer.isPlaying) exoPlayer.pause() else exoPlayer.play()
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(Color.Black),
        contentAlignment = Alignment.Center
    ) {
        AndroidView(
            factory = { ctx ->
                PlayerView(ctx).apply {
                    layoutParams = ViewGroup.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT,
                        ViewGroup.LayoutParams.MATCH_PARENT
                    )
                    player = exoPlayer
                    useController = false
                    setShowBuffering(PlayerView.SHOW_BUFFERING_NEVER) // overlay draws its own spinner
                }
            },
            modifier = Modifier.fillMaxSize()
        )

        if (playbackError == null) {
            if (isMinimized) {
                MiniPlayerOverlay(
                    isPlaying = isPlaying,
                    isBuffering = isBuffering,
                    positionMs = positionMs,
                    durationMs = durationMs,
                    onPlayPause = doPlayPause,
                    onClose = onMiniClose,
                    onExpand = onMiniExpand,
                    onDrag = onMiniDrag,
                    onDragEnd = onMiniDragEnd
                )
            } else {
                PlayerControlsOverlay(
                    isFullscreen = isFullscreen,
                    isPlaying = isPlaying,
                    isBuffering = isBuffering,
                    positionMs = positionMs,
                    durationMs = durationMs,
                    bufferedMs = bufferedMs,
                    playbackSpeed = playbackSpeed,
                    boost2x = holdBoost,
                    onHoldBoost = onHoldBoost,
                    onSwipeLeft = onSwipeLeft,
                    onSwipeUp = onSwipeUp,
                    onSwipeDown = onSwipeDown,
                    onMinimize = onMinimize,
                    onPlayPause = doPlayPause,
                    onSeekTo = { target ->
                        exoPlayer.seekTo(target)
                        positionMs = target
                    },
                    onSpeedSelected = onSpeedSelected,
                    onToggleBoost = onToggleBoost,
                    onToggle2x = onToggle2x,
                    onToggleFullscreen = onToggleFullscreen,
                    isNotesOpen = isNotesOpen,
                    onToggleNotes = onToggleNotes,
                    maxSupportedSpeed = 3.0f,
                    qualityOptions = qualityOptions,
                    selectedQuality = selectedQuality,
                    onQualitySelected = selectQuality,
                    captionsOn = captionsOn,
                    onToggleCaptions = toggleCaptions
                )
            }
        }

        // Error fallback if the offline file is unplayable
        if (playbackError != null) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color.Black.copy(alpha = 0.88f))
                    .padding(if (isMinimized) 4.dp else 16.dp),
                contentAlignment = Alignment.Center
            ) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center
                ) {
                    Icon(
                        imageVector = Icons.Default.ErrorOutline,
                        contentDescription = null,
                        tint = Color(0xFFEF4444),
                        modifier = Modifier.size(if (isMinimized) 24.dp else 36.dp)
                    )
                    if (!isMinimized) {
                        Spacer(modifier = Modifier.height(8.dp))
                        Text(
                            text = playbackError ?: "ভিডিও লোড ব্যর্থ হয়েছে",
                            color = Color.White,
                            fontSize = 13.sp,
                            textAlign = TextAlign.Center,
                            modifier = Modifier.fillMaxWidth(0.9f)
                        )
                        Spacer(modifier = Modifier.height(14.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            if (onFallbackToOnline != null) {
                                Button(
                                    onClick = onFallbackToOnline,
                                    shape = RoundedCornerShape(10.dp),
                                    colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFEF4444))
                                ) {
                                    Icon(Icons.Default.PlayArrow, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Spacer(modifier = Modifier.width(4.dp))
                                    Text("অনলাইন YouTube প্লেয়ার", fontSize = 12.sp)
                                }
                            }
                            if (onReDownload != null) {
                                OutlinedButton(
                                    onClick = onReDownload,
                                    shape = RoundedCornerShape(10.dp),
                                    colors = ButtonDefaults.outlinedButtonColors(contentColor = Color.White)
                                ) {
                                    Text("আবার ডাউনলোড", fontSize = 12.sp)
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
