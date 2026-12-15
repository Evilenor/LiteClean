// Copyright (c) 2026 Evilenor. All rights reserved. See LICENSE.
package com.evilenor.clean

import org.junit.Assert.assertEquals
import org.junit.Test

class GridPlanTest {
    private fun s(w: Int, h: Int) = intArrayOf(w, h)

    private fun at(c: GridPlan.Cell) = listOf(c.col, c.row, c.w, c.h)

    @Test
    fun wideThenTwoSmall() {
        val cells = GridPlan.place(listOf(s(2, 1), s(1, 1), s(1, 1)))
        assertEquals(listOf(0, 0, 2, 1), at(cells[0]))
        assertEquals(listOf(0, 1, 1, 1), at(cells[1]))
        assertEquals(listOf(1, 1, 1, 1), at(cells[2]))
        assertEquals(2, GridPlan.rows(cells))
    }

    @Test
    fun tallSitsBesideTwoSmall() {
        val cells = GridPlan.place(listOf(s(1, 2), s(1, 1), s(1, 1)))
        assertEquals(listOf(0, 0, 1, 2), at(cells[0]))
        assertEquals(listOf(1, 0, 1, 1), at(cells[1]))
        assertEquals(listOf(1, 1, 1, 1), at(cells[2]))
        assertEquals(2, GridPlan.rows(cells))
    }

    @Test
    fun laterSmallFillsTheHole() {
        val cells = GridPlan.place(listOf(s(1, 1), s(2, 1), s(1, 1)))
        assertEquals(listOf(0, 0, 1, 1), at(cells[0]))
        assertEquals(listOf(0, 1, 2, 1), at(cells[1]))
        assertEquals(listOf(1, 0, 1, 1), at(cells[2]))
    }

    @Test
    fun emptyAndOversized() {
        assertEquals(0, GridPlan.rows(GridPlan.place(emptyList())))
        val cells = GridPlan.place(listOf(s(5, 1)))
        assertEquals(listOf(0, 0, 2, 1), at(cells[0]))
    }
}
