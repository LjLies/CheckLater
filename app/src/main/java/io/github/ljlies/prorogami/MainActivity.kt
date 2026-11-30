// SPDX-FileCopyrightText: 2026 LjL
// SPDX-License-Identifier: GPL-3.0-or-later

package io.github.ljlies.prorogami

import android.content.Intent
import android.nfc.NfcAdapter
import android.nfc.Tag
import android.os.Build
import android.os.Bundle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.appcompat.app.AppCompatActivity
import androidx.compose.runtime.mutableStateOf
import io.github.ljlies.prorogami.cassette.CassetteViewModel
import io.github.ljlies.prorogami.ui.AppRoot
import io.github.ljlies.prorogami.ui.ProrogaMiTheme

class MainActivity : AppCompatActivity() {
    private val cassettes: CassetteViewModel by viewModels()

    /** null: no NFC hardware; false: NFC switched off. */
    private val nfcState = mutableStateOf<Boolean?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        setContent {
            ProrogaMiTheme {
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

    /** A cassette held to the phone while the app was closed opens it with the tag. */
    private fun handleTagIntent(intent: Intent?) {
        if (intent?.action != NfcAdapter.ACTION_TECH_DISCOVERED) return
        val tag = if (Build.VERSION.SDK_INT >= 33) intent.getParcelableExtra(NfcAdapter.EXTRA_TAG, Tag::class.java)
        else @Suppress("DEPRECATION") intent.getParcelableExtra(NfcAdapter.EXTRA_TAG)
        tag?.let { cassettes.onTag(it) }
        setIntent(Intent(this, MainActivity::class.java))
    }
}
