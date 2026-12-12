// mi. Weather's dialogs: alerts, confirmations and permission asks, all in mi.'s frame (ModalFrame) and card (DialogCard).
package com.jlees.miweather.ui

import com.jlees.miweather.R

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.MutableTransitionState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import com.jlees.miweather.Ask
import com.jlees.miweather.WeatherViewModel
import com.jlees.miweather.ui.common.*

/**
 * The frame every dialog sits in: black at 50% behind it (fading in over 200, out over 120), the card scaling in from
 * 0.9 (250) and out to 0.95 (120), kept clear of the system bars, cutouts and keyboard. A tap on the dim closes it
 * only when [dismissOnScrim] (nothing would be lost: alerts, pickers); forms need Cancel. Back always closes it.
 */
@Composable
fun ModalFrame(visible: Boolean, onDismiss: () -> Unit, dismissOnScrim: Boolean = false, content: @Composable BoxScope.() -> Unit) {
    val state = remember { MutableTransitionState(false) }
    state.targetState = visible
    if (!state.currentState && !state.targetState && state.isIdle) return
    BackHandler(visible) { onDismiss() }
    Box(Modifier.fillMaxSize().zIndex(500f)) {
        AnimatedVisibility(state, enter = fadeIn(Motion.enter(200)), exit = fadeOut(Motion.exit(120))) {
            Box(
                Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.5f)).blockTouches { if (dismissOnScrim && visible) onDismiss() } // (not again while it fades out)
                    .windowInsetsPadding(WindowInsets.safeDrawing).padding(vertical = 16.dp),
                contentAlignment = Alignment.Center,
            ) {
                Box(
                    Modifier.animateEnterExit(enter = scaleIn(Motion.enter(250), initialScale = 0.9f), exit = scaleOut(Motion.exit(120), targetScale = 0.95f)),
                    contentAlignment = Alignment.Center, content = content,
                )
            }
        }
    }
}

@Composable
fun Dialogs(vm: WeatherViewModel) {
    val ui = LocalUi.current
    // what's shown stays while it animates out
    var shown by remember { mutableStateOf<Ask?>(null) }
    if (vm.ask != null) shown = vm.ask
    val ask = shown ?: return
    // (once only: while it fades out, its buttons and dim are still under the finger, and Allow then a tap on the dim ran
    // onConfirm and then onCancel; a double tap on Restore restored twice)
    val live = { vm.ask === ask }
    val close = { if (live()) vm.ask = null }
    val cancel = { if (live()) { vm.ask = null; ask.onCancel() } }
    ModalFrame(vm.ask != null, cancel, dismissOnScrim = true) {
        DialogCard(ask.title, actions = {
            if (ask.confirm != null) { DialogAction(ask.cancel) { cancel() }; DialogAction(ask.confirm, ask.destructive) { if (live()) { close(); ask.onConfirm() } } }
            else DialogAction(str(R.string.done)) { close() }
        }) {
            if (ask.message.isNotBlank()) Txt(ask.message, 14f, ui.cs.onSurfaceVariant, ui.regular, lineHeight = 20f)
            ask.below?.let { Box(Modifier.padding(top = if (ask.message.isNotBlank()) 16.dp else 0.dp)) { it(close) } }
        }
    }
}
