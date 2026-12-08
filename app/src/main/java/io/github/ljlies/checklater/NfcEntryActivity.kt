// SPDX-FileCopyrightText: 2026 LjL
// SPDX-License-Identifier: GPL-3.0-or-later

package io.github.ljlies.checklater

import android.app.Activity
import android.content.ComponentName
import android.content.Intent
import android.nfc.NfcAdapter
import android.nfc.Tag
import android.os.Build
import android.os.Bundle
import io.github.ljlies.checklater.cassette.CassetteIo
import kotlin.concurrent.thread

/**
 * Where Android sends an ISO 15693 tag held to the phone while the app isn't open. It has no
 * screen: it reads the tag and opens the app only for a real cassette (lot data checksums right).
 * Any other tag goes on to the other apps that handle such tags, or nowhere.
 */
class NfcEntryActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val original = intent
        val tag = if (Build.VERSION.SDK_INT >= 33) original.getParcelableExtra(NfcAdapter.EXTRA_TAG, Tag::class.java)
        else @Suppress("DEPRECATION") original.getParcelableExtra(NfcAdapter.EXTRA_TAG)
        if (tag == null) {
            finish()
            return
        }
        thread {
            val dump = runCatching { CassetteIo.read(tag) }.getOrNull()
            runOnUiThread {
                when {
                    dump != null && dump.isCassette -> startActivity(
                        Intent(this, MainActivity::class.java)
                            .setAction(MainActivity.ACTION_SHOW_SCAN)
                            .putExtra(MainActivity.EXTRA_SCAN, dump.toJson().toString())
                            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP),
                    )
                    // A tag that couldn't be read at all may still be a cassette held too briefly:
                    // open the app, which says so
                    dump == null && tag.id.size == 8 && tag.id[7] == 0xe0.toByte() && tag.id[6] == 0x04.toByte() ->
                        startActivity(Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                    else -> forward(original)
                }
                finish()
                overridePendingTransition(0, 0)
            }
        }
    }

    /** Offers the tag to the other apps that take it, leaving this one out. */
    private fun forward(original: Intent) {
        val fwd = Intent(original).setComponent(null).setPackage(null).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        val others = packageManager.queryIntentActivities(fwd, 0).filter { it.activityInfo.packageName != packageName }
        when (others.size) {
            0 -> {}
            1 -> runCatching {
                startActivity(fwd.setComponent(ComponentName(others[0].activityInfo.packageName, others[0].activityInfo.name)))
            }
            else -> runCatching {
                startActivity(
                    Intent.createChooser(fwd, null)
                        .putExtra(Intent.EXTRA_EXCLUDE_COMPONENTS, arrayOf(ComponentName(this, NfcEntryActivity::class.java)))
                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                )
            }
        }
    }
}
