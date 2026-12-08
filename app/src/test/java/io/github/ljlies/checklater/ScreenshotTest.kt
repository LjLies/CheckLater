// SPDX-FileCopyrightText: 2026 LjL
// SPDX-License-Identifier: GPL-3.0-or-later

package io.github.ljlies.checklater

import android.graphics.Bitmap
import androidx.activity.ComponentActivity
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onRoot
import io.github.ljlies.checklater.cassette.BlockWrite
import io.github.ljlies.checklater.cassette.CassetteDump
import io.github.ljlies.checklater.cassette.CassetteUiState
import io.github.ljlies.checklater.cassette.Pending
import io.github.ljlies.checklater.cassette.unhex
import io.github.ljlies.checklater.ui.AboutScreen
import io.github.ljlies.checklater.ui.CassetteScaffold
import io.github.ljlies.checklater.ui.CheckLaterTheme
import org.junit.Assume.assumeTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File
import java.time.LocalDate

/** Renders the screens to PNGs for a look; only when -Pscreenshots=DIR is given. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w411dp-h891dp-xhdpi")
class ScreenshotTest {
    @get:Rule
    val compose = createAndroidComposeRule<ComponentActivity>()

    private val today = LocalDate.of(2026, 11, 30)

    /** Lot data (blocks 0-21) of a lot expiring 2027-09, and of the one the format was worked out on, expired 2024-01. */
    private val lot = ("3020a097 ff5a3212 1e461e46 642832a5 0a140c0e 10121411 1f640a0a 0658d2d5 cd0a0a58 b51a8559 " +
        "1bef407e f800f1dd 00f1f1a9 45ffffff 79ffff29 4783b100 0006787c 0000001d 3844433d 35250032 3c010f28 0000df27").split(" ")
    private val oldLot = ("3020a097 d85a3213 1e461e46 672832a5 0a140c0e 10121411 1f640a0a 06581a16 0d090a2c 059a8876 " +
        "1bdf407e f800f1dd 00f1f1a9 45ffffff 7cffff2a 488bbd00 0006787c 00000023 3d464342 30240032 3c010f28 0000ae0d").split(" ")

    private fun dump(b22: String, b23: String, lot: List<String> = this.lot) = CassetteDump(
        uid = "bd846684000104e0".unhex(), sysInfo = null,
        blocks = (lot + listOf(b22, b23, "00000000", "00000000", "00000000", "00000000")).map { it.unhex() },
        locked = List(28) { it !in 22..23 }, time = 1796043575225,
    )

    private fun shoot(name: String, dark: Boolean = false, content: @Composable () -> Unit) {
        val dir = System.getProperty("screenshots")
        assumeTrue(dir != null)
        compose.mainClock.autoAdvance = false
        compose.setContent { CheckLaterTheme(dark = dark) { content() } }
        compose.mainClock.advanceTimeBy(500)
        compose.waitForIdle()
        val bitmap = compose.onRoot().captureToImage().asAndroidBitmap()
        File(dir!!).mkdirs()
        File(dir, "$name.png").outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    private fun main(state: CassetteUiState, dark: Boolean = false, name: String) =
        shoot(name, dark) { CassetteScaffold(state, true, today, 30, SnackbarHostState()) }

    @Test fun empty() = main(CassetteUiState(), name = "1_empty")

    // In use: first use 2026-10-20, 31 tests used
    private val inUse = dump("932a1f00", "00000000").let {
        val s = it.state
        val (a, b) = s.withFirstUse(LocalDate.of(2026, 10, 20))
        dump(a.joinToString("") { "%02x".format(it) }, b.joinToString("") { "%02x".format(it) })
    }

    @Test fun inUse() = main(CassetteUiState(dump = inUse), name = "2_in_use")

    // 90 days over: first use 2026-08-05, 1 test used
    private val over = dump("e434018b", "aa000000")

    @Test fun periodOver() = main(CassetteUiState(dump = over), name = "3_period_over")

    @Test fun periodOverDark() = main(CassetteUiState(dump = over), dark = true, name = "3_period_over_dark")

    @Test fun holding() = main(
        CassetteUiState(
            dump = over,
            pending = Pending(Pending.Kind.EXTEND, over.uid, listOf<BlockWrite>(), LocalDate.of(2026, 8, 5), LocalDate.of(2026, 9, 4)),
        ),
        name = "4_hold",
    )

    @Test fun extended() {
        val after = dump("244d01dd", "2f000000").let {
            val (a, b) = it.state.withFirstUse(LocalDate.of(2026, 9, 4))
            dump(a.joinToString("") { "%02x".format(it) }, "%02x000000".format(b[0].toInt() and 0xff))
        }
        main(
            CassetteUiState(
                dump = after, canUndo = true, meterFirstUse = LocalDate.of(2026, 8, 5),
                done = Pending(Pending.Kind.EXTEND, after.uid, emptyList(), LocalDate.of(2026, 8, 5), LocalDate.of(2026, 9, 4)),
            ),
            name = "5_extended",
        )
    }

    @Test fun lotExpired() = main(CassetteUiState(dump = dump("e434018b", "aa000000", oldLot)), name = "6_lot_expired")

    @Test fun about() = shoot("7_about") { AboutScreen(onBack = {}) }
}
