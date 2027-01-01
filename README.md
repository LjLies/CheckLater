# CheckLater

Reads Accu-Chek Mobile test cassettes over NFC and extends the 90 days the meter allows after a
cassette's first use.

> Independent project: not affiliated with, endorsed by or connected to Roche. Accu-Chek is a
> trademark of Roche; product names are used only to say what the app works with. No warranty: use
> at your own risk.

<p>
  <img src="fastlane/metadata/android/en-US/images/phoneScreenshots/1.png" width="24%" alt="A cassette in use: tests left, first use, end of the 90 days and lot expiry">
  <img src="fastlane/metadata/android/en-US/images/phoneScreenshots/2.png" width="24%" alt="A cassette whose 90 days are over, with the Extend button">
  <img src="fastlane/metadata/android/en-US/images/phoneScreenshots/3.png" width="24%" alt="Extending: hold the cassette to the phone">
  <img src="fastlane/metadata/android/en-US/images/phoneScreenshots/4.png" width="24%" alt="An extended cassette, with Undo and the advice to check it">
</p>

## Installing

- **F-Droid:** from the [LjL-Droid](https://github.com/LjLies/LjL-Droid) repository. Versions with
  a hyphen in their number are betas, offered only with "unstable updates" on.
- **APK:** from the [releases](https://github.com/LjLies/CheckLater/releases).

The phone needs NFC, which is the only permission the app uses.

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

## Building

```bash
./gradlew assembleDebug
```

Unit tests, and screenshots of the main screens rendered with Robolectric:

```bash
./gradlew testDebugUnitTest -Pscreenshots=/tmp/shots
```

Debug builds are signed with the throwaway key in `app/debug.keystore`, so they update each other.

## The cassette's chip

The chip is an NXP ICODE SLI (ISO 15693) of 28 blocks. The lot's data, including its expiry
month, is locked at the factory; the meter writes the first-use date and the tests used into two
writable blocks, with a checksum. CheckLater reads both and rewrites only the first-use date.
What is known about the format, how it was found and what is still open is in
[docs/chip.md](docs/chip.md).

## License

GPL-3.0-or-later (`LICENSE`), except the Gradle wrapper, Apache-2.0 as Gradle ships it. Every
file's license is recorded per the [REUSE](https://reuse.software) specification
(`REUSE.toml`, `LICENSES/`): `reuse lint` checks it.
