// SPDX-FileCopyrightText: 2026 LjL
// SPDX-License-Identifier: GPL-3.0-or-later

package io.github.ljlies.checklater.ui

import android.content.ClipData
import android.content.Intent
import androidx.appcompat.app.AppCompatDelegate
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import androidx.core.os.LocaleListCompat
import io.github.ljlies.checklater.R
import io.github.ljlies.checklater.Settings
import io.github.ljlies.checklater.cassette.CassetteViewModel
import java.io.File

@Composable
fun SettingsScreen(vm: CassetteViewModel, onBack: () -> Unit, onAbout: () -> Unit) {
    val context = LocalContext.current
    val s = remember { Settings(context) }
    var extend by remember { mutableStateOf(s.extendDays) }
    var scans by remember { mutableStateOf(vm.scanCount()) }
    var dialog by remember { mutableStateOf<String?>(null) }

    Scaffold(topBar = { BackTopBar(stringResource(R.string.settings), onBack) }) { padding ->
        Column(Modifier.padding(padding).fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 8.dp)) {
            SectionTitle(stringResource(R.string.settings_extension))
            Row2(stringResource(R.string.settings_extend_days), pluralStringResource(R.plurals.days, extend, extend)) {
                dialog = "extend"
            }

            SectionTitle(stringResource(R.string.settings_scans))
            Row2(stringResource(R.string.settings_export), pluralStringResource(R.plurals.settings_export_desc, scans, scans)) {
                if (scans > 0) {
                    val zip = vm.exportScans(File(context.cacheDir, "exports"))
                    val uri = FileProvider.getUriForFile(context, context.packageName + ".files", zip)
                    val send = Intent(Intent.ACTION_SEND).apply {
                        type = "application/zip"
                        putExtra(Intent.EXTRA_STREAM, uri)
                        putExtra(Intent.EXTRA_SUBJECT, zip.name)
                        clipData = ClipData.newRawUri(zip.name, uri)
                        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                    }
                    context.startActivity(Intent.createChooser(send, zip.name))
                }
            }
            Row2(stringResource(R.string.settings_clear), stringResource(R.string.settings_clear_desc)) { dialog = "clear" }

            SectionTitle(stringResource(R.string.settings_general))
            Row2(stringResource(R.string.settings_language), languageLabel()) { dialog = "language" }
            Row2(stringResource(R.string.about_title), stringResource(R.string.settings_about_desc), onClick = onAbout)
        }
    }

    when (dialog) {
        "extend" -> ChoiceDialog(
            stringResource(R.string.settings_extend_days), Settings.EXTEND_CHOICES, extend,
            { pluralStringResource(R.plurals.days, it, it) },
        ) { extend = it; s.extendDays = it; dialog = null }
        "language" -> {
            val current = AppCompatDelegate.getApplicationLocales().toLanguageTags().take(2)
            ChoiceDialog(stringResource(R.string.settings_language), listOf("", "en", "it"), current, { languageName(it) }) {
                dialog = null
                AppCompatDelegate.setApplicationLocales(
                    if (it.isEmpty()) LocaleListCompat.getEmptyLocaleList() else LocaleListCompat.forLanguageTags(it),
                )
            }
        }
        "clear" -> ConfirmDialog(stringResource(R.string.settings_clear_confirm), {
            vm.clearHistory(); scans = 0; dialog = null
        }) { dialog = null }
    }
}

@Composable
private fun languageName(tag: String): String = when (tag) {
    "en" -> "English"
    "it" -> "Italiano"
    else -> stringResource(R.string.language_system)
}

@Composable
private fun languageLabel(): String = languageName(AppCompatDelegate.getApplicationLocales().toLanguageTags().take(2))

@Composable
fun Row2(title: String, desc: String?, onClick: (() -> Unit)? = null) {
    ListItem(
        headlineContent = { Text(title) },
        supportingContent = desc?.let { { Text(it) } },
        colors = ListItemDefaults.colors(containerColor = Color.Transparent),
        modifier = if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier,
    )
}

@Composable
fun <T> ChoiceDialog(title: String, options: List<T>, selected: T, label: @Composable (T) -> String, onPick: (T) -> Unit) {
    AlertDialog(
        onDismissRequest = { onPick(selected) },
        title = { Text(title) },
        text = {
            Column {
                for (o in options) Row(
                    Modifier.fillMaxWidth().selectable(selected = o == selected, onClick = { onPick(o) }).padding(vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    RadioButton(selected = o == selected, onClick = { onPick(o) })
                    Text(label(o), style = MaterialTheme.typography.bodyLarge)
                }
            }
        },
        confirmButton = {},
    )
}

@Composable
fun ConfirmDialog(text: String, onYes: () -> Unit, onNo: () -> Unit) {
    AlertDialog(
        onDismissRequest = onNo,
        text = { Text(text) },
        confirmButton = { TextButton(onClick = onYes) { Text(stringResource(R.string.ok)) } },
        dismissButton = { TextButton(onClick = onNo) { Text(stringResource(R.string.cancel)) } },
    )
}
