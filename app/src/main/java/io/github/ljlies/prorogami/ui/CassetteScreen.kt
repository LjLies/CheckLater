// SPDX-FileCopyrightText: 2026 LjL
// SPDX-License-Identifier: GPL-3.0-or-later

package io.github.ljlies.prorogami.ui

import android.content.Intent
import android.provider.Settings as AndroidSettings
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Undo
import androidx.compose.material.icons.filled.Contactless
import androidx.compose.material.icons.filled.EventRepeat
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.Science
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.Button
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.ScaffoldDefaults
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.ljlies.prorogami.R
import io.github.ljlies.prorogami.Settings
import io.github.ljlies.prorogami.cassette.CassetteDump
import io.github.ljlies.prorogami.cassette.CassetteUiState
import io.github.ljlies.prorogami.cassette.CassetteViewModel
import io.github.ljlies.prorogami.cassette.MeterState
import io.github.ljlies.prorogami.cassette.Note
import io.github.ljlies.prorogami.cassette.Pending
import io.github.ljlies.prorogami.cassette.Status
import io.github.ljlies.prorogami.cassette.extendedFirstUse
import io.github.ljlies.prorogami.cassette.hex
import io.github.ljlies.prorogami.cassette.status
import java.text.DateFormat
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.time.temporal.ChronoUnit
import java.util.Date

@Composable
fun CassetteScreen(vm: CassetteViewModel, nfcEnabled: Boolean?, onSettings: () -> Unit, insets: WindowInsets) {
    val state by vm.state.collectAsState()
    val context = LocalContext.current
    val extendDays = remember(state.scanCount, state.pending) { Settings(context).extendDays }
    val snackbar = remember { SnackbarHostState() }
    val texts = mapOf(
        Note.READ_FAILED to stringResource(R.string.note_read_failed),
        Note.NOT_CASSETTE to stringResource(R.string.note_not_cassette),
        Note.OTHER_CASSETTE to stringResource(R.string.note_other_cassette),
        Note.CHANGED to stringResource(R.string.note_changed),
        Note.WRITE_INTERRUPTED to stringResource(R.string.note_interrupted),
    )
    LaunchedEffect(state.note) {
        state.note?.let {
            snackbar.showSnackbar(texts.getValue(it))
            vm.clearNote()
        }
    }
    CassetteScaffold(
        state, nfcEnabled, LocalDate.now(), extendDays, snackbar, insets,
        onSettings = onSettings,
        onExtend = { vm.armExtend() },
        onUndo = { vm.armUndo() },
        onCancel = { vm.cancel() },
        onLotExpiry = { vm.setLotExpiry(it) },
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CassetteScaffold(
    state: CassetteUiState,
    nfcEnabled: Boolean?,
    today: LocalDate,
    extendDays: Int,
    snackbar: SnackbarHostState,
    insets: WindowInsets = ScaffoldDefaults.contentWindowInsets,
    onSettings: () -> Unit = {},
    onExtend: () -> Unit = {},
    onUndo: () -> Unit = {},
    onCancel: () -> Unit = {},
    onLotExpiry: (LocalDate?) -> Unit = {},
) {
    val context = LocalContext.current
    Scaffold(
        contentWindowInsets = insets,
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.app_name)) },
                actions = {
                    IconButton(onClick = onSettings) {
                        Icon(Icons.Filled.Settings, contentDescription = stringResource(R.string.settings))
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.surface),
                windowInsets = insets,
            )
        },
        snackbarHost = { SnackbarHost(snackbar) },
    ) { padding ->
        Column(Modifier.padding(padding).fillMaxSize()) {
            if (state.reading) LinearProgressIndicator(Modifier.fillMaxWidth())
            LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                if (nfcEnabled == null) item { NfcCard(stringResource(R.string.nfc_missing), null) }
                else if (!nfcEnabled) item {
                    NfcCard(stringResource(R.string.nfc_off)) { context.startActivity(Intent(AndroidSettings.ACTION_NFC_SETTINGS)) }
                }
                val dump = state.dump
                val pending = state.pending
                when {
                    pending != null -> item { HoldCard(pending, onCancel) }
                    dump == null -> item { ScanPrompt(big = true) }
                    else -> {
                        val s = dump.state
                        val status = s.status(today, state.lotExpiry)
                        item { StatusCard(s, status, today, state.lotExpiry, onLotExpiry) }
                        state.done?.let { done -> item { DoneCard(done, state.canUndo, onUndo) } }
                        if (state.done == null) item { ActionCard(s, status, today, extendDays, state.canUndo, state.lotExpiry, onExtend, onUndo) }
                        val meterFirst = state.meterFirstUse
                        val first = s.firstUse
                        if (meterFirst != null && first != null && first > meterFirst && !s.unreadable) item {
                            ExtendedNote(meterFirst, ChronoUnit.DAYS.between(meterFirst, first).toInt())
                        }
                        item { DetailsCard(dump) }
                        item { ScanPrompt(big = false) }
                    }
                }
            }
        }
    }
}

private val dateFormat: DateTimeFormatter = DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM)

private fun LocalDate.show(): String = format(dateFormat)

@Composable
private fun NfcCard(text: String, onOpen: (() -> Unit)?) {
    SoftCard(container = MaterialTheme.colorScheme.tertiaryContainer) {
        Text(text, color = MaterialTheme.colorScheme.onTertiaryContainer)
        if (onOpen != null) FilledTonalButton(onClick = onOpen) { Text(stringResource(R.string.nfc_open_settings)) }
    }
}

@Composable
private fun PulsingIcon(size: Int = 140) {
    val pulse = rememberInfiniteTransition(label = "pulse")
    val s by pulse.animateFloat(1f, 1.08f, infiniteRepeatable(tween(1400), RepeatMode.Reverse), label = "s")
    Box(
        Modifier.size(size.dp).scale(s).background(MaterialTheme.colorScheme.primaryContainer, CircleShape),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            Icons.Filled.Contactless, contentDescription = null, modifier = Modifier.size((size * 0.45f).dp),
            tint = MaterialTheme.colorScheme.onPrimaryContainer,
        )
    }
}

@Composable
fun ScanPrompt(big: Boolean) {
    if (big) {
        SoftCard(container = MaterialTheme.colorScheme.surfaceContainerLow) {
            Column(
                Modifier.fillMaxWidth().padding(vertical = 24.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                PulsingIcon()
                Text(stringResource(R.string.scan_title), style = MaterialTheme.typography.headlineSmall, textAlign = TextAlign.Center)
                Text(
                    stringResource(R.string.scan_body), style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center,
                )
            }
        }
    } else {
        Row(
            Modifier.fillMaxWidth().padding(vertical = 8.dp),
            horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(Icons.Filled.Contactless, null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(20.dp))
            Spacer(Modifier.width(8.dp))
            Text(stringResource(R.string.scan_again), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
private fun HoldCard(p: Pending, onCancel: () -> Unit) {
    SoftCard(container = MaterialTheme.colorScheme.surfaceContainerLow) {
        Column(
            Modifier.fillMaxWidth().padding(vertical = 16.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            PulsingIcon()
            Text(stringResource(R.string.hold_title), style = MaterialTheme.typography.headlineSmall, textAlign = TextAlign.Center)
            val from = p.from?.show() ?: "–"
            val to = p.to?.show() ?: "–"
            Text(
                stringResource(if (p.kind == Pending.Kind.UNDO) R.string.hold_undo else R.string.hold_extend, from, to),
                style = MaterialTheme.typography.bodyMedium, textAlign = TextAlign.Center,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Text(
                stringResource(R.string.hold_still), style = MaterialTheme.typography.bodySmall, textAlign = TextAlign.Center,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            OutlinedButton(onClick = onCancel) { Text(stringResource(R.string.cancel)) }
        }
    }
}

@Composable
private fun TestsRing(left: Int, color: Color) {
    val track = MaterialTheme.colorScheme.surfaceContainerHighest
    Box(Modifier.size(112.dp), contentAlignment = Alignment.Center) {
        Canvas(Modifier.fillMaxSize()) {
            val w = 10.dp.toPx()
            val inset = w / 2
            val size = androidx.compose.ui.geometry.Size(this.size.width - w, this.size.height - w)
            val topLeft = androidx.compose.ui.geometry.Offset(inset, inset)
            drawArc(track, -90f, 360f, false, topLeft, size, style = Stroke(w))
            drawArc(color, -90f, 360f * left / MeterState.TESTS, false, topLeft, size, style = Stroke(w, cap = StrokeCap.Round))
        }
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text("$left", fontSize = 34.sp, fontWeight = FontWeight.SemiBold)
            Text(
                pluralStringResource(R.plurals.tests_left_short, left), style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun StatusCard(s: MeterState, status: Status, today: LocalDate, lotExpiry: LocalDate?, onLotExpiry: (LocalDate?) -> Unit) {
    val good = status == Status.IN_USE || status == Status.NEW
    val accent = if (good) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error
    var picking by rememberSaveable { mutableStateOf(false) }
    SoftCard {
        Row(verticalAlignment = Alignment.CenterVertically) {
            TestsRing(s.testsLeft, accent)
            Spacer(Modifier.width(20.dp))
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    stringResource(
                        when (status) {
                            Status.NEW -> R.string.status_new
                            Status.IN_USE -> R.string.status_in_use
                            Status.PERIOD_OVER -> R.string.status_period_over
                            Status.USED_UP -> R.string.status_used_up
                            Status.LOT_EXPIRED -> R.string.status_lot_expired
                            Status.UNREADABLE -> R.string.status_unreadable
                        },
                    ),
                    style = MaterialTheme.typography.titleLarge, color = accent,
                )
                val last = s.lastDay
                val until = listOfNotNull(last, lotExpiry).minOrNull()
                if (until != null && status != Status.UNREADABLE && status != Status.USED_UP) {
                    val days = ChronoUnit.DAYS.between(today, until).toInt()
                    Text(
                        stringResource(if (days >= 0) R.string.usable_until else R.string.ended_on, until.show()),
                        style = MaterialTheme.typography.bodyLarge,
                    )
                    Text(
                        if (days >= 0) pluralStringResource(R.plurals.days_left, days, days)
                        else pluralStringResource(R.plurals.days_ago, -days, -days),
                        style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                } else if (status == Status.NEW) {
                    Text(
                        stringResource(R.string.new_body), style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
        Spacer(Modifier.padding(top = 4.dp))
        InfoRow(stringResource(R.string.first_use), s.firstUse?.show() ?: stringResource(if (s.isNew) R.string.not_yet else R.string.invalid))
        s.lastDay?.let { InfoRow(stringResource(R.string.period_end), it.show()) }
        InfoRow(
            stringResource(R.string.lot_expiry),
            lotExpiry?.show() ?: stringResource(R.string.lot_expiry_unset),
            action = stringResource(if (lotExpiry == null) R.string.set else R.string.change),
        ) { picking = true }
    }
    if (picking) {
        val picker = rememberDatePickerState(
            initialSelectedDateMillis = lotExpiry?.atStartOfDay()?.toInstant(ZoneOffset.UTC)?.toEpochMilli(),
        )
        DatePickerDialog(
            onDismissRequest = { picking = false },
            confirmButton = {
                TextButton(onClick = {
                    picker.selectedDateMillis?.let {
                        onLotExpiry(Instant.ofEpochMilli(it).atZone(ZoneOffset.UTC).toLocalDate())
                    }
                    picking = false
                }) { Text(stringResource(R.string.ok)) }
            },
            dismissButton = {
                Row {
                    if (lotExpiry != null) TextButton(onClick = { onLotExpiry(null); picking = false }) {
                        Text(stringResource(R.string.clear))
                    }
                    TextButton(onClick = { picking = false }) { Text(stringResource(R.string.cancel)) }
                }
            },
        ) {
            DatePicker(picker, title = { Text(stringResource(R.string.lot_expiry_pick), Modifier.padding(start = 24.dp, top = 16.dp)) })
        }
    }
}

@Composable
private fun InfoRow(label: String, value: String, action: String? = null, onAction: () -> Unit = {}) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text(label, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.weight(1f))
        Text(value, style = MaterialTheme.typography.bodyMedium)
        if (action != null) TextButton(onClick = onAction) { Text(action) }
    }
}

@Composable
private fun ActionCard(
    s: MeterState, status: Status, today: LocalDate, extendDays: Int, canUndo: Boolean, lotExpiry: LocalDate?,
    onExtend: () -> Unit, onUndo: () -> Unit,
) {
    val target = s.extendedFirstUse(today, extendDays)
    val text: String? = when (status) {
        Status.LOT_EXPIRED -> stringResource(R.string.action_lot_expired, lotExpiry?.show() ?: "")
        Status.USED_UP -> stringResource(R.string.action_used_up)
        Status.UNREADABLE -> stringResource(R.string.action_unreadable)
        Status.NEW -> null
        else -> if (target == null) stringResource(R.string.action_fresh) else null
    }
    if (text == null && target == null && !canUndo) return
    SoftCard(container = MaterialTheme.colorScheme.surfaceContainerLow) {
        if (target != null && status != Status.LOT_EXPIRED) {
            val newEnd = target.plusDays(MeterState.IN_USE_DAYS - 1L)
            val added = ChronoUnit.DAYS.between(s.firstUse, target).toInt()
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Filled.EventRepeat, null, tint = MaterialTheme.colorScheme.primary)
                Spacer(Modifier.width(12.dp))
                Text(stringResource(R.string.extend_title), style = MaterialTheme.typography.titleMedium)
            }
            Text(
                stringResource(R.string.extend_body, newEnd.show()) +
                    if (added < extendDays) " " + stringResource(R.string.extend_capped) else "",
                style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Button(onClick = onExtend, modifier = Modifier.fillMaxWidth()) {
                Text(pluralStringResource(R.plurals.extend_by, added, added))
            }
        } else if (text != null) {
            Text(text, style = MaterialTheme.typography.bodyMedium)
        }
        if (canUndo) TextButton(onClick = onUndo) {
            Icon(Icons.AutoMirrored.Filled.Undo, null, Modifier.size(18.dp))
            Spacer(Modifier.width(8.dp))
            Text(stringResource(R.string.undo_last))
        }
    }
}

@Composable
private fun DoneCard(p: Pending, canUndo: Boolean, onUndo: () -> Unit) {
    SoftCard(container = MaterialTheme.colorScheme.primaryContainer) {
        Text(
            stringResource(R.string.done_title), style = MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.onPrimaryContainer,
        )
        Text(
            stringResource(R.string.done_body, (p.to ?: LocalDate.now()).plusDays(MeterState.IN_USE_DAYS - 1L).show()),
            style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onPrimaryContainer,
        )
        Text(
            stringResource(R.string.done_tip), style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onPrimaryContainer,
        )
        if (canUndo) TextButton(onClick = onUndo) {
            Icon(Icons.AutoMirrored.Filled.Undo, null, Modifier.size(18.dp))
            Spacer(Modifier.width(8.dp))
            Text(stringResource(R.string.undo))
        }
    }
}

@Composable
private fun ExtendedNote(meterFirst: LocalDate, days: Int) {
    SoftCard(container = MaterialTheme.colorScheme.tertiaryContainer) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Filled.Science, null, tint = MaterialTheme.colorScheme.onTertiaryContainer)
            Spacer(Modifier.width(12.dp))
            Text(
                pluralStringResource(R.plurals.extended_title, days, days), style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.onTertiaryContainer,
            )
        }
        Text(
            stringResource(R.string.extended_body, meterFirst.show()), style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onTertiaryContainer,
        )
    }
}

@Composable
private fun DetailsCard(d: CassetteDump) {
    var open by rememberSaveable { mutableStateOf(false) }
    var all by rememberSaveable { mutableStateOf(false) }
    SoftCard(container = MaterialTheme.colorScheme.surfaceContainerLow) {
        Row(Modifier.fillMaxWidth().clickable { open = !open }, verticalAlignment = Alignment.CenterVertically) {
            Text(stringResource(R.string.details), style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f))
            Icon(if (open) Icons.Filled.ExpandLess else Icons.Filled.ExpandMore, null)
        }
        AnimatedVisibility(open) {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                val s = d.state
                InfoRow(stringResource(R.string.detail_uid), d.uid.reversedArray().hex().uppercase())
                InfoRow(stringResource(R.string.detail_lot), d.lotKey)
                InfoRow(stringResource(R.string.detail_used), "${s.used} / ${MeterState.TESTS}")
                InfoRow(stringResource(R.string.detail_state), d.blocks[22].hex() + " " + d.blocks[23].hex())
                InfoRow(stringResource(R.string.detail_crc), stringResource(if (s.crcOk) R.string.ok else R.string.invalid))
                d.locked?.let { l ->
                    val writable = l.indices.filter { !l[it] }
                    InfoRow(stringResource(R.string.detail_writable), if (writable.isEmpty()) "–" else writable.joinToString(", "))
                }
                InfoRow(
                    stringResource(R.string.detail_scanned),
                    DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT).format(Date(d.time)),
                )
                TextButton(onClick = { all = !all }) { Text(stringResource(if (all) R.string.hide_blocks else R.string.show_blocks)) }
                if (all) Text(
                    d.blocks.mapIndexed { i, b ->
                        "%2d  %s%s".format(i, b.hex(), if (d.locked?.get(i) == true) "  ●" else "")
                    }.joinToString("\n"),
                    fontFamily = FontFamily.Monospace, style = MaterialTheme.typography.bodySmall,
                )
            }
        }
    }
}
