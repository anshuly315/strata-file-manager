package app.strata.vfs

/**
 * Lays out sizes as rectangles whose areas match them, kept as close to square as can be (the
 * "squarified" treemap of Bruls, Huizing and van Wijk), as Ordo and WinDirStat draw storage.
 */
object Treemap {
    data class Box(val x: Float, val y: Float, val w: Float, val h: Float) {
        operator fun contains(p: Pair<Float, Float>): Boolean = p.first >= x && p.first < x + w && p.second >= y && p.second < y + h
    }

    /**
     * Boxes for [sizes] (any order; zero and negative sizes get an empty box) inside [area].
     * The result is in the same order as [sizes].
     */
    fun layout(sizes: List<Double>, area: Box): List<Box> {
        val out = arrayOfNulls<Box>(sizes.size)
        val order = sizes.indices.filter { sizes[it] > 0 }.sortedByDescending { sizes[it] }
        val total = order.sumOf { sizes[it] }
        if (total <= 0 || area.w <= 0 || area.h <= 0) return sizes.map { Box(area.x, area.y, 0f, 0f) }
        // Sizes scaled to areas.
        val scale = area.w.toDouble() * area.h / total
        var free = area
        var row = ArrayList<Int>()
        fun area(i: Int) = sizes[i] * scale
        fun worst(items: List<Int>, side: Double): Double {
            if (items.isEmpty()) return Double.MAX_VALUE
            val sum = items.sumOf { area(it) }
            val max = items.maxOf { area(it) }
            val min = items.minOf { area(it) }
            return maxOf(side * side * max / (sum * sum), sum * sum / (side * side * min))
        }
        fun place(items: List<Int>) {
            val sum = items.sumOf { area(it) }
            if (free.w >= free.h) {
                // A column down the left side.
                val width = (sum / free.h).toFloat().coerceAtMost(free.w)
                var y = free.y
                for (i in items) {
                    val h = (area(i) / width).toFloat()
                    out[i] = Box(free.x, y, width, h)
                    y += h
                }
                free = Box(free.x + width, free.y, free.w - width, free.h)
            } else {
                // A row along the top.
                val height = (sum / free.w).toFloat().coerceAtMost(free.h)
                var x = free.x
                for (i in items) {
                    val w = (area(i) / height).toFloat()
                    out[i] = Box(x, free.y, w, height)
                    x += w
                }
                free = Box(free.x, free.y + height, free.w, free.h - height)
            }
        }
        for (i in order) {
            val side = minOf(free.w, free.h).toDouble()
            if (row.isEmpty() || worst(row + i, side) <= worst(row, side)) {
                row.add(i)
            } else {
                place(row)
                row = arrayListOf(i)
            }
        }
        if (row.isNotEmpty()) place(row)
        return sizes.indices.map { out[it] ?: Box(area.x, area.y, 0f, 0f) }
    }
}
