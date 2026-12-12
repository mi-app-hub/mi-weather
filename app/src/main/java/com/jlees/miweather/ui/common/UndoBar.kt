package com.jlees.miweather.ui.common

import com.jlees.miweather.R

import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.widthIn
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.expandHorizontally
import androidx.compose.animation.shrinkHorizontally
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.material3.Surface
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay

/**
 * Something just deleted that can be put back: [message] ("Place removed") and how to [undo] it; or, with another [action]
 * ("View"), something just done and where to go next; or, with no action, just a notice ("Link copied"). [ok]: a success
 * (it gets a check) rather than a problem. [ms]: how long it stays (else the bar's own time).
 */
class Undo(val message: String, val action: String? = str(R.string.undo), val ok: Boolean = action != str(R.string.undo), val ms: Long? = null, val undo: () -> Unit = {})

/** mi's notices ("Link copied", "Added to favorites"): one at a time, in the pill App shows above the Pill. */
object Notices {
    private var showing by mutableStateOf<Undo?>(null)
    /** Notices that came while one with an action (Undo, Try Again) was up: shown in turn once it ends. */
    private val waiting = ArrayDeque<Undo>()
    /**
     * The notice up now. Set, it shows at once, unless one with an action is up: then it waits its turn (a Try Again or
     * an "Added · Undo" took a removed place's Undo away, and the place was gone for good). Set to null as one ends (its
     * time is up, or its action was tapped), the next waiting shows.
     */
    var current: Undo?
        get() = showing
        set(v) { if (v == null) showing = waiting.removeFirstOrNull() else if (showing?.action != null) wait(v) else showing = v }
    /** [u] in place of whatever's up, at once: the removals' Undo grown to cover one more. */
    fun swap(u: Undo) { showing = u }
    /** (once: the same notice asked for again while it waits isn't said twice) */
    private fun wait(u: Undo) { if (waiting.none { it.message == u.message }) waiting.addLast(u) }
    /**
     * Shows [message]. [done]: it's finished, at once, and it's good news ("Link copied"): it gets a check. Not for
     * something undone or removed ("Removed from favorites"), something still going ("Downloading…"), or a problem.
     * [long]: worth a little more time to read.
     */
    fun show(message: String, done: Boolean = false, long: Boolean = false) { current = Undo(message, action = null, ok = done, ms = if (long) 4000 else 2500) }
}

/**
 * "Place removed · Undo": grows out of its middle, shown for [showMs] after something is deleted, then [onTimeout] (the deletion stands).
 * Each new [undo] restarts the timer. Nothing shows while it's null.
 */
@Composable
fun UndoBar(undo: Undo?, onTimeout: () -> Unit, modifier: Modifier = Modifier, showMs: Long = 4000) {
    val ui = LocalUi.current
    val a11y = androidx.compose.ui.platform.LocalContext.current.getSystemService(android.view.accessibility.AccessibilityManager::class.java)
    // shown as long as the phone's accessibility settings ask for (longer with "Time to take action" set)
    LaunchedEffect(undo) {
        if (undo == null) return@LaunchedEffect
        val ms = (undo.ms ?: showMs).toInt()
        delay(if (android.os.Build.VERSION.SDK_INT >= 29 && a11y != null) {
            val flags = android.view.accessibility.AccessibilityManager.FLAG_CONTENT_TEXT or (if (undo.action != null) android.view.accessibility.AccessibilityManager.FLAG_CONTENT_CONTROLS else 0)
            a11y.getRecommendedTimeoutMillis(ms, flags).toLong()
        } else ms.toLong())
        onTimeout()
    }
    // what it says stays while it shrinks away (by then [undo] is already null)
    var shown by remember { mutableStateOf(undo) }
    if (undo != null) shown = undo
    Box(modifier.fillMaxWidth().heightIn(min = 56.dp).padding(horizontal = 16.dp), contentAlignment = Alignment.Center) {
        // it grows sideways out of its middle, and shrinks back into it as it goes (quicker); clipped to the pill's shape
        // all the while, so its round ends stay round
        AnimatedVisibility(
            undo != null, Modifier.clip(RoundedCornerShape(28.dp)),
            enter = expandHorizontally(Motion.enter(280), expandFrom = Alignment.CenterHorizontally) + fadeIn(Motion.enter(150)),
            exit = shrinkHorizontally(Motion.exit(160), shrinkTowards = Alignment.CenterHorizontally) + fadeOut(Motion.exit(160)),
        ) {
            // (read out as it appears: TalkBack users hear "Removed … · Undo" and what failed)
            Surface(Modifier.widthIn(max = 520.dp).semantics { liveRegion = LiveRegionMode.Polite }, shape = RoundedCornerShape(28.dp), color = ui.cs.inverseSurface) {
                Row(Modifier.heightIn(min = 48.dp).padding(start = 20.dp, end = if (shown?.action == null) 20.dp else 4.dp), verticalAlignment = Alignment.CenterVertically) {
                    if (shown?.ok == true) {
                        val pop = remember(shown) { androidx.compose.animation.core.Animatable(0f) }
                        LaunchedEffect(shown) { pop.animateTo(1f, androidx.compose.animation.core.spring(dampingRatio = 0.5f, stiffness = 500f)) }
                        Sym("check", 18f, ui.cs.inversePrimary, Modifier.padding(end = 8.dp).graphicsLayer { scaleX = pop.value; scaleY = pop.value })
                    }
                    // (up to three lines: the app's longer notices ended in "…")
                    Txt(shown?.message.orEmpty(), 14f, ui.cs.inverseOnSurface, ui.semibold, Modifier.weight(1f, fill = false).padding(vertical = 12.dp), maxLines = 3, pan = false)
                    shown?.action?.let { action -> TextButton(onClick = { undo?.undo?.invoke(); onTimeout() }) { Txt(action, 14f, ui.cs.inversePrimary, ui.bold) } }
                }
            }
        }
    }
}
