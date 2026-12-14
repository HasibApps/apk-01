package com.example.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Fullscreen
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.changedToUp
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay

/**
 * ফ্লোটিং মিনি-প্লেয়ারের ওভারলে (YouTube-স্টাইল)।
 *
 *  - ট্যাপ            → কন্ট্রোল ওভারলে দেখায়/লুকায় (৩ সেকেন্ড পর নিজে লুকায়)
 *  - টেনে সরানো (drag) → [onDrag] দিয়ে উইন্ডো সরে; ছাড়লে [onDragEnd] (edge snapping)
 *  - ▶/⏸ বাটন       → [onPlayPause]
 *  - ✕ বাটন          → [onClose]   (প্লেব্যাক বন্ধ + প্লেয়ার রিলিজ)
 *  - ⛶ বাটন          → [onExpand]  (আবার ফুল প্লেয়ারে ফেরা)
 *
 * ট্যাপ ও ড্র্যাগ একই gesture হ্যান্ডলারে আলাদা করা হয়েছে: আঙুল touchSlop এর বেশি নড়লে ড্র্যাগ,
 * না নড়লে ট্যাপ — তাই টানার সময় ভুল করে কন্ট্রোল টগল হয় না।
 */
@Composable
fun MiniPlayerOverlay(
    isPlaying: Boolean,
    isBuffering: Boolean,
    positionMs: Long,
    durationMs: Long,
    onPlayPause: () -> Unit,
    onClose: () -> Unit,
    onExpand: () -> Unit,
    onDrag: (dx: Float, dy: Float) -> Unit,
    onDragEnd: () -> Unit,
    modifier: Modifier = Modifier
) {
    var controlsVisible by remember { mutableStateOf(false) }
    var tick by remember { mutableIntStateOf(0) }
    val currentOnDrag by rememberUpdatedState(onDrag)
    val currentOnDragEnd by rememberUpdatedState(onDragEnd)

    // কন্ট্রোল ওভারলে ৩ সেকেন্ড পর অটো-হাইড (পজ থাকলে লুকায় না)
    LaunchedEffect(controlsVisible, tick, isPlaying) {
        if (controlsVisible && isPlaying) {
            delay(3000)
            controlsVisible = false
        }
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .pointerInput(Unit) {
                val slop = viewConfiguration.touchSlop
                awaitEachGesture {
                    // বাটন (child) ডাউন consume করলে এই হ্যান্ডলার চলবে না
                    val down = awaitFirstDown(requireUnconsumed = true)
                    var dragging = false
                    var moved = Offset.Zero
                    while (true) {
                        val event = awaitPointerEvent()
                        val change = event.changes.firstOrNull { it.id == down.id } ?: break
                        if (change.changedToUp()) {
                            if (dragging) {
                                currentOnDragEnd()
                            } else {
                                controlsVisible = !controlsVisible
                                tick++
                            }
                            change.consume()
                            break
                        }
                        val delta = change.positionChange()
                        if (!dragging) {
                            moved += delta
                            if (moved.getDistance() > slop) dragging = true
                        }
                        if (dragging) {
                            currentOnDrag(delta.x, delta.y)
                            change.consume()
                        }
                    }
                }
            }
    ) {
        if (isBuffering) {
            CircularProgressIndicator(
                color = Color.White,
                strokeWidth = 2.dp,
                modifier = Modifier.align(Alignment.Center).size(24.dp)
            )
        }

        AnimatedVisibility(
            visible = controlsVisible,
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier.fillMaxSize()
        ) {
            Box(modifier = Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.45f))) {
                // expand (বামে উপরে)
                MiniButton(
                    onClick = { tick++; onExpand() },
                    modifier = Modifier.align(Alignment.TopStart).padding(4.dp)
                ) {
                    Icon(Icons.Default.Fullscreen, "Expand", tint = Color.White, modifier = Modifier.size(18.dp))
                }
                // close (ডানে উপরে)
                MiniButton(
                    onClick = { tick++; onClose() },
                    modifier = Modifier.align(Alignment.TopEnd).padding(4.dp)
                ) {
                    Icon(Icons.Default.Close, "Close", tint = Color.White, modifier = Modifier.size(18.dp))
                }
                // play / pause (মাঝখানে)
                MiniButton(
                    onClick = { tick++; onPlayPause() },
                    size = 40.dp,
                    modifier = Modifier.align(Alignment.Center)
                ) {
                    Icon(
                        imageVector = if (isPlaying) Icons.Default.Pause else Icons.Default.PlayArrow,
                        contentDescription = if (isPlaying) "Pause" else "Play",
                        tint = Color.White,
                        modifier = Modifier.size(26.dp)
                    )
                }
            }
        }

        // নিচে পাতলা প্রোগ্রেস লাইন (সবসময় দেখা যায়)
        val frac = if (durationMs > 0L) (positionMs.toFloat() / durationMs).coerceIn(0f, 1f) else 0f
        Box(
            modifier = Modifier
                .align(Alignment.BottomStart)
                .fillMaxWidth()
                .height(2.5.dp)
                .background(Color.White.copy(alpha = 0.3f))
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth(frac)
                    .height(2.5.dp)
                    .background(Color(0xFFFF0000))
            )
        }
    }
}

@Composable
private fun MiniButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    size: androidx.compose.ui.unit.Dp = 28.dp,
    content: @Composable () -> Unit
) {
    Box(
        modifier = modifier
            .size(size)
            .clip(CircleShape)
            .background(Color.Black.copy(alpha = 0.35f))
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center
    ) { content() }
}
