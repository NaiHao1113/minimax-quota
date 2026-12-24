package com.naihao.minimaxquota;

import android.content.ContentResolver;
import android.content.ContentValues;
import android.content.Context;
import android.content.SharedPreferences;
import android.net.Uri;
import android.os.Build;
import android.os.Environment;
import android.provider.MediaStore;

import org.json.JSONObject;

import java.io.FileNotFoundException;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;

/**
 * Keeps a small JSON history in shared Downloads so the usage record can be
 * inspected later even after RikkaHub's temporary windows or cache are gone.
 */
public final class RikkaHubUsageHistoryExporter {
    private static final long EXPORT_INTERVAL_MS = 60L * 1000L;
    private static final String FILE_NAME = "rikkahub-usage-history.json";

    private RikkaHubUsageHistoryExporter() {
    }

    public static synchronized void exportIfDue(Context context,
                                                SharedPreferences prefs,
                                                long now) {
        if (Build.VERSION.SDK_INT < 29) {
            return;
        }
        String history = prefs.getString(
                QuotaService.KEY_RH_USAGE_HISTORY, "");
        if (history == null || history.trim().isEmpty()) {
            return;
        }
        long last = prefs.getLong(
                QuotaService.KEY_RH_HISTORY_LAST_EXPORT, 0L);
        if (last > 0L && now - last < EXPORT_INTERVAL_MS) {
            return;
        }
        String text;
        try {
            text = new JSONObject(history).toString(2);
        } catch (Exception e) {
            text = history;
        }
        try {
            ContentResolver resolver = context.getContentResolver();
            String saved = prefs.getString(
                    QuotaService.KEY_RH_HISTORY_EXPORT_URI, "");
            Uri uri = saved == null || saved.isEmpty()
                    ? null : Uri.parse(saved);
            boolean written = uri != null && write(resolver, uri, text);
            if (!written) {
                uri = create(resolver);
                if (uri == null || !write(resolver, uri, text)) {
                    if (uri != null) {
                        resolver.delete(uri, null, null);
                    }
                    return;
                }
                ContentValues done = new ContentValues();
                done.put(MediaStore.MediaColumns.IS_PENDING, 0);
                resolver.update(uri, done, null, null);
                prefs.edit().putString(
                        QuotaService.KEY_RH_HISTORY_EXPORT_URI,
                        uri.toString()).commit();
            }
            prefs.edit().putLong(
                    QuotaService.KEY_RH_HISTORY_LAST_EXPORT, now).commit();
        } catch (Exception ignored) {
            // History remains in SharedPreferences; export is best-effort.
        }
    }

    private static Uri create(ContentResolver resolver) {
        ContentValues values = new ContentValues();
        values.put(MediaStore.MediaColumns.DISPLAY_NAME, FILE_NAME);
        values.put(MediaStore.MediaColumns.MIME_TYPE, "application/json");
        values.put(MediaStore.MediaColumns.RELATIVE_PATH,
                Environment.DIRECTORY_DOWNLOADS + "/DSH-Go");
        values.put(MediaStore.MediaColumns.IS_PENDING, 1);
        Uri uri = resolver.insert(
                MediaStore.Downloads.EXTERNAL_CONTENT_URI, values);
        if (uri == null) {
            return null;
        }
        return uri;
    }

    private static boolean write(ContentResolver resolver, Uri uri,
                                 String text) {
        try (OutputStream out = resolver.openOutputStream(uri, "rwt")) {
            if (out == null) {
                return false;
            }
            out.write(text.getBytes(StandardCharsets.UTF_8));
            out.flush();
            return true;
        } catch (FileNotFoundException e) {
            return false;
        } catch (Exception e) {
            return false;
        }
    }
}
