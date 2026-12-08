// SPDX-FileCopyrightText: 2026 LjL
// SPDX-License-Identifier: GPL-3.0-or-later

package io.github.ljlies.checklater

import android.content.Context
import android.content.SharedPreferences
import androidx.core.content.edit

/** User settings, in SharedPreferences. */
class Settings(context: Context) {
    private val prefs: SharedPreferences =
        context.applicationContext.getSharedPreferences("settings", Context.MODE_PRIVATE)

    /** How many days one extension adds. */
    var extendDays: Int
        get() = prefs.getInt("extend_days", DEFAULT_EXTEND)
        set(v) = prefs.edit { putInt("extend_days", v) }

    companion object {
        const val DEFAULT_EXTEND = 30
        val EXTEND_CHOICES = listOf(14, 30, 60, 90)
    }
}
