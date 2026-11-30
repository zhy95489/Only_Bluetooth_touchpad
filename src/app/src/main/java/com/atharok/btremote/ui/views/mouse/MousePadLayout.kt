package com.atharok.btremote.ui.views.mouse

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.absolutePadding
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.AbsoluteRoundedCornerShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.dimensionResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.atharok.btremote.R
import com.atharok.btremote.common.utils.AppIcons
import com.atharok.btremote.common.utils.Ref
import com.atharok.btremote.domain.entities.remoteInput.MouseAction
import com.atharok.btremote.ui.components.customButtons.EmptySurfaceButton
import com.atharok.btremote.ui.components.customButtons.IconHoldButton
import com.atharok.btremote.ui.components.customButtons.SurfaceButton

private val TrackpadPageBackground = Color(0xFF121212)
private val TrackpadSurface = Color(0xFF202020)
private val TrackpadBarBackground = Color(0xFF181818)
private val TrackpadIconTint = Color(0xFFE0E0E0)

/**
 * Full screen trackpad layout used by the minimalist touchpad UI.
 * Reuses the original mouse action state propagation; only the bottom icon
 * bar and the system inset handling are new.
 */
@Composable
fun FullscreenMousePadLayout(
    mouseSpeed: Float,
    scrollSpeed: Float,
    shouldInvertMouseScrollingDirection: Boolean,
    tapAndDragIntervalMs: Long,
    sendMouseInput: (MouseAction, Float, Float, Float) -> Unit,
    onDesktopSwitch: (Int) -> Unit,
    onReleaseShortcut: () -> Unit,
    onDisconnect: () -> Unit,
    isConnected: Boolean,
    modifier: Modifier = Modifier
) {
    val mouseAction: Ref<MouseAction> = remember { Ref(MouseAction.NONE) }
    val sendAction: (MouseAction) -> Unit = {
        mouseAction.value = it
        sendMouseInput(mouseAction.value, 0f, 0f, 0f)
    }

    Column(
        modifier = modifier
            .background(TrackpadPageBackground)
            .windowInsetsPadding(WindowInsets.statusBars)
    ) {
        MousePad(
            mouseSpeed = mouseSpeed,
            scrollSpeed = scrollSpeed,
            tapAndDragIntervalMs = tapAndDragIntervalMs,
            sendMouseAction = sendAction,
            sendMousePosition = { x: Float, y: Float ->
                sendMouseInput(mouseAction.value, x, y, 0f)
            },
            sendMouseScroll = { wheel: Float ->
                val mouseWheel = wheel * if (shouldInvertMouseScrollingDirection) -1f else 1f
                sendMouseInput(mouseAction.value, 0f, 0f, mouseWheel)
            },
            onDesktopSwitch = onDesktopSwitch,
            onReleaseShortcut = onReleaseShortcut,
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f)
                .background(TrackpadSurface)
        )

        CompactMouseButtonBar(
            sendMouseAction = sendAction,
            onDisconnect = onDisconnect,
            isConnected = isConnected,
            modifier = Modifier
                .fillMaxWidth()
                .windowInsetsPadding(WindowInsets.navigationBars)
        )
    }
}

@Composable
private fun CompactMouseButtonBar(
    sendMouseAction: (MouseAction) -> Unit,
    onDisconnect: () -> Unit,
    isConnected: Boolean,
    modifier: Modifier = Modifier
) {
    Row(
        modifier = modifier
            .background(TrackpadBarBackground)
            .padding(horizontal = 8.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        CompactMouseButton(
            image = AppIcons.Left,
            label = stringResource(id = R.string.mouse_click_left),
            onDown = { sendMouseAction(MouseAction.MOUSE_CLICK_LEFT) },
            onUp = { sendMouseAction(MouseAction.NONE) },
            modifier = Modifier.weight(1f)
        )
        CompactMouseButton(
            image = AppIcons.Round,
            label = stringResource(id = R.string.mouse_click_middle),
            onDown = { sendMouseAction(MouseAction.MOUSE_CLICK_MIDDLE) },
            onUp = { sendMouseAction(MouseAction.NONE) },
            modifier = Modifier.weight(1f)
        )
        CompactMouseButton(
            image = AppIcons.Right,
            label = stringResource(id = R.string.mouse_click_right),
            onDown = { sendMouseAction(MouseAction.MOUSE_CLICK_RIGHT) },
            onUp = { sendMouseAction(MouseAction.NONE) },
            modifier = Modifier.weight(1f)
        )
        IconButton(
            onClick = onDisconnect,
            modifier = Modifier.size(44.dp)
        ) {
            Icon(
                imageVector = AppIcons.Disconnect,
                contentDescription = stringResource(id = R.string.disconnect),
                tint = if (isConnected) TrackpadIconTint else Color(0xFF707070),
                modifier = Modifier.size(20.dp)
            )
        }
    }
}

@Composable
private fun CompactMouseButton(
    image: ImageVector,
    label: String,
    onDown: () -> Unit,
    onUp: () -> Unit,
    modifier: Modifier = Modifier
) {
    SurfaceButton(
        touchDown = onDown,
        touchUp = onUp,
        modifier = modifier.height(44.dp),
        shape = RoundedCornerShape(8.dp),
        elevation = 0.dp,
        shadowElevation = 0.dp
    ) {
        Icon(
            imageVector = image,
            contentDescription = label,
            tint = TrackpadIconTint,
            modifier = Modifier.size(20.dp)
        )
    }
}

@Composable
fun MousePadLayout(
    mouseSpeed: Float,
    scrollSpeed: Float,
    shouldInvertMouseScrollingDirection: Boolean,
    useGyroscope: Boolean,
    sendMouseInput: (MouseAction, Float, Float, Float) -> Unit,
    modifier: Modifier = Modifier
) {
    val mouseAction: Ref<MouseAction> = remember { Ref(MouseAction.NONE) }

    if(useGyroscope) {
        MouseGyroscope(
            mouseSpeed = mouseSpeed,
            onMousePositionChange = { x: Float, y: Float ->
                sendMouseInput(mouseAction.value, x, y, 0f)
            }
        )
    }

    Column(modifier) {
        Row(
            modifier = Modifier
                .weight(0.8f)
                .padding(bottom = dimensionResource(id = R.dimen.padding_min))
        ) {
            MousePad(
                mouseSpeed = mouseSpeed,
                scrollSpeed = scrollSpeed,
                sendMouseAction = {
                    mouseAction.value = it
                    sendMouseInput(mouseAction.value, 0f, 0f, 0f)
                },
                sendMousePosition = { x: Float, y: Float ->
                    sendMouseInput(mouseAction.value, x, y, 0f)
                },
                sendMouseScroll = { wheel: Float ->
                    val mouseWheel = wheel * if(shouldInvertMouseScrollingDirection) -1f else 1f
                    sendMouseInput(mouseAction.value, 0f, 0f, mouseWheel)
                },
                shape = RoundedCornerShape(
                    topStart = dimensionResource(id = R.dimen.card_corner_radius),
                    topEnd = 0.dp,
                    bottomEnd = 0.dp,
                    bottomStart = 0.dp
                ),
                modifier = Modifier
                    .weight(0.85f)
                    .padding(end = dimensionResource(id = R.dimen.padding_min))
            )

            ScrollMouseButtonsLayout(
                scrollSpeed = scrollSpeed,
                sendMouseScroll = {
                    sendMouseInput(mouseAction.value, 0f, 0f, it)
                },
                modifier = Modifier
                    .weight(0.15f)
                    .padding(start = dimensionResource(id = R.dimen.padding_min))
            )
        }

        MouseButtonsLayout(
            sendMouseAction = {
                mouseAction.value = it
                sendMouseInput(mouseAction.value, 0f, 0f, 0f)
            },
            modifier = Modifier
                .fillMaxWidth()
                .weight(0.2f)
                .padding(top = dimensionResource(id = R.dimen.padding_min))
        )
    }
}

// ---- Mouse buttons ----

@Composable
private fun MouseButtonsLayout(
    sendMouseAction: (MouseAction) -> Unit,
    modifier: Modifier = Modifier
) {
    Row(modifier = modifier, horizontalArrangement = Arrangement.Absolute.Left) {

        // Start
        EmptySurfaceButton(
            touchDown = { sendMouseAction(MouseAction.MOUSE_CLICK_LEFT) },
            touchUp = { sendMouseAction(MouseAction.NONE) },
            modifier = Modifier
                .weight(0.38f)
                .fillMaxHeight()
                .absolutePadding(right = dimensionResource(id = R.dimen.padding_min)),
            shape = AbsoluteRoundedCornerShape(
                topLeft = 0.dp,
                topRight = 0.dp,
                bottomRight = 0.dp,
                bottomLeft = dimensionResource(id = R.dimen.card_corner_radius)
            )
        )

        // Center
        EmptySurfaceButton(
            touchDown = { sendMouseAction(MouseAction.MOUSE_CLICK_MIDDLE) },
            touchUp = { sendMouseAction(MouseAction.NONE) },
            modifier = Modifier
                .weight(0.24f)
                .fillMaxHeight()
                .padding(
                    horizontal = dimensionResource(id = R.dimen.padding_min)
                ),
            shape = RectangleShape
        )

        // End
        EmptySurfaceButton(
            touchDown = { sendMouseAction(MouseAction.MOUSE_CLICK_RIGHT) },
            touchUp = { sendMouseAction(MouseAction.NONE) },
            modifier = Modifier
                .weight(0.38f)
                .fillMaxHeight()
                .absolutePadding(left = dimensionResource(id = R.dimen.padding_min)),
            shape = AbsoluteRoundedCornerShape(
                topLeft = 0.dp,
                topRight = 0.dp,
                bottomRight = dimensionResource(id = R.dimen.card_corner_radius),
                bottomLeft = 0.dp
            )
        )
    }
}

// ---- Scroll Up/Down buttons ----

@Composable
private fun ScrollMouseButtonsLayout(
    scrollSpeed: Float,
    sendMouseScroll: (Float) -> Unit,
    modifier: Modifier = Modifier
) {
    Column(modifier = modifier) {
        IconHoldButton(
            image = AppIcons.MouseScrollUp,
            contentDescription = stringResource(id = R.string.mouse_wheel_up),
            onHold = {
                sendMouseScroll(1f)
            },
            onRelease = {
                sendMouseScroll(0f)
            },
            modifier = Modifier
                .fillMaxWidth()
                .weight(0.5f)
                .padding(bottom = dimensionResource(id = R.dimen.padding_min)),
            durationBetweenRepeatsInMillis = getScrollDurationBetweenRepeats(scrollSpeed),
            shape = RoundedCornerShape(topEnd = dimensionResource(id = R.dimen.card_corner_radius))
        )

        IconHoldButton(
            image = AppIcons.MouseScrollDown,
            contentDescription = stringResource(id = R.string.mouse_wheel_down),
            onHold = {
                sendMouseScroll(-1f)
            },
            onRelease = {
                sendMouseScroll(0f)
            },
            modifier = Modifier
                .fillMaxWidth()
                .weight(0.5f)
                .padding(top = dimensionResource(id = R.dimen.padding_min)),
            durationBetweenRepeatsInMillis = getScrollDurationBetweenRepeats(scrollSpeed),
            shape = RectangleShape
        )
    }
}

private fun getScrollDurationBetweenRepeats(speed: Float): Long = speed.takeIf { it > 0f }?.let { (100f / it).toLong().coerceIn(16L, 200L) } ?: 100L