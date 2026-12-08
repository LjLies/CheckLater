// SPDX-FileCopyrightText: 2026 LjL
// SPDX-License-Identifier: GPL-3.0-or-later

package io.github.ljlies.checklater

import io.github.ljlies.checklater.cassette.MeterState
import io.github.ljlies.checklater.cassette.Status
import io.github.ljlies.checklater.cassette.extendedFirstUse
import io.github.ljlies.checklater.cassette.hex
import io.github.ljlies.checklater.cassette.status
import io.github.ljlies.checklater.cassette.unhex
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

/** Blocks 22-23 from real cassettes, and what the meter made of them. */
class MeterStateTest {
    private fun state(b22: String, b23: String) = MeterState.decode(b22.unhex(), b23.unhex())

    @Test
    fun decodesWhatTheMeterWrote() {
        // Written by the meter on its first winding, 2026-11-30
        val s = state("5d35010f", "a5000000")
        assertTrue(s.crcOk)
        assertEquals(LocalDate.of(2026, 11, 30), s.firstUse)
        assertEquals(1, s.used)
        assertEquals(49, s.testsLeft)
    }

    @Test
    fun decodesUsedUpCassettes() {
        // The second cassette was started two days after the first one's last day
        val a = state("ba2e328a", "52000000")
        val b = state("192f32e1", "ab000000")
        assertEquals(LocalDate.of(2023, 6, 27), a.firstUse)
        assertEquals(LocalDate.of(2023, 9, 24), a.lastDay)
        assertEquals(LocalDate.of(2023, 9, 26), b.firstUse)
        assertEquals(0, a.testsLeft)
        assertEquals(Status.USED_UP, a.status(LocalDate.of(2023, 7, 1), null))
    }

    @Test
    fun lastDayMatchesTheMeter() {
        // First use 2023-06-01: the meter showed 29 Aug 2023
        val s = state("a02e017d", "a7000000")
        assertEquals(LocalDate.of(2023, 8, 29), s.lastDay)
    }

    @Test
    fun impossibleDatesAndBadChecksumsAreUnreadable() {
        // Month 13: the meter said "defective" at once
        assertTrue(state("853501c2", "ec000000").unreadable)
        assertNull(state("853501c2", "ec000000").firstUse)
        // 50 -> 49 without fixing the checksum: the meter said 0 tests
        assertFalse(state("ba2e318a", "52000000").crcOk)
    }

    @Test
    fun newCassetteIsAllZeros() {
        val s = state("00000000", "00000000")
        assertTrue(s.isNew)
        assertEquals(50, s.testsLeft)
        assertEquals(Status.NEW, s.status(LocalDate.of(2026, 12, 1), null))
    }

    @Test
    fun rewritingKeepsCountAndProducesTheMeterFormat() {
        val s = state("e434018b", "aa000000")
        val (b22, b23) = s.withFirstUse(LocalDate.of(2026, 11, 30))
        assertEquals("5d35010f", b22.hex())
        assertEquals("a5000000", b23.hex())
        val (c22, c23) = s.withFirstUse(LocalDate.of(2023, 6, 1))
        assertEquals("a02e017d", c22.hex())
        assertEquals("a7000000", c23.hex())
    }

    @Test
    fun extendingNeverGoesPastToday() {
        val s = state("e434018b", "aa000000") // first use 2026-08-05
        val today = LocalDate.of(2026, 11, 30)
        assertEquals(LocalDate.of(2026, 9, 4), s.extendedFirstUse(today, 30))
        assertEquals(today, s.extendedFirstUse(today, 200))
        assertNull(state("5d35010f", "a5000000").extendedFirstUse(today, 30))
        assertEquals(Status.PERIOD_OVER, s.status(today, null))
        assertEquals(Status.LOT_EXPIRED, s.status(today, LocalDate.of(2024, 1, 30)))
    }
}
