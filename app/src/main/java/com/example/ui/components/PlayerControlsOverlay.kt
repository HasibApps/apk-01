package com.example.ui.components

import android.app.Activity
import android.content.ContentValues
import android.content.Context
import android.content.ContextWrapper
import android.graphics.Bitmap
import android.media.AudioManager
import android.os.Build
import android.os.Environment
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.provider.MediaStore
import android.provider.Settings
import android.view.PixelCopy
import android.view.WindowManager
import android.widget.Toast
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.VolumeOff
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.BrightnessMedium
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.ClosedCaption
import androidx.compose.material.icons.filled.ClosedCaptionOff
import androidx.compose.material.icons.filled.HighQuality
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.Speed
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.graphics.graphicsLayer
import kotlinx.coroutines.Job
import androidx.compose.material.icons.filled.Forward10
import androidx.compose.material.icons.filled.Fullscreen
import androidx.compose.material.icons.filled.FullscreenExit
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PhotoCamera
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Replay10
import androidx.compose.material.icons.filled.Replay
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.StickyNote2
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.changedToUp
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.model.StudyUtils
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import java.io.File
import java.io.FileOutputStream
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt

// =============================================================================
//  Shared helpers
// =============================================================================

internal val PlayerAccent = Color(0xFF00B0FF)
private val BarColor = Color(0xFF1B1B1D).copy(alpha = 0.66f)

/** Speed list shown in the settings menu: Normal 1.25x 1.5x 1.75x 2x 2.5x 3x */
internal val PlayerSpeedOptions = listOf(1.0f, 1.25f, 1.5f, 1.75f, 2.0f, 2.5f, 3.0f)

internal fun speedLabel(s: Float): String = when {
    s == 1.0f -> "Normal"
    s % 1f == 0f -> "${s.toInt()}x"
    else -> "${s}x"
}

/** HH:MM:SS style when the video is >= 1h, otherwise MM:SS. Never throws on negatives. */
internal fun formatPlayerTime(ms: Long, longForm: Boolean): String {
    val total = ms.coerceAtLeast(0L) / 1000L
    val h = total / 3600
    val m = (total % 3600) / 60
    val s = total % 60
    return if (longForm) String.format(Locale.US, "%d:%02d:%02d", h, m, s)
    else String.format(Locale.US, "%02d:%02d", m, s)
}

internal fun Context.findPlayerActivity(): Activity? {
    var c: Context? = this
    while (c is ContextWrapper) {
        if (c is Activity) return c
        c = c.baseContext
    }
    return null
}

private fun bnPercent(fraction: Float): String =
    StudyUtils.toBengaliDigits((fraction.coerceIn(0f, 1f) * 100f).roundToInt()) + "%"

private enum class GestureKind { VOLUME, BRIGHTNESS }
private data class GestureIndicator(val kind: GestureKind, val value: Float)

// =============================================================================
//  Screenshot (camera icon): PixelCopy of the player area -> Gallery
// =============================================================================

private fun captureWindowRegion(activity: Activity, rect: android.graphics.Rect, onDone: (Bitmap?) -> Unit) {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O || rect.width() <= 0 || rect.height() <= 0) {
        onDone(null); return
    }
    try {
        val bmp = Bitmap.createBitmap(rect.width(), rect.height(), Bitmap.Config.ARGB_8888)
        PixelCopy.request(
            activity.window, rect, bmp,
            { result -> onDone(if (result == PixelCopy.SUCCESS) bmp else null) },
            Handler(Looper.getMainLooper())
        )
    } catch (e: Exception) {
        e.printStackTrace()
        onDone(null)
    }
}

private fun saveBitmapToGallery(context: Context, bmp: Bitmap): Boolean {
    val name = "StudyApp_${System.currentTimeMillis()}.jpg"
    return try {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val values = ContentValues().apply {
                put(MediaStore.Images.Media.DISPLAY_NAME, name)
                put(MediaStore.Images.Media.MIME_TYPE, "image/jpeg")
                put(MediaStore.Images.Media.RELATIVE_PATH, Environment.DIRECTORY_PICTURES + "/StudyApp")
                put(MediaStore.Images.Media.IS_PENDING, 1)
            }
            val resolver = context.contentResolver
            val uri = resolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values) ?: return false
            resolver.openOutputStream(uri)?.use { bmp.compress(Bitmap.CompressFormat.JPEG, 95, it) }
            values.clear()
            values.put(MediaStore.Images.Media.IS_PENDING, 0)
            resolver.update(uri, values, null, null)
            true
        } else {
            // API 24-28: no storage permission in this app -> app-specific pictures folder
            val dir = context.getExternalFilesDir(Environment.DIRECTORY_PICTURES) ?: return false
            dir.mkdirs()
            FileOutputStream(File(dir, name)).use { bmp.compress(Bitmap.CompressFormat.JPEG, 95, it) }
            true
        }
    } catch (e: Exception) {
        e.printStackTrace()
        false
    }
}

// =============================================================================
//  The overlay itself. Backend-agnostic (ExoPlayer / YouTube iFrame):
//  host feeds state in, receives commands out.
// =============================================================================

/** সেটিংস মেনুর কোয়ালিটি তালিকার একটি আইটেম (id = "auto" / "hd1080" / "720" ...) */
data class QualityOption(val id: String, val label: String)

/** YouTube (লাল) — টাইমলাইনের রং */
private val YtRed = Color(0xFFFF0000)

/**
 * YouTube-স্টাইল কাস্টম প্লেয়ার UI.
 *
 *  Layout (নিচ থেকে):
 *     ┌──────────── টাইমলাইন (লাল, পুরো প্রস্থ) ────────────┐
 *     [▶][🔊] 0:27 / 3:05  ............  [📷][📝][⚙][⛶]
 *     (সব আইকন টাইমলাইনের নিচে — বামে ও ডানে দুই পাশেই)
 *
 *  - সেটিংস (⚙) = Speed / Quality / CC (বাংলা ক্যাপশন)
 *  - Single tap  = কন্ট্রোল দেখানো/লুকানো
 *  - Double tap  = কিছুই না (কখনোই ১০ সেকেন্ড আগে/পরে যায় না)
 *  - Triple tap  = ১.৫x স্পিড চালু/বন্ধ (কোনো মেসেজ/ব্যাজ দেখায় না)
 *  - চেপে ধরা    = ২x (ছাড়লে স্বাভাবিক)
 *  - নোট/PDF প্যানেল খোলা থাকলে ([isNotesOpen]) শুধু টাইমলাইন থাকে, বাকি সব আইকন সরে যায়;
 *    প্যানেল বন্ধ করলে আবার ফিরে আসে
 *  - Portrait এ উপরে swipe = ফুল-স্ক্রিন ([onSwipeUp]), নিচে swipe = মিনি-প্লেয়ার ([onSwipeDown])
 *  - Fullscreen এ: বাম অর্ধেক vertical drag = উজ্জ্বলতা, ডান অর্ধেক = ভলিউম
 *  - টাইমলাইনে ধরে টানলে টাইমস্ট্যাম্প পিল; আঙুল উপরে তুললে "Release to cancel" (ছাড়লে seek হয় না)
 */
@Composable
fun PlayerControlsOverlay(
    isFullscreen: Boolean,
    isPlaying: Boolean,
    isBuffering: Boolean,
    positionMs: Long,
    durationMs: Long,
    bufferedMs: Long,
    playbackSpeed: Float,
    boost2x: Boolean,
    onPlayPause: () -> Unit,
    onSeekTo: (Long) -> Unit,
    onSpeedSelected: (Float) -> Unit,
    /** Triple tap → ১.৫x টগল (ব্যাকএন্ড নয়, হোস্ট ঠিক করে) */
    onToggleBoost: () -> Unit,
    /** Double tap → ২x টগল (নীরবে, কোনো মেসেজ ছাড়া) */
    onToggle2x: () -> Unit = {},
    onToggleFullscreen: (() -> Unit)?,
    isNotesOpen: Boolean,
    onToggleNotes: (() -> Unit)?,
    modifier: Modifier = Modifier,
    maxSupportedSpeed: Float = 3.0f,
    /** true  = seek once on finger release (best for long videos)
     *  false = throttled seek while dragging */
    seekOnDragRelease: Boolean = true,
    /** Explicit -10/+10 buttons in the fullscreen bar (buttons only, never screen taps) */
    showSeekButtons: Boolean = true,
    /** স্ক্রিনের যেকোনো জায়গায় চেপে ধরলে true (২x), ছাড়লে false */
    onHoldBoost: (Boolean) -> Unit = {},
    /** ভিডিওর মাঝের অংশে ডান→বামে swipe = নোট/PDF প্যানেল খোলা */
    onSwipeLeft: (() -> Unit)? = null,
    /** Portrait এ নিচ→উপরে swipe = ফুল-স্ক্রিন */
    onSwipeUp: (() -> Unit)? = null,
    /** Portrait এ উপর→নিচে swipe = মিনি-প্লেয়ার */
    onSwipeDown: (() -> Unit)? = null,
    /** উপরের-বামের ⌄ বাটন = মিনি-প্লেয়ার */
    onMinimize: (() -> Unit)? = null,
    qualityOptions: List<QualityOption> = emptyList(),
    selectedQuality: String = "auto",
    onQualitySelected: (String) -> Unit = {},
    captionsOn: Boolean = false,
    onToggleCaptions: (() -> Unit)? = null
) {
    val context = LocalContext.current
    val activity = remember(context) { context.findPlayerActivity() }
    val audio = remember(context) { context.getSystemService(Context.AUDIO_SERVICE) as AudioManager }
    val scope = rememberCoroutineScope()

    var controlsVisible by remember { mutableStateOf(true) }
    var interactionTick by remember { mutableIntStateOf(0) }
    var scrubbing by remember { mutableStateOf(false) }
    var cancelZone by remember { mutableStateOf(false) }
    var scrubFraction by remember { mutableFloatStateOf(0f) }
    var seekTarget by remember { mutableStateOf<Long?>(null) }
    var seekStamp by remember { mutableIntStateOf(0) }
    var showSettingsMenu by remember { mutableStateOf(false) }
    var settingsPage by remember { mutableIntStateOf(0) } // 0 = মূল (Speed/Quality/CC), 1 = Speed, 2 = Quality
    var indicator by remember { mutableStateOf<GestureIndicator?>(null) }
    var indicatorTick by remember { mutableIntStateOf(0) }
    var gestureDragging by remember { mutableStateOf(false) }
    var volumeLevel by remember { mutableFloatStateOf(0f) }
    var lastNonZeroVolume by remember { mutableFloatStateOf(0.5f) }
    var windowBounds by remember { mutableStateOf(android.graphics.Rect()) }
    var hideForCapture by remember { mutableStateOf(false) }
    var lastThrottledSeekAt by remember { mutableLongStateOf(0L) }
    // single / double / triple tap গোনার জন্য
    var tapCount by remember { mutableIntStateOf(0) }
    var tapJob by remember { mutableStateOf<Job?>(null) }

    val currentToggleBoost by rememberUpdatedState(onToggleBoost)
    val currentToggle2x by rememberUpdatedState(onToggle2x)
    val currentHoldBoost by rememberUpdatedState(onHoldBoost)
    val currentSwipeLeft by rememberUpdatedState(onSwipeLeft)
    val currentSwipeUp by rememberUpdatedState(onSwipeUp)
    val currentSwipeDown by rememberUpdatedState(onSwipeDown)

    // ---------------------------------------------------------------- system volume / brightness
    fun readVolume(): Float {
        val max = audio.getStreamMaxVolume(AudioManager.STREAM_MUSIC).coerceAtLeast(1)
        return audio.getStreamVolume(AudioManager.STREAM_MUSIC).toFloat() / max
    }

    fun applyVolume(v: Float) {
        val max = audio.getStreamMaxVolume(AudioManager.STREAM_MUSIC).coerceAtLeast(1)
        val clamped = v.coerceIn(0f, 1f)
        try {
            audio.setStreamVolume(AudioManager.STREAM_MUSIC, (clamped * max).roundToInt(), 0)
        } catch (_: SecurityException) { /* DND policy – ignore */ }
        volumeLevel = clamped
        if (clamped > 0f) lastNonZeroVolume = clamped
    }

    fun readBrightness(): Float {
        val w = activity?.window ?: return 0.5f
        val b = w.attributes.screenBrightness
        if (b >= 0f) return b
        return try {
            Settings.System.getInt(context.contentResolver, Settings.System.SCREEN_BRIGHTNESS) / 255f
        } catch (e: Exception) {
            0.5f
        }
    }

    fun applyBrightness(v: Float) {
        val w = activity?.window ?: return
        val lp = w.attributes
        lp.screenBrightness = v.coerceIn(0.01f, 1f)
        w.attributes = lp
    }

    fun showIndicator(kind: GestureKind, value: Float) {
        indicator = GestureIndicator(kind, value.coerceIn(0f, 1f))
        indicatorTick++
    }

    DisposableEffect(Unit) {
        volumeLevel = readVolume()
        if (volumeLevel > 0f) lastNonZeroVolume = volumeLevel
        onDispose {
            // Give brightness control back to the system when the player goes away
            activity?.window?.let { w ->
                val lp = w.attributes
                lp.screenBrightness = WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE
                w.attributes = lp
            }
        }
    }

    // ---------------------------------------------------------------- effects
    LaunchedEffect(controlsVisible, isPlaying, interactionTick, scrubbing, showSettingsMenu) {
        if (controlsVisible && isPlaying && !scrubbing && !showSettingsMenu) {
            delay(3500)
            controlsVisible = false
        }
    }
    LaunchedEffect(isPlaying) { if (!isPlaying) controlsVisible = true }
    LaunchedEffect(controlsVisible) { if (controlsVisible) volumeLevel = readVolume() }

    LaunchedEffect(indicatorTick) {
        delay(900)
        if (!gestureDragging) indicator = null
    }

    // Optimistic position after a seek so the progress tick can't make the thumb jump back
    LaunchedEffect(seekStamp) {
        if (seekTarget != null) {
            delay(1200)
            seekTarget = null
        }
    }
    LaunchedEffect(positionMs) {
        val t = seekTarget
        if (t != null && abs(positionMs - t) < 1500L) seekTarget = null
    }

    // ---------------------------------------------------------------- derived values
    val safeDuration = durationMs.coerceAtLeast(0L)
    val canSeek = safeDuration > 0L
    val longForm = safeDuration >= 3_600_000L || positionMs >= 3_600_000L
    val basePos = seekTarget ?: positionMs
    val shownPos =
        if (scrubbing) (scrubFraction * safeDuration).toLong() else basePos.coerceIn(0L, if (canSeek) safeDuration else Long.MAX_VALUE)
    val fraction = if (canSeek) (shownPos.toFloat() / safeDuration).coerceIn(0f, 1f) else 0f
    val bufferedFraction = if (canSeek) (bufferedMs.toFloat() / safeDuration).coerceIn(0f, 1f) else 0f

    fun commitSeekMs(target: Long) {
        if (!canSeek) return
        val t = target.coerceIn(0L, safeDuration)
        seekTarget = t
        seekStamp++
        onSeekTo(t)
    }

    val doScreenshot: () -> Unit = {
        val act = activity
        if (act != null) {
            scope.launch {
                hideForCapture = true
                delay(220) // let the overlay fade out so it is not in the picture
                captureWindowRegion(act, android.graphics.Rect(windowBounds)) { bmp ->
                    hideForCapture = false
                    val ok = bmp != null && saveBitmapToGallery(context, bmp)
                    Toast.makeText(
                        context,
                        if (ok) "স্ক্রিনশট গ্যালারিতে সেভ হয়েছে 📸" else "স্ক্রিনশট নেওয়া যায়নি",
                        Toast.LENGTH_SHORT
                    ).show()
                }
            }
        }
    }

    // নোট/PDF প্যানেল খোলা থাকলে শুধু টাইমলাইন (minimal mode)
    val minimal = isNotesOpen
    val showControls = controlsVisible && !hideForCapture && !minimal

    val scrubCallbacksStart: (Float) -> Unit = { f ->
        scrubbing = true
        cancelZone = false
        scrubFraction = f
        interactionTick++
    }
    val scrubCallbacksUpdate: (Float, Boolean) -> Unit = { f, cz ->
        scrubFraction = f
        cancelZone = cz
        interactionTick++
        if (!seekOnDragRelease && !cz) {
            val now = SystemClock.elapsedRealtime()
            if (now - lastThrottledSeekAt > 200L) {
                lastThrottledSeekAt = now
                onSeekTo((f * safeDuration).toLong())
            }
        }
    }
    val scrubCallbacksEnd: (Float) -> Unit = { f ->
        commitSeekMs((f.coerceIn(0f, 1f) * safeDuration).toLong())
        scrubbing = false
        cancelZone = false
        interactionTick++
    }
    val scrubCallbacksCancel: () -> Unit = {
        scrubbing = false
        cancelZone = false
    }

    // ===========================================================================  UI
    Box(
        modifier = modifier
            .fillMaxSize()
            .onGloballyPositioned { coords ->
                val b = coords.boundsInWindow()
                windowBounds = android.graphics.Rect(
                    b.left.roundToInt(), b.top.roundToInt(), b.right.roundToInt(), b.bottom.roundToInt()
                )
            }
    ) {
        // ---------------------------------------------------------- gesture layer
        Box(
            modifier = Modifier
                .fillMaxSize()
                // single tap = controls show/hide ; triple tap = 1.5x on/off ; double tap = 2x on/off.
                // NO seeking from taps.  (onDoubleTap দেওয়া হয়নি, তাই প্রতিটি ট্যাপ আলাদা onTap হিসেবে আসে
                // এবং আমরা নিজে ২৮০ms জানালায় গুনি।)
                .pointerInput(Unit) {
                    detectTapGestures(
                        // চেপে ধরে রাখলে ২x স্পিড, ছাড়লেই স্বাভাবিক
                        onPress = {
                            val releasedEarly = withTimeoutOrNull(420L) { tryAwaitRelease() }
                            if (releasedEarly == null) {
                                currentHoldBoost(true)
                                try {
                                    tryAwaitRelease()
                                } finally {
                                    currentHoldBoost(false)
                                }
                            }
                        },
                        onTap = {
                            tapCount++
                            tapJob?.cancel()
                            tapJob = scope.launch {
                                delay(280)
                                val n = tapCount
                                tapCount = 0
                                when {
                                    n >= 3 -> currentToggleBoost() // ১.৫x — নীরবে, কোনো মেসেজ ছাড়া
                                    n == 1 -> {
                                        controlsVisible = !controlsVisible
                                        showSettingsMenu = false
                                        interactionTick++
                                    }
                                    n == 2 -> currentToggle2x() // ২x — নীরবে, কোনো মেসেজ ছাড়া
                                }
                            }
                        }
                    )
                }
                // ডান→বামে swipe (ভিডিওর মাঝের অংশে) = নোট / PDF প্যানেল খোলা
                .pointerInput(Unit) {
                    var startY = 0f
                    var total = 0f
                    detectHorizontalDragGestures(
                        onDragStart = { o: Offset -> startY = o.y; total = 0f },
                        onDragEnd = {
                            val h = size.height.toFloat()
                            val inMiddleBand = startY > h * 0.12f && startY < h * 0.80f
                            if (inMiddleBand && total < -(size.width * 0.18f)) currentSwipeLeft?.invoke()
                            total = 0f
                        },
                        onDragCancel = { total = 0f },
                        onHorizontalDrag = { _, dx -> total += dx }
                    )
                }
                // Portrait only: উপরে swipe = ফুল-স্ক্রিন, নিচে swipe = মিনি-প্লেয়ার
                .pointerInput(isFullscreen) {
                    if (isFullscreen) return@pointerInput
                    var total = 0f
                    val threshold = 56.dp.toPx()
                    detectVerticalDragGestures(
                        onDragStart = { total = 0f },
                        onDragEnd = {
                            if (total < -threshold) currentSwipeUp?.invoke()
                            else if (total > threshold) currentSwipeDown?.invoke()
                            total = 0f
                        },
                        onDragCancel = { total = 0f },
                        onVerticalDrag = { change, dy ->
                            change.consume()
                            total += dy
                        }
                    )
                }
                // fullscreen only: left half = brightness, right half = volume
                .pointerInput(isFullscreen) {
                    if (!isFullscreen) return@pointerInput
                    var leftSide = true
                    var startValue = 0f
                    var accumulated = 0f
                    detectVerticalDragGestures(
                        onDragStart = { o: Offset ->
                            gestureDragging = true
                            leftSide = o.x < size.width / 2f
                            accumulated = 0f
                            startValue = if (leftSide) readBrightness() else readVolume()
                            showIndicator(if (leftSide) GestureKind.BRIGHTNESS else GestureKind.VOLUME, startValue)
                        },
                        onDragEnd = { gestureDragging = false; indicatorTick++ },
                        onDragCancel = { gestureDragging = false; indicatorTick++ },
                        onVerticalDrag = { change, dragAmount ->
                            change.consume()
                            // drag up = increase. ~75% of the height sweeps the full range.
                            accumulated += (-dragAmount / size.height.coerceAtLeast(1)) * 1.35f
                            val v = (startValue + accumulated).coerceIn(0f, 1f)
                            if (leftSide) applyBrightness(v) else applyVolume(v)
                            showIndicator(if (leftSide) GestureKind.BRIGHTNESS else GestureKind.VOLUME, v)
                        }
                    )
                }
        )

        // ---------------------------------------------------------- buffering spinner
        if (isBuffering && !hideForCapture) {
            CircularProgressIndicator(
                color = Color.White,
                strokeWidth = 3.dp,
                modifier = Modifier.align(Alignment.Center).size(38.dp)
            )
        }

        // ---------------------------------------------------------- 2x badge (শুধু চেপে ধরলে)
        if (boost2x && !hideForCapture) {
            Box(
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .padding(12.dp)
                    .background(Color.Black.copy(alpha = 0.6f), RoundedCornerShape(14.dp))
                    .padding(horizontal = 10.dp, vertical = 4.dp)
            ) {
                Text("2x ⚡", color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.Bold)
            }
        }

        // ---------------------------------------------------------- volume / brightness pill (top centre)
        val ind = indicator
        if (ind != null && !hideForCapture) {
            GesturePill(
                indicator = ind,
                modifier = Modifier.align(Alignment.TopCenter).padding(top = 14.dp)
            )
        }

        // ---------------------------------------------------------- scrub pills (YouTube: "Release to cancel" + time)
        if (scrubbing && !hideForCapture) {
            if (cancelZone) {
                ScrubPill(
                    text = "Release to cancel",
                    modifier = Modifier.align(Alignment.TopCenter).padding(top = 24.dp)
                )
            }
            ScrubPill(
                text = formatPlayerTime(shownPos, longForm),
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(bottom = if (minimal) 44.dp else if (isFullscreen) 120.dp else 92.dp)
            )
        }

        // ---------------------------------------------------------- minimal mode: শুধু টাইমলাইন
        if (minimal && !hideForCapture) {
            PlayerSeekBar(
                fraction = fraction,
                bufferedFraction = bufferedFraction,
                enabled = canSeek,
                scrubbing = scrubbing,
                onScrubStart = scrubCallbacksStart,
                onScrubUpdate = scrubCallbacksUpdate,
                onScrubEnd = scrubCallbacksEnd,
                onScrubCancel = scrubCallbacksCancel,
                touchHeight = 28.dp,
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .padding(horizontal = 8.dp)
            )
        }

        // ---------------------------------------------------------- full controls
        AnimatedVisibility(
            visible = showControls,
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier.fillMaxSize()
        ) {
            Box(modifier = Modifier.fillMaxSize()) {
                // নিচের গ্র্যাডিয়েন্ট (YouTube এর মতো) — আইকন ও টাইমলাইন পরিষ্কার দেখার জন্য
                Box(
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .fillMaxWidth()
                        .height(if (isFullscreen) 130.dp else 104.dp)
                        .background(
                            Brush.verticalGradient(listOf(Color.Transparent, Color.Black.copy(alpha = 0.78f)))
                        )
                )

                // উপরে-বামে ⌄ = মিনি-প্লেয়ার (শুধু portrait)
                if (!isFullscreen && onMinimize != null) {
                    Box(
                        modifier = Modifier
                            .align(Alignment.TopStart)
                            .padding(8.dp)
                            .size(34.dp)
                            .clip(CircleShape)
                            .background(Color.Black.copy(alpha = 0.40f))
                            .clickable { interactionTick++; onMinimize() },
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Default.KeyboardArrowDown,
                            contentDescription = "Minimize",
                            tint = Color.White,
                            modifier = Modifier.size(26.dp)
                        )
                    }
                }

                // ---- Video-র মাঝখানে: [⏪10] [▶/⏸]  (বামে শুধু ১০ সেকেন্ড পিছনের বাটন) ----
                val centerBtnSize = if (isFullscreen) 64.dp else 52.dp
                val sideBtnSize = if (isFullscreen) 48.dp else 40.dp
                // ২০ সেকেন্ড পিছনে (play/pause বাটনের ঠিক বামে) — শুধুই বাটন, ডাবল-ট্যাপ নয়
                Box(
                    modifier = Modifier
                        .align(Alignment.Center)
                        .offset(x = -(centerBtnSize / 2 + sideBtnSize / 2 + 18.dp))
                        .size(sideBtnSize)
                        .clip(CircleShape)
                        .background(Color.Black.copy(alpha = 0.5f))
                        .border(1.dp, Color.White.copy(alpha = 0.18f), CircleShape)
                        .clickable { interactionTick++; commitSeekMs(shownPos - 20_000L) },
                    contentAlignment = Alignment.Center
                ) {
                    SeekIcon(
                        forward = false,
                        seconds = 20,
                        tint = Color.White,
                        size = if (isFullscreen) 30.dp else 24.dp
                    )
                }
                // মাঝখানের play / pause (বাফারিং স্পিনার দেখালে লুকায়)
                if (!isBuffering) {
                    Box(
                        modifier = Modifier
                            .align(Alignment.Center)
                            .size(centerBtnSize)
                            .clip(CircleShape)
                            .background(Color.Black.copy(alpha = 0.5f))
                            .border(1.dp, Color.White.copy(alpha = 0.18f), CircleShape)
                            .clickable { interactionTick++; onPlayPause() },
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = if (isPlaying) Icons.Default.Pause else Icons.Default.PlayArrow,
                            contentDescription = if (isPlaying) "Pause" else "Play",
                            tint = Color.White,
                            modifier = Modifier.size(if (isFullscreen) 38.dp else 30.dp)
                        )
                    }
                }

                val btn = if (isFullscreen) 42.dp else 36.dp
                val ico = if (isFullscreen) 24.dp else 22.dp

                Column(
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .fillMaxWidth()
                        .padding(
                            horizontal = if (isFullscreen) 18.dp else 4.dp,
                            vertical = if (isFullscreen) 8.dp else 2.dp
                        )
                ) {
                    // ============ ১) টাইমলাইন (পুরো প্রস্থ, লাল) ============
                    PlayerSeekBar(
                        fraction = fraction,
                        bufferedFraction = bufferedFraction,
                        enabled = canSeek,
                        scrubbing = scrubbing,
                        onScrubStart = scrubCallbacksStart,
                        onScrubUpdate = scrubCallbacksUpdate,
                        onScrubEnd = scrubCallbacksEnd,
                        onScrubCancel = scrubCallbacksCancel,
                        touchHeight = 30.dp,
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp)
                    )

                    // ============ ২) টাইমলাইনের নিচে: বামে ও ডানে আইকন ============
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(btn + 2.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        // -------- বাম পাশ --------
                        PlayerIconButton(
                            icon = if (isPlaying) Icons.Default.Pause else Icons.Default.PlayArrow,
                            desc = if (isPlaying) "Pause" else "Play",
                            box = btn, iconSize = ico
                        ) { interactionTick++; onPlayPause() }

                        // -20 / +20 : explicit buttons only (fullscreen)
                        if (isFullscreen && showSeekButtons) {
                            SeekIconButton(forward = false, seconds = 20, box = btn, iconSize = ico) {
                                interactionTick++; commitSeekMs(shownPos - 20_000L)
                            }
                            SeekIconButton(forward = true, seconds = 20, box = btn, iconSize = ico) {
                                interactionTick++; commitSeekMs(shownPos + 20_000L)
                            }
                        }

                        // volume / mute
                        PlayerIconButton(
                            icon = if (volumeLevel <= 0f) Icons.AutoMirrored.Filled.VolumeOff else Icons.AutoMirrored.Filled.VolumeUp,
                            desc = "Volume",
                            box = btn, iconSize = ico
                        ) {
                            interactionTick++
                            if (volumeLevel > 0f) applyVolume(0f) else applyVolume(lastNonZeroVolume.coerceAtLeast(0.3f))
                            showIndicator(GestureKind.VOLUME, volumeLevel)
                        }

                        Text(
                            text = "${formatPlayerTime(shownPos, longForm)} / ${formatPlayerTime(safeDuration, longForm)}",
                            color = Color.White,
                            fontSize = if (isFullscreen) 13.sp else 12.sp,
                            fontWeight = FontWeight.Medium,
                            maxLines = 1,
                            modifier = Modifier.padding(start = 6.dp)
                        )

                        Spacer(modifier = Modifier.weight(1f))

                        // -------- ডান পাশ --------
                        // camera (screenshot)
                        PlayerIconButton(Icons.Default.PhotoCamera, "Screenshot", box = btn, iconSize = ico) {
                            interactionTick++; doScreenshot()
                        }

                        // note (lecture sheet pdf)
                        if (onToggleNotes != null) {
                            PlayerIconButton(
                                icon = Icons.Default.StickyNote2,
                                desc = "Lecture sheet",
                                tint = if (isNotesOpen) PlayerAccent else Color.White,
                                box = btn, iconSize = ico
                            ) { interactionTick++; onToggleNotes() }
                        }

                        // settings -> [Speed] [Quality] [CC]
                        Box {
                            PlayerIconButton(Icons.Default.Settings, "Settings", box = btn, iconSize = ico) {
                                interactionTick++
                                settingsPage = 0
                                showSettingsMenu = true
                            }
                            DropdownMenu(
                                expanded = showSettingsMenu,
                                onDismissRequest = { showSettingsMenu = false; settingsPage = 0 }
                            ) {
                                when (settingsPage) {
                                    // ---------------- মূল মেনু: ৩টি বাটন ----------------
                                    0 -> {
                                        val qLabel = qualityOptions.firstOrNull { it.id == selectedQuality }?.label ?: "Auto"
                                        DropdownMenuItem(
                                            text = { Text("Speed  ·  ${speedLabel(playbackSpeed)}", fontSize = 14.sp) },
                                            leadingIcon = { Icon(Icons.Default.Speed, null, tint = PlayerAccent, modifier = Modifier.size(20.dp)) },
                                            onClick = { settingsPage = 1 }
                                        )
                                        DropdownMenuItem(
                                            text = { Text("Quality  ·  $qLabel", fontSize = 14.sp) },
                                            leadingIcon = { Icon(Icons.Default.HighQuality, null, tint = PlayerAccent, modifier = Modifier.size(20.dp)) },
                                            onClick = { settingsPage = 2 }
                                        )
                                        DropdownMenuItem(
                                            text = {
                                                Text(
                                                    "CC  ·  বাংলা ক্যাপশন ${if (captionsOn) "(চালু)" else "(বন্ধ)"}",
                                                    fontSize = 14.sp
                                                )
                                            },
                                            leadingIcon = {
                                                Icon(
                                                    if (captionsOn) Icons.Default.ClosedCaption else Icons.Default.ClosedCaptionOff,
                                                    null,
                                                    tint = if (captionsOn) PlayerAccent else Color.Gray,
                                                    modifier = Modifier.size(20.dp)
                                                )
                                            },
                                            enabled = onToggleCaptions != null,
                                            onClick = {
                                                onToggleCaptions?.invoke()
                                                showSettingsMenu = false
                                                settingsPage = 0
                                            }
                                        )
                                    }
                                    // ---------------- Speed ----------------
                                    1 -> {
                                        DropdownMenuItem(
                                            text = { Text("‹  Speed", fontWeight = FontWeight.Bold, fontSize = 14.sp) },
                                            onClick = { settingsPage = 0 }
                                        )
                                        PlayerSpeedOptions.forEach { s ->
                                            val supported = s <= maxSupportedSpeed + 0.001f
                                            DropdownMenuItem(
                                                text = {
                                                    Text(
                                                        text = speedLabel(s) + if (!supported) "  (শুধু অফলাইন ভিডিওতে)" else "",
                                                        fontSize = 14.sp
                                                    )
                                                },
                                                leadingIcon = {
                                                    if (abs(playbackSpeed - s) < 0.001f) {
                                                        Icon(Icons.Default.Check, null, tint = PlayerAccent, modifier = Modifier.size(18.dp))
                                                    } else {
                                                        Spacer(Modifier.size(18.dp))
                                                    }
                                                },
                                                enabled = supported,
                                                onClick = {
                                                    onSpeedSelected(s)
                                                    showSettingsMenu = false
                                                    settingsPage = 0
                                                }
                                            )
                                        }
                                    }
                                    // ---------------- Quality (ভিডিওর সব কোয়ালিটি) ----------------
                                    else -> {
                                        DropdownMenuItem(
                                            text = { Text("‹  Quality", fontWeight = FontWeight.Bold, fontSize = 14.sp) },
                                            onClick = { settingsPage = 0 }
                                        )
                                        val opts =
                                            if (qualityOptions.any { it.id == "auto" }) qualityOptions
                                            else listOf(QualityOption("auto", "Auto")) + qualityOptions
                                        opts.forEach { q ->
                                            DropdownMenuItem(
                                                text = { Text(q.label, fontSize = 14.sp) },
                                                leadingIcon = {
                                                    if (q.id == selectedQuality) {
                                                        Icon(Icons.Default.Check, null, tint = PlayerAccent, modifier = Modifier.size(18.dp))
                                                    } else {
                                                        Spacer(Modifier.size(18.dp))
                                                    }
                                                },
                                                onClick = {
                                                    onQualitySelected(q.id)
                                                    showSettingsMenu = false
                                                    settingsPage = 0
                                                }
                                            )
                                        }
                                    }
                                }
                            }
                        }

                        // fullscreen / exit fullscreen (ডান কোণায়, YouTube এর মতো)
                        if (onToggleFullscreen != null) {
                            PlayerIconButton(
                                icon = if (isFullscreen) Icons.Default.FullscreenExit else Icons.Default.Fullscreen,
                                desc = if (isFullscreen) "Exit fullscreen" else "Fullscreen",
                                box = btn, iconSize = ico
                            ) { interactionTick++; onToggleFullscreen() }
                        }
                    }
                }
            }
        }
    }
}

// =============================================================================
//  Small building blocks
// =============================================================================

@Composable
private fun PlayerIconButton(
    icon: ImageVector,
    desc: String,
    tint: Color = Color.White,
    box: Dp = 42.dp,
    iconSize: Dp = 24.dp,
    onClick: () -> Unit
) {
    IconButton(onClick = onClick, modifier = Modifier.size(box)) {
        Icon(imageVector = icon, contentDescription = desc, tint = tint, modifier = Modifier.size(iconSize))
    }
}

/** টাইমলাইন টানার সময় দেখানো কালো পিল (টাইমস্ট্যাম্প / "Release to cancel") */
@Composable
private fun ScrubPill(text: String, modifier: Modifier = Modifier) {
    Box(
        modifier = modifier
            .background(Color.Black.copy(alpha = 0.78f), RoundedCornerShape(22.dp))
            .padding(horizontal = 16.dp, vertical = 8.dp)
    ) {
        Text(text, color = Color.White, fontSize = 15.sp, fontWeight = FontWeight.Medium)
    }
}

/** White rounded pill: [icon] label ........ ৯৫%   (reference: Screenshot_20261125-115732) */
@Composable
private fun GesturePill(indicator: GestureIndicator, modifier: Modifier = Modifier) {
    val isVolume = indicator.kind == GestureKind.VOLUME
    val label = if (isVolume) "শব্দ" else "উজ্জ্বলতা"
    val icon: ImageVector = when {
        !isVolume -> Icons.Default.BrightnessMedium
        indicator.value <= 0f -> Icons.AutoMirrored.Filled.VolumeOff
        else -> Icons.AutoMirrored.Filled.VolumeUp
    }
    Box(
        modifier = modifier
            .width(230.dp)
            .height(40.dp)
            .clip(RoundedCornerShape(20.dp))
            .background(Color(0xFFB8B8B8))
    ) {
        // filled portion
        Box(
            modifier = Modifier
                .fillMaxHeight()
                .fillMaxWidth(indicator.value.coerceIn(0.001f, 1f))
                .background(Color.White)
        )
        Row(
            modifier = Modifier.fillMaxSize().padding(horizontal = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(icon, null, tint = Color.Black, modifier = Modifier.size(22.dp))
                Spacer(Modifier.width(8.dp))
                Text(label, color = Color.Black, fontSize = 14.sp, fontWeight = FontWeight.Medium)
            }
            Text(bnPercent(indicator.value), color = Color.Black, fontSize = 15.sp, fontWeight = FontWeight.Bold)
        }
    }
}

/**
 * YouTube-স্টাইল টাইমলাইন: পাতলা লাল লাইন + লাল থাম্ব, পুরো প্রস্থ। (৩০dp touch area)
 *
 *   - press + release          => tap-to-seek
 *   - press + horizontal move  => drag-to-scrub
 *   - drag চলাকালীন আঙুল উপরে (≈৬৪dp) তুললে cancel-zone → ছাড়লে seek হয় না ("Release to cancel")
 * Forced LTR so the timeline never mirrors in RTL locales (video time is not RTL).
 */
@Composable
private fun PlayerSeekBar(
    fraction: Float,
    bufferedFraction: Float,
    enabled: Boolean,
    scrubbing: Boolean,
    onScrubStart: (Float) -> Unit,
    onScrubUpdate: (Float, Boolean) -> Unit,
    onScrubEnd: (Float) -> Unit,
    onScrubCancel: () -> Unit,
    modifier: Modifier = Modifier,
    touchHeight: Dp = 30.dp
) {
    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
        val density = LocalDensity.current
        var widthPx by remember { mutableIntStateOf(1) }
        val shown = fraction.coerceIn(0f, 1f)
        val trackHeight = if (scrubbing) 5.dp else 3.dp
        val thumbSize = if (scrubbing) 18.dp else 12.dp
        val thumbPx = with(density) { thumbSize.toPx() }

        Box(
            modifier = modifier
                .height(touchHeight)
                .onSizeChanged { widthPx = it.width.coerceAtLeast(1) }
                .pointerInput(enabled) {
                    if (!enabled) return@pointerInput
                    awaitEachGesture {
                        val down = awaitFirstDown(requireUnconsumed = false)
                        val cancelPx = 64.dp.toPx()
                        fun ratio(x: Float) = (x / size.width.coerceAtLeast(1)).coerceIn(0f, 1f)
                        var last = ratio(down.position.x)
                        var inCancel = false
                        onScrubStart(last)
                        down.consume()
                        var lost = false
                        while (true) {
                            val event = awaitPointerEvent()
                            val change = event.changes.firstOrNull { it.id == down.id }
                            if (change == null) { lost = true; break }
                            if (change.changedToUp()) { change.consume(); break }
                            last = ratio(change.position.x)
                            inCancel = change.position.y < -cancelPx
                            onScrubUpdate(last, inCancel)
                            change.consume()
                        }
                        if (lost || inCancel) onScrubCancel() else onScrubEnd(last)
                    }
                },
            contentAlignment = Alignment.CenterStart
        ) {
            // unplayed
            Box(
                Modifier.fillMaxWidth().height(trackHeight).clip(CircleShape)
                    .background(Color.White.copy(alpha = 0.30f))
            )
            // buffered
            Box(
                Modifier.fillMaxWidth(bufferedFraction.coerceIn(0f, 1f)).height(trackHeight).clip(CircleShape)
                    .background(Color.White.copy(alpha = 0.50f))
            )
            // played (YouTube red)
            Box(
                Modifier.fillMaxWidth(shown).height(trackHeight).clip(CircleShape)
                    .background(YtRed)
            )
            // thumb
            Box(
                Modifier
                    .offset { IntOffset((shown * widthPx - thumbPx / 2f).roundToInt(), 0) }
                    .size(thumbSize)
                    .background(YtRed, CircleShape)
            )
        }
    }
}


/** ২০ সেকেন্ড আগে/পরে আইকন: ঘূর্ণায়মান তীর + মাঝখানে "২০" (Material এ Replay20 নেই, তাই নিজে আঁকা) */
@Composable
private fun SeekIcon(forward: Boolean, seconds: Int, tint: Color, size: Dp) {
    Box(modifier = Modifier.size(size), contentAlignment = Alignment.Center) {
        Icon(
            imageVector = Icons.Default.Replay,
            contentDescription = if (forward) "Forward ${seconds}s" else "Back ${seconds}s",
            tint = tint,
            modifier = Modifier
                .size(size)
                .graphicsLayer(scaleX = if (forward) -1f else 1f)
        )
        Text(
            text = seconds.toString(),
            color = tint,
            fontSize = (size.value * 0.36f).sp,
            fontWeight = FontWeight.ExtraBold,
            modifier = Modifier.padding(top = (size.value * 0.06f).dp)
        )
    }
}

@Composable
private fun SeekIconButton(
    forward: Boolean,
    seconds: Int,
    tint: Color = Color.White,
    box: Dp = 42.dp,
    iconSize: Dp = 24.dp,
    onClick: () -> Unit
) {
    IconButton(onClick = onClick, modifier = Modifier.size(box)) {
        SeekIcon(forward = forward, seconds = seconds, tint = tint, size = iconSize)
    }
}
