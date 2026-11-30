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
- Blocks 22–23: the only writable blocks. The meter keeps its per-cassette state here, in 5 bytes
  (decoded from three real samples; see below). A new cassette has all zeros.
- Blocks 24–27: zero, locked.

### Meter state in blocks 22–23

| Byte | Meaning |
|---|---|
| 0–1 | First-use date, little-endian 16-bit: bits 15–9 = year − 2000, bits 8–5 = month − 1, bits 4–0 = day − 1 |
| 2 | Tests used (0–50) |
| 3–4 | CRC-16/KERMIT (poly 0x1021 reflected, init 0, no final XOR) of bytes 0–2, little-endian |

Byte 3 is the last byte of block 22 and byte 4 the first byte of block 23. The remaining 3 bytes of
block 23 are zero. A new cassette is all zeros, which also has a valid CRC.

Examples: `5d35010f a5…` = first use 2026-11-30, 1 test used. `ba2e328a 52…` = 2023-06-27, 50 used.
`192f32e1 ab…` = 2023-09-26, 50 used. The second cassette was started the day after the first one's
90 days ran out.

What the experiments showed:

- The meter writes the date (from its clock) and the count **when it first winds the tape**, not on
  insertion.
- The test count is read from the chip on every insertion. A wrong CRC makes the meter report 0 tests.
- An impossible date (month 13, day 32, …) makes the meter report the cassette as **defective**
  immediately.
- The meter shows the nearer of the lot expiry and first use + 90 days. With this lot (expired
  30 Jan 2024) it always showed the lot date, so the 90-day logic could not be observed directly.
- The meter can also remember a cassette it has seen. A battery reset clears that memory, but not
  the stored readings.
- The fixed lot expiry (30 Jan 2024 for lot 278759) is somewhere in the locked blocks 0–21, in an
  unknown encoding.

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
2. **Read:** open the app and hold the phone flat on the cassette's label. The screen shows the decoded
   meter state (first-use date, end of the 90-day period, tests used and left, CRC), then each block as **LOCK** or
   **open**, with `was …` where it differs from the original.
3. **Set first-use date:** after a read, enter a date (blank = today), tap *Arm set first-use date*,
   then tap the cassette. The test count is kept and the CRC recalculated.
4. **Raw write:** enter a block (22–27) and 8 hex digits, tap *Arm raw write*, then tap the cassette.
5. **Restore:** *Arm restore original*, then tap the cassette. This writes back the very first scan,
   including the test count from that time.

If contact is lost during a write, the app stays armed: tapping again safely finishes the job, because
each block must hold either its old value or the target value before anything is written.

## Building

- `./build.sh` builds with the plain SDK tools: aapt2, javac, d8, apksigner, and no Gradle. It needs
  `ANDROID_HOME` with `platforms;android-35` and `build-tools;35.0.0`. Output: `build-manual/CassetteTool.apk`.
- `gradle assembleDebug` (Gradle 8.14) also works, for Android Studio.
