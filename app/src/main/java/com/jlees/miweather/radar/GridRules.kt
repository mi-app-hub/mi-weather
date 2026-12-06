// Where the radar's areas sit: the grid of points the forecast layers sample NOAA's GFS at (a little larger than the map
// on screen, made again only when the map has moved or zoomed well away from it) and Smooth's fixed lattice. Pure.
package com.jlees.miweather.radar

import kotlin.math.abs

/**
 * A memory cache's size on this phone: [share] of the app's heap, at most [cap] bytes. The radar's caches were fixed
 * sizes, about 150 MB in all, and ran a 48 MB heap (Android 8's smaller phones) out of memory while panning (found
 * 2026-12-06): each now takes its share of what the phone gives, up to what it took before.
 */
fun heapShare(share: Double, cap: Long, heap: Long = Runtime.getRuntime().maxMemory()): Int = minOf(cap, (heap * share).toLong()).toInt()

/** A part of the world in world units (0..1 across at zoom 0), with the zoom its grid was made for. */
data class Area(val left: Double, val top: Double, val right: Double, val bottom: Double, val zoom: Float) {
    fun contains(o: Area) = o.left >= left && o.right <= right && o.top >= top && o.bottom <= bottom
    /** How much of [view] this covers (0 … 1). */
    fun covering(view: Area): Double {
        val w = (minOf(right, view.right) - maxOf(left, view.left)).coerceAtLeast(0.0)
        val h = (minOf(bottom, view.bottom) - maxOf(top, view.top)).coerceAtLeast(0.0)
        return w * h / ((view.right - view.left) * (view.bottom - view.top)).coerceAtLeast(1e-18)
    }
}

/** The map on screen: centre [cx],[cy], [zoom], a [w] × [h] pixel view, [tilePx] a tile's size at whole zooms. */
fun viewArea(cx: Double, cy: Double, zoom: Float, w: Float, h: Float, tilePx: Float): Area {
    val world = tilePx * Math.pow(2.0, zoom.toDouble())
    val hw = w / 2 / world; val hh = h / 2 / world
    return Area(cx - hw, (cy - hh).coerceAtLeast(0.0), cx + hw, (cy + hh).coerceAtMost(1.0), zoom)
}

/**
 * The area a grid (and Smooth's rain) covers for [view]: at least a sixth more on every side, so a little panning needs
 * nothing new; and on a fixed lattice (steps of a sixth of the view, the zoom by quarter levels), so the same place
 * always gives the same area, and what was made for it is found again rather than made afresh (the user's ask,
 * 2026-12-05: panning back shows what was loaded).
 */
fun gridArea(view: Area): Area {
    val zs = kotlin.math.floor(view.zoom * 4f) / 4f
    // the view's size at the lattice's zoom (a touch larger than it is): its size at zoom 0 is the screen's, the same for
    // every view, so rounded (to a millionth) it gives the very same lattice, to the last bit, whatever the view
    fun atZero(d: Double) = Math.round(d * Math.pow(2.0, view.zoom.toDouble()) * 1e6) / 1e6
    val scale = Math.pow(2.0, -zs.toDouble())
    val vw = atZero(view.right - view.left) * scale; val vh = atZero(view.bottom - view.top) * scale
    val sx = vw / 6; val sy = vh / 6
    val left = kotlin.math.floor((view.left - sx) / sx) * sx; val top = kotlin.math.floor((view.top - sy) / sy) * sy
    return Area(left, top.coerceAtLeast(0.0), left + vw * 4 / 3 + sx, (top + vh * 4 / 3 + sy).coerceAtMost(1.0), zs)
}

/** Whether the map has left [have]'s grid behind: gone past its edge, or zoomed 1.5 levels or more away. */
fun needsGrid(have: Area?, view: Area): Boolean = have == null || abs(have.zoom - view.zoom) >= 1.5f || !have.contains(view)

/** Each point of a [rows] × [cols] grid over [a], row by row from the north-west: its latitude and longitude. */
fun gridPoints(a: Area, rows: Int, cols: Int): Pair<List<Double>, List<Double>> {
    val lats = ArrayList<Double>(); val lons = ArrayList<Double>()
    for (r in 0 until rows) for (c in 0 until cols) {
        val y = a.top + (a.bottom - a.top) * r / (rows - 1); val x = a.left + (a.right - a.left) * c / (cols - 1)
        lats += latOf(y); lons += lonOf(x.mod(1.0))
    }
    return lats to lons
}
