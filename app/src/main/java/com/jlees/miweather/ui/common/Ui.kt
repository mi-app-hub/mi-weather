// Shared UI primitives: Material 3 Expressive theme glue (color roles, Google Sans Flex, Material Symbols, motion).
package com.jlees.miweather.ui.common

import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.runtime.CompositionLocalProvider

import androidx.compose.runtime.compositionLocalOf
import androidx.compose.foundation.background
import androidx.compose.foundation.progressSemantics

import androidx.compose.ui.Alignment

import androidx.compose.ui.draw.clip
import androidx.compose.foundation.MarqueeSpacing
import androidx.compose.foundation.basicMarquee
import androidx.compose.ui.draw.drawBehind

import androidx.compose.foundation.layout.padding


import androidx.compose.foundation.interaction.MutableInteractionSource

import com.jlees.miweather.data.Spacing

import androidx.compose.ui.unit.constrainHeight
import androidx.compose.ui.unit.constrainWidth
import androidx.compose.ui.unit.offset
import androidx.compose.ui.layout.layout
import androidx.compose.animation.core.FiniteAnimationSpec
import androidx.compose.animation.core.spring
import androidx.compose.foundation.clickable
import androidx.compose.foundation.text.BasicText
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.ripple
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontVariation
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.jlees.miweather.R
import com.jlees.miweather.data.AppFont

/**
 * Google Sans Flex (M3 Expressive typeface). The heaviest weight uses the rounded (ROND) axis for display text. Android 8
 * (API 26–27) doesn't apply a variable font's axes as set (bold titles came out loosely spaced, letters too narrow for
 * their gaps, 2026-12-08), so there each weight is its own file, cut from the same font (`res/font/gsf_*.ttf`,
 * fontTools' instancer); Android 9 and up use the one variable file.
 */
private fun gsf(w: Int, rond: Float = 0f) = if (android.os.Build.VERSION.SDK_INT < 28) Font(bakedWeight(w, rond > 0f), FontWeight(w)) else Font(
    R.font.google_sans_flex, FontWeight(w),
    variationSettings = FontVariation.Settings(FontVariation.weight(w), FontVariation.Setting("ROND", rond)),
)

private fun bakedWeight(w: Int, round: Boolean) = when (w) {
    400 -> if (round) R.font.gsf_400_round else R.font.gsf_400
    500 -> if (round) R.font.gsf_500_round else R.font.gsf_500
    600 -> if (round) R.font.gsf_600_round else R.font.gsf_600
    700 -> if (round) R.font.gsf_700_round else R.font.gsf_700
    else -> R.font.gsf_800_round // (800 is only ever rounded)
}

private val SansFlexStandard = FontFamily(gsf(400), gsf(500), gsf(600), gsf(700), gsf(800, 100f))
private val SansFlexRounded = FontFamily(gsf(400, 100f), gsf(500, 100f), gsf(600, 100f), gsf(700, 100f), gsf(800, 100f))

/** Google Sans Flex; [rounded] turns on the ROND axis (rounded stroke ends) for every weight. */
fun sansFlex(rounded: Boolean) = if (rounded) SansFlexRounded else SansFlexStandard

/** The family for the user's Font setting: SYSTEM is the phone's own font. */
fun appFont(font: AppFont) = when (font) {
    AppFont.STANDARD -> SansFlexStandard
    AppFont.ROUNDED -> SansFlexRounded
    AppFont.SYSTEM -> FontFamily.Default
}

private val typographyCache = HashMap<AppFont, androidx.compose.material3.Typography>()

/** The M3 type scale set in the user's font. */
fun appTypography(font: AppFont) = typographyCache.getOrPut(font) { androidx.compose.material3.Typography().run {
    val family = appFont(font)
    fun TextStyle.f() = copy(fontFamily = family)
    copy(
        displayLarge.f(), displayMedium.f(), displaySmall.f(), headlineLarge.f(), headlineMedium.f(), headlineSmall.f(),
        titleLarge.f(), titleMedium.f(), titleSmall.f(), bodyLarge.f(), bodyMedium.f(), bodySmall.f(),
        labelLarge.f(), labelMedium.f(), labelSmall.f(),
    )
} }

/**
 * The widest the Pill, pages and panels get (dp): on a tablet, a foldable opened up, or a phone turned sideways they keep
 * a comfortable width, centred, instead of stretching edge to edge.
 */
const val COMFORTABLE_WIDTH = 720
const val PILL_MAX_WIDTH = 600

object Motion {
    /** A sheet or panel settling open or shut: quick and settles fast (no long spring tail). */
    val switcher = spring(dampingRatio = 0.9f, stiffness = 900f, visibilityThreshold = 0.001f)

    fun <T> fastSpatial(): FiniteAnimationSpec<T> = spring(dampingRatio = 0.6f, stiffness = 800f) // pill swap, sheet open
    fun <T> spatial(): FiniteAnimationSpec<T> = spring(dampingRatio = 0.8f, stiffness = 380f)     // settles, resets
    fun <T> noBounce(): FiniteAnimationSpec<T> = spring(dampingRatio = 1f, stiffness = 600f)      // settles without overshoot (the Pill growing, the switcher's search)
    fun <T> springBack(): FiniteAnimationSpec<T> = spring(dampingRatio = 0.45f, stiffness = 500f) // the Pill settling after a drag

    /** Something arriving (a panel, a dialog): fast at first, settling gently into place (Material's emphasized decelerate). */
    fun <T> enter(ms: Int = 250): FiniteAnimationSpec<T> = androidx.compose.animation.core.tween(ms, easing = ENTER)
    /** Something leaving: it gathers speed on its way out, and goes quicker than it came (Material's emphasized accelerate). */
    fun <T> exit(ms: Int = 150): FiniteAnimationSpec<T> = androidx.compose.animation.core.tween(ms, easing = EXIT)
    private val ENTER = androidx.compose.animation.core.CubicBezierEasing(0.05f, 0.7f, 0.1f, 1f)
    private val EXIT = androidx.compose.animation.core.CubicBezierEasing(0.3f, 0f, 0.8f, 0.15f)
}

/** App-wide styling inputs: the M3 color scheme plus the user's shape/size/density/weight settings. */
@Immutable
data class UiConfig(
    val cs: ColorScheme = darkColorScheme(),
    val isDark: Boolean = true,
    val radius: Int = 28,
    val fontScale: Float = 1f,
    val padding: Spacing = Spacing.NORMAL,
    val font: FontFamily = sansFlex(false),
    /** Pure Black is on and showing: backgrounds that fill the screen are true black. */
    val pureBlack: Boolean = false,
    val listStyle: com.jlees.miweather.data.ListStyle = com.jlees.miweather.data.ListStyle.CARDS,
    /** The accent exactly as picked (null for Adaptive): only the main action wears it, see [mainAction]. */
    val vivid: Color? = null,
) {
    // Type weights
    val regular get() = FontWeight.W400
    val semibold get() = FontWeight.W500
    val bold get() = FontWeight.W600
    val extrabold get() = FontWeight.W800
}

val LocalUi = staticCompositionLocalOf { UiConfig() }

/**
 * The main action's fill (the main bar's +): the accent itself, as vivid as the app icon's, in light and dark. The
 * scheme's primary is a pastel of it in dark mode, too soft for the one thing that should stand out.
 */
val UiConfig.mainAction: Color get() = vivid ?: cs.primary
/** What sits on [mainAction]: white, or black on a light accent (yellow). */
val UiConfig.onMainAction: Color get() = if (vivid == null) cs.onPrimary else if (vivid.luminance() > 0.6f) Color.Black else Color.White

/**
 * Whether one-line text that doesn't fit pans here ([panIfLong]) or ends in "…". Each place that may pan (Settings, the
 * lists, the Pill's suggestions) provides it from Look & Feel › Pan Overflowed Text.
 */
val LocalPan = compositionLocalOf { false }

/**
 * Whether a list's rows pan (each list has its own switch under Pan Overflowed Text). The page around a list (its
 * menus, pop-ups) pans as Settings does ([LocalPan]); only its rows ([ListRowPan]) use this.
 */
val LocalListPan = compositionLocalOf { false }

/** A list row's text pans as its list's switch says ([LocalListPan]), not as the page around it. */
@Composable
fun ListRowPan(content: @Composable () -> Unit) = CompositionLocalProvider(LocalPan provides LocalListPan.current, content = content)

/**
 * One-line text that doesn't fit pans to show the rest instead of ending in "…": it waits at the start, slides slowly to
 * the end, carries on round to the start, and waits again. Text that fits stays still (nothing runs).
 */
fun Modifier.panIfLong(): Modifier = basicMarquee(
    iterations = Int.MAX_VALUE, initialDelayMillis = 1500, repeatDelayMillis = 2000,
    spacing = MarqueeSpacing.fractionOfContainer(1f / 4f), velocity = 30.dp,
)

/** Text in mi's font and sizes; with [maxLines] 1, text too long for its line pans where that's on ([LocalPan]), else ends in "…". */
@Composable
fun Txt(
    text: String,
    size: Float,
    color: Color,
    weight: FontWeight,
    modifier: Modifier = Modifier,
    maxLines: Int = Int.MAX_VALUE,
    align: TextAlign? = null,
    scaled: Boolean = true,
    lineHeight: Float? = null,
    underline: Boolean = false,
    font: FontFamily? = null,
    /** False: never pans, even where panning is on (web addresses: the site is what matters, so "…" is fine). */
    pan: Boolean = true,
    /** Shrinks as far as this size to fit before it pans or ends in "…" (a card's number: "8 Very Hi…" on a half-width card at large text). */
    minSize: Float? = null,
) {
    val k = if (scaled) LocalUi.current.fontScale else 1f
    val fs = size * k
    val oneLine = maxLines == 1 && panning() && pan && minSize == null
    BasicText(
        text = text,
        modifier = if (oneLine) modifier.panIfLong() else modifier,
        maxLines = maxLines,
        softWrap = !oneLine,
        overflow = if (oneLine) TextOverflow.Clip else TextOverflow.Ellipsis,
        autoSize = minSize?.let { androidx.compose.foundation.text.TextAutoSize.StepBased((it * k).sp, fs.sp, 1.sp) },
        style = TextStyle(
            color = color, fontSize = fs.sp, fontFamily = font ?: LocalUi.current.font, fontWeight = weight,
            textAlign = align ?: TextAlign.Unspecified,
            lineHeight = lineHeight?.sp ?: TextUnit.Unspecified,
            textDecoration = if (underline) TextDecoration.Underline else null,
        ),
    )
}

/** Material Symbols Rounded icon, sized in dp. */
@Composable
fun Sym(name: String, size: Float, color: Color, modifier: Modifier = Modifier, label: String? = null) {
    val res = SymbolRes[name] ?: return
    // [label]: what a screen reader says for an icon-only control; icons beside their own text stay silent
    Icon(painterResource(res), label, modifier.size(size.dp), tint = color)
}

/** Clickable with the Material ripple. Clip the modifier first for a shaped ripple. */
fun Modifier.touchable(enabled: Boolean = true, source: androidx.compose.foundation.interaction.MutableInteractionSource? = null, onClick: () -> Unit): Modifier =
    clickable(interactionSource = source, indication = ripple(), enabled = enabled, onClick = onClick)

/** M3 switch with the expressive check thumb icon. */
@Composable
fun MiSwitch(checked: Boolean, onChange: ((Boolean) -> Unit)?) {
    Switch(
        checked = checked, onCheckedChange = onChange,
        thumbContent = if (checked) { { Sym("check", 16f, MaterialTheme.colorScheme.onPrimaryContainer) } } else null,
        colors = SwitchDefaults.colors(),
    )
}

/** A list row's height for the Spacing setting, at the app's Font Size. */
fun rowHeight(padding: Spacing, fontScale: Float): Float = fontScale * when (padding) { Spacing.COMPACT -> 48f; Spacing.AIRY -> 72f; Spacing.NORMAL -> 58f }

fun rowMargin(padding: Spacing): Float = when (padding) { Spacing.COMPACT -> 8f; Spacing.AIRY -> 25f; Spacing.NORMAL -> 15f }

/** The shape of a row in the sheets' lists (the places, the settings' rows), so they all look alike. */
@androidx.compose.runtime.Composable
fun libraryRowShape() = androidx.compose.foundation.shape.RoundedCornerShape(LocalUi.current.radius.dp)

/** List Style is Table: the sheets' lists show as a table of rows, not separate cards. */
val UiConfig.tableLists get() = listStyle == com.jlees.miweather.data.ListStyle.TABLE

/**
 * A row of a sheet's list (the places): its own rounded card (List Style: Cards), or (Table) flat on the page, edge
 * to edge, with a thin line under it, flush with the rows around it. Swiping a table row reddens the whole row, rounded
 * by the Corners setting like the cards.
 */
@Composable
fun Modifier.listRow(): Modifier {
    val ui = LocalUi.current
    if (!ui.tableLists) return clip(libraryRowShape()).background(ui.cs.surfaceContainerHighest)
    val line = ui.cs.outlineVariant.copy(alpha = 0.6f)
    // edge to edge, the line too; the row's content comes in a little more, in line with the date headers
    return drawBehind { drawLine(line, androidx.compose.ui.geometry.Offset(0f, size.height - 0.5f), androidx.compose.ui.geometry.Offset(size.width, size.height - 0.5f), 1f) }
        .padding(horizontal = 5.dp)
}

/** The space between those rows: List Spacing's in Cards, none in Table (they meet at their lines). */
@Composable
fun listGap(): Float = LocalUi.current.let { if (it.tableLists) 0f else rowMargin(it.padding) }

/** The space either side of those lists: the cards sit in from the edges; a table runs edge to edge. */
@Composable
fun listSides() = if (LocalUi.current.tableLists) 0.dp else 20.dp

/** What else is in those lists (date headers, a choice, notes) keeps the cards' margin in a table, off the screen's edges. */
@Composable
fun Modifier.listInset(): Modifier = if (LocalUi.current.tableLists) padding(horizontal = 20.dp) else this

/** The Pill's outer bar (and every Pill-shaped bar copying it: the sheets' search Pill, the guide's). */
val UiConfig.pillBar: Color get() = if (isDark) cs.surfaceContainerHigh else androidx.compose.ui.graphics.lerp(cs.surfaceContainerHighest, cs.primaryContainer, 0.45f)
/** The lighter field inside the Pill's bar (the search field, the find field). */
val UiConfig.pillField: Color get() = if (isDark) cs.surfaceContainerHighest else androidx.compose.ui.graphics.lerp(cs.surfaceDim, cs.primaryContainer, 0.4f)

/** A row tile's fill: a step darker than the row, but not Pure Black's black (a hole in a grey row). */
@androidx.compose.runtime.Composable
fun rowTileColor() = LocalUi.current.let { if (it.pureBlack) it.cs.surfaceContainer else it.cs.surfaceContainerLow }

/** A list row's leading tile: a 44dp circle (a folder passes its own [shape] and colour) holding an icon. */
@androidx.compose.runtime.Composable
fun RowIconTile(
    modifier: Modifier = Modifier, shape: androidx.compose.ui.graphics.Shape = androidx.compose.foundation.shape.CircleShape,
    color: Color = rowTileColor(), content: @androidx.compose.runtime.Composable androidx.compose.foundation.layout.BoxScope.() -> Unit,
) = androidx.compose.foundation.layout.Box(
    modifier.padding(end = 15.dp).size(44.dp).clip(shape).background(color),
    contentAlignment = Alignment.Center, content = content,
)

// ---- animation without recomposition: these read their value during layout only, so an animating value re-lays-out
// the element each frame instead of recomposing (re-running) everything inside it.

/** Padding in dp from animated values. */
fun Modifier.paddingDp(start: () -> Float = { 0f }, top: () -> Float = { 0f }, end: () -> Float = { 0f }, bottom: () -> Float = { 0f }) = layout { m, c ->
    val s = start().dp.roundToPx(); val t = top().dp.roundToPx(); val e = end().dp.roundToPx(); val b = bottom().dp.roundToPx()
    val p = m.measure(c.offset(-(s + e), -(t + b)))
    layout(c.constrainWidth(p.width + s + e), c.constrainHeight(p.height + t + b)) { p.place(s, t) }
}

/** Full-screen catcher that swallows touches (TouchableWithoutFeedback backdrop). */
fun Modifier.blockTouches(onTap: () -> Unit = {}) = this.pointerInput(onTap) { detectTapGestures { onTap() } }
// (no clickable: that merged everything under it into one TalkBack "button", the whole sheet's text read as one, 2026-12-05)

/** Whether the app is in front of the user (started): loops of our own (tickers, the radar) run only then. */
@Composable
fun onScreen(): Boolean {
    val owner = androidx.lifecycle.compose.LocalLifecycleOwner.current
    val state = owner.lifecycle.currentStateFlow.collectAsState()
    return state.value.isAtLeast(androidx.lifecycle.Lifecycle.State.STARTED)
}

/** Whether long text pans: Pan Overflowed Text on, and "Remove animations" off (mi-brand §4: its loop never runs then). */
@Composable
fun panning(): Boolean = LocalPan.current && !animationsOff()

/**
 * Android's "Remove animations" is on: loops of our own stay still. Read again each time the app comes back to the front
 * (it's changed in the phone's settings, away from the app: read once, loops already running never noticed).
 */
@Composable
fun animationsOff(): Boolean {
    val ctx = androidx.compose.ui.platform.LocalContext.current
    if (!AnimationScale.read) AnimationScale.refresh(ctx)
    return AnimationScale.off
}

/**
 * Something's working: Material's spinner, or with Remove animations on a still three-quarter ring (a loop of ours stays
 * still then, as [animationsOff] says; the turning spinner ignored it).
 */
@Composable
fun Spinner(modifier: Modifier = Modifier, color: androidx.compose.ui.graphics.Color = androidx.compose.material3.ProgressIndicatorDefaults.circularColor, strokeWidth: androidx.compose.ui.unit.Dp = 2.dp) =
    // (still: drawn, told to TalkBack as in progress as the turning one is; a determinate one at 0.75 was read "75%")
    if (animationsOff()) androidx.compose.foundation.Canvas(modifier.progressSemantics()) {
        val w = strokeWidth.toPx(); val inset = w / 2
        drawArc(color, -90f, 270f, false, androidx.compose.ui.geometry.Offset(inset, inset), androidx.compose.ui.geometry.Size(size.width - w, size.height - w),
            style = androidx.compose.ui.graphics.drawscope.Stroke(w, cap = androidx.compose.ui.graphics.StrokeCap.Round))
    }
    else androidx.compose.material3.CircularProgressIndicator(modifier, color = color, strokeWidth = strokeWidth)

/** Android's "Remove animations", read once for the app and again each time it comes back to the front ([refresh], from MainActivity.onResume). */
object AnimationScale {
    private val state = androidx.compose.runtime.mutableStateOf(false)
    val off get() = state.value
    var read = false
        private set
    fun refresh(ctx: android.content.Context) {
        state.value = android.provider.Settings.Global.getFloat(ctx.contentResolver, android.provider.Settings.Global.ANIMATOR_DURATION_SCALE, 1f) == 0f
        read = true
    }
}

/**
 * [content] in a recomposition scope of its own: state read inside it (an animated value, a scrubber's position) redoes
 * only it, not the screen around it (Column, Row and Box are inline, and have no scope of their own).
 */
@androidx.compose.runtime.Composable
fun OwnScope(content: @androidx.compose.runtime.Composable () -> Unit) = content()

/**
 * A width that grows with text as the text does: [sp] at the app's Font Size, in sp (so the phone's own font size counts
 * too); a fixed dp width cut "Tomorrow" and "12 PM" short at large text.
 */
@androidx.compose.runtime.Composable
fun spWidth(sp: Int): androidx.compose.ui.unit.Dp = with(androidx.compose.ui.platform.LocalDensity.current) { (sp * LocalUi.current.fontScale).sp.toDp() }

/**
 * The widest of [texts] as [Txt] draws them at [size] and [weight] (the app's Font Size and the phone's own counted), and
 * never under [atLeast]: a column as wide as what's in it. A width guessed from the text size fell behind the text at
 * large sizes ("Tomorr…" at 130%, 2026-12-09).
 */
@androidx.compose.runtime.Composable
fun textWidth(texts: List<String>, size: Float, weight: FontWeight, atLeast: androidx.compose.ui.unit.Dp = 0.dp): androidx.compose.ui.unit.Dp {
    val ui = LocalUi.current
    val density = androidx.compose.ui.platform.LocalDensity.current
    val measurer = androidx.compose.ui.text.rememberTextMeasurer()
    val style = TextStyle(fontSize = (size * ui.fontScale).sp, fontFamily = ui.font, fontWeight = weight)
    val px = androidx.compose.runtime.remember(texts, style, density) { texts.maxOfOrNull { measurer.measure(it, style, maxLines = 1).size.width } ?: 0 }
    return maxOf(with(density) { px.toDp() }, atLeast)
}
