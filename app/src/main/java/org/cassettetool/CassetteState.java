package org.cassettetool;

import java.util.Calendar;
import java.util.Locale;
import java.util.TimeZone;

/**
 * The 5 bytes the meter writes into blocks 22-23 when it first winds a cassette:
 *
 *   byte 0-1  first-use date, little-endian 16-bit, packed as
 *             bits 15-9 year-2000, bits 8-5 month-1, bits 4-0 day-1
 *   byte 2    number of tests used (0..50)
 *   byte 3-4  CRC-16/KERMIT (poly 0x1021 reflected, init 0, no xorout) of bytes 0-2, little-endian
 *
 * Byte 3 is the last byte of block 22, byte 4 is the first byte of block 23.
 * A new cassette has all zeros, which is also a valid CRC.
 * An impossible date (month > 12, day > 31) makes the meter report the cassette as defective.
 */
public final class CassetteState {
    public static final int TESTS_PER_CASSETTE = 50;
    public static final int IN_USE_DAYS = 90;

    public final int raw;       // packed first-use date
    public final int used;      // tests used
    public final boolean crcOk;
    public final boolean isNew; // all zero
    private final byte[] b23Tail; // bytes 1..3 of block 23, preserved as-is

    private CassetteState(int raw, int used, boolean crcOk, boolean isNew, byte[] b23Tail) {
        this.raw = raw; this.used = used; this.crcOk = crcOk; this.isNew = isNew; this.b23Tail = b23Tail;
    }

    public static CassetteState decode(byte[] block22, byte[] block23) {
        int raw = (block22[0] & 0xff) | (block22[1] & 0xff) << 8;
        int used = block22[2] & 0xff;
        int stored = (block22[3] & 0xff) | (block23[0] & 0xff) << 8;
        boolean ok = crc16Kermit(new byte[]{block22[0], block22[1], block22[2]}) == stored;
        boolean isNew = raw == 0 && used == 0 && stored == 0;
        return new CassetteState(raw, used, ok, isNew, new byte[]{block23[1], block23[2], block23[3]});
    }

    // ---- packed dates

    public static int pack(int y, int m, int d) { return ((y - 2000) << 9) | ((m - 1) << 5) | (d - 1); }
    public static int year(int raw) { return 2000 + (raw >> 9); }
    public static int month(int raw) { return ((raw >> 5) & 15) + 1; }
    public static int day(int raw) { return (raw & 31) + 1; }

    /** True if raw is a real calendar date. */
    public static boolean valid(int raw) {
        int m = month(raw), d = day(raw);
        if (m > 12) return false;
        Calendar c = utc(year(raw), m, 1);
        return d <= c.getActualMaximum(Calendar.DAY_OF_MONTH);
    }

    public static String format(int raw) {
        if (!valid(raw)) return String.format(Locale.US, "INVALID(y%d m%d d%d)", year(raw), month(raw), day(raw));
        return String.format(Locale.US, "%04d-%02d-%02d", year(raw), month(raw), day(raw));
    }

    /** Parses yyyy-mm-dd; returns -1 if invalid or outside 2000-2127. */
    public static int parse(String s) {
        if (!s.matches("\\d{4}-\\d{2}-\\d{2}")) return -1;
        int y = Integer.parseInt(s.substring(0, 4)), m = Integer.parseInt(s.substring(5, 7)), d = Integer.parseInt(s.substring(8, 10));
        if (y < 2000 || y > 2127 || m < 1 || m > 12 || d < 1 || d > 31) return -1;
        int r = pack(y, m, d);
        return valid(r) ? r : -1;
    }

    public static int today() {
        Calendar c = Calendar.getInstance();
        return pack(c.get(Calendar.YEAR), c.get(Calendar.MONTH) + 1, c.get(Calendar.DAY_OF_MONTH));
    }

    static Calendar utc(int y, int m, int d) {
        Calendar c = Calendar.getInstance(TimeZone.getTimeZone("UTC"));
        c.clear();
        c.set(y, m - 1, d);
        return c;
    }

    /** Whole days from date a to date b (both packed, valid). */
    public static int daysBetween(int a, int b) {
        return (int) ((utc(year(b), month(b), day(b)).getTimeInMillis() - utc(year(a), month(a), day(a)).getTimeInMillis()) / 86400000L);
    }

    public static int plusDays(int raw, int n) {
        Calendar c = utc(year(raw), month(raw), day(raw));
        c.add(Calendar.DAY_OF_MONTH, n);
        return pack(c.get(Calendar.YEAR), c.get(Calendar.MONTH) + 1, c.get(Calendar.DAY_OF_MONTH));
    }

    // ---- writing

    /** New block 22 and 23 contents with a different first-use date; test count and other bytes kept. */
    public byte[][] withDate(int newRaw) {
        if (!valid(newRaw)) throw new IllegalArgumentException("invalid date");
        byte[] d = {(byte) newRaw, (byte) (newRaw >> 8), (byte) used};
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

    /** Description relative to the given date (packed), normally the scan date. */
    public String describe(int onDate) {
        if (isNew) return "Meter state: NEW (never wound)";
        StringBuilder sb = new StringBuilder("Meter state: ");
        if (!crcOk) sb.append("CRC BAD (meter rejects) | ");
        if (!valid(raw)) return sb.append("first use ").append(format(raw)).append(" -> meter says DEFECTIVE").toString();
        int end = plusDays(raw, IN_USE_DAYS), left = daysBetween(onDate, end);
        sb.append("first use ").append(format(raw))
          .append("\n  90-day period ends ").append(format(end))
          .append(left >= 0 ? " (" + left + " days left)" : " (" + (-left) + " days ago)")
          .append("\n  tests used ").append(used).append(" (").append(Math.max(0, TESTS_PER_CASSETTE - used)).append(" left)");
        return sb.toString();
    }
}
