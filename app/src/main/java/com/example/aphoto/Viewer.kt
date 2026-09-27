package com.example.aphoto

import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.unit.IntSize
import coil.compose.AsyncImage
import java.io.File

private const val MAX_ZOOM = 6f
private const val DOUBLE_TAP_ZOOM = 2.5f
private const val ZOOMED = 1.01f

/**
 * Who gets the drag: this photo, or the pager underneath it?
 *
 * `detectTransformGestures` consumes a single-finger drag as soon as it passes touch slop, which
 * starves the pager — that is why a fitted photo could not be swiped away at all. The rule instead:
 * a photo that is already enlarged owns the drag (it pans), a pinch is ours however it started, and
 * a plain drag on a fitted photo is consumed by nobody, so the pager scrolls. Kept Android-free so
 * the rule itself is unit-tested on this box.
 */
internal object Gesture {

    fun ownsDrag(scale: Float, pointersDown: Int, alreadyOwned: Boolean): Boolean =
        alreadyOwned || pointersDown > 1 || scale > ZOOMED
}

/**
 * One photo: fit to the screen, pinch to zoom, drag to move, tap to toggle the small control row.
 * `onZoomChange` reports whether this photo is currently enlarged, so the pager can take the drag
 * back the moment the photo is fitted again.
 */
@Composable
fun ZoomablePhoto(
    model: File,
    onTap: () -> Unit,
    onZoomChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
) {
    var scale by remember { mutableStateOf(1f) }
    var offset by remember { mutableStateOf(Offset.Zero) }
    var bounds by remember { mutableStateOf(IntSize.Zero) }

    LaunchedEffect(scale) { onZoomChange(scale > ZOOMED) }

    Box(
        modifier
            .fillMaxSize()
            .onSizeChanged { bounds = it }
            // Taps first: the tap detector does not consume drags, so the handler below still gets
            // them, while a tap is never stolen by the pan/zoom handler.
            .pointerInput(Unit) {
                detectTapGestures(
                    onTap = { onTap() },
                    onDoubleTap = {
                        if (scale > ZOOMED) {
                            scale = 1f
                            offset = Offset.Zero
                        } else {
                            scale = DOUBLE_TAP_ZOOM
                            offset = Offset.Zero
                        }
                    }
                )
            }
            .pointerInput(Unit) {
                awaitEachGesture {
                    awaitFirstDown(requireUnconsumed = false)
                    var owned = false
                    while (true) {
                        val event = awaitPointerEvent()
                        val pointers = event.changes.count { it.pressed }
                        if (pointers == 0) break
                        if (!owned) owned = Gesture.ownsDrag(scale, pointers, alreadyOwned = false)
                        if (!owned) continue // consume nothing: the swipe belongs to the pager
                        val next = (scale * event.calculateZoom()).coerceIn(1f, MAX_ZOOM)
                        if (next <= ZOOMED) {
                            scale = 1f
                            offset = Offset.Zero
                        } else {
                            scale = next
                            offset = clamp(offset + event.calculatePan(), next, bounds)
                        }
                        event.changes.forEach { change ->
                            if (change.position != change.previousPosition) change.consume()
                        }
                    }
                }
            }
    ) {
        AsyncImage(
            model = model,
            contentDescription = null,
            contentScale = ContentScale.Fit,
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer(
                    scaleX = scale,
                    scaleY = scale,
                    translationX = offset.x,
                    translationY = offset.y
                )
        )
    }
}

private fun clamp(offset: Offset, scale: Float, bounds: IntSize): Offset {
    val maxX = (scale - 1f) * bounds.width / 2f
    val maxY = (scale - 1f) * bounds.height / 2f
    return Offset(offset.x.coerceIn(-maxX, maxX), offset.y.coerceIn(-maxY, maxY))
}
