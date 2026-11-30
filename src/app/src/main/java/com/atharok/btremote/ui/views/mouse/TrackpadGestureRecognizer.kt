package com.atharok.btremote.ui.views.mouse

import android.os.Handler
import android.os.Looper
import android.util.Log
import android.view.MotionEvent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.PointerEvent
import androidx.compose.ui.input.pointer.positionChange
import com.atharok.btremote.common.utils.TAP_DURATION_MAX
import com.atharok.btremote.domain.entities.remoteInput.MouseAction
import kotlin.math.abs
import kotlin.math.max

// Development trace switch. False in the shipped APK: Log calls are compiled
// out, so there is no per-move logging cost.
private const val DEBUG_TRACKPAD = false
private const val TRACE_TAG = "TrackpadGesture"

internal enum class SingleFingerState {
    IDLE,
    PRESSED,
    MOVING,
    /** First tap has sent LEFT DOWN and is holding it, waiting for the second touch. */
    TAP_DRAG_ARMED,
    /** Second touch arrived; LEFT is still held; waiting for move or lift. */
    TAP_DRAG_PENDING,
    /** Dragging with the LEFT button held from the first tap. */
    DRAGGING
}

private enum class MultiFingerMode { NONE, TWO, THREE }

/**
 * Gesture-only recognizer. It maps touch events onto the *existing* input
 * callbacks; no HID report, report id, descriptor, send flow or mouse math is
 * reimplemented here.
 *
 * Single finger tap-and-drag follows libinput's model: the first tap sends a
 * button DOWN and keeps it held. A second touch inside the configurable window
 * never sends another DOWN; movement continues the same press, and lifting
 * without movement completes a second click.
 */
internal class TrackpadGestureRecognizer(
    private val mouseSpeed: Float,
    private val scrollSpeed: Float,
    /** libinput-style tap-and-drag interval in ms (default 180, range 100..400). */
    private val tapAndDragIntervalMs: Long,
    private val touchSlop: Float,
    private val sendMouseAction: (MouseAction) -> Unit,
    private val sendMousePosition: (Float, Float) -> Unit,
    private val sendMouseScroll: (Float) -> Unit,
    /** +1 = Ctrl+Win+Right, -1 = Ctrl+Win+Left. Sent through the existing keyboard input interface. */
    private val onDesktopSwitch: (Int) -> Unit,
    private val onReleaseShortcut: () -> Unit
) {
    private val handler = Handler(Looper.getMainLooper())
    private var tapDragTimer: Runnable? = null
    private var pendingDragTimer: Runnable? = null

    // ---- Single finger ----
    private var singleState = SingleFingerState.IDLE
    private var activePointerId = -1
    // Compose PointerId (monotonic Long from MotionEventAdapter). It is NOT the
    // same as MotionEvent.getPointerId(); both are kept for different purposes.
    private var activeComposePointerId = -1L
    private var firstTapDownTime = 0L
    private var firstTapPosition = Offset.Zero
    private var firstTapMoved = false
    private var tapDragStartPosition = Offset.Zero
    /** Mirrors the real HID left button state; never reset without sending NONE. */
    private var leftPressed = false

    // ---- Multi finger ----
    private var multiMode = MultiFingerMode.NONE
    private var multiMaxPointers = 0
    private var multiStartTime = 0L
    private var multiStartPositions = mutableMapOf<Int, Offset>()
    private var multiDrift = 0f
    private var multiTapValid = true
    private var swipeStart = Offset.Zero
    private var swipeTriggered = false
    private var shortcutPressed = false
    private val activeIds = mutableSetOf<Int>()
    private var scrollAccumulator = 0f

    // ---- Event entry ----

    fun onPointerEvent(event: PointerEvent) {
        when (event.motionEvent?.actionMasked ?: MotionEvent.ACTION_MOVE) {
            MotionEvent.ACTION_DOWN -> onDown(event)
            MotionEvent.ACTION_POINTER_DOWN -> onPointerDown(event)
            MotionEvent.ACTION_UP -> onUp(event)
            MotionEvent.ACTION_POINTER_UP -> onPointerUp(event)
            MotionEvent.ACTION_MOVE -> onMove(event)
            MotionEvent.ACTION_CANCEL -> cleanup()
        }
    }

    /**
     * Release everything this recognizer may have pressed. Idempotent: a second
     * call only sends redundant release reports, never a new click.
     */
    fun cleanup() {
        // Cancel first, so a timer can never fire a late release after cleanup.
        cancelTimers()
        if (leftPressed) {
            trace("CLEANUP_RELEASE", singleState, action = "LEFT_UP")
            sendMouseAction(MouseAction.NONE)
        }
        releaseMulti()
        resetSingle()
        activeIds.clear()
        scrollAccumulator = 0f
    }

    private fun onDown(event: PointerEvent) {
        val id = event.pointerIdAt(0)
        val composeId = event.changes.getOrNull(0)?.id?.value ?: -1L
        // Keep tap positions in the same Compose coordinate space as positionChange().
        val position = event.changes.getOrNull(0)?.position ?: event.positionAt(0)

        // libinput tap-and-drag: the second touch of a tap must NOT run the
        // generic down initialization, otherwise the held LEFT button is lost.
        if (singleState == SingleFingerState.TAP_DRAG_ARMED && leftPressed) {
            cancelTimers()
            activeIds.add(id)
            multiMaxPointers = 1
            singleState = SingleFingerState.TAP_DRAG_PENDING
            activePointerId = id
            activeComposePointerId = composeId
            tapDragStartPosition = position
            armPendingDragTimeout()
            // No DOWN, no NONE, no move: the button from the first tap stays held.
            trace("SECOND_DOWN", singleState, id, composeId, 1, position, action = "KEEP_LEFT_HELD")
            return
        }

        // A new primary down while a previous gesture is still pending ends the old one.
        releaseMulti()
        if (leftPressed) {
            sendMouseAction(MouseAction.NONE)
        }
        resetSingle()
        activeIds.clear()
        activeIds.add(id)
        multiMaxPointers = 1

        singleState = SingleFingerState.PRESSED
        activePointerId = id
        activeComposePointerId = composeId
        firstTapDownTime = System.currentTimeMillis()
        firstTapPosition = position
        firstTapMoved = false
        trace("FIRST_DOWN", singleState, id, composeId, 1, position, action = "NONE")
    }

    private fun onPointerDown(event: PointerEvent) {
        val id = event.pointerIdAt(event.actionIndexValue)
        activeIds.add(id)
        multiMaxPointers = max(multiMaxPointers, event.activePointerCount)

        // Multi touch always aborts an in-flight single finger press/drag.
        if (leftPressed) {
            sendMouseAction(MouseAction.NONE)
        }
        resetSingle()

        if (multiMaxPointers == 2) {
            multiMode = MultiFingerMode.TWO
            multiStartTime = System.currentTimeMillis()
            multiDrift = 0f
            multiTapValid = true
            multiStartPositions = activeIds.associateWith { pointerId ->
                val index = event.findPointerIndexValue(pointerId)
                if (index >= 0) event.positionAt(index) else Offset.Zero
            }.toMutableMap()
        } else if (multiMaxPointers >= 3) {
            // Once three fingers are seen this round, it can never degrade to a
            // two finger right click, even if a finger lifts afterwards.
            multiMode = MultiFingerMode.THREE
            multiStartPositions.clear()
            swipeStart = averagePosition(event)
            swipeTriggered = false
        }
    }

    private fun onPointerUp(event: PointerEvent) {
        activeIds.remove(event.pointerIdAt(event.actionIndexValue))
        // multiMode is intentionally kept: three fingers stay three fingers.
    }

    private fun onUp(event: PointerEvent) {
        val id = event.pointerIdAt(event.actionIndexValue)
        activeIds.remove(id)

        if (singleState != SingleFingerState.IDLE && activePointerId == id) {
            when (singleState) {
                SingleFingerState.PRESSED -> {
                    val isTap = !firstTapMoved &&
                        System.currentTimeMillis() - firstTapDownTime <= TAP_DURATION_MAX
                    if (isTap) {
                        // libinput: a tap sends button DOWN and holds it. The click
                        // is registered on DOWN, so there is no perceived latency.
                        cancelTimers()
                        clearGestureGeometry()
                        sendMouseAction(MouseAction.MOUSE_CLICK_LEFT)
                        leftPressed = true
                        singleState = SingleFingerState.TAP_DRAG_ARMED
                        armFirstTapTimeout()
                        trace("FIRST_TAP_DOWN", singleState, id, action = "LEFT_DOWN_HELD")
                    } else {
                        resetSingle()
                        trace("FIRST_UP_MOVED", SingleFingerState.IDLE, id, action = "NO_CLICK")
                    }
                }
                SingleFingerState.MOVING -> {
                    resetSingle()
                    trace("MOVE_UP", SingleFingerState.IDLE, id, action = "NO_CLICK")
                }
                SingleFingerState.TAP_DRAG_PENDING -> {
                    // No effective move: complete the second click. The first
                    // DOWN is still held, so release it first, then send a full
                    // click; Windows sees two complete clicks (a double click).
                    cancelTimers()
                    sendMouseAction(MouseAction.NONE)
                    leftPressed = false
                    clearGestureGeometry()
                    sendMouseAction(MouseAction.MOUSE_CLICK_LEFT)
                    sendMouseAction(MouseAction.NONE)
                    leftPressed = false
                    trace("SECOND_UP_DOUBLE_CLICK", SingleFingerState.IDLE, id, action = "UP_DOWN_UP")
                }
                SingleFingerState.DRAGGING -> {
                    cancelTimers()
                    if (leftPressed) {
                        sendMouseAction(MouseAction.NONE)
                    }
                    resetSingle()
                    trace("DRAG_UP", SingleFingerState.IDLE, id, action = "LEFT_UP")
                }
                // Defensive: ARMED is entered only after the first finger is up.
                // If a late UP with the captured id arrives, keep the held button
                // intact and let the pending timeout complete the click.
                SingleFingerState.TAP_DRAG_ARMED -> {
                    trace("ARMED_LATE_UP", singleState, id, action = "KEEP_LEFT_HELD")
                }
                SingleFingerState.IDLE -> Unit
            }
            return
        }

        if (activeIds.isEmpty()) {
            if (multiMode == MultiFingerMode.TWO &&
                multiTapValid &&
                System.currentTimeMillis() - multiStartTime <= TAP_DURATION_MAX &&
                multiDrift <= touchSlop
            ) {
                sendMouseAction(MouseAction.MOUSE_CLICK_RIGHT)
                sendMouseAction(MouseAction.NONE)
            }
            releaseMulti()
        }
        multiMaxPointers = 0
    }

    private fun onMove(event: PointerEvent) {
        if (singleState != SingleFingerState.IDLE &&
            activePointerId >= 0 &&
            activeIds.isNotEmpty() &&
            activePointerId !in activeIds
        ) {
            // Pointer lost abnormally while a button may be held.
            cleanup()
            return
        }

        when {
            activeIds.size <= 1 && singleState != SingleFingerState.IDLE -> {
                // Must match the Compose PointerId captured on DOWN. Matching the
                // MotionEvent pointer id drops every ordinary MOVE after the first gesture.
                val change = event.changes.firstOrNull { it.id.value == activeComposePointerId }
                if (change != null) {
                    when (singleState) {
                        SingleFingerState.PRESSED, SingleFingerState.MOVING -> {
                            // Original doMove() calculation, on every MOVE, with
                            // no touchSlop gate and no extra timer.
                            val delta = change.positionChange()
                            sendMousePosition(delta.x * mouseSpeed, delta.y * mouseSpeed)
                            if (singleState == SingleFingerState.PRESSED &&
                                (change.position - firstTapPosition).getDistance() > touchSlop
                            ) {
                                firstTapMoved = true
                                singleState = SingleFingerState.MOVING
                            }
                            trace(
                                if (singleState == SingleFingerState.MOVING) "MOVE" else "MOVE_FIRST",
                                singleState, activePointerId, activeComposePointerId,
                                event.activePointerCount, change.position, delta, "SEND_POSITION"
                            )
                        }
                        SingleFingerState.TAP_DRAG_PENDING -> {
                            val delta = change.positionChange()
                            if ((change.position - tapDragStartPosition).getDistance() > touchSlop) {
                                cancelTimers()
                                singleState = SingleFingerState.DRAGGING
                                // No new LEFT DOWN: the first tap already holds it.
                                // Only the current delta is sent; the pre-threshold
                                // movement is intentionally discarded (no jump).
                                sendMousePosition(delta.x * mouseSpeed, delta.y * mouseSpeed)
                                trace("DRAG_START", singleState, activePointerId, activeComposePointerId,
                                    event.activePointerCount, change.position, delta,
                                    "SEND_CURRENT_DELTA_ONLY")
                            } else {
                                trace("TAP_DRAG_SUBSLOP", singleState, activePointerId,
                                    activeComposePointerId, event.activePointerCount,
                                    change.position, delta, "DISCARD_SUBSLOP_DELTA")
                            }
                        }
                        SingleFingerState.DRAGGING -> {
                            val delta = change.positionChange()
                            sendMousePosition(delta.x * mouseSpeed, delta.y * mouseSpeed)
                            trace("DRAG_MOVE", singleState, activePointerId, activeComposePointerId,
                                event.activePointerCount, change.position, delta, "SEND_POSITION")
                        }
                        SingleFingerState.IDLE, SingleFingerState.TAP_DRAG_ARMED -> Unit
                    }
                }
            }

            multiMode == MultiFingerMode.TWO -> {
                // Keep the original doWheel() calculation unchanged.
                if (event.changes.size == 2) {
                    val avgDeltaY = event.changes.map { it.positionChange().y }.average().toFloat()
                    if (avgDeltaY != 0f) {
                        scrollAccumulator += avgDeltaY
                        val steps = (scrollAccumulator / 20f).toInt()
                        if (steps != 0) {
                            sendMouseScroll(steps * scrollSpeed)
                            sendMouseScroll(0f)
                            scrollAccumulator -= steps * 20f
                        }
                    }
                }
                for (pointerId in activeIds) {
                    val start = multiStartPositions[pointerId] ?: continue
                    val index = event.findPointerIndexValue(pointerId)
                    if (index < 0) continue
                    multiDrift = max(multiDrift, (event.positionAt(index) - start).getDistance())
                }
                if (multiDrift > touchSlop) multiTapValid = false
            }

            multiMode == MultiFingerMode.THREE -> {
                val current = averagePosition(event)
                val dx = current.x - swipeStart.x
                val dy = current.y - swipeStart.y
                val threshold = max(touchSlop * 4f, 60f)
                if (!swipeTriggered && abs(dx) > threshold && abs(dx) > abs(dy) * 1.5f) {
                    // Swipe left -> next desktop (Right); swipe right -> previous desktop (Left).
                    onDesktopSwitch(if (dx < 0f) 1 else -1)
                    swipeTriggered = true
                    shortcutPressed = true
                }
            }
        }
    }

    // ---- Helpers ----

    /** First tap only: no second touch in window => complete the single click. */
    private fun armFirstTapTimeout() {
        cancelTimers()
        val runnable = Runnable {
            tapDragTimer = null
            if (singleState == SingleFingerState.TAP_DRAG_ARMED && leftPressed) {
                sendMouseAction(MouseAction.NONE)
                leftPressed = false
                clearGestureGeometry()
                trace("TAP_TIMEOUT_SINGLE_CLICK", SingleFingerState.IDLE, action = "LEFT_UP")
            }
        }
        tapDragTimer = runnable
        handler.postDelayed(runnable, tapAndDragIntervalMs)
    }

    /** Second touch held longer than the window without move => drag, no new DOWN. */
    private fun armPendingDragTimeout() {
        cancelTimers()
        val runnable = Runnable {
            pendingDragTimer = null
            if (singleState == SingleFingerState.TAP_DRAG_PENDING && leftPressed) {
                singleState = SingleFingerState.DRAGGING
                trace("PENDING_DRAG_TIMEOUT", singleState, action = "KEEP_LEFT_HELD")
            }
        }
        pendingDragTimer = runnable
        handler.postDelayed(runnable, tapAndDragIntervalMs)
    }

    private fun cancelTimers() {
        tapDragTimer?.let { handler.removeCallbacks(it) }
        tapDragTimer = null
        pendingDragTimer?.let { handler.removeCallbacks(it) }
        pendingDragTimer = null
    }

    /** Clears geometry and state only; never touches the real button state. */
    private fun clearGestureGeometry() {
        singleState = SingleFingerState.IDLE
        activePointerId = -1
        activeComposePointerId = -1L
        firstTapDownTime = 0L
        firstTapPosition = Offset.Zero
        firstTapMoved = false
        tapDragStartPosition = Offset.Zero
    }

    /** Full single-finger reset; caller must have released a held button first. */
    private fun resetSingle() {
        cancelTimers()
        clearGestureGeometry()
        leftPressed = false
    }

    private fun releaseMulti() {
        if (shortcutPressed) {
            onReleaseShortcut()
            shortcutPressed = false
        }
        multiMode = MultiFingerMode.NONE
        multiMaxPointers = 0
        multiStartTime = 0L
        multiStartPositions.clear()
        multiDrift = 0f
        multiTapValid = true
        swipeTriggered = false
        scrollAccumulator = 0f
    }

    private fun averagePosition(event: PointerEvent): Offset {
        if (activeIds.isEmpty()) return Offset.Zero
        var x = 0f
        var y = 0f
        var count = 0
        for (pointerId in activeIds) {
            val index = event.findPointerIndexValue(pointerId)
            if (index < 0) continue
            val position = event.positionAt(index)
            x += position.x
            y += position.y
            count++
        }
        if (count == 0) return Offset.Zero
        return Offset(x / count, y / count)
    }

    private fun trace(
        phase: String,
        state: SingleFingerState,
        pointerId: Int = -1,
        composeId: Long = -1L,
        pointerCount: Int = 0,
        position: Offset = Offset.Zero,
        delta: Offset = Offset.Zero,
        action: String = ""
    ) {
        if (!DEBUG_TRACKPAD) return
        Log.d(TRACE_TAG, "$phase state=$state pid=$pointerId cid=$composeId n=$pointerCount pos=$position delta=$delta action=$action")
    }
}

/** MotionEvent based pointer id/index access, as required for multi touch correctness. */
private fun PointerEvent.pointerIdAt(index: Int): Int =
    motionEvent?.getPointerId(index) ?: changes.getOrNull(index)?.id?.value?.toInt() ?: -1

private fun PointerEvent.positionAt(index: Int): Offset =
    motionEvent?.let { Offset(it.getX(index), it.getY(index)) }
        ?: changes.getOrNull(index)?.position ?: Offset.Zero

private fun PointerEvent.findPointerIndexValue(pointerId: Int): Int {
    val fromMotionEvent = motionEvent?.findPointerIndex(pointerId) ?: -1
    if (fromMotionEvent >= 0) return fromMotionEvent
    return changes.indexOfFirst { it.id.value.toInt() == pointerId }
}

private val PointerEvent.actionIndexValue: Int
    get() = motionEvent?.actionIndex ?: 0

private val PointerEvent.activePointerCount: Int
    get() = motionEvent?.pointerCount ?: changes.count { it.pressed }
