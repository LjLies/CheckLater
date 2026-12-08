// SPDX-FileCopyrightText: 2026 LjL
// SPDX-License-Identifier: GPL-3.0-or-later

package io.github.ljlies.checklater.cassette

import android.content.Context
import org.json.JSONObject
import java.io.File
import java.text.SimpleDateFormat
import java.time.LocalDate
import java.util.Date
import java.util.Locale
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

/**
 * Every scan, kept on the phone as JSON (one file each), plus what the app needs to remember per
 * cassette: the first-use date the meter itself wrote, and the contents before the app's last
 * change (for undo).
 */
class ScanStore(private val dir: File, private val prefsFile: File) {
    constructor(context: Context) : this(
        File(context.filesDir, "scans"),
        File(context.filesDir, "cassettes.json"),
    )

    init {
        dir.mkdirs()
    }

    private fun meta(): JSONObject = try {
        JSONObject(prefsFile.readText())
    } catch (e: Exception) {
        JSONObject()
    }

    private fun saveMeta(o: JSONObject) {
        prefsFile.parentFile?.mkdirs()
        prefsFile.writeText(o.toString())
    }

    private fun cassette(o: JSONObject, uid: String): JSONObject =
        o.optJSONObject(uid) ?: JSONObject().also { o.put(uid, it) }

    @Synchronized
    fun add(d: CassetteDump) {
        val name = d.uidHex + "_" + SimpleDateFormat("yyyyMMdd-HHmmss-SSS", Locale.US).format(Date(d.time)) + ".json"
        File(dir, name).writeText(d.toJson().toString(2))
        // The meter's own first-use date: the first valid one seen before the app changed anything
        if (d.isCassette) {
            val s = d.state
            val o = meta()
            val c = cassette(o, d.uidHex)
            if (!c.optBoolean("changed") && !c.has("meterFirstUse") && s.firstUse != null && !s.unreadable) {
                c.put("meterFirstUse", s.firstUse.toString())
                saveMeta(o)
            }
        }
    }

    @Synchronized
    fun latest(): CassetteDump? = dir.listFiles { f -> f.name.endsWith(".json") }
        ?.maxByOrNull { it.name.substringAfter('_') }
        ?.let { runCatching { CassetteDump.fromJson(JSONObject(it.readText())) }.getOrNull() }

    fun meterFirstUse(uid: String): LocalDate? =
        meta().optJSONObject(uid)?.optString("meterFirstUse")?.takeIf { it.isNotEmpty() }?.let { LocalDate.parse(it) }

    /** Remembers [before] (blocks 22-23) so the change can be undone. */
    @Synchronized
    fun changed(uid: String, before: CassetteDump) {
        val o = meta()
        val c = cassette(o, uid)
        c.put("changed", true)
        c.put("undo22", before.blocks[22].hex())
        c.put("undo23", before.blocks[23].hex())
        saveMeta(o)
    }

    /** Blocks 22 and 23 as they were before the app's last change, if any. */
    fun undo(uid: String): Pair<ByteArray, ByteArray>? {
        val c = meta().optJSONObject(uid) ?: return null
        val a = c.optString("undo22").takeIf { it.length == 8 } ?: return null
        val b = c.optString("undo23").takeIf { it.length == 8 } ?: return null
        return a.unhex() to b.unhex()
    }

    @Synchronized
    fun clearUndo(uid: String) {
        val o = meta()
        o.optJSONObject(uid)?.let { it.remove("undo22"); it.remove("undo23"); saveMeta(o) }
    }

    fun count(): Int = dir.listFiles { f -> f.name.endsWith(".json") }?.size ?: 0

    /** A zip with every scan, for sharing. */
    fun export(outDir: File): File {
        outDir.mkdirs()
        outDir.listFiles()?.forEach { it.delete() }
        val out = File(outDir, "checklater-scans-" + SimpleDateFormat("yyyyMMdd-HHmmss", Locale.US).format(Date()) + ".zip")
        ZipOutputStream(out.outputStream()).use { zip ->
            dir.listFiles()?.sortedBy { it.name }?.forEach { f ->
                zip.putNextEntry(ZipEntry("scans/" + f.name))
                f.inputStream().use { it.copyTo(zip) }
                zip.closeEntry()
            }
            if (prefsFile.exists()) {
                zip.putNextEntry(ZipEntry("cassettes.json"))
                prefsFile.inputStream().use { it.copyTo(zip) }
                zip.closeEntry()
            }
        }
        return out
    }

    @Synchronized
    fun clear() {
        dir.listFiles()?.forEach { it.delete() }
        prefsFile.delete()
    }
}
