package com.atharok.btremote.ui.views.mouse

import android.view.ViewConfiguration
import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import com.atharok.btremote.domain.entities.remoteInput.MouseAction

@Composable
fun MousePad(
    mouseSpeed: Float,
    scrollSpeed: Float,
    sendMouseAction: (input: MouseAction) -> Unit,
    sendMousePosition: (Float, Float) -> Unit,
    sendMouseScroll: (Float) -> Unit,
    tapAndDragIntervalMs: Long = 180L,
    onDesktopSwitch: (Int) -> Unit = {},
    onReleaseShortcut: () -> Unit = {},
    shape: Shape = RectangleShape,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val viewConfiguration = remember(context) { ViewConfiguration.get(context) }
    val touchSlop = remember(viewConfiguration) { viewConfiguration.scaledTouchSlop.toFloat() }

    // Keep callbacks fresh without recreating the stateful recognizer on recomposition.
    val latestSendAction by rememberUpdatedState(sendMouseAction)
    val latestSendPosition by rememberUpdatedState(sendMousePosition)
    val latestSendScroll by rememberUpdatedState(sendMouseScroll)
    val latestDesktopSwitch by rememberUpdatedState(onDesktopSwitch)
    val latestReleaseShortcut by rememberUpdatedState(onReleaseShortcut)

    val recognizer = remember(
        mouseSpeed, scrollSpeed, tapAndDragIntervalMs, touchSlop
    ) {
        TrackpadGestureRecognizer(
            mouseSpeed = mouseSpeed,
            scrollSpeed = scrollSpeed,
            tapAndDragIntervalMs = tapAndDragIntervalMs,
            touchSlop = touchSlop,
            sendMouseAction = { latestSendAction(it) },
            sendMousePosition = { x, y -> latestSendPosition(x, y) },
            sendMouseScroll = { wheel -> latestSendScroll(wheel) },
            onDesktopSwitch = { direction -> latestDesktopSwitch(direction) },
            onReleaseShortcut = { latestReleaseShortcut() }
        )
    }

    // View destruction / recomposition away from the pad must release held buttons.
    DisposableEffect(recognizer) {
        onDispose { recognizer.cleanup() }
    }

    Box(
        modifier = modifier.pointerInput(Unit) {
            try {
                // One long-lived event scope: gesture state survives across
                // consecutive taps/presses without recreating the recognizer.
                awaitPointerEventScope {
                    while (true) {
                        val event = awaitPointerEvent()
                        recognizer.onPointerEvent(event)
                        event.changes.forEach { it.consume() }
                    }
                }
            } finally {
                // Coroutine cancellation / Activity destruction.
                recognizer.cleanup()
            }
        }
    )
}
