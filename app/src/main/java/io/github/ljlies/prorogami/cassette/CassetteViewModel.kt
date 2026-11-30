// SPDX-FileCopyrightText: 2026 LjL
// SPDX-License-Identifier: GPL-3.0-or-later

package io.github.ljlies.prorogami.cassette

import android.app.Application
import android.nfc.Tag
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import io.github.ljlies.prorogami.Settings
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.LocalDate

/** A change waiting for the cassette to be held to the phone. */
data class Pending(
    val kind: Kind,
    val uid: ByteArray,
    val writes: List<BlockWrite>,
    /** First-use date before and after, for the screen. */
    val from: LocalDate?,
    val to: LocalDate?,
) {
    enum class Kind { EXTEND, UNDO }
}

enum class Note {
    READ_FAILED, NOT_CASSETTE, OTHER_CASSETTE, CHANGED, WRITE_INTERRUPTED,
}

/** What the main screen shows. */
data class CassetteUiState(
    val dump: CassetteDump? = null,
    val reading: Boolean = false,
    val pending: Pending? = null,
    /** The last change made, shown with an undo button until the next scan of another cassette. */
    val done: Pending? = null,
    val canUndo: Boolean = false,
    val meterFirstUse: LocalDate? = null,
    val lotExpiry: LocalDate? = null,
    /** A message shown once. */
    val note: Note? = null,
    /** Bumped on each successful scan. */
    val scanCount: Int = 0,
)

class CassetteViewModel(app: Application) : AndroidViewModel(app) {
    private val store = ScanStore(app)
    private val settings = Settings(app)
    private val _state = MutableStateFlow(CassetteUiState())
    val state: StateFlow<CassetteUiState> = _state.asStateFlow()

    init {
        viewModelScope.launch {
            val latest = withContext(Dispatchers.IO) { store.latest() }
            // Unless a cassette was read meanwhile (the app was opened by holding one)
            if (latest != null && latest.isCassette && _state.value.dump == null) show(latest, fresh = false)
        }
    }

    fun onTag(tag: Tag) {
        val pending = _state.value.pending
        _state.update { it.copy(reading = true, note = null) }
        viewModelScope.launch {
            if (pending != null) write(tag, pending) else read(tag)
        }
    }

    /** A cassette read by NfcEntryActivity while the app was closed. */
    fun onScan(dump: CassetteDump) {
        if (!dump.isCassette) return
        viewModelScope.launch {
            withContext(Dispatchers.IO) { store.add(dump) }
            show(dump, fresh = true)
        }
    }

    private suspend fun read(tag: Tag) {
        val dump = withContext(Dispatchers.IO) { runCatching { CassetteIo.read(tag) }.getOrNull() }
        when {
            dump == null -> _state.update { it.copy(reading = false, note = Note.READ_FAILED) }
            !dump.isCassette -> _state.update { it.copy(reading = false, note = Note.NOT_CASSETTE) }
            else -> {
                withContext(Dispatchers.IO) { store.add(dump) }
                show(dump, fresh = true)
            }
        }
    }

    private suspend fun write(tag: Tag, p: Pending) {
        val outcome = withContext(Dispatchers.IO) {
            runCatching { CassetteIo.write(tag, p.uid, p.writes) }
        }
        val r = outcome.getOrNull()
        when {
            // Interrupted: stay armed, holding it again finishes the job
            r == null -> _state.update { it.copy(reading = false, note = Note.WRITE_INTERRUPTED) }
            r is WriteOutcome.OtherCassette -> _state.update { it.copy(reading = false, note = Note.OTHER_CASSETTE) }
            r is WriteOutcome.Changed -> {
                withContext(Dispatchers.IO) { store.add(r.now) }
                _state.update { it.copy(pending = null) }
                show(r.now, fresh = true)
                _state.update { it.copy(note = Note.CHANGED) }
            }
            r is WriteOutcome.Done -> {
                val before = _state.value.dump
                withContext(Dispatchers.IO) {
                    if (p.kind == Pending.Kind.EXTEND && before != null && before.uid.contentEquals(p.uid)) {
                        store.changed(before.uidHex, before)
                    } else if (p.kind == Pending.Kind.UNDO) store.clearUndo(p.uid.hex())
                    store.add(r.after)
                }
                _state.update { it.copy(pending = null, done = p.takeIf { p.kind == Pending.Kind.EXTEND }) }
                show(r.after, fresh = true, keepDone = true)
            }
        }
    }

    private suspend fun show(dump: CassetteDump, fresh: Boolean, keepDone: Boolean = false) {
        val uid = dump.uidHex
        val (meterFirst, canUndo) = withContext(Dispatchers.IO) { store.meterFirstUse(uid) to (store.undo(uid) != null) }
        _state.update {
            val sameCassette = it.dump?.uidHex == uid
            it.copy(
                dump = dump, reading = false,
                meterFirstUse = meterFirst, canUndo = canUndo,
                lotExpiry = settings.lotExpiry(dump.lotKey),
                done = if (keepDone || sameCassette) it.done else null,
                scanCount = it.scanCount + if (fresh) 1 else 0,
            )
        }
    }

    /** Prepares an extension by the days in the settings; it happens when the cassette is held. */
    fun armExtend(today: LocalDate = LocalDate.now()) {
        val d = _state.value.dump ?: return
        val s = d.state
        val to = s.extendedFirstUse(today, settings.extendDays) ?: return
        val (b22, b23) = s.withFirstUse(to)
        _state.update {
            it.copy(
                pending = Pending(
                    Pending.Kind.EXTEND, d.uid,
                    listOf(BlockWrite(22, d.blocks[22], b22), BlockWrite(23, d.blocks[23], b23)),
                    s.firstUse, to,
                ),
                done = null,
            )
        }
    }

    /** Prepares putting back blocks 22-23 as they were before the app's last change. */
    fun armUndo() {
        val d = _state.value.dump ?: return
        val (b22, b23) = store.undo(d.uidHex) ?: return
        val back = MeterState.decode(b22, b23)
        _state.update {
            it.copy(
                pending = Pending(
                    Pending.Kind.UNDO, d.uid,
                    listOf(BlockWrite(22, d.blocks[22], b22), BlockWrite(23, d.blocks[23], b23)),
                    d.state.firstUse, back.firstUse,
                ),
                done = null,
            )
        }
    }

    fun cancel() = _state.update { it.copy(pending = null, reading = false) }

    fun clearNote() = _state.update { it.copy(note = null) }

    fun setLotExpiry(date: LocalDate?) {
        val d = _state.value.dump ?: return
        settings.setLotExpiry(d.lotKey, date)
        _state.update { it.copy(lotExpiry = date) }
    }

    /** Re-reads settings (after the settings screen). */
    fun refresh() {
        val d = _state.value.dump ?: return
        _state.update { it.copy(lotExpiry = settings.lotExpiry(d.lotKey)) }
    }

    fun exportScans(outDir: java.io.File): java.io.File = store.export(outDir)

    fun scanCount(): Int = store.count()

    fun clearHistory() {
        store.clear()
        _state.update { CassetteUiState() }
    }
}
