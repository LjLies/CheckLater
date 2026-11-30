package org.cassettetool;

import android.app.Activity;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Intent;
import android.graphics.Color;
import android.graphics.Typeface;
import android.nfc.NfcAdapter;
import android.nfc.Tag;
import android.nfc.tech.NfcV;
import android.os.Bundle;
import android.text.InputType;
import android.view.View;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.text.SimpleDateFormat;
import java.util.Arrays;
import java.util.Date;
import java.util.Locale;

/**
 * Reads and (carefully) writes Accu-Chek Mobile cassette tags (NXP ICODE SLI, ISO 15693).
 *
 * Safety rules enforced in code:
 *  - Only blocks 22..27 can ever be written. Blocks 0..21 hold the lot's calibration
 *    and fixed expiry and are never touched.
 *  - The ISO 15693 "lock block" / "lock AFI" / "lock DSFID" commands do not exist in
 *    this code, so nothing can be locked permanently.
 *  - The first scan of every cassette is saved as its "original" backup and never
 *    overwritten. Every later scan is saved too.
 *  - A write is armed for one specific cassette (UID) and one specific old value; if the
 *    cassette or the block's current content differ when you tap, nothing is written.
 *  - After every write the block is read back and compared.
 */
public class MainActivity extends Activity implements NfcAdapter.ReaderCallback {

    static final int FIRST_WRITABLE = 22;
    static final int LAST_WRITABLE = 27;

    static final int MODE_READ = 0, MODE_WRITE = 1, MODE_RESTORE = 2;

    NfcAdapter nfc;
    TextView statusView, dumpView;
    EditText blockEdit, dataEdit, daysEdit;
    TextView anchorView;

    volatile int mode = MODE_READ;
    volatile byte[] armedUid;
    // An armed write is a list of (block, value expected before, value to write).
    // Each block must hold either its expected old value or already the new one, so a
    // retry after an interrupted write is safe and simply finishes the job.
    volatile int[] armedBlocks;
    volatile byte[][] armedOld, armedNew;
    volatile String armedLabel;
    volatile Dump last;
    volatile String lastSaved = "";

    // ---------------------------------------------------------------- data

    static class Dump {
        byte[] uid;          // as Android reports it (LSB first, like Metrodroid's tagId)
        byte[] sysInfo;      // Get System Information response without the flags byte
        byte[][] blocks;
        boolean[] locked;    // null if the tag did not answer the security-status command
        long time;

        JSONObject toJson() throws Exception {
            JSONObject o = new JSONObject();
            o.put("tagId", hex(uid));
            o.put("scannedAt", new SimpleDateFormat("yyyy-MM-dd HH:mm:ss Z", Locale.US).format(new Date(time)));
            o.put("timeInMillis", time);
            o.put("sysInfo", sysInfo == null ? JSONObject.NULL : hex(sysInfo));
            JSONArray pages = new JSONArray();
            for (int i = 0; i < blocks.length; i++) {
                JSONObject p = new JSONObject();
                p.put("block", i);
                p.put("data", hex(blocks[i]));
                p.put("locked", locked == null ? JSONObject.NULL : locked[i]);
                pages.put(p);
            }
            o.put("pages", pages);
            return o;
        }

        static Dump fromJson(String s) throws Exception {
            JSONObject o = new JSONObject(s);
            Dump d = new Dump();
            d.uid = unhex(o.getString("tagId"));
            d.time = o.optLong("timeInMillis");
            JSONArray pages = o.getJSONArray("pages");
            d.blocks = new byte[pages.length()][];
            for (int i = 0; i < pages.length(); i++) d.blocks[i] = unhex(pages.getJSONObject(i).getString("data"));
            return d;
        }
    }

    // ---------------------------------------------------------------- UI

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        nfc = NfcAdapter.getDefaultAdapter(this);

        int pad = dp(14);
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(pad, pad, pad, pad);

        statusView = new TextView(this);
        statusView.setTextSize(17);
        statusView.setPadding(0, 0, 0, pad);
        root.addView(statusView);

        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        blockEdit = new EditText(this);
        blockEdit.setHint("block 22-27");
        blockEdit.setInputType(InputType.TYPE_CLASS_NUMBER);
        row.addView(blockEdit, new LinearLayout.LayoutParams(0, -2, 1));
        dataEdit = new EditText(this);
        dataEdit.setHint("8 hex digits");
        dataEdit.setTypeface(Typeface.MONOSPACE);
        dataEdit.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
        row.addView(dataEdit, new LinearLayout.LayoutParams(0, -2, 2));

        anchorView = new TextView(this);
        root.addView(anchorView);
        root.addView(button("Use last scan's first use as meter-now anchor", 7));
        TextView h1 = new TextView(this);
        h1.setText("\nSet first use to N days before meter-now (blank = 1). Keeps the test count.");
        root.addView(h1);
        daysEdit = new EditText(this);
        daysEdit.setHint("days, 0-89");
        daysEdit.setInputType(InputType.TYPE_CLASS_NUMBER);
        root.addView(daysEdit);
        root.addView(button("Arm set first use (then tap cassette)", 6));

        TextView h2 = new TextView(this);
        h2.setText("\nRaw write (blocks 22-27):");
        root.addView(h2);
        root.addView(row);
        root.addView(button("Arm raw write (then tap cassette)", 1));
        root.addView(button("Arm restore original (then tap cassette)", 2));
        root.addView(button("Cancel / back to read mode", 3));
        root.addView(button("Copy last dump", 4));
        root.addView(button("Share all saved dumps (.zip file)", 5));

        dumpView = new TextView(this);
        dumpView.setTypeface(Typeface.MONOSPACE);
        dumpView.setTextSize(13);
        dumpView.setTextIsSelectable(true);
        dumpView.setPadding(0, pad, 0, 0);
        root.addView(dumpView);

        ScrollView sv = new ScrollView(this);
        sv.setFitsSystemWindows(true);
        sv.addView(root);
        setContentView(sv);

        showAnchor();
        if (nfc == null) status("This phone has no NFC.", true);
        else showReadPrompt();
    }

    Button button(String text, final int action) {
        Button btn = new Button(this);
        btn.setText(text);
        btn.setAllCaps(false);
        btn.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                switch (action) {
                    case 1: armWrite(); break;
                    case 2: armRestore(); break;
                    case 3: mode = MODE_READ; showReadPrompt(); break;
                    case 4: copyLast(); break;
                    case 5: shareAll(); break;
                    case 6: armSetFirstUse(); break;
                    case 7: setAnchorFromLast(); break;
                }
            }
        });
        return btn;
    }

    int dp(int v) { return (int) (v * getResources().getDisplayMetrics().density + 0.5f); }

    void status(String s, boolean bad) {
        setStatus(s, bad ? Color.rgb(0xd0, 0x30, 0x30) : Color.rgb(0x20, 0x90, 0x40));
    }

    void info(String s) { setStatus(s, Color.rgb(0x30, 0x70, 0xd0)); }

    void setStatus(final String s, final int color) {
        runOnUiThread(new Runnable() {
            @Override public void run() { statusView.setText(s); statusView.setTextColor(color); }
        });
    }

    void showReadPrompt() {
        if (nfc != null && !nfc.isEnabled()) status("NFC is turned off. Turn it on in Android settings.", true);
        else info("READ MODE\nHold the phone on a cassette's label and keep still until the dump appears.");
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (nfc != null) {
            Bundle opts = new Bundle();
            opts.putInt(NfcAdapter.EXTRA_READER_PRESENCE_CHECK_DELAY, 1000);
            nfc.enableReaderMode(this, this,
                    NfcAdapter.FLAG_READER_NFC_V | NfcAdapter.FLAG_READER_SKIP_NDEF_CHECK, opts);
        }
    }

    @Override
    protected void onPause() {
        super.onPause();
        if (nfc != null) nfc.disableReaderMode(this);
    }

    // ---------------------------------------------------------------- arming

    void armWrite() {
        Dump d = last;
        if (d == null) { status("Scan the cassette first (read mode), then arm the write.", true); return; }
        int blk;
        try { blk = Integer.parseInt(blockEdit.getText().toString().trim()); }
        catch (NumberFormatException e) { status("Enter a block number between 22 and 27.", true); return; }
        if (blk < FIRST_WRITABLE || blk > LAST_WRITABLE || blk >= d.blocks.length) {
            status("Refused: only blocks 22-27 may be written. Blocks 0-21 hold calibration and expiry.", true);
            return;
        }
        String hx = dataEdit.getText().toString().replaceAll("\\s", "").toLowerCase(Locale.US);
        if (!hx.matches("[0-9a-f]{8}")) { status("Data must be exactly 8 hex digits (4 bytes), e.g. 192f31e1.", true); return; }
        if (d.locked != null && d.locked[blk]) { status("Block " + blk + " is LOCKED on this cassette; it cannot be written.", true); return; }
        if (originalFile(d.uid).exists() == false) { status("No original backup for this cassette; scan it again first.", true); return; }
        byte[] data = unhex(hx);
        if (Arrays.equals(data, d.blocks[blk])) { status("Block " + blk + " already contains " + hx + ". Nothing to do.", true); return; }
        arm(d, new int[]{blk}, new byte[][]{data}, "RAW WRITE");
    }

    // ---- meter-now anchor: a stamp the meter itself wrote, and the phone time of that scan.
    // Default: the value the meter wrote on 2026-11-30 at about 13:57 CET.
    static final int DEFAULT_ANCHOR = 13661;
    static final long DEFAULT_ANCHOR_TIME = 1796043420000L;

    int anchorStamp() { return getSharedPreferences("p", MODE_PRIVATE).getInt("anchorStamp", DEFAULT_ANCHOR); }
    long anchorTime() { return getSharedPreferences("p", MODE_PRIVATE).getLong("anchorTime", DEFAULT_ANCHOR_TIME); }
    int meterNow(long t) { return CassetteState.estimateNow(anchorStamp(), anchorTime(), t); }

    void showAnchor() {
        final String t = "Meter-now estimate: " + meterNow(System.currentTimeMillis()) + "  (anchor " + anchorStamp() + " at "
                + new SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.US).format(new Date(anchorTime())) + ", +4 per day)";
        runOnUiThread(new Runnable() { @Override public void run() { anchorView.setText(t); } });
    }

    void setAnchorFromLast() {
        Dump d = last;
        if (d == null || d.blocks.length < 24) { status("Scan a cassette first.", true); return; }
        CassetteState st = CassetteState.decode(d.blocks[22], d.blocks[23]);
        if (st.isNew || !st.crcOk) { status("This cassette has no valid first-use value.", true); return; }
        getSharedPreferences("p", MODE_PRIVATE).edit().putInt("anchorStamp", st.stamp).putLong("anchorTime", d.time).apply();
        showAnchor();
        info("Anchor set to " + st.stamp + ".\nOnly do this right after the meter wound a NEW cassette for the first time; "
                + "otherwise the estimate will be wrong.");
    }

    void armSetFirstUse() {
        Dump d = last;
        if (d == null || d.blocks.length < 24) { status("Scan the cassette first, then arm.", true); return; }
        CassetteState st = CassetteState.decode(d.blocks[22], d.blocks[23]);
        if (st.isNew) { status("This cassette has never been wound by a meter; nothing to change.", true); return; }
        if (!st.crcOk) { status("Blocks 22-23 have a bad CRC, so the test count can't be trusted. Restore first.", true); return; }
        String s = daysEdit.getText().toString().trim();
        int n;
        try { n = s.isEmpty() ? 1 : Integer.parseInt(s); } catch (NumberFormatException e) { n = -1; }
        if (n < 0 || n > 89) { status("Enter 0 to 89 days.", true); return; }
        int now = meterNow(System.currentTimeMillis());
        int stamp = now - n * CassetteState.UNITS_PER_DAY;
        if (stamp == st.stamp) { status("First use is already " + stamp + ".", true); return; }
        byte[][] nb = st.withStamp(stamp);
        arm(d, new int[]{22, 23}, nb, "SET FIRST USE " + st.stamp + " -> " + stamp + " (" + n + " days before meter-now " + now + ")"
                + "\n(tests used stays " + st.used + ")");
    }

    void arm(Dump d, int[] blocks, byte[][] news, String label) {
        if (!originalFile(d.uid).exists()) { status("No original backup for this cassette; scan it again first.", true); return; }
        java.util.ArrayList<Integer> bl = new java.util.ArrayList<Integer>();
        java.util.ArrayList<byte[]> nw = new java.util.ArrayList<byte[]>(), ol = new java.util.ArrayList<byte[]>();
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < blocks.length; i++) {
            int blk = blocks[i];
            if (blk < FIRST_WRITABLE || blk > LAST_WRITABLE) { status("Refused: block " + blk + " is outside 22-27.", true); return; }
            if (d.locked != null && d.locked[blk]) { status("Block " + blk + " is LOCKED on this cassette.", true); return; }
            if (Arrays.equals(d.blocks[blk], news[i])) continue;
            bl.add(blk); nw.add(news[i].clone()); ol.add(d.blocks[blk].clone());
            sb.append("block ").append(blk).append(": ").append(hex(d.blocks[blk])).append(" -> ").append(hex(news[i])).append('\n');
        }
        if (bl.isEmpty()) { status("Nothing to change.", true); return; }
        int[] ba = new int[bl.size()];
        for (int i = 0; i < ba.length; i++) ba[i] = bl.get(i);
        armedUid = d.uid;
        armedBlocks = ba;
        armedNew = nw.toArray(new byte[0][]);
        armedOld = ol.toArray(new byte[0][]);
        armedLabel = label;
        mode = MODE_WRITE;
        info(label + " ARMED\nCassette " + hex(d.uid) + "\n" + sb
                + "\nNow hold the phone on THE SAME cassette and keep still until it says done.");
    }

    void armRestore() {
        Dump d = last;
        if (d == null) { status("Scan the cassette first, then arm the restore.", true); return; }
        if (!originalFile(d.uid).exists()) { status("No original backup for this cassette.", true); return; }
        armedUid = d.uid;
        mode = MODE_RESTORE;
        info("RESTORE ARMED\nCassette " + hex(d.uid) + "\nBlocks 22-27 will be set back to their values from the first scan."
                + "\n\nNow hold the phone on THE SAME cassette and keep still.");
    }

    // ---------------------------------------------------------------- NFC

    @Override
    public void onTagDiscovered(Tag tag) {
        NfcV v = NfcV.get(tag);
        if (v == null) { status("Not an ISO 15693 tag.", true); return; }
        try {
            v.connect();
            int m = mode;
            if (m == MODE_WRITE) doWrite(v, tag.getId());
            else if (m == MODE_RESTORE) doRestore(v, tag.getId());
            else {
                Dump d = readAll(v, tag.getId());
                saveAndShow(d);
                status("Read OK (" + d.blocks.length + " blocks).\n" + lastSaved + (d.locked == null ? "\nLock status not available." : ""), false);
            }
        } catch (Exception e) {
            boolean armed = mode != MODE_READ;
            status("Communication failed: " + e.getMessage()
                    + (armed ? "\nSTILL ARMED. A write may be half done; tapping again safely finishes it (or press Cancel)."
                             : "\nHold still and tap again.") , true);
        } finally {
            try { v.close(); } catch (IOException ignored) {}
        }
    }

    void doWrite(NfcV v, byte[] uid) throws Exception {
        if (!Arrays.equals(uid, armedUid)) { status("Different cassette (" + hex(uid) + "). Nothing written. Tap the armed one.", true); return; }
        Dump before = readAll(v, uid);
        saveAndShow(before);
        int[] bl = armedBlocks;
        for (int i = 0; i < bl.length; i++) {
            byte[] cur = before.blocks[bl[i]];
            if (!Arrays.equals(cur, armedOld[i]) && !Arrays.equals(cur, armedNew[i])) {
                mode = MODE_READ;
                status("Block " + bl[i] + " holds " + hex(cur) + ", which is neither the value it had when armed nor the target. Nothing written; disarmed.", true);
                return;
            }
            if (before.locked != null && before.locked[bl[i]]) { mode = MODE_READ; status("Block " + bl[i] + " is locked. Nothing written.", true); return; }
        }
        StringBuilder sb = new StringBuilder();
        boolean ok = true;
        for (int i = 0; i < bl.length && ok; i++) {
            if (Arrays.equals(before.blocks[bl[i]], armedNew[i])) { sb.append("block ").append(bl[i]).append(" already done\n"); continue; }
            String err = writeBlock(v, uid, bl[i], armedNew[i]);
            byte[] now = readBlock(v, uid, bl[i]);
            boolean good = Arrays.equals(now, armedNew[i]);
            ok = good;
            sb.append("block ").append(bl[i]).append(" = ").append(hex(now)).append(good ? " ok\n" : " FAILED" + (err != null ? " (" + err + ")" : "") + "\n");
        }
        if (ok) mode = MODE_READ;
        saveAndShow(readAll(v, uid));
        if (ok) status(armedLabel + "\nDONE, verified.\n" + sb + lastSaved + "\nBack in read mode.", false);
        else status(armedLabel + "\nNOT FINISHED:\n" + sb + "Still armed: hold still and tap again to finish, or Cancel.", true);
    }

    void doRestore(NfcV v, byte[] uid) throws Exception {
        if (!Arrays.equals(uid, armedUid)) { status("Different cassette (" + hex(uid) + "). Nothing written.", true); return; }
        Dump orig = Dump.fromJson(new String(Files.readAllBytes(originalFile(uid).toPath()), StandardCharsets.UTF_8));
        Dump before = readAll(v, uid);
        saveAndShow(before);
        StringBuilder sb = new StringBuilder();
        boolean ok = true;
        for (int blk = FIRST_WRITABLE; blk <= LAST_WRITABLE && blk < before.blocks.length; blk++) {
            if (Arrays.equals(before.blocks[blk], orig.blocks[blk])) continue;
            if (before.locked != null && before.locked[blk]) { ok = false; sb.append("block ").append(blk).append(" locked\n"); continue; }
            writeBlock(v, uid, blk, orig.blocks[blk]);
            byte[] now = readBlock(v, uid, blk);
            boolean good = Arrays.equals(now, orig.blocks[blk]);
            ok &= good;
            sb.append("block ").append(blk).append(" -> ").append(hex(now)).append(good ? " ok\n" : " FAILED\n");
        }
        mode = MODE_READ;
        saveAndShow(readAll(v, uid));
        status((sb.length() == 0 ? "Already identical to the original; nothing written.\n" : (ok ? "RESTORE OK\n" : "RESTORE INCOMPLETE, tap again after re-arming\n") + sb)
                + "Back in read mode.", !ok);
    }

    // Raw ISO 15693 commands. Flags 0x22 = addressed + high data rate. Android adds the CRC.

    static byte[] cmd(int code, byte[] uid, byte... params) {
        byte[] c = new byte[2 + uid.length + params.length];
        c[0] = 0x22;
        c[1] = (byte) code;
        System.arraycopy(uid, 0, c, 2, uid.length);
        System.arraycopy(params, 0, c, 2 + uid.length, params.length);
        return c;
    }

    static void checkOk(byte[] r, String what) throws IOException {
        if (r == null || r.length == 0) throw new IOException(what + ": empty response");
        if ((r[0] & 1) != 0) throw new IOException(what + ": tag error 0x" + (r.length > 1 ? String.format("%02x", r[1]) : "??"));
    }

    static byte[] readBlock(NfcV v, byte[] uid, int blk) throws IOException {
        byte[] r = v.transceive(cmd(0x20, uid, (byte) blk));
        checkOk(r, "read block " + blk);
        return Arrays.copyOfRange(r, 1, r.length);
    }

    /** Returns null on a clean OK response, otherwise a description; the caller always reads back. */
    static String writeBlock(NfcV v, byte[] uid, int blk, byte[] data) {
        if (blk < FIRST_WRITABLE || blk > LAST_WRITABLE || data.length != 4)
            throw new IllegalArgumentException("refusing to write block " + blk);
        byte[] params = new byte[5];
        params[0] = (byte) blk;
        System.arraycopy(data, 0, params, 1, 4);
        try {
            byte[] r = v.transceive(cmd(0x21, uid, params));
            checkOk(r, "write block " + blk);
            return null;
        } catch (IOException e) {
            return e.getMessage();
        }
    }

    static Dump readAll(NfcV v, byte[] uid) throws IOException {
        Dump d = new Dump();
        d.uid = uid;
        d.time = System.currentTimeMillis();
        int nBlocks = 28;
        try {
            byte[] r = v.transceive(cmd(0x2B, uid));
            checkOk(r, "system info");
            d.sysInfo = Arrays.copyOfRange(r, 1, r.length);
            int infoFlags = r[1] & 0xff, p = 10;
            if ((infoFlags & 1) != 0) p++;
            if ((infoFlags & 2) != 0) p++;
            if ((infoFlags & 4) != 0 && r.length > p) nBlocks = (r[p] & 0xff) + 1;
        } catch (IOException ignored) { }
        d.blocks = new byte[nBlocks][];
        for (int i = 0; i < nBlocks; i++) d.blocks[i] = readBlock(v, uid, i);
        try {
            byte[] r = v.transceive(cmd(0x2C, uid, (byte) 0, (byte) (nBlocks - 1)));
            checkOk(r, "security status");
            if (r.length >= 1 + nBlocks) {
                d.locked = new boolean[nBlocks];
                for (int i = 0; i < nBlocks; i++) d.locked[i] = (r[1 + i] & 1) != 0;
            }
        } catch (IOException ignored) { }
        return d;
    }

    // ---------------------------------------------------------------- storage

    File dir() { File f = new File(getFilesDir(), "dumps"); f.mkdirs(); return f; }
    File originalFile(byte[] uid) { return new File(dir(), hex(uid) + "_original.json"); }

    void saveAndShow(Dump d) throws Exception {
        String json = d.toJson().toString(2);
        File orig = originalFile(d.uid);
        if (!orig.exists()) write(orig, json);
        String name = hex(d.uid) + "_" + new SimpleDateFormat("yyyyMMdd-HHmmss-SSS", Locale.US).format(new Date(d.time)) + ".json";
        write(new File(dir(), name), json);
        last = d;
        int count = 0;
        File[] all = dir().listFiles();
        if (all != null) for (File f : all) if (f.getName().startsWith(hex(d.uid)) && !f.getName().endsWith("_original.json")) count++;
        lastSaved = "Saved " + new SimpleDateFormat("HH:mm:ss", Locale.US).format(new Date(d.time))
                + " (scan #" + count + " of this cassette)";

        Dump o = Dump.fromJson(new String(Files.readAllBytes(orig.toPath()), StandardCharsets.UTF_8));
        StringBuilder sb = new StringBuilder();
        sb.append(lastSaved).append('\n');
        sb.append("UID ").append(hex(d.uid)).append('\n');
        sb.append("sysinfo ").append(d.sysInfo == null ? "?" : hex(d.sysInfo)).append('\n');
        if (d.blocks.length >= 24) sb.append(CassetteState.decode(d.blocks[22], d.blocks[23]).describe(meterNow(d.time))).append('\n');
        showAnchor();
        sb.append("blk  data      lock  original\n");
        for (int i = 0; i < d.blocks.length; i++) {
            sb.append(String.format(Locale.US, "%3d  %s  %s", i, hex(d.blocks[i]),
                    d.locked == null ? "  ?  " : d.locked[i] ? "LOCK " : "open "));
            if (i < o.blocks.length && !Arrays.equals(o.blocks[i], d.blocks[i])) sb.append(" was ").append(hex(o.blocks[i]));
            sb.append('\n');
        }
        final String text = sb.toString();
        runOnUiThread(new Runnable() {
            @Override public void run() { dumpView.setText(text); }
        });
    }

    static void write(File f, String s) throws IOException {
        try (FileOutputStream os = new FileOutputStream(f)) { os.write(s.getBytes(StandardCharsets.UTF_8)); }
    }

    void copyLast() {
        try {
            if (last == null) { status("Nothing scanned yet.", true); return; }
            ClipboardManager cm = (ClipboardManager) getSystemService(CLIPBOARD_SERVICE);
            cm.setPrimaryClip(ClipData.newPlainText("dump", last.toJson().toString(2)));
            info("Last dump copied to clipboard.");
        } catch (Exception e) { status(e.toString(), true); }
    }

    void shareAll() {
        try {
            File[] fs = dir().listFiles();
            if (fs == null || fs.length == 0) { status("No saved dumps yet.", true); return; }
            Arrays.sort(fs);
            // Build a summary sorted by scan time.
            java.util.ArrayList<String> lines = new java.util.ArrayList<String>();
            for (File f : fs) {
                if (f.getName().endsWith("_original.json")) continue;
                try {
                    Dump d = Dump.fromJson(new String(Files.readAllBytes(f.toPath()), StandardCharsets.UTF_8));
                    String st = d.blocks.length >= 24
                            ? CassetteState.decode(d.blocks[22], d.blocks[23]).describe(meterNow(d.time)).replace("Meter state: ", "").replace("\n  ", ", ")
                            : "?";
                    lines.add(new SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US).format(new Date(d.time)) + "  " + hex(d.uid)
                            + "  " + (d.blocks.length >= 24 ? hex(d.blocks[22]) + " " + hex(d.blocks[23]) : "") + "  " + st);
                } catch (Exception e) { lines.add(f.getName() + "  (unreadable: " + e.getMessage() + ")"); }
            }
            java.util.Collections.sort(lines);
            StringBuilder summary = new StringBuilder("scan time            uid               block22  block23   decoded\n");
            for (String l : lines) summary.append(l).append('\n');

            File out = new File(ExportProvider.exportDir(this),
                    "cassette-dumps-" + new SimpleDateFormat("yyyyMMdd-HHmmss", Locale.US).format(new Date()) + ".zip");
            File[] old = ExportProvider.exportDir(this).listFiles();
            if (old != null) for (File o : old) if (!o.equals(out)) o.delete();
            java.util.zip.ZipOutputStream zos = new java.util.zip.ZipOutputStream(new FileOutputStream(out));
            try {
                zos.putNextEntry(new java.util.zip.ZipEntry("summary.txt"));
                zos.write(summary.toString().getBytes(StandardCharsets.UTF_8));
                zos.closeEntry();
                for (File f : fs) {
                    zos.putNextEntry(new java.util.zip.ZipEntry("dumps/" + f.getName()));
                    zos.write(Files.readAllBytes(f.toPath()));
                    zos.closeEntry();
                }
            } finally { zos.close(); }

            android.net.Uri uri = ExportProvider.uriFor(out);
            Intent i = new Intent(Intent.ACTION_SEND);
            i.setType("application/zip");
            i.putExtra(Intent.EXTRA_STREAM, uri);
            i.putExtra(Intent.EXTRA_SUBJECT, out.getName());
            i.setClipData(ClipData.newRawUri(out.getName(), uri));
            i.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
            startActivity(Intent.createChooser(i, "Share " + out.getName()));
            info("Exported " + fs.length + " files to " + out.getName());
        } catch (Exception e) { status(e.toString(), true); }
    }

    // ---------------------------------------------------------------- hex

    static String hex(byte[] b) {
        StringBuilder sb = new StringBuilder();
        for (byte x : b) sb.append(String.format("%02x", x & 0xff));
        return sb.toString();
    }

    static byte[] unhex(String s) {
        byte[] b = new byte[s.length() / 2];
        for (int i = 0; i < b.length; i++) b[i] = (byte) Integer.parseInt(s.substring(2 * i, 2 * i + 2), 16);
        return b;
    }
}
