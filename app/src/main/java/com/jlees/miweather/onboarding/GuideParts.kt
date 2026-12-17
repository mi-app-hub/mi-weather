// The walkthrough's practice copy of mi. Weather, drawn with the app's own parts where they can stand alone (the main
// bar's buttons, the swipe rows, Settings' rows, the chips): the home page with two practice places, a sheet sliding in
// from its side (your places, the radar, Settings) with its Pill, and two cards to rearrange. Nothing here touches real
// data. Also the fingertip hint and the checklist line (mi-brand §3 "The walkthrough"), as mi. Sports has them.
package com.jlees.miweather.onboarding

import com.jlees.miweather.R

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.*
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import com.jlees.miweather.ui.common.*
import com.jlees.miweather.ui.settings.Item
import com.jlees.miweather.ui.settings.segment
import kotlin.math.PI
import kotlin.math.sin

/** The pages the main bar's Pill opens, and the side each comes in from (where the real ones do). */
internal enum class GuideSheet(@androidx.annotation.StringRes private val titleId: Int, val side: Side) {
    PLACES(R.string.places, Side.LEFT), RADAR(R.string.radar, Side.BOTTOM), SETTINGS(R.string.settings, Side.RIGHT);
    val title: String get() = str(titleId)
    /** Where it comes in from: [dx], [dy] the way a swipe that brings it in goes (its sign on each axis), [open] and [back] the fingertip's moves. */
    enum class Side(val dx: Int, val dy: Int, val open: Move, val back: Move) {
        LEFT(1, 0, Move.RIGHT, Move.LEFT), RIGHT(-1, 0, Move.LEFT, Move.RIGHT), BOTTOM(0, -1, Move.UP, Move.DOWN)
    }
}

/** Which way the fingertip hint moves. */
internal enum class Move { HOLD, UP, DOWN, LEFT, RIGHT }

/** A practice place: its name, where, the temperature, its sky and what that's called. */
internal class GuidePlace(@androidx.annotation.StringRes private val nameId: Int, @androidx.annotation.StringRes private val detailId: Int, val temp: String, val sky: String, @androidx.annotation.StringRes private val condId: Int, val here: Boolean = false) {
    val name: String get() = str(nameId)
    val detail: String get() = str(detailId)
    val cond: String get() = str(condId)
}

internal val GUIDE_PLACES = listOf(
    GuidePlace(R.string.brooklyn, R.string.new_york_united_states, "64°", "partly_cloudy_day", R.string.partly_cloudy, here = true),
    GuidePlace(R.string.paris, R.string.le_de_france_france, "57°", "rainy", R.string.light_rain),
    GuidePlace(R.string.tokyo, R.string.japan, "71°", "clear_day", R.string.clear_2),
)

/**
 * The copy's home page: the place, its temperature and sky, and two cards ([cards], in their order) to rearrange.
 * [shift] slides it sideways as a swipe takes it to the next place; [pull] (dp) and [refreshing] are pull to refresh.
 */
@Composable
internal fun GuideHome(
    place: GuidePlace, shift: Float, pull: Float, refreshing: Boolean, cards: List<Pair<String, String>>, lifted: String?, lift: androidx.compose.ui.geometry.Offset,
    onTop: (Rect) -> Unit, onCard: (String, Rect) -> Unit, swipe: Modifier, cardDrag: (String) -> Modifier,
) {
    val ui = LocalUi.current
    val topPad = with(LocalDensity.current) { WindowInsets.statusBars.getTop(this).toDp() }
    // (hidden from TalkBack: a practice copy for the fingers; the caption says what each step is)
    Box(Modifier.fillMaxSize().clearAndSetSemantics {}) {
        // the sky, softly, as Color Style › Weather draws it
        Box(Modifier.fillMaxWidth().height(320.dp).background(Brush.verticalGradient(listOf(Color(0xFF4A78B8).copy(alpha = if (ui.isDark) 0.45f else 0.25f), Color.Transparent))))
        Column(Modifier.fillMaxSize().padding(top = topPad).onGloballyPositioned { onTop(it.boundsInRoot()) }.then(swipe)) {
            Column(Modifier.fillMaxWidth().graphicsLayer { translationX = shift }) {
                Column(Modifier.padding(start = 24.dp, end = 24.dp, top = 16.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        if (place.here) Sym("near_me", 20f, ui.cs.onSurface, Modifier.padding(end = 6.dp))
                        Txt(place.name, 30f, ui.cs.onSurface, ui.extrabold, maxLines = 1)
                    }
                    Txt(place.detail + str(R.string.updated_just_now), 13f, ui.cs.onSurfaceVariant, ui.regular, lineHeight = 18f, maxLines = 1)
                    Row(Modifier.padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        GUIDE_PLACES.forEach { p -> Box(Modifier.size(6.dp).clip(CircleShape).background(ui.cs.onSurface.copy(alpha = if (p === place) 0.8f else 0.25f))) }
                    }
                }
                Row(Modifier.padding(start = 24.dp, end = 24.dp, top = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                    Txt(place.temp, 96f, ui.cs.onSurface, ui.extrabold, maxLines = 1)
                    Sym(place.sky, 64f, ui.cs.onSurface, Modifier.padding(start = 16.dp))
                }
                Txt(place.cond, 22f, ui.cs.onSurface, ui.bold, Modifier.padding(horizontal = 24.dp), maxLines = 1)
                Txt(str(R.string.feels_like_x_h_68_l, place.temp), 15f, ui.cs.onSurfaceVariant, ui.semibold, Modifier.padding(horizontal = 24.dp, vertical = 2.dp), maxLines = 1)
            }
            // two cards, as the real ones sit under the 16 days
            Row(Modifier.padding(start = 20.dp, end = 20.dp, top = 24.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                cards.forEach { (icon, title) -> key(title) {
                    val up = lifted == title
                    Column(
                        Modifier.weight(1f).zIndex(if (up) 1f else 0f).onGloballyPositioned { onCard(title, it.boundsInRoot()) }.then(cardDrag(title))
                            .graphicsLayer { if (up) { translationX = lift.x; translationY = lift.y; scaleX = 1.02f; scaleY = 1.02f; shadowElevation = 8.dp.toPx(); shape = RoundedCornerShape(ui.radius.coerceAtMost(20).dp) } }
                            .clip(RoundedCornerShape(ui.radius.coerceAtMost(20).dp)).background(ui.cs.surfaceContainerHighest).heightIn(min = 112.dp).padding(16.dp),
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Sym(icon, 18f, ui.cs.primary, Modifier.padding(end = 8.dp))
                            Txt(title, 13f, ui.cs.onSurfaceVariant, ui.semibold, maxLines = 1)
                        }
                        Txt(if (icon == "air") str(R.string.t_12_mph) else "78%", 26f, ui.cs.onSurface, ui.extrabold, Modifier.padding(top = 6.dp), maxLines = 1)
                    }
                } }
            }
        }
        // the refresh spinner, coming down with the pull
        if (pull > 0f || refreshing) Box(
            Modifier.align(Alignment.TopCenter).padding(top = topPad + 8.dp).graphicsLayer { translationY = (if (refreshing) 56f else pull.coerceAtMost(96f)).dp.toPx() }
                .size(40.dp).shadow(4.dp, CircleShape).background(ui.cs.surfaceContainerHigh, CircleShape).padding(8.dp),
        ) {
            if (refreshing) com.jlees.miweather.ui.common.Spinner(Modifier.fillMaxSize(), strokeWidth = 3.dp)
            else CircularProgressIndicator({ (pull / 80f).coerceIn(0f, 1f) }, Modifier.fillMaxSize(), strokeWidth = 3.dp)
        }
    }
}

/** A copy of [sheet], [p] of the way in from its side, with its Pill (its swipe: [pillSwipe]) at the bottom. */
@Composable
internal fun GuideSheetView(sheet: GuideSheet, p: Float, onPill: (Rect) -> Unit, onRow: (Rect) -> Unit, onRemove: () -> Unit, pillSwipe: Modifier) {
    val ui = LocalUi.current
    val places = remember { mutableStateListOf(*GUIDE_PLACES.drop(1).toTypedArray()) }
    Box(
        Modifier.fillMaxSize().zIndex(6f).clearAndSetSemantics {}
            .graphicsLayer {
                translationX = -sheet.side.dx * size.width * (1f - p)
                translationY = -sheet.side.dy * size.height * (1f - p)
                shadowElevation = 8.dp.toPx()
            }
            .background(if (sheet == GuideSheet.RADAR) Color(if (ui.isDark) 0xFF0E1013 else 0xFFF2EFE9) else ui.cs.surfaceContainerLow).blockTouches()
            .windowInsetsPadding(WindowInsets.systemBars),
    ) {
        when (sheet) {
            GuideSheet.RADAR -> {
                // a map's worth of rain, and the layers along the top
                Box(Modifier.align(Alignment.Center).size(260.dp).background(Brush.radialGradient(listOf(Color(0xFF4FC3F7).copy(alpha = 0.55f), Color(0xFF26A69A).copy(alpha = 0.25f), Color.Transparent))))
                // the layers, just above the radar's Pill, as the real page has them
                Box(
                    Modifier.align(Alignment.BottomCenter).padding(start = 10.dp, end = 10.dp, bottom = 90.dp).fillMaxWidth().shadow(6.dp, CircleShape).clip(CircleShape)
                        .background(ui.cs.surfaceContainerHigh).padding(6.dp),
                ) {
                    // (the real radar's layers, as NOAA's opens (no Snow apart), so the copy follows it: it showed two of four)
                    val layers = com.jlees.miweather.radar.RadarLayer.entries.filter { it != com.jlees.miweather.radar.RadarLayer.SNOW }
                    ConnectedIconChoice(layers.mapIndexed { i, l -> Triple(i, if (l == com.jlees.miweather.radar.RadarLayer.RAIN) str(R.string.precipitation) else l.label, l.icon) }, 0) {}
                }
            }
            else -> Column(Modifier.fillMaxWidth()) {
                SheetHeader(sheet.title)
                Column(Modifier.padding(horizontal = 20.dp)) {
                    if (sheet == GuideSheet.PLACES) {
                        Txt(str(R.string.my_location), 15f, ui.cs.primary, ui.bold, Modifier.padding(start = 8.dp, top = 8.dp, bottom = 10.dp))
                        GuideRow(GUIDE_PLACES.first())
                        Txt(str(R.string.your_places), 15f, ui.cs.primary, ui.bold, Modifier.padding(start = 8.dp, top = 20.dp, bottom = 10.dp))
                        // the app's own swipe row: left removes it (here the practice place just leaves the list)
                        places.forEachIndexed { i, pl -> key(pl.name) {
                            SwipeActionRow(64.dp, onDelete = { places.remove(pl); onRemove() }, Modifier.then(if (i == 0) Modifier.onGloballyPositioned { onRow(it.boundsInRoot()) } else Modifier)) { GuideRow(pl) }
                        } }
                    } else listOf(
                        Triple("straighten", str(R.string.units), str(R.string.how_temperatures_and_measures_appear)), Triple("cloud", str(R.string.forecast), str(R.string.where_the_forecast_comes_from_and)),
                        Triple("notifications", str(R.string.notifications), str(R.string.how_mi_weather_tells_you_about)), Triple("palette", str(R.string.look_feel), str(R.string.colors_ui_and_haptics)),
                    ).forEachIndexed { i, (icon, title, sub) -> Box(Modifier.segment(i, 4)) { Item(icon, title, sub, trailing = { Sym("chevron_right", 22f, ui.cs.onSurfaceVariant) }) } }
                }
            }
        }
        if (sheet == GuideSheet.RADAR) GuideRadarPill(Modifier.align(Alignment.BottomCenter), onPill, pillSwipe)
        else GuidePill(if (sheet == GuideSheet.PLACES) str(R.string.search_places) else str(R.string.search), Modifier.align(Alignment.BottomCenter), onPill, pillSwipe)
    }
}

/** A place as the list shows it: its sky in the round tile, its name over where, its temperature. */
@Composable
private fun GuideRow(p: GuidePlace) {
    val ui = LocalUi.current
    Row(Modifier.fillMaxWidth().height(64.dp).background(ui.cs.surfaceContainerLow).padding(horizontal = 15.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(44.dp).clip(CircleShape).background(ui.cs.surfaceContainerHighest), contentAlignment = Alignment.Center) { Sym(p.sky, 24f, ui.cs.onSurface) }
        Column(Modifier.padding(start = 15.dp).weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (p.here) Sym("near_me", 14f, ui.cs.primary, Modifier.padding(end = 4.dp))
                Txt(p.name, 16f, ui.cs.onSurface, ui.bold, maxLines = 1)
            }
            Txt(p.cond + " · " + p.detail, 12f, ui.cs.onSurfaceVariant, ui.regular, maxLines = 1)
        }
        Txt(p.temp, 16f, ui.cs.onSurface, ui.extrabold, Modifier.padding(start = 8.dp))
    }
}

/** A sheet's header: its title, and the tonal close button. */
@Composable
private fun SheetHeader(title: String) {
    val ui = LocalUi.current
    Row(Modifier.fillMaxWidth().padding(start = 24.dp, end = 12.dp, top = 16.dp, bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        Txt(title, 28f, ui.cs.onSurface, ui.extrabold, Modifier.weight(1f), maxLines = 1)
        Box(Modifier.size(48.dp).clip(CircleShape).background(ui.cs.secondaryContainer), contentAlignment = Alignment.Center) { Sym("close", 24f, ui.cs.onSecondaryContainer) }
    }
}

/** A sheet's search Pill, where the real one sits: the search field inside the darker outer area. */
@Composable
private fun GuidePill(text: String, modifier: Modifier, onPill: (Rect) -> Unit, swipe: Modifier) {
    val ui = LocalUi.current
    // rounded as the real one is (SheetSearchPill): fully at Round, twice the Corners radius below that
    val shape = RoundedCornerShape(if (ui.radius >= 20) 35.dp else (ui.radius * 2).dp)
    Box(
        modifier.fillMaxWidth().padding(start = 10.dp, end = 10.dp, bottom = 10.dp).height(70.dp)
            .onGloballyPositioned { onPill(it.boundsInRoot()) }.then(swipe)
            .shadow(10.dp, shape).clip(shape).background(ui.pillBar).padding(horizontal = 10.dp),
        contentAlignment = Alignment.Center,
    ) { GuideField(text) }
}

/** The radar's own Pill: the time (no play button, as the real one has none). */
@Composable
private fun GuideRadarPill(modifier: Modifier, onPill: (Rect) -> Unit, swipe: Modifier) {
    val ui = LocalUi.current
    Row(
        modifier.fillMaxWidth().padding(start = 10.dp, end = 10.dp, bottom = 10.dp).height(70.dp)
            .onGloballyPositioned { onPill(it.boundsInRoot()) }.then(swipe)
            .shadow(10.dp, RoundedCornerShape(35.dp)).clip(RoundedCornerShape(35.dp)).background(ui.pillBar).padding(start = 22.dp, end = 20.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Txt(str(R.string.t_3_40_pm_now), 14f, ui.cs.onSurface, ui.semibold, maxLines = 1)
    }
}

/** The copy's search field: the Pill's lighter field with the search symbol and [text]. */
@Composable
internal fun GuideField(text: String, modifier: Modifier = Modifier.fillMaxWidth()) {
    val ui = LocalUi.current
    Row(modifier.height(49.dp).background(ui.pillField, RoundedCornerShape((ui.radius * 1.5f).dp)).padding(start = 16.dp), verticalAlignment = Alignment.CenterVertically) {
        Sym("search", 24f, ui.cs.onSurfaceVariant, Modifier.padding(end = 12.dp))
        Txt(text, 16f, ui.cs.onSurfaceVariant, ui.semibold, maxLines = 1)
    }
}

/** A translucent fingertip acting out [move] over [at], on a loop (1400 ms a pass). */
@Composable
internal fun FingerHint(move: Move, at: Rect) {
    val ui = LocalUi.current
    // with animations off, still half-way along its move (no loop of our own then), so it still shows where and which way
    val moving = if (animationsOff()) null else rememberInfiniteTransition("hint").animateFloat(0f, 1f, infiniteRepeatable(tween(1400, easing = LinearEasing)), "t")
    val size = 30.dp
    Box(
        // read as it draws (graphicsLayer), so the loop redraws the fingertip without recomposing anything
        Modifier.zIndex(10f).graphicsLayer {
            val t = moving?.value ?: 0.5f
            // (down starts above: a Pill at the bottom has little room below it)
            val (x, y) = when (move) { Move.HOLD -> 0f to 0f; Move.UP -> 0f to -110f * t; Move.DOWN -> 0f to -70f + 100f * t; Move.RIGHT -> 90f * t to 0f; Move.LEFT -> -90f * t to 0f }
            val half = size.toPx() / 2
            translationX = at.center.x - half + x.dp.toPx()
            translationY = at.center.y - half + y.dp.toPx()
            val s = if (move == Move.HOLD) 1f - 0.2f * (if (t < 0.7f) t / 0.7f else 1f) else 1f
            scaleX = s; scaleY = s
            alpha = if (move == Move.HOLD) 0.7f else 0.8f * sin(PI * t).toFloat()
        }.size(size).clip(CircleShape).background(Color.White.copy(alpha = 0.6f)).border(2.dp, ui.cs.primary, CircleShape),
    )
}

/** One line of a step's checklist: an empty circle, then a check that pops once it's done. */
@Composable
internal fun Check(label: String, on: Boolean) {
    val ui = LocalUi.current
    val circle by animateColorAsState(if (on) ui.cs.primary else Color.Transparent, label = "check")
    val pop = popScale(on)
    Row(verticalAlignment = Alignment.CenterVertically) {
        Box(
            Modifier.size(22.dp).graphicsLayer { scaleX = pop; scaleY = pop }.clip(CircleShape).background(circle).border(2.dp, if (on) ui.cs.primary else ui.cs.outline, CircleShape),
            contentAlignment = Alignment.Center,
        ) { if (on) Sym("check", 16f, ui.cs.onPrimary) }
        Txt(label, 14f, if (on) ui.cs.onSurface else ui.cs.onSurfaceVariant, ui.semibold, Modifier.padding(start = 10.dp))
    }
}
