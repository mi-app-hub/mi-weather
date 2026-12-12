// Haptic feedback at a gesture's decision points (a swipe passing the point where it acts, a long press opening
// something). Off when the user turns it off (Settings › Look & Feel › Gesture Haptics); Android's own touch-feedback
// setting applies too, since these are the system's feedback effects.
package com.jlees.miweather.ui.common

import android.os.Build
import android.os.VibrationAttributes
import android.os.VibrationEffect
import android.os.Vibrator
import android.view.HapticFeedbackConstants
import android.view.View
import androidx.compose.runtime.staticCompositionLocalOf

class Haptics(private val view: View, private val enabled: () -> Boolean) {
    /** A drag crossed a threshold: the gesture will now act (or, going back, no longer will). */
    fun tick() = perform(if (Build.VERSION.SDK_INT >= 34) HapticFeedbackConstants.SEGMENT_TICK else HapticFeedbackConstants.CLOCK_TICK)

    /** A long press opened a menu or picked something up to drag. */
    fun longPress() = perform(HapticFeedbackConstants.LONG_PRESS)

    /** Something pulled and let go landing back in its place: soft (Android 11 and up; a tick before). */
    fun thud() = perform(if (Build.VERSION.SDK_INT >= 30) HapticFeedbackConstants.GESTURE_END else HapticFeedbackConstants.CLOCK_TICK)

    // Elastic, felt (the user's ask, 2026-12-08, after Expressive Weather's snap: a firm click and a softer echo of it, at
    // set strengths). Android's own touch feedback has no strengths, so these drive the motor themselves (the Vibrate
    // permission), on phones that can play such taps (Android 11 and up, most since); elsewhere, the nearest plain tick.

    /** Something on elastic taken hold of and drawn: a small, crisp pluck. */
    fun pluck() { if (Build.VERSION.SDK_INT < 30 || !taps { addPrimitive(VibrationEffect.Composition.PRIMITIVE_TICK, 0.55f) }) tick() }

    /** Elastic let go, snapping through its place: a firm click and, a moment after, its softer echo; as strong as [strength] (0 … 1). */
    fun snap(strength: Float) {
        val k = strength.coerceIn(0.2f, 1f)
        if (Build.VERSION.SDK_INT < 30 || !taps { addPrimitive(VibrationEffect.Composition.PRIMITIVE_CLICK, k); addPrimitive(SOFT, 0.45f * k, 32) }) thud()
    }

    /** It wobbling back through its place, each time weaker ([strength], 0 … 1), to rest. */
    fun wobble(strength: Float) {
        val k = strength.coerceIn(0.05f, 1f)
        if (Build.VERSION.SDK_INT < 30 || !taps { addPrimitive(SOFT, k) }) perform(when { Build.VERSION.SDK_INT >= 34 -> HapticFeedbackConstants.SEGMENT_FREQUENT_TICK; Build.VERSION.SDK_INT >= 27 -> HapticFeedbackConstants.TEXT_HANDLE_MOVE; else -> HapticFeedbackConstants.CLOCK_TICK })
    }

    private val vibrator by lazy { view.context.getSystemService(Vibrator::class.java) }
    /** Whether this phone can play taps at set strengths: asked once. */
    private val canTap by lazy { Build.VERSION.SDK_INT >= 30 && vibrator?.areAllPrimitivesSupported(VibrationEffect.Composition.PRIMITIVE_CLICK, VibrationEffect.Composition.PRIMITIVE_TICK, SOFT) == true }

    // (each caller checks Android 11 itself before building its taps, where the checker can see it)
    /** Plays [build]'s taps, when haptics are on (ours and the phone's touch feedback) and the phone can; false when it didn't. */
    private fun taps(build: VibrationEffect.Composition.() -> Unit): Boolean {
        if (!enabled()) return true // (off: nothing, and no fallback either)
        if (!canTap || Build.VERSION.SDK_INT < 30) return false
        val effect = VibrationEffect.startComposition().apply(build).compose()
        // (as touch feedback, so the phone's own touch-vibration setting governs it: Android 13 and up says so itself)
        if (Build.VERSION.SDK_INT >= 33) vibrator?.vibrate(effect, VibrationAttributes.createForUsage(VibrationAttributes.USAGE_TOUCH))
        else if (android.provider.Settings.System.getInt(view.context.contentResolver, android.provider.Settings.System.HAPTIC_FEEDBACK_ENABLED, 1) != 0) vibrator?.vibrate(effect)
        return true
    }

    private fun perform(effect: Int) { if (enabled()) view.performHapticFeedback(effect) }
}

/** Provided by App; null in previews. */
val LocalHaptics = staticCompositionLocalOf<Haptics?> { null }

/** The softest tap a phone plays: the low tick (Android 12 and up), the tick before. */
private val SOFT get() = if (Build.VERSION.SDK_INT >= 31) VibrationEffect.Composition.PRIMITIVE_LOW_TICK else VibrationEffect.Composition.PRIMITIVE_TICK
