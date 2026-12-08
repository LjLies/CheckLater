// SPDX-FileCopyrightText: 2026 LjL
// SPDX-License-Identifier: GPL-3.0-or-later

package io.github.ljlies.checklater.cassette

import android.nfc.Tag
import android.nfc.tech.NfcV
import java.io.IOException

/** One block to change: what it must hold now (or already hold [new]) and what to write. */
class BlockWrite(val block: Int, val old: ByteArray, val new: ByteArray)

sealed class WriteOutcome {
    /** Everything written and read back. */
    data class Done(val after: CassetteDump) : WriteOutcome()
    /** The tag isn't the one the write was prepared for. */
    data object OtherCassette : WriteOutcome()
    /** A block holds something else than expected: nothing was written. */
    data class Changed(val now: CassetteDump) : WriteOutcome()
}

/**
 * Raw ISO 15693 commands to the cassette's NXP ICODE SLI. Flags 0x22: addressed, high data rate;
 * Android adds the CRC. Only blocks 22-23 can be written, and the lock commands don't exist here:
 * locking a block is permanent.
 */
object CassetteIo {
    private const val READ_BLOCK = 0x20
    private const val WRITE_BLOCK = 0x21
    private const val SYSTEM_INFO = 0x2b
    private const val SECURITY_STATUS = 0x2c
    private val WRITABLE = 22..23

    class NotACassette : IOException("Not an ISO 15693 tag")

    fun read(tag: Tag, now: Long = System.currentTimeMillis()): CassetteDump {
        val v = NfcV.get(tag) ?: throw NotACassette()
        v.use {
            it.connect()
            return readAll(it, tag.id, now)
        }
    }

    /**
     * Writes [writes] to [tag] if it is [uid] and each block holds its old or already its new
     * value, then reads everything back. A write cut short can simply be repeated.
     */
    fun write(tag: Tag, uid: ByteArray, writes: List<BlockWrite>, now: Long = System.currentTimeMillis()): WriteOutcome {
        if (!tag.id.contentEquals(uid)) return WriteOutcome.OtherCassette
        val v = NfcV.get(tag) ?: throw NotACassette()
        v.use {
            it.connect()
            val before = readAll(it, uid, now)
            for (w in writes) {
                val cur = before.blocks[w.block]
                if (!cur.contentEquals(w.old) && !cur.contentEquals(w.new)) return WriteOutcome.Changed(before)
            }
            for (w in writes) {
                require(w.block in WRITABLE && w.new.size == 4) { "refusing to write block ${w.block}" }
                if (before.blocks[w.block].contentEquals(w.new)) continue
                try {
                    check(it.transceive(cmd(WRITE_BLOCK, uid, w.block.toByte(), *w.new)), "write")
                } catch (e: IOException) {
                    // Some phones report an error although the tag wrote: the read-back decides
                }
                if (!readBlock(it, uid, w.block).contentEquals(w.new)) throw IOException("Block ${w.block} not written")
            }
            return WriteOutcome.Done(readAll(it, uid, System.currentTimeMillis()))
        }
    }

    private fun readAll(v: NfcV, uid: ByteArray, now: Long): CassetteDump {
        var count = CassetteDump.BLOCKS
        val sysInfo = try {
            val r = check(v.transceive(cmd(SYSTEM_INFO, uid)), "system info")
            val flags = r[1].toInt() and 0xff
            var p = 10
            if (flags and 1 != 0) p++
            if (flags and 2 != 0) p++
            if (flags and 4 != 0 && r.size > p) count = (r[p].toInt() and 0xff) + 1
            r.copyOfRange(1, r.size)
        } catch (e: IOException) {
            null
        }
        val blocks = (0 until count).map { readBlock(v, uid, it) }
        val locked = try {
            val r = check(v.transceive(cmd(SECURITY_STATUS, uid, 0, (count - 1).toByte())), "security")
            if (r.size >= 1 + count) (0 until count).map { r[1 + it].toInt() and 1 != 0 } else null
        } catch (e: IOException) {
            null
        }
        return CassetteDump(uid, sysInfo, blocks, locked, now)
    }

    private fun readBlock(v: NfcV, uid: ByteArray, block: Int): ByteArray =
        check(v.transceive(cmd(READ_BLOCK, uid, block.toByte())), "read $block").copyOfRange(1, 5)

    private fun cmd(code: Int, uid: ByteArray, vararg params: Byte): ByteArray =
        byteArrayOf(0x22, code.toByte()) + uid + params

    private fun check(r: ByteArray?, what: String): ByteArray {
        if (r == null || r.isEmpty()) throw IOException("$what: no response")
        if (r[0].toInt() and 1 != 0) throw IOException("$what: tag error")
        return r
    }
}
