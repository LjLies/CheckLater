// SPDX-FileCopyrightText: 2026 LjL
// SPDX-License-Identifier: GPL-3.0-or-later

package io.github.ljlies.checklater

import android.content.Intent
import android.nfc.NfcAdapter
import android.os.Bundle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.appcompat.app.AppCompatActivity
import androidx.compose.runtime.mutableStateOf
import io.github.ljlies.checklater.cassette.CassetteDump
import io.github.ljlies.checklater.cassette.CassetteViewModel
import io.github.ljlies.checklater.ui.AppRoot
import io.github.ljlies.checklater.ui.CheckLaterTheme
import org.json.JSONObject

class MainActivity : AppCompatActivity() {
    private val cassettes: CassetteViewModel by viewModels()

    /** null: no NFC hardware; false: NFC switched off. */
    private val nfcState = mutableStateOf<Boolean?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        setContent {
            CheckLaterTheme {
                AppRoot(cassettes, nfcState.value)
            }
        }
        handleTagIntent(intent)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handleTagIntent(intent)
    }

    override fun onResume() {
        super.onResume()
        val nfc = NfcAdapter.getDefaultAdapter(this)
        nfcState.value = nfc?.isEnabled
        // While the app is open, read any cassette held to the phone, without the system's chooser
        nfc?.enableReaderMode(
            this, { tag -> runOnUiThread { cassettes.onTag(tag) } },
            NfcAdapter.FLAG_READER_NFC_V or NfcAdapter.FLAG_READER_SKIP_NDEF_CHECK, null,
        )
    }

    override fun onPause() {
        super.onPause()
        NfcAdapter.getDefaultAdapter(this)?.disableReaderMode(this)
    }

    /** A cassette held to the phone while the app was closed: NfcEntryActivity read it already. */
    private fun handleTagIntent(intent: Intent?) {
        val scan = intent?.takeIf { it.action == ACTION_SHOW_SCAN }?.getStringExtra(EXTRA_SCAN) ?: return
        runCatching { CassetteDump.fromJson(JSONObject(scan)) }.getOrNull()?.let { cassettes.onScan(it) }
        setIntent(Intent(this, MainActivity::class.java))
    }

    companion object {
        const val ACTION_SHOW_SCAN = "io.github.ljlies.checklater.SHOW_SCAN"
        const val EXTRA_SCAN = "scan"
    }
}
