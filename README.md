# CheckLater

Reads Accu-Chek Mobile test cassettes over NFC and extends the 90 days the meter allows after a
cassette's first use (Android, English and Italian).

> Independent project: not affiliated with, endorsed by or connected to Roche. Accu-Chek is a
> trademark of Roche; product names are used only to say what the app works with. No warranty: use
> at your own risk.

## Features

Hold a cassette to the phone (the back of the phone on the cassette's label) to see:

- **tests left**, out of 50;
- **first use**, written by the meter when it first winds the tape, and the **end of the 90 days**
  the meter allows from it;
- the **lot expiry**, read from the chip.

**Extend** moves the first-use date later, by 30 days or as set in the settings (14, 30, 60 or 90),
never past today. The test count is kept, and the last change can be undone.
If the meter still refuses an extended cassette, take its batteries out for a
moment and set the clock again: until then the meter can remember a cassette it has seen.

Holding a cassette to the phone opens the app even when it's closed; other NFC tags of the same kind don't (they're recognised by the lot data's checksums and passed on to other apps). Every scan stays on the phone
and can be exported as a `.zip` from the settings.

### Use it responsibly

Kept well closed and away from heat and humidity, cassettes often last longer than 90 days, but not
always. After extending one, check it with control solution, or against a fresh cassette on the
same drop of blood, and stop using it if the readings drift.

## Installing

Releases are **pre-releases** for now.

- **F-Droid:** from the [LjL-Droid](https://github.com/LjLies/LjL-Droid) repository, with "unstable
  updates" on (once the app has been added there).
- **APK:** from the [releases](https://github.com/LjLies/CheckLater/releases), or a debug build from
  the latest run under Actions.

## The cassette's chip

An NXP ICODE SLI (ISO 15693): 28 blocks of 4 bytes.

| Blocks | Contents | Lock |
|---|---|---|
| 0–21 | The lot's data: calibration, lot expiry (below). Block 0 is two bytes and their CRC; the last two bytes of block 21 are the CRC of blocks 1–21 before them (both CRC-16/KERMIT, little-endian) | locked at the factory |
| 22–23 | What the meter writes (below) | writable |
| 24–27 | Zero | locked |

The **lot expiry** is the last byte of block 8: a count of months from 2020-05, so `0x2c` (44) is
2024-01 and `0x58` (88) is 2027-09, as on the boxes of the two lots it was checked on. It's the only
whole-byte field that differs between them by the 44 months between the two dates, and no field
of any width holds the days between them. The app takes the lot as usable to the end of that
month. The lot number printed on the cassette and the box (`278759` and `278803` for those two
lots; GS1 `(10) 27880348` for the second) is not stored in any obvious form (binary or BCD, either
byte or bit order). The two lot numbers also differ by 44, so with only these two lots the byte
could as well be counting lots; it's read as the expiry because the meter needs that.

Blocks 22–23 hold 5 bytes, all zero on a new cassette, written by the meter when it first winds the
tape:

| Byte | Meaning |
|---|---|
| 0–1 | First-use date, 16-bit little-endian: bits 15–9 = year − 2000, bits 8–5 = month − 1, bits 4–0 = day − 1 |
| 2 | Tests used (0–50) |
| 3–4 | CRC-16/KERMIT (poly 0x1021 reflected, init 0, no final XOR) of bytes 0–2, little-endian |

Byte 3 is the last byte of block 22, byte 4 the first of block 23; the rest of block 23 is zero.
For example, `5d35010f a5000000` is a first use on 2026-11-30 with 1 test used.

What the meter does with it, from experiments:

- It reads the test count from the chip on every insertion. A wrong CRC makes it report 0 tests.
- It accepts the cassette until **first use + 89 days** (90 days counting the first), and shows the
  earlier of that and the lot expiry. A first use on 2023-06-01 showed "expires 29 Aug 2023".
- An impossible date (month 13, day 32, …) makes it report the cassette as defective.
- It can remember a cassette it has seen; a battery reset clears that, but not the stored readings.
- The date comes from the meter's clock, but setting the clock back doesn't revive an expired
  cassette.

The raw read/write tool these were found with is on the
[`low-level-tool`](https://github.com/LjLies/CheckLater/tree/low-level-tool) branch.

## Building

```bash
./gradlew assembleDebug
```

Unit tests, and screenshots of the main screens rendered with Robolectric:

```bash
./gradlew testDebugUnitTest -Pscreenshots=/tmp/shots
```

Debug builds are signed with the throwaway key in `app/debug.keystore`, so they update each other.

### Releases

Like LjL's other apps (guide: LjLies/Android-Development). The release key lives outside the
repository: locally in `~/.gradle/gradle.properties` (`releaseStoreFile`, `releaseStorePassword`),
on GitHub as the secrets `RELEASE_KEYSTORE` (base64) and `RELEASE_STORE_PASSWORD`.

To publish: bump `versionCode` and `versionName` in `app/build.gradle.kts`, add
`fastlane/metadata/android/*/changelogs/<versionCode>.txt`, then run the *Build* workflow by hand
with "Publish a release" ticked (or push the tag `v<versionName>`). A `versionName` with a hyphen
(`0.1.0-beta1`) is published as a pre-release.

## License

GPL-3.0-or-later (`LICENSE`), except the Gradle wrapper, Apache-2.0 as Gradle ships it. Every
file's license is recorded per the [REUSE](https://reuse.software) specification
(`REUSE.toml`, `LICENSES/`): `reuse lint` checks it.
