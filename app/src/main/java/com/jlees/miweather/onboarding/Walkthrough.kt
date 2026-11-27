// The gesture walkthrough: on first run (and from Settings › About), a checklist over the real app, just above the
// Pill. Each step ticks off when you do that gesture for real; it steps aside while a sheet is open, and comes back
// with the step ticked when the sheet closes. Skip is always there. Shown once.
package com.jlees.miweather.onboarding

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.TextButton
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import com.jlees.miweather.Page
import com.jlees.miweather.Sheet
import com.jlees.miweather.WeatherViewModel
import com.jlees.miweather.ui.common.*

private class Step(val text: String, val done: (WeatherViewModel) -> Boolean)

private val STEPS = listOf(
    Step("Tap + to add a place") { it.pages.contains(Page.AddPlace) },
    Step("Swipe the Pill up for the radar") { it.sheet == Sheet.PAGES && it.pages.firstOrNull() == Page.Radar },
    Step("Swipe the Pill right for your places") { it.sheet == Sheet.PAGES && it.pages.firstOrNull() == Page.Places },
    Step("Swipe the Pill left for Settings") { it.sheet == Sheet.SETTINGS },
    Step("Hold the Pill to search places") { it.searchOpened },
)

@Composable
fun Walkthrough(vm: WeatherViewModel) {
    val ui = LocalUi.current
    val show = !vm.settings.walkthroughSeen
    // what's been done this time round (a step stays done once done)
    val done = remember(show) { mutableStateListOf<Int>() }
    STEPS.forEachIndexed { i, s -> if (show && i !in done && s.done(vm)) done += i }
    val finish = { vm.updateSettings { copy(walkthroughSeen = true) } }
    // just above the main bar; out of the way while a sheet is open (that's where the steps lead)
    Box(Modifier.fillMaxSize().zIndex(150f).windowInsetsPadding(WindowInsets.navigationBars).padding(bottom = 96.dp), contentAlignment = Alignment.BottomCenter) {
        AnimatedVisibility(show && vm.sheet == Sheet.NONE, enter = slideInVertically(Motion.enter(280)) { it / 2 } + fadeIn(Motion.enter(200)), exit = slideOutVertically(Motion.exit(160)) { it / 2 } + fadeOut(Motion.exit(140))) {
            Column(
                Modifier.padding(12.dp).widthIn(max = 520.dp).fillMaxWidth()
                    .shadow(10.dp, RoundedCornerShape(ui.radius.coerceAtMost(28).dp))
                    .background(ui.cs.surfaceContainerHigh, RoundedCornerShape(ui.radius.coerceAtMost(28).dp)).padding(20.dp),
            ) {
                Txt("Welcome to mi. Weather", 20f, ui.cs.onSurface, ui.extrabold)
                Txt("Try each gesture:", 13f, ui.cs.onSurfaceVariant, ui.regular, Modifier.padding(top = 2.dp, bottom = 10.dp))
                STEPS.forEachIndexed { i, s ->
                    val ok = i in done
                    Row(Modifier.padding(vertical = 5.dp), verticalAlignment = Alignment.CenterVertically) {
                        val pop = popScale(ok)
                        Box(
                            Modifier.size(22.dp).graphicsLayer { scaleX = pop; scaleY = pop }.clip(CircleShape)
                                .then(if (ok) Modifier.background(ui.cs.primary) else Modifier.border(2.dp, ui.cs.outline, CircleShape)),
                            contentAlignment = Alignment.Center,
                        ) { if (ok) Sym("check", 16f, ui.cs.onPrimary) }
                        Txt(s.text, 14f, if (ok) ui.cs.onSurface else ui.cs.onSurfaceVariant, ui.semibold, Modifier.padding(start = 10.dp))
                    }
                }
                Row(Modifier.fillMaxWidth().padding(top = 10.dp), horizontalArrangement = Arrangement.End, verticalAlignment = Alignment.CenterVertically) {
                    if (done.size < STEPS.size) TextButton(onClick = finish) { Txt("Skip", 14f, ui.cs.primary, ui.bold) }
                    else Button(onClick = finish) { Txt("Got It", 14f, ui.cs.onPrimary, ui.bold) }
                }
            }
        }
    }
}
