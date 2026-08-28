package com.repotrack.app;

import android.content.Context;
import android.content.SharedPreferences;
import org.json.JSONArray;
import org.json.JSONObject;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.Locale;

public class RepoStore {
    private static final String PREFS_NAME = "RepoTrackPrefs";
    private static final String KEY_SCHEMA_VERSION = "schema_version";
    private static final int CURRENT_SCHEMA_VERSION = 6;

    private final Context context;
    private final File dbFile;

    public RepoStore(Context context) {
        this.context = context.getApplicationContext();
        dbFile = new File(context.getFilesDir(), "repo_cases.json");
        ensureSeeded();
        migrateIfNeeded();
    }

    private void ensureSeeded() {
        if (dbFile.exists()) return;
        try {
            save(loadAssetData());
        } catch (Exception e) {
            throw new RuntimeException("Unable to seed RepoTrack data", e);
        }
    }

    private void migrateIfNeeded() {
        SharedPreferences prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
        int oldVersion = prefs.getInt(KEY_SCHEMA_VERSION, 1);
        if (oldVersion >= CURRENT_SCHEMA_VERSION) return;

        try {
            JSONArray existing = load();
            JSONArray canonical = canonicalize(existing, loadAssetData());
            save(canonical);
            prefs.edit().putInt(KEY_SCHEMA_VERSION, CURRENT_SCHEMA_VERSION).apply();
        } catch (Exception e) {
            e.printStackTrace();
        }
    }

    /**
     * Makes the current local dataset match the latest Excel-backed asset:
     * exactly one row per loan/reg from the 10,044-row source, while preserving
     * user tracking fields from an older local copy.
     */
    public static JSONArray canonicalize(JSONArray existing, JSONArray assetData) {
        JSONArray out = new JSONArray();
        HashMap<String, JSONObject> byLoan = new HashMap<>();
        HashMap<String, JSONObject> byReg = new HashMap<>();

        if (existing != null) {
            for (int i = 0; i < existing.length(); i++) {
                JSONObject o = existing.optJSONObject(i);
                if (o == null) continue;
                String loan = safe(o, "loan").toLowerCase(Locale.ROOT);
                String reg = safe(o, "reg").toUpperCase(Locale.ROOT);
                if (!loan.isEmpty()) byLoan.putIfAbsent(loan, o);
                if (!reg.isEmpty()) byReg.putIfAbsent(reg, o);
            }
        }

        if (assetData == null) return existing == null ? new JSONArray() : existing;

        for (int i = 0; i < assetData.length(); i++) {
            JSONObject asset = assetData.optJSONObject(i);
            if (asset == null) continue;

            JSONObject merged = cloneObject(asset);
            String loan = safe(asset, "loan").toLowerCase(Locale.ROOT);
            String reg = safe(asset, "reg").toUpperCase(Locale.ROOT);
            JSONObject old = !loan.isEmpty() ? byLoan.get(loan) : null;
            if (old == null && !reg.isEmpty()) old = byReg.get(reg);

            // Only preserve fields that are meant to be changed inside RepoTrack.
            String[] tracking = {
                    "status","location","repoDate","lastFollow","nextFollow","remarks",
                    "assignedTo","updatedBy","updatedAt","visitPhotos","callHistory",
                    "bucketStatus","paymentStatus","paymentStatusSource","paymentStatusUpdatedAt","paymentStatusUpdatedBy"
            };
            if (old != null) {
                for (String key : tracking) {
                    Object v = old.opt(key);
                    if (v != null && v != JSONObject.NULL) {
                        try {
                            if (v instanceof JSONArray) merged.put(key, v);
                            else if (!String.valueOf(v).trim().isEmpty()) merged.put(key, v);
                        } catch (Exception ignored) {}
                    }
                }
            }
            out.put(merged);
        }
        return out;
    }

    private static JSONObject cloneObject(JSONObject source) {
        JSONObject o = new JSONObject();
        if (source == null) return o;
        try {
            java.util.Iterator<String> it = source.keys();
            while (it.hasNext()) {
                String k = it.next();
                o.put(k, source.opt(k));
            }
        } catch (Exception ignored) {}
        return o;
    }

    private JSONArray loadAssetData() throws Exception {
        try (InputStream in = context.getAssets().open("repo_cases.json")) {
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            byte[] buf = new byte[8192];
            int n;
            while ((n = in.read(buf)) != -1) out.write(buf, 0, n);
            return new JSONArray(new String(out.toByteArray(), StandardCharsets.UTF_8));
        }
    }

    private static String safe(JSONObject obj, String key) {
        if (obj == null) return "";
        Object v = obj.opt(key);
        if (v == null || v == JSONObject.NULL) return "";
        return String.valueOf(v).trim();
    }

    public synchronized JSONArray load() {
        try {
            byte[] bytes = readAll(dbFile);
            JSONArray loaded = new JSONArray(new String(bytes, StandardCharsets.UTF_8));
            if (loaded.length() > 0) return loaded;
        } catch (Exception ignored) {
            // Recover from a partially written/corrupt local file by reseeding
            // from the bundled canonical dataset instead of opening blank.
        }
        try {
            JSONArray seeded = loadAssetData();
            save(seeded);
            return seeded;
        } catch (Exception ignored) {
            return new JSONArray();
        }
    }

    public void save(JSONArray data) throws Exception {
        try (FileOutputStream out = new FileOutputStream(dbFile)) {
            out.write(data.toString().getBytes(StandardCharsets.UTF_8));
        }
    }

    private byte[] readAll(File f) throws IOException {
        try (InputStream in = new FileInputStream(f);
             ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            ByteArrayOutputStream result = new ByteArrayOutputStream();
            byte[] buf = new byte[8192];
            int n;
            while ((n = in.read(buf)) != -1) result.write(buf, 0, n);
            return result.toByteArray();
        }
    }
}
