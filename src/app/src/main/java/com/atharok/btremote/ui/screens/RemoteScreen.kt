package com.atharok.btremote.ui.screens

import android.bluetooth.BluetoothHidDevice
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.atharok.btremote.common.utils.REMOTE_INPUT_NONE
import com.atharok.btremote.domain.entities.DeviceHidConnectionState
import com.atharok.btremote.domain.entities.remoteInput.keyboard.KeyboardKey
import com.atharok.btremote.domain.entities.settings.RemoteSettings
import com.atharok.btremote.presentation.viewmodel.RemoteViewModel
import com.atharok.btremote.ui.components.OnLifecycleEvent
import com.atharok.btremote.ui.views.mouse.FullscreenMousePadLayout
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import org.koin.androidx.compose.koinViewModel

/**
 * Minimalist full screen Bluetooth HID trackpad.
 *
 * The trackpad occupies the whole available area; only a slim bottom icon bar
 * is kept for the original mouse buttons and the disconnect entry point.
 * HID registration, reports and the mouse send path are untouched here.
 */
@Composable
fun RemoteScreen(
    bluetoothDeviceHidConnectionState: DeviceHidConnectionState,
    closeApp: () -> Unit,
    navigateToSettings: () -> Unit,
    modifier: Modifier = Modifier,
    remoteViewModel: RemoteViewModel = koinViewModel()
) {
    val remoteSettings by remoteViewModel.remoteSettingsFlow
        .collectAsStateWithLifecycle(RemoteSettings())
    val isConnected = bluetoothDeviceHidConnectionState.state == BluetoothHidDevice.STATE_CONNECTED
    val scope = rememberCoroutineScope()

    BackHandler(enabled = true, onBack = closeApp)

    // Release every possibly pressed button when leaving the trackpad screen.
    DisposableEffect(Unit) {
        onDispose { remoteViewModel.releaseAllInputs() }
    }
    OnLifecycleEvent { _, event ->
        if (event == Lifecycle.Event.ON_STOP || event == Lifecycle.Event.ON_DESTROY) {
            remoteViewModel.releaseAllInputs()
        }
    }
    LaunchedEffect(isConnected) {
        if (!isConnected) remoteViewModel.releaseAllInputs()
    }

    // Business mapping only: reuse the existing keyboard input interface.
    // The existing 2-byte HID keyboard report is modifier mask + key code.
    val onDesktopSwitch: (Int) -> Unit = { direction ->
        val modifiers = (
            KeyboardKey.KEY_CTRL_LEFT.byte.toInt() or KeyboardKey.KEY_META_LEFT.byte.toInt()
            ).toByte()
        val key = if (direction > 0) {
            KeyboardKey.KEY_RIGHT_ARROW.byte
        } else {
            KeyboardKey.KEY_LEFT_ARROW.byte
        }
        remoteViewModel.sendKeyboardReport(byteArrayOf(modifiers, key))
        scope.launch {
            delay(80L)
            remoteViewModel.sendKeyboardReport(REMOTE_INPUT_NONE)
        }
    }
    val onReleaseShortcut: () -> Unit = {
        remoteViewModel.sendKeyboardReport(REMOTE_INPUT_NONE)
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(Color(0xFF121212))
    ) {
        // Remounting on connection change disposes the gesture scope and
        // guarantees no held button or stale gesture state survives a disconnect.
        key(isConnected) {
            FullscreenMousePadLayout(
                mouseSpeed = remoteSettings.mouseSpeed,
                scrollSpeed = remoteSettings.mouseScrollSpeed,
                shouldInvertMouseScrollingDirection = remoteSettings.shouldInvertMouseScrollingDirection,
                tapAndDragIntervalMs = remoteSettings.tapAndDragIntervalMs.toLong(),
                sendMouseInput = remoteViewModel.sendMouseReport,
                onDesktopSwitch = onDesktopSwitch,
                onReleaseShortcut = onReleaseShortcut,
                onDisconnect = { remoteViewModel.disconnectDevice() },
                isConnected = isConnected,
                modifier = Modifier.fillMaxSize()
            )
        }
    }
}
