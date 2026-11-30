package org.cassettetool;

import java.util.Locale;

/**
 * The 5 bytes the meter writes into blocks 22-23:
 *
 *   byte 0-1  first-use stamp, little-endian, from the meter's internal counter
 *   byte 2    number of tests used (0..50)
 *   byte 3-4  CRC-16/KERMIT (poly 0x1021 reflected, init 0, no xorout) of bytes 0-2, little-endian
 *
 * Byte 3 is the last byte of block 22, byte 4 is the first byte of block 23.
 * A new cassette has all zeros, which is also a valid CRC.
 *
 * The counter is NOT calendar time: it appears to tick every 6 hours only while the meter has
 * power, and ignores the clock the user sets. The meter writes the stamp at the first winding.
 * Measured: a first use 345 units before the meter's "now" was accepted, 375 was rejected,
 * consistent with 90 days = 360 units of 6 hours.
 */
public final class CassetteState {
    public static final int TESTS_PER_CASSETTE = 50;
    public static final int UNITS_PER_DAY = 4;
    public static final long UNIT_MS = 6L * 3600 * 1000;
    public static final int LIMIT_UNITS = 90 * UNITS_PER_DAY;

    public final int stamp;     // first-use stamp
    public final int used;      // tests used
    public final boolean crcOk;
    public final boolean isNew; // all zero
    private final byte[] b23Tail; // bytes 1..3 of block 23, preserved as-is

    private CassetteState(int stamp, int used, boolean crcOk, boolean isNew, byte[] b23Tail) {
        this.stamp = stamp; this.used = used; this.crcOk = crcOk; this.isNew = isNew; this.b23Tail = b23Tail;
    }

    public static CassetteState decode(byte[] block22, byte[] block23) {
        int stamp = (block22[0] & 0xff) | (block22[1] & 0xff) << 8;
        int used = block22[2] & 0xff;
        int stored = (block22[3] & 0xff) | (block23[0] & 0xff) << 8;
        boolean ok = crc16Kermit(new byte[]{block22[0], block22[1], block22[2]}) == stored;
        boolean isNew = stamp == 0 && used == 0 && stored == 0;
        return new CassetteState(stamp, used, ok, isNew, new byte[]{block23[1], block23[2], block23[3]});
    }

    /** New block 22 and 23 contents with a different first-use stamp; test count and other bytes kept. */
    public byte[][] withStamp(int newStamp) {
        if (newStamp < 1 || newStamp > 0xffff) throw new IllegalArgumentException("stamp out of range");
        byte[] d = {(byte) newStamp, (byte) (newStamp >> 8), (byte) used};
        int c = crc16Kermit(d);
        byte[] b22 = {d[0], d[1], d[2], (byte) c};
        byte[] b23 = {(byte) (c >> 8), b23Tail[0], b23Tail[1], b23Tail[2]};
        return new byte[][]{b22, b23};
    }

    public static int crc16Kermit(byte[] data) {
        int c = 0;
        for (byte x : data) {
            c ^= x & 0xff;
            for (int i = 0; i < 8; i++) c = (c & 1) != 0 ? (c >>> 1) ^ 0x8408 : c >>> 1;
        }
        return c & 0xffff;
    }

    /** Estimated meter counter at time t, from an anchor (a stamp the meter wrote, and when). */
    public static int estimateNow(int anchorStamp, long anchorTime, long t) {
        return anchorStamp + (int) Math.floor((t - anchorTime) / (double) UNIT_MS);
    }

    static String days(int units) { return String.format(Locale.US, "%.1f", units / (double) UNITS_PER_DAY); }

    /** Description relative to the meter's (estimated) counter value at the time of the scan. */
    public String describe(int nowStamp) {
        if (isNew) return "Meter state: NEW (never wound)";
        StringBuilder sb = new StringBuilder("Meter state: ");
        if (!crcOk) sb.append("CRC BAD (meter rejects) | ");
        int age = nowStamp - stamp, left = LIMIT_UNITS - age;
        sb.append("first use ").append(stamp).append(" = ").append(days(age)).append(" days before meter-now")
          .append("\n  90-day limit: ").append(left >= 0 ? "~" + days(left) + " days left" : "passed ~" + days(-left) + " days ago")
          .append("\n  tests used ").append(used).append(" (").append(Math.max(0, TESTS_PER_CASSETTE - used)).append(" left)");
        return sb.toString();
    }
}
