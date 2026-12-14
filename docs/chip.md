<!--
SPDX-FileCopyrightText: 2026 LjL
SPDX-License-Identifier: GPL-3.0-or-later
-->

# The cassette's chip

What is known about the chip on Accu-Chek Mobile test cassettes, how it was found out, and what is
still open. The byte layout the app decodes is also in the doc comments of
[`Cassette.kt`](../app/src/main/java/io/github/ljlies/checklater/cassette/Cassette.kt); the raw
read/write tool used for the experiments is on the
[`low-level-tool`](https://github.com/LjLies/CheckLater/tree/low-level-tool) branch, whose README
predates the lot expiry findings below.

Everything here comes from two lots and a handful of cassettes. A conclusion drawn from two lots is
marked as such.

## The tag

An NXP ICODE SLI (SL2ICS20), ISO 15693: 28 blocks of 4 bytes. It has no passwords; the only
protection is a per-block, permanent write lock.

| Blocks | Contents | Lock |
|---|---|---|
| 0–21 | The lot's data: calibration, lot expiry, two checksums | locked at the factory |
| 22–23 | What the meter writes: first-use date and tests used | writable |
| 24–27 | Zero | locked |

All the checksums on the chip are CRC-16/KERMIT (polynomial 0x1021 reflected, i.e. 0x8408; initial
value 0; no final XOR), stored little-endian.

## Lot data (blocks 0–21)

Identical on every cassette of a lot, different between lots.

### The two lots read

| | Lot A | Lot B |
|---|---|---|
| Lot number on cassette and box | `278759` | `278803` |
| Other numbers on the box | REF `07141254` | GS1 `(10) 27880348` |
| Expiry on the box | 30 Jan 2024 | Sep 2027 |

Their blocks 0–21, with `^` under each byte that differs between the two:

```
blk  lot A     lot B
 0   3020a097  3020a097
 1   d85a3213  ff5a3212   ^ . . ^
 2   1e461e46  1e461e46
 3   672832a5  642832a5   ^ . . .
 4   0a140c0e  0a140c0e
 5   10121411  10121411
 6   1f640a0a  1f640a0a
 7   06581a16  0658d2d5   . . ^ ^
 8   0d090a2c  cd0a0a58   ^ ^ . ^
 9   059a8876  b51a8559   ^ ^ ^ ^
10   1bdf407e  1bef407e   . ^ . .
11   f800f1dd  f800f1dd
12   00f1f1a9  00f1f1a9
13   45ffffff  45ffffff
14   7cffff2a  79ffff29   ^ . . ^
15   488bbd00  4783b100   ^ ^ ^ .
16   0006787c  0006787c
17   00000023  0000001d   . . . ^
18   3d464342  3844433d   ^ ^ . ^
19   30240032  35250032   ^ ^ . .
20   3c010f28  3c010f28
21   0000ae0d  0000df27   . . ^ ^
```

These two dumps are also the test data in `CassetteDumpTest.kt` and `ScreenshotTest.kt`.

### Checksums

- **Block 0** is the two bytes `30 20` followed by their CRC, `a0 97` (0x97a0). It is the same on
  both lots, so it may be a format or product header.
- **The last two bytes of block 21** are the CRC of everything from block 1 up to them (block 1
  byte 0 to block 21 byte 1): `ae 0d` for lot A, `df 27` for lot B.

The app takes a tag as a cassette only if it has 28 blocks and both checksums are right.

### Lot expiry: block 8, byte 3

The last byte of block 8 counts months from May 2020: `0x2c` (44) is January 2024 and `0x58` (88)
is September 2027, matching the boxes of both lots. The app takes the lot as usable until the end of
that month.

How it was found: the two expiry dates are 44 months apart, so every field in blocks 1–21 was
compared between the lots for a difference of 44. Fields of 5 to 24 bits at every bit offset were
tried, in both bit orders, and also read as 16- and 32-bit little-endian words.

- Block 8 byte 3 is the only whole byte, read the normal way, that differs by 44.
- Block 9 byte 3 also differs by 44, but only with its bits reversed (`0x76` → `0x6e`, `0x59` →
  `0x9a`). It's taken as a coincidence.
- No field of any width differs by the 1,338–1,339 days between the two dates, so the chip
  apparently stores only a month, not a day.

The caveat: lot numbers `278759` and `278803` also differ by 44. With two lots, block 8 byte 3 could
as well be a lot counter. It's read as the expiry because the meter shows the lot's expiry and has
nowhere else to get it. A third lot would settle it.

### Lot number: not found

The printed lot numbers (`278759`, `278803`), the GS1 lot `27880348`, the REF and the GTIN on the
box were searched for in blocks 0–21 in binary and in BCD, in both byte orders and both bit orders,
at any position. None of them is there. The partial matches look like coincidences:

- `88` in `27880348` is also the expiry byte of lot B (`0x58` = 88).
- Block 10 byte 0 is `0x1b` = 27, as the GS1 lot begins, but it's the same on both lots.

The app tells lots apart by a hash of blocks 0–21 instead.

### The rest

The other bytes that differ between the lots (blocks 1, 3, 7, 8, 9, 10, 14, 15, 17, 18, 19) are
presumably calibration for that lot's strips. Their meaning hasn't been worked out, and the app
doesn't need it. Blocks 0–21 are locked, and neither the app nor the low-level tool tries to
write them.

## Meter state (blocks 22–23)

5 bytes, all zero on a new cassette (which also makes a valid CRC). The meter writes them when it
first winds the tape, not on insertion, using its own clock for the date.

| Byte | Meaning |
|---|---|
| 0–1 | First-use date, 16-bit little-endian: bits 15–9 = year − 2000, bits 8–5 = month − 1, bits 4–0 = day − 1 |
| 2 | Tests used (0–50) |
| 3–4 | CRC of bytes 0–2, little-endian |

Byte 3 is the last byte of block 22, byte 4 the first of block 23; the other 3 bytes of block 23
are zero.

Samples read from real cassettes (blocks 22 and 23):

| Blocks 22–23 | First use | Tests used |
|---|---|---|
| `5d35010f a5000000` | 2026-11-30 | 1 |
| `ba2e328a 52000000` | 2023-06-27 | 50 |
| `192f32e1 ab000000` | 2023-09-26 | 50 |

The second of the 2023 cassettes was started the day after the first one's 90 days ran out.

## What the meter does, from experiments

- It reads the test count from the chip on every insertion. A wrong CRC makes it report 0 tests.
- It accepts the cassette until **first use + 89 days** (90 days counting the first), and shows the
  earlier of that and the lot expiry. A first use written as 2023-06-01 showed "expires 29 Aug
  2023".
- An impossible date (month 13, day 32, …) makes it report the cassette as defective immediately.
- It can remember a cassette it has seen. A battery reset clears that memory, but not the stored
  readings.
- Setting the meter's clock back doesn't revive an expired cassette.

## Open questions

- A third lot's blocks 0–21 and box expiry would confirm (or refute) block 8 byte 3 as the expiry.
- Whether the expiry is the end of the month or a particular day: lot A's box said 30 January, and
  the chip appears to hold only the month.
- What the calibration bytes mean.
