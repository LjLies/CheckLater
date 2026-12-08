// SPDX-FileCopyrightText: 2026 LjL
// SPDX-License-Identifier: GPL-3.0-or-later

package io.github.ljlies.checklater

import io.github.ljlies.checklater.cassette.CassetteDump
import io.github.ljlies.checklater.cassette.unhex
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.YearMonth

/** Recognising a cassette by its lot data checksums, and its lot expiry, on two real lots. */
class CassetteDumpTest {
    private val lotA = ("3020a097 d85a3213 1e461e46 672832a5 0a140c0e 10121411 1f640a0a 06581a16 0d090a2c 059a8876 " +
        "1bdf407e f800f1dd 00f1f1a9 45ffffff 7cffff2a 488bbd00 0006787c 00000023 3d464342 30240032 3c010f28 0000ae0d").split(" ")
    private val lotB = ("3020a097 ff5a3212 1e461e46 642832a5 0a140c0e 10121411 1f640a0a 0658d2d5 cd0a0a58 b51a8559 " +
        "1bef407e f800f1dd 00f1f1a9 45ffffff 79ffff29 4783b100 0006787c 0000001d 3844433d 35250032 3c010f28 0000df27").split(" ")

    private fun dump(lot: List<String>, tail: List<String> = List(6) { "00000000" }) = CassetteDump(
        uid = "8ff4258d000104e0".unhex(), sysInfo = null,
        blocks = (lot + tail).map { it.unhex() }, locked = null, time = 0,
    )

    @Test
    fun realLotsAreCassettes() {
        assertTrue(dump(lotA).isCassette)
        assertTrue(dump(lotB).isCassette)
        assertNotEquals(dump(lotA).lotKey, dump(lotB).lotKey)
    }

    @Test
    fun lotExpiry() {
        // As printed on the boxes
        assertEquals(YearMonth.of(2024, 1), dump(lotA).lotExpiryMonth)
        assertEquals(YearMonth.of(2027, 9), dump(lotB).lotExpiryMonth)
        assertEquals(LocalDate.of(2027, 9, 30), dump(lotB).lotExpiry)
        assertNull(dump(lotA.toMutableList().also { it[9] = "059a8877" }).lotExpiry)
    }

    @Test
    fun otherTagsAreNot() {
        // One byte changed in the lot data
        assertFalse(dump(lotA.toMutableList().also { it[9] = "059a8877" }).isCassette)
        // A blank or differently sized tag
        assertFalse(dump(List(22) { "00000000" }.toMutableList().also { it[0] = "11111111" }).isCassette)
        assertFalse(dump(lotA, List(2) { "00000000" }).isCassette)
    }
}
