// A drag read in raw screen coordinates, for controls that move with the finger (the Pill, sheets, handles).
package com.jlees.miweather.ui.common

import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChangeIgnoreConsumed
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.runtime.getValue
import kotlin.math.abs

/**
 * PanResponder-like gesture: claims after [slop] dp of movement in any direction (Initial pass so it wins over
 * the text field), reports cumulative dx/dy in dp and release velocity in dp/ms.
 */
@androidx.compose.runtime.Composable
fun Modifier.panGesture(
    enabled: Boolean,
    slopDp: Float? = null,
    claimImmediately: Boolean = false,
    onStart: () -> Unit = {},
    onMove: (Float, Float) -> Unit,
    onRelease: (Float, Float, Float, Float) -> Unit,
    onTap: (() -> Unit)? = null,
): Modifier {
    // the newest callbacks on every touch: the gesture's coroutine outlives recompositions, and closures from its first
    // touch went stale (the home Pill's swipe kept the screen's size from before a rotation; found 2026-12-05)
    val start by rememberUpdatedState(onStart); val move by rememberUpdatedState(onMove)
    val release by rememberUpdatedState(onRelease); val tap by rememberUpdatedState(onTap)
    return if (!enabled) this else pointerInput(enabled, claimImmediately) {
    val dens = density
    awaitEachGesture {
        val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
        val tracker = VelocityTracker()
        // Track the finger in raw screen coordinates. The dragged element (pill, sheet header,
        // logo) moves under the finger, so local positions/deltas would feed its own movement back into the
        // gesture: it lags at half speed and oscillates (jitter).
        val first = currentEvent.motionEvent
        val origin = if (first != null) Offset(first.rawX, first.rawY) else null
        var total = Offset.Zero
        tracker.addPosition(down.uptimeMillis, total)
        var claimed = claimImmediately
        var released = false
        if (claimed) { down.consume(); start() }
        try {
            while (true) {
                val e = awaitPointerEvent(PointerEventPass.Initial)
                val c = e.changes.firstOrNull { it.id == down.id } ?: break
                val me = e.motionEvent
                total = if (me != null && origin != null) Offset(me.rawX, me.rawY) - origin else total + c.positionChangeIgnoreConsumed()
                tracker.addPosition(c.uptimeMillis, total)
                if (!c.pressed) {
                    if (claimed) {
                        c.consume()
                        val v = tracker.calculateVelocity()
                        released = true
                        release(total.x / dens, total.y / dens, v.x / dens / 1000f, v.y / dens / 1000f)
                    } else tap?.invoke()
                    break
                }
                val slop = slopDp?.let { it * dens } ?: viewConfiguration.touchSlop
                if (!claimed && (abs(total.x) > slop || abs(total.y) > slop)) { claimed = true; start() }
                if (claimed) { c.consume(); move(total.x / dens, total.y / dens) }
            }
        } finally {
            // Interrupted (pointer lost, node removed/restarted, multi-touch): always settle so nothing is left half-way.
            if (claimed && !released) release(total.x / dens, total.y / dens, 0f, 0f)
        }
    }
}
}

/**
 * Holding the Pill still (anywhere on it, its buttons too) calls [onLongPress] once the long-press time passes; moving
 * first leaves the touch to the Pill's swipes. Seen before the buttons see the touch, and the rest of a long press is
 * kept from them, so the button under the thumb doesn't click as well. (Copied from mi-browser's SwitcherSwipes.)
 */
@androidx.compose.runtime.Composable
fun Modifier.pillLongPress(enabled: Boolean, onLongPress: () -> Unit): Modifier {
    val haptics = LocalHaptics.current
    val action by androidx.compose.runtime.rememberUpdatedState(onLongPress)
    return if (!enabled) this else pointerInput(Unit) {
        awaitEachGesture {
            val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
            val slop = viewConfiguration.touchSlop
            // false: let go or moved in time (a tap or a swipe); null: still held, still, when the time ran out
            val ended = withTimeoutOrNull(viewConfiguration.longPressTimeoutMillis) {
                while (true) {
                    val c = awaitPointerEvent(PointerEventPass.Initial).changes.firstOrNull { it.id == down.id } ?: break
                    if (!c.pressed || (c.position - down.position).getDistance() > slop) break
                }
                false
            }
            if (ended != null) return@awaitEachGesture
            // the time ran out, but the app may have been busy (a page drawing for the first time as a swipe began):
            // moves still queued behind that arrive now. Give them a frame; a swipe after all isn't a long press
            val late = withTimeoutOrNull(48) {
                while (true) {
                    val c = awaitPointerEvent(PointerEventPass.Initial).changes.firstOrNull { it.id == down.id } ?: return@withTimeoutOrNull true
                    if (!c.pressed || c.isConsumed || (c.position - down.position).getDistance() > slop) return@withTimeoutOrNull true
                }
                @Suppress("UNREACHABLE_CODE") false
            }
            if (late == true) return@awaitEachGesture
            haptics?.longPress()
            action()
            do { val e = awaitPointerEvent(PointerEventPass.Initial); e.changes.forEach { it.consume() } } while (e.changes.any { it.pressed })
        }
    }
}

/**
 * A downward swipe on something that also holds controls of its own (the radar's Pill, with its time slider): it looks
 * before its children do (Initial pass) and decides on the first clear movement: mostly down, it's the swipe (and the
 * children see no more of it); mostly across, it lets go and the slider has it. Read in raw screen coordinates, as
 * [panGesture], since what it drags moves under the finger. [onMove] gets how far down (dp); [onRelease] that and the
 * speed down (dp/ms).
 */
@androidx.compose.runtime.Composable
fun Modifier.downSwipe(enabled: Boolean, onMove: (Float) -> Unit, onRelease: (Float, Float) -> Unit): Modifier {
    // (the newest callbacks on every touch, as panGesture's)
    val move by rememberUpdatedState(onMove); val release by rememberUpdatedState(onRelease)
    return if (!enabled) this else pointerInput(Unit) {
    val dens = density
    awaitEachGesture {
        val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
        val first = currentEvent.motionEvent ?: return@awaitEachGesture
        val origin = Offset(first.rawX, first.rawY)
        val tracker = VelocityTracker()
        var total = Offset.Zero
        var claimed = false
        try {
            while (true) {
                val e = awaitPointerEvent(PointerEventPass.Initial)
                val c = e.changes.firstOrNull { it.id == down.id } ?: break
                // a move Compose makes up when the layout shifts under a still finger (the sheet following it) has no
                // raw event: it isn't the end of the swipe, and the finger hasn't moved
                val me = e.motionEvent
                if (me != null) { total = Offset(me.rawX, me.rawY) - origin; tracker.addPosition(c.uptimeMillis, total) }
                if (!c.pressed) { if (claimed) { c.consume(); release(total.y / dens, tracker.calculateVelocity().y / dens / 1000f); claimed = false }; break }
                if (!claimed) {
                    val slop = viewConfiguration.touchSlop
                    if (abs(total.x) > slop && abs(total.x) >= abs(total.y)) return@awaitEachGesture // across: the slider's
                    if (total.y > slop && total.y > abs(total.x)) claimed = true
                }
                if (claimed) { c.consume(); move(total.y / dens) }
            }
        } finally { if (claimed) release(total.y / dens, 0f) }
    }
}
}

/** How far a Pill's swipe must go to open or close its sheet when let go slowly (mi-brand §4), shared by every Pill. */
const val SWIPE_OPEN_AT = 0.2f
/** A flick at least this fast (px/s) decides by its direction alone. */
const val SWIPE_FLICK_PX_PER_S = 700f

/**
 * Whether a swipe let go at [progress] (0 … 1 of the way) finishes: a flick ([toward], positive toward finishing, at least
 * [flick] fast) decides by its direction, so a flick back is never overruled by how far it had gone (it was: past the
 * threshold, a flick back still finished, the sheet wobbling as it turned; found 2026-12-05); a slow release by whether
 * it's past [threshold]. A flick forward needs [minProgress] of travel, so a tap's jitter doesn't count.
 */
fun swipeFinishes(progress: Float, threshold: Float, toward: Float, flick: Float, minProgress: Float = 0.02f): Boolean =
    if (kotlin.math.abs(toward) >= flick) toward > 0 && progress > minProgress else progress >= threshold
