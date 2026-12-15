// Copyright (c) 2026 Evilenor. All rights reserved. See LICENSE.
package com.evilenor.clean

/**
 * First-fit placement of Bento tiles on a grid with [cols] columns. Pure Kotlin (unit tested).
 * Each tile is (w, h) in cells: Small 1x1, Wide 2x1, Tall 1x2.
 */
object GridPlan {
    class Cell(val col: Int, val row: Int, val w: Int, val h: Int)

    fun place(sizes: List<IntArray>, cols: Int = 2): List<Cell> {
        val used = ArrayList<BooleanArray>()
        fun ensure(rows: Int) {
            while (used.size < rows) used.add(BooleanArray(cols))
        }
        val out = ArrayList<Cell>(sizes.size)
        for (s in sizes) {
            val w = s[0].coerceIn(1, cols)
            val h = s[1].coerceAtLeast(1)
            var row = 0
            var placed: Cell? = null
            while (placed == null) {
                ensure(row + h)
                for (c in 0..(cols - w)) {
                    var free = true
                    loop@ for (r in row until row + h) {
                        for (cc in c until c + w) {
                            if (used[r][cc]) {
                                free = false
                                break@loop
                            }
                        }
                    }
                    if (free) {
                        for (r in row until row + h) for (cc in c until c + w) used[r][cc] = true
                        placed = Cell(c, row, w, h)
                        break
                    }
                }
                row++
            }
            out.add(checkNotNull(placed))
        }
        return out
    }

    /** Number of rows the plan needs. */
    fun rows(cells: List<Cell>): Int = cells.maxOfOrNull { it.row + it.h } ?: 0
}
