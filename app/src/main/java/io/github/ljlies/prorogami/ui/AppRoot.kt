// SPDX-FileCopyrightText: 2026 LjL
// SPDX-License-Identifier: GPL-3.0-or-later

package io.github.ljlies.prorogami.ui

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import io.github.ljlies.prorogami.cassette.CassetteViewModel

enum class Screen { MAIN, SETTINGS, ABOUT }

@Composable
fun AppRoot(vm: CassetteViewModel, nfcEnabled: Boolean?) {
    var screen by rememberSaveable { mutableStateOf(Screen.MAIN) }
    val state by vm.state.collectAsState()
    // Reading a cassette shows it, whatever was on screen
    LaunchedEffect(state.scanCount, state.reading) {
        if (state.scanCount > 0 || state.reading) screen = Screen.MAIN
    }
    BackHandler(enabled = screen != Screen.MAIN) {
        screen = if (screen == Screen.ABOUT) Screen.SETTINGS else Screen.MAIN
    }
    AnimatedContent(screen, transitionSpec = { fadeIn() togetherWith fadeOut() }, label = "screen") { s ->
        when (s) {
            Screen.MAIN -> CassetteScreen(vm, nfcEnabled, onSettings = { screen = Screen.SETTINGS }, insets = WindowInsets.safeDrawing)
            Screen.SETTINGS -> SettingsScreen(
                vm,
                onBack = { screen = Screen.MAIN; vm.refresh() },
                onAbout = { screen = Screen.ABOUT },
            )
            Screen.ABOUT -> AboutScreen(onBack = { screen = Screen.SETTINGS })
        }
    }
}
