package com.naihao.minimaxquota;

import android.content.ContentResolver;
import android.content.ContentValues;
import android.content.Context;
import android.content.pm.PackageInfo;
import android.net.Uri;
import android.os.Build;
import android.os.Environment;
import android.provider.MediaStore;
import android.util.Log;

import java.io.OutputStream;
import java.io.PrintWriter;
import java.io.StringWriter;
import java.nio.charset.StandardCharsets;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;

/**
 * Writes a crash report to Downloads/DSH-Go so the beta can be diagnosed
 * without adb. This class must stay dependency-light: it runs while an
 * uncaught exception is bringing the process down.
 */
public final class CrashLogger {
    private CrashLogger() {
    }

    public static void write(Context context, String label, Throwable error) {
        if (context == null || error == null) {
            return;
        }
        try {
            if (Build.VERSION.SDK_INT < 29) {
                return;
            }
            long now = System.currentTimeMillis();
            String time = new SimpleDateFormat("yyyyMMdd-HHmmss", Locale.US)
                    .format(new Date(now));
            StringBuilder report = new StringBuilder();
            report.append("MiniMax 周额度诊断日志\n");
            report.append("time=").append(now).append('\n');
            report.append("label=").append(label == null ? "" : label)
                    .append('\n');
            report.append("package=").append(context.getPackageName())
                    .append('\n');
            try {
                PackageInfo info = context.getPackageManager()
                        .getPackageInfo(context.getPackageName(), 0);
                report.append("versionName=").append(info.versionName)
                        .append('\n');
                report.append("versionCode=").append(info.versionCode)
                        .append('\n');
            } catch (Throwable ignored) {
                // Package metadata is optional; the stack trace matters most.
            }
            report.append("device=").append(Build.MANUFACTURER).append(' ')
                    .append(Build.MODEL).append('\n');
            report.append("android=").append(Build.VERSION.RELEASE)
                    .append(" sdk=").append(Build.VERSION.SDK_INT).append('\n');
            report.append("thread=").append(Thread.currentThread().getName())
                    .append('\n');
            report.append("stackTrace=").append(Log.getStackTraceString(error))
                    .append('\n');
            StringWriter trace = new StringWriter();
            PrintWriter printer = new PrintWriter(trace);
            error.printStackTrace(printer);
            printer.flush();
            report.append("\nfullTrace=\n").append(trace).append('\n');

            ContentResolver resolver = context.getContentResolver();
            ContentValues values = new ContentValues();
            values.put(MediaStore.MediaColumns.DISPLAY_NAME,
                    "minimax-crash-" + time + ".txt");
            values.put(MediaStore.MediaColumns.MIME_TYPE, "text/plain");
            values.put(MediaStore.MediaColumns.RELATIVE_PATH,
                    Environment.DIRECTORY_DOWNLOADS + "/DSH-Go");
            values.put(MediaStore.MediaColumns.IS_PENDING, 1);
            Uri uri = resolver.insert(
                    MediaStore.Downloads.EXTERNAL_CONTENT_URI, values);
            if (uri == null) {
                return;
            }
            OutputStream out = null;
            try {
                out = resolver.openOutputStream(uri, "w");
                if (out == null) {
                    resolver.delete(uri, null, null);
                    return;
                }
                out.write(report.toString()
                        .getBytes(StandardCharsets.UTF_8));
                out.flush();
            } catch (Throwable ignored) {
                try {
                    resolver.delete(uri, null, null);
                } catch (Throwable ignoredAgain) {
                }
                return;
            } finally {
                if (out != null) {
                    try {
                        out.close();
                    } catch (Throwable ignored) {
                    }
                }
            }
            ContentValues done = new ContentValues();
            done.put(MediaStore.MediaColumns.IS_PENDING, 0);
            resolver.update(uri, done, null, null);
        } catch (Throwable ignored) {
            // A crash handler must never fail the process on its own.
        }
    }
}
