// SPDX-FileCopyrightText: 2026 LjL
// SPDX-License-Identifier: GPL-3.0-or-later

package io.github.ljlies.checklater.ui

import android.content.Intent
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.core.net.toUri
import io.github.ljlies.checklater.BuildConfig
import io.github.ljlies.checklater.R

@Composable
fun AboutScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    Scaffold(topBar = { BackTopBar(stringResource(R.string.about_title), onBack) }) { padding ->
        Column(
            Modifier.padding(padding).fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            SoftCard {
                Text(stringResource(R.string.app_name) + " " + BuildConfig.VERSION_NAME, style = MaterialTheme.typography.titleLarge)
                Text(stringResource(R.string.about_body), style = MaterialTheme.typography.bodyMedium)
            }
            SoftCard(container = MaterialTheme.colorScheme.tertiaryContainer) {
                Text(stringResource(R.string.about_safety_title), style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onTertiaryContainer)
                Text(stringResource(R.string.about_safety), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onTertiaryContainer)
            }
            SoftCard {
                Text(stringResource(R.string.about_how_title), style = MaterialTheme.typography.titleSmall)
                Text(stringResource(R.string.about_how), style = MaterialTheme.typography.bodyMedium)
            }
            SoftCard {
                Text(stringResource(R.string.about_disclaimer), style = MaterialTheme.typography.bodySmall)
                Text(stringResource(R.string.about_license), style = MaterialTheme.typography.bodySmall)
                FilledTonalButton(onClick = {
                    context.startActivity(Intent(Intent.ACTION_VIEW, BuildConfig.SOURCE_URL.toUri()))
                }) { Text(stringResource(R.string.about_source)) }
            }
        }
    }
}
