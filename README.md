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

The chip is an NXP ICODE SLI (ISO 15693) of 28 blocks. The lot's data, including its expiry
month, is locked at the factory; the meter writes the first-use date and the tests used into two
writable blocks, with a checksum. CheckLater reads both and rewrites only the first-use date.
What is known about the format, how it was found and what is still open is in
[docs/chip.md](docs/chip.md).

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
