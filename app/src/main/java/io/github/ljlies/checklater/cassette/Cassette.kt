// SPDX-FileCopyrightText: 2026 LjL
// SPDX-License-Identifier: GPL-3.0-or-later

package io.github.ljlies.checklater.cassette

import org.json.JSONArray
import org.json.JSONObject
import java.security.MessageDigest
import java.time.LocalDate
import java.time.YearMonth

/**
 * One read of a cassette's tag: an NXP ICODE SLI (ISO 15693) with 28 blocks of 4 bytes.
 *
 * Blocks 0-21 hold the lot's data (calibration, lot expiry) and are locked at the factory: the
 * lot expiry is the last byte of block 8, a count of months (see [lotExpiryMonth]).
 * Blocks 22-23 are the only writable ones: the meter keeps its [MeterState] there.
 * docs/chip.md has the rest of what is known about the chip, and how it was found.
 */
class CassetteDump(
    /** As Android reports it: least significant byte first (like Metrodroid's tagId). */
    val uid: ByteArray,
    val sysInfo: ByteArray?,
    val blocks: List<ByteArray>,
    /** Per-block write lock, or null if the tag didn't say. */
    val locked: List<Boolean>?,
    val time: Long,
) {
    val uidHex: String get() = uid.hex()

    /** A cassette: 28 blocks of 4 bytes, and lot data whose checksums are right. */
    val isCassette: Boolean get() = blocks.size == BLOCKS && blocks.all { it.size == 4 } && lotDataOk

    /**
     * The lot data carries two CRC-16/KERMIT checksums, stored little-endian: block 0 is two bytes
     * and their checksum, and the last two bytes of block 21 are the checksum of everything from
     * block 1 up to them.
     */
    val lotDataOk: Boolean
        get() {
            if (blocks.size < STATE_BLOCK) return false
            val data = blocks.take(STATE_BLOCK).fold(ByteArray(0)) { a, b -> a + b }
            fun stored(at: Int) = (data[at].toInt() and 0xff) or ((data[at + 1].toInt() and 0xff) shl 8)
            return MeterState.crc16Kermit(data.copyOfRange(0, 2)) == stored(2) &&
                MeterState.crc16Kermit(data.copyOfRange(4, data.size - 2)) == stored(data.size - 2)
        }

    val state: MeterState get() = MeterState.decode(blocks[STATE_BLOCK], blocks[STATE_BLOCK + 1])

    /**
     * The month the lot expires, as printed on the box: the last byte of block 8 counts months
     * from 2020-05 (0x2c is 2024-01, 0x58 is 2027-09, on two lots whose boxes say so).
     */
    val lotExpiryMonth: YearMonth?
        get() = if (blocks.size > EXPIRY_BLOCK && blocks[EXPIRY_BLOCK].size == 4)
            EXPIRY_EPOCH.plusMonths((blocks[EXPIRY_BLOCK][3].toInt() and 0xff).toLong()) else null

    /** The last day of [lotExpiryMonth], for a cassette (null for anything else). */
    val lotExpiry: LocalDate? get() = lotExpiryMonth?.takeIf { isCassette }?.atEndOfMonth()

    /** Identifies the lot: a short hash of the locked lot data (blocks 0-21). */
    val lotKey: String
        get() {
            val md = MessageDigest.getInstance("SHA-256")
            for (i in 0 until STATE_BLOCK) md.update(blocks[i])
            return md.digest().copyOf(6).hex()
        }

    fun toJson(): JSONObject = JSONObject().apply {
        put("tagId", uid.hex())
        put("timeInMillis", time)
        put("sysInfo", sysInfo?.hex() ?: JSONObject.NULL)
        put("pages", JSONArray().apply {
            blocks.forEachIndexed { i, b ->
                put(JSONObject().apply {
                    put("block", i)
                    put("data", b.hex())
                    put("locked", locked?.get(i) ?: JSONObject.NULL)
                })
            }
        })
    }

    companion object {
        const val BLOCKS = 28
        const val STATE_BLOCK = 22
        const val EXPIRY_BLOCK = 8
        val EXPIRY_EPOCH: YearMonth = YearMonth.of(2020, 5)

        fun fromJson(o: JSONObject): CassetteDump {
            val pages = o.getJSONArray("pages")
            val blocks = (0 until pages.length()).map { pages.getJSONObject(it).getString("data").unhex() }
            val locked = (0 until pages.length()).map { pages.getJSONObject(it).opt("locked") }
                .takeIf { l -> l.all { it is Boolean } }?.map { it as Boolean }
            return CassetteDump(
                uid = o.getString("tagId").unhex(),
                sysInfo = o.optString("sysInfo").takeIf { it.isNotEmpty() && it != "null" }?.unhex(),
                blocks = blocks,
                locked = locked,
                time = o.optLong("timeInMillis"),
            )
        }
    }
}

/**
 * The 5 bytes the meter writes into blocks 22-23 when it first winds a cassette's tape:
 *
 *  - bytes 0-1: first-use date, 16-bit little-endian: bits 15-9 year-2000, 8-5 month-1, 4-0 day-1
 *  - byte 2: tests used (0-50)
 *  - bytes 3-4: CRC-16/KERMIT of bytes 0-2, little-endian
 *
 * A new cassette is all zeros (which is also a valid CRC). The meter treats the cassette as
 * usable until first use + 89 days (90 days counting the first one). An impossible date makes it
 * report the cassette as defective; a wrong CRC, as having no tests left.
 */
class MeterState private constructor(
    val rawDate: Int,
    val used: Int,
    val crcOk: Boolean,
    private val block23Tail: ByteArray,
) {
    val isNew: Boolean get() = rawDate == 0 && used == 0 && crcOk

    /** Null for a new cassette or an impossible date. */
    val firstUse: LocalDate? get() = if (isNew) null else unpack(rawDate)

    val testsLeft: Int get() = (TESTS - used).coerceAtLeast(0)

    /** The last day the meter accepts the cassette, from the first use. */
    val lastDay: LocalDate? get() = firstUse?.plusDays(IN_USE_DAYS - 1L)

    /** The meter would reject these contents outright. */
    val unreadable: Boolean get() = !crcOk || (!isNew && firstUse == null) || used > TESTS

    /** Blocks 22 and 23 with [date] as the first use; the test count is kept. */
    fun withFirstUse(date: LocalDate): Pair<ByteArray, ByteArray> {
        val raw = pack(date)
        val d = byteArrayOf(raw.toByte(), (raw shr 8).toByte(), used.toByte())
        val c = crc16Kermit(d)
        return byteArrayOf(d[0], d[1], d[2], c.toByte()) to
            byteArrayOf((c shr 8).toByte(), block23Tail[0], block23Tail[1], block23Tail[2])
    }

    companion object {
        const val TESTS = 50
        const val IN_USE_DAYS = 90

        fun decode(block22: ByteArray, block23: ByteArray): MeterState {
            val raw = (block22[0].toInt() and 0xff) or ((block22[1].toInt() and 0xff) shl 8)
            val used = block22[2].toInt() and 0xff
            val stored = (block22[3].toInt() and 0xff) or ((block23[0].toInt() and 0xff) shl 8)
            val ok = crc16Kermit(block22.copyOf(3)) == stored
            return MeterState(raw, used, ok, block23.copyOfRange(1, 4))
        }

        fun pack(d: LocalDate): Int {
            require(d.year in 2000..2127) { "year out of range" }
            return ((d.year - 2000) shl 9) or ((d.monthValue - 1) shl 5) or (d.dayOfMonth - 1)
        }

        fun unpack(raw: Int): LocalDate? = try {
            LocalDate.of(2000 + (raw shr 9), ((raw shr 5) and 15) + 1, (raw and 31) + 1)
        } catch (e: java.time.DateTimeException) {
            null
        }

        fun crc16Kermit(data: ByteArray): Int {
            var c = 0
            for (x in data) {
                c = c xor (x.toInt() and 0xff)
                repeat(8) { c = if (c and 1 != 0) (c ushr 1) xor 0x8408 else c ushr 1 }
            }
            return c and 0xffff
        }
    }
}

/** How the cassette stands on [today], with the lot expiry if known. */
enum class Status { NEW, IN_USE, PERIOD_OVER, USED_UP, LOT_EXPIRED, UNREADABLE }

fun MeterState.status(today: LocalDate, lotExpiry: LocalDate?): Status = when {
    unreadable -> Status.UNREADABLE
    lotExpiry != null && today > lotExpiry -> Status.LOT_EXPIRED
    testsLeft == 0 -> Status.USED_UP
    isNew -> Status.NEW
    lastDay!! < today -> Status.PERIOD_OVER
    else -> Status.IN_USE
}

/**
 * The first-use date that extends the cassette by [days], never later than [today] (a date in
 * the future isn't something the meter ever writes). Null when it can't be moved later.
 */
fun MeterState.extendedFirstUse(today: LocalDate, days: Int): LocalDate? {
    val f = firstUse ?: return null
    if (unreadable || testsLeft == 0) return null
    val t = minOf(f.plusDays(days.toLong()), today)
    return t.takeIf { it > f }
}

fun ByteArray.hex(): String = joinToString("") { "%02x".format(it.toInt() and 0xff) }

fun String.unhex(): ByteArray = ByteArray(length / 2) { substring(2 * it, 2 * it + 2).toInt(16).toByte() }
