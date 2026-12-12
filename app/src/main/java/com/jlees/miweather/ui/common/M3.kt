// Material 3 Expressive building blocks shared across screens.
package com.jlees.miweather.ui.common


import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.material3.ButtonGroupDefaults
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.ToggleButton
import androidx.compose.material3.ToggleButtonDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.layout
import kotlin.math.roundToInt
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.jlees.miweather.ui.common.blockTouches

/** M3 dialog container: surfaceContainerHigh, extra-large (28dp) corners, 24dp padding, headline title, end-aligned actions. */
@Composable
fun DialogCard(
    title: String?,
    modifier: Modifier = Modifier,
    actions: (@Composable RowScope.() -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    val ui = LocalUi.current
    Surface(
        // (TalkBack: a pane with its title, announced as it opens)
        modifier = modifier.widthIn(min = 280.dp, max = 560.dp).padding(horizontal = 24.dp).blockTouches()
            .semantics { if (title != null) paneTitle = title },
        shape = MaterialTheme.shapes.extraLarge,
        color = ui.cs.surfaceContainerHigh,
        tonalElevation = 6.dp,
    ) {
        // title and actions stay put; the content between them shrinks and scrolls when space is short (keyboard open)
        // text buttons carry their own 48dp touch height, so the actions row sits close and the card's bottom padding is small
        Column(Modifier.padding(start = 24.dp, end = 24.dp, top = 24.dp, bottom = if (actions != null) 12.dp else 24.dp)) {
            if (title != null) Txt(title, 24f, ui.cs.onSurface, ui.regular, Modifier.padding(bottom = 16.dp).semantics { heading() }, scaled = false)
            Column(Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState()), content = content)
            if (actions != null) Row(Modifier.fillMaxWidth().padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End), content = actions)
        }
    }
}

/** Dialog text action (M3 dialogs use text buttons); [destructive] uses the error color. */
@Composable
fun DialogAction(text: String, destructive: Boolean = false, modifier: Modifier = Modifier, onClick: () -> Unit) {
    val cs = LocalUi.current.cs
    TextButton(onClick, modifier) {
        Text(text, color = if (destructive) cs.error else cs.primary, style = MaterialTheme.typography.labelLarge, textAlign = androidx.compose.ui.text.style.TextAlign.Center, maxLines = 2)
    }
}

/** A connected group's button [i] of [last]+1: rounded on the outside ends only. */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun connectedShapes(i: Int, last: Int) = when (i) {
    0 -> ButtonGroupDefaults.connectedLeadingButtonShapes()
    last -> ButtonGroupDefaults.connectedTrailingButtonShapes()
    else -> ButtonGroupDefaults.connectedMiddleButtonShapes()
}

/** Expressive connected button group (single choice). */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun ConnectedChoice(options: List<Pair<String, String>>, value: String, modifier: Modifier = Modifier, onPick: (String) -> Unit) {
    // more than four (Wind's Auto and five units) go in two rows, so each name fits at large text (they were cut to "Au…")
    val rows = if (options.size > 4) options.chunked((options.size + 1) / 2) else listOf(options)
    Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(ButtonGroupDefaults.ConnectedSpaceBetween)) {
        rows.forEach { row ->
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(ButtonGroupDefaults.ConnectedSpaceBetween)) {
                row.forEachIndexed { i, (v, label) ->
                    ToggleButton(
                        checked = v == value,
                        onCheckedChange = { onPick(v) },
                        modifier = Modifier.weight(1f).semantics { role = Role.RadioButton },
                        shapes = connectedShapes(i, row.lastIndex),
                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 8.dp),
                    ) {
                        // a long choice pans where that's on, else takes a second line before it ends in "…"
                        val pan = panning()
                        Text(label, if (pan) Modifier.panIfLong() else Modifier, maxLines = if (pan) 1 else 2, softWrap = !pan,
                            overflow = if (pan) androidx.compose.ui.text.style.TextOverflow.Clip else androidx.compose.ui.text.style.TextOverflow.Ellipsis,
                            textAlign = androidx.compose.ui.text.style.TextAlign.Center, style = MaterialTheme.typography.labelLarge)
                    }
                }
            }
        }
    }
}

/**
 * Icon-only connected buttons where only the chosen one shows its name, widening to fit it (weight 1 → 3, animated), so
 * a row fits however many there are: the browser's Library pages, mi. Budget's sheet pages, the radar's layers.
 * [options]: (value, name, Material Symbol). Copied from mi-budget's kit.
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun <T> ConnectedIconChoice(options: List<Triple<T, String, String>>, value: T, modifier: Modifier = Modifier, off: androidx.compose.ui.graphics.Color? = null, onPick: (T) -> Unit) {
    Row(modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(ButtonGroupDefaults.ConnectedSpaceBetween)) {
        options.forEachIndexed { i, (v, label, icon) ->
            val on = v == value
            // growing and shrinking at the same rate, so the row's width stays put while the choice changes (no bounce)
            val p by androidx.compose.animation.core.animateFloatAsState(if (on) 1f else 0f, Motion.enter(220), label = "choice")
            ToggleButton(
                checked = on, onCheckedChange = { onPick(v) },
                modifier = Modifier.weight(1f + 2f * p).semantics { role = Role.RadioButton },
                shapes = connectedShapes(i, options.lastIndex),
                // [off]: the unchosen ones' colour (over a map: the floating buttons' around them)
                colors = if (off != null) ToggleButtonDefaults.colors(containerColor = off) else ToggleButtonDefaults.colors(),
                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 8.dp),
            ) {
                Sym(icon, 20f, androidx.compose.material3.LocalContentColor.current, label = if (on) null else label)
                // its name grows out beside the icon (and fades in) as it's chosen
                if (p > 0.01f) Text(
                    label,
                    Modifier.clipToBounds().layout { m, c ->
                        val pl = m.measure(c.copy(minWidth = 0))
                        layout((pl.width * p).roundToInt(), pl.height) { pl.place(0, 0) }
                    }.graphicsLayer { alpha = p }.padding(start = 8.dp),
                    maxLines = 1, softWrap = false, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis, style = MaterialTheme.typography.labelLarge,
                )
            }
        }
    }
}
