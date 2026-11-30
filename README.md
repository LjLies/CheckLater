# Accu-Chek Mobile cassette tag tool

A small Android app for reading, and carefully writing, the RFID tag on Accu-Chek Mobile test cassettes.
It exists to find out how the meter tracks the **90-day in-use period** and the test count. It does
**not** touch the fixed expiry date or the calibration data.

> Personal research tool. Strips used past their limits can read inaccurately. Before relying on a
> cassette for treatment decisions, check it with control solution and against a fresh cassette.

## What is known about the tag

- NXP ICODE SLI (SL2ICS20), ISO 15693. 28 user blocks of 4 bytes. No passwords: the only protection
  is a per-block, **permanent** write lock.
- Blocks 0–21: identical across cassettes of the same lot. Lot data: calibration, expiry, etc.
  Reportedly locked at the factory.
- Blocks 22–23: per-cassette state written by the meter. Reportedly `00000000 00000000` on a new
  cassette. On two fully used cassettes they held `192f32e1 ab` and `ba2e328a 52`. The third byte is
  `0x32` = 50 on both, possibly the number of tests used.
- Blocks 24–27: zero.

Source for the "reportedly" parts: a 2015 user report,
<https://www.test-poloska.ru/novosti/test-kassety-akku-chek-mobayl-rasskaz-polzovatelya/>.

## Safety built into the app

- Only blocks **22–27** can be written. Blocks 0–21 are refused in two separate places in the code.
- The ISO 15693 lock commands are not in the code at all, so nothing can be locked by accident.
- The **first scan** of each cassette (by UID) is saved as its *original* and never overwritten.
  **Restore original** writes blocks 22–27 back to those values.
- Every scan, including the ones made just before and after each write, is saved with a timestamp.
- A write is armed for one cassette (UID) and one expected old value. If you tap a different cassette,
  or the block has changed since you armed it, nothing is written.
- After each write, the block is read back and compared. If contact is lost, the app disarms itself.

Saved dumps live in the app's private storage, so **uninstalling the app deletes them**. Use
*Share all saved dumps* regularly to keep a copy elsewhere. The APK is always signed with the same
key (`keystore/`), so new versions install over old ones without losing data.

## Using it

1. Install the APK. From the latest *Build APK* run under the Actions tab, download the
   `CassetteTool-apk` artifact, unzip it, and allow installs from unknown sources.
2. **Read:** open the app and hold the phone flat on the cassette's label until the table appears.
   The table shows each block, whether it is **LOCK**ed or **open**, and `was …` where a block differs
   from the original.
3. **Write:** after a read, enter a block (22–27) and 8 hex digits, tap *Arm write*, then hold the
   phone on the same cassette until it says WRITE OK or WRITE FAILED.
4. **Restore:** read the cassette, tap *Arm restore original*, then tap the cassette.

## Suggested experiments

1. Read both old cassettes and note which blocks are locked.
2. Insert an old cassette in the meter and note the exact message. It will probably say "expired",
   which may hide everything else.
3. Change `0x32` to `0x31` in block 22, reinsert, and compare the message. Then try
   `00000000` / `00000000` in blocks 22 and 23. Restore afterwards.
4. With in-date cassettes: dump after **every** test, and dump one that became unusable after being
   removed mid-use. That is what will decode blocks 22–23.

## Building

- `./build.sh` builds with the plain SDK tools: aapt2, javac, d8, apksigner, and no Gradle. It needs
  `ANDROID_HOME` with `platforms;android-35` and `build-tools;35.0.0`. Output: `build-manual/CassetteTool.apk`.
- `gradle assembleDebug` (Gradle 8.14) also works, for Android Studio.
