package org.cassettetool;

import java.util.Calendar;
import java.util.TimeZone;

/**
 * The 5 bytes the meter writes into blocks 22-23 (decoded from real cassettes):
 *
 *   byte 0-1  first-use day number, little-endian, days since 1989-07-06
 *   byte 2    number of tests used (0..50)
 *   byte 3-4  CRC-16/KERMIT (poly 0x1021 reflected, init 0, no xorout) of bytes 0-2, little-endian
 *
 * Byte 3 is the last byte of block 22, byte 4 is the first byte of block 23.
 * A new cassette has all zeros, which is also a valid CRC.
 */
public final class CassetteState {
    public static final int EPOCH_Y = 1989, EPOCH_M = 7, EPOCH_D = 6;
    public static final int TESTS_PER_CASSETTE = 50;

    public final int day;       // first-use day number
    public final int used;      // tests used
    public final boolean crcOk;
    public final boolean isNew; // all zero
    private final byte[] b23Tail; // bytes 1..3 of block 23, preserved as-is

    private CassetteState(int day, int used, boolean crcOk, boolean isNew, byte[] b23Tail) {
        this.day = day; this.used = used; this.crcOk = crcOk; this.isNew = isNew; this.b23Tail = b23Tail;
    }

    public static CassetteState decode(byte[] block22, byte[] block23) {
        int day = (block22[0] & 0xff) | (block22[1] & 0xff) << 8;
        int used = block22[2] & 0xff;
        int stored = (block22[3] & 0xff) | (block23[0] & 0xff) << 8;
        boolean ok = crc16Kermit(new byte[]{block22[0], block22[1], block22[2]}) == stored;
        boolean isNew = day == 0 && used == 0 && stored == 0;
        return new CassetteState(day, used, ok, isNew, new byte[]{block23[1], block23[2], block23[3]});
    }

    /** New block 22 and 23 contents with a different first-use day; test count and other bytes kept. */
    public byte[][] withDay(int newDay) {
        if (newDay < 1 || newDay > 0xffff) throw new IllegalArgumentException("day out of range");
        byte[] d = {(byte) newDay, (byte) (newDay >> 8), (byte) used};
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

    // ---- day numbers <-> dates (calendar dates, no time zone shifts)

    static long utcMillis(int y, int m, int d) {
        Calendar c = Calendar.getInstance(TimeZone.getTimeZone("UTC"));
        c.clear();
        c.set(y, m - 1, d);
        return c.getTimeInMillis();
    }

    public static int dayNumber(int y, int m, int d) {
        return (int) ((utcMillis(y, m, d) - utcMillis(EPOCH_Y, EPOCH_M, EPOCH_D)) / 86400000L);
    }

    public static int today() {
        Calendar c = Calendar.getInstance();
        return dayNumber(c.get(Calendar.YEAR), c.get(Calendar.MONTH) + 1, c.get(Calendar.DAY_OF_MONTH));
    }

    public static String dateOf(int day) {
        Calendar c = Calendar.getInstance(TimeZone.getTimeZone("UTC"));
        c.setTimeInMillis(utcMillis(EPOCH_Y, EPOCH_M, EPOCH_D) + day * 86400000L);
        return String.format(java.util.Locale.US, "%04d-%02d-%02d",
                c.get(Calendar.YEAR), c.get(Calendar.MONTH) + 1, c.get(Calendar.DAY_OF_MONTH));
    }

    /** Parses yyyy-mm-dd strictly; returns -1 if invalid. */
    public static int parseDate(String s) {
        if (!s.matches("\\d{4}-\\d{2}-\\d{2}")) return -1;
        int y = Integer.parseInt(s.substring(0, 4)), m = Integer.parseInt(s.substring(5, 7)), d = Integer.parseInt(s.substring(8, 10));
        if (m < 1 || m > 12 || d < 1 || d > 31) return -1;
        int n = dayNumber(y, m, d);
        return dateOf(n).equals(s) ? n : -1; // rejects e.g. 2026-02-31
    }

    public String describe() {
        if (isNew) return "Meter state: NEW (never inserted)";
        StringBuilder sb = new StringBuilder("Meter state: ");
        if (!crcOk) sb.append("CRC BAD (meter will reject) | ");
        sb.append("first use ").append(dateOf(day))
          .append(", +90 days = ").append(dateOf(day + 90))
          .append("\n  tests used ").append(used).append(" (").append(Math.max(0, TESTS_PER_CASSETTE - used)).append(" left)");
        return sb.toString();
    }
}
