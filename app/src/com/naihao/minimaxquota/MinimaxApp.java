package com.naihao.minimaxquota;

import android.app.Application;

/**
 * Installs a process-wide crash logger before any activity is created.
 */
public class MinimaxApp extends Application {
    @Override
    public void onCreate() {
        super.onCreate();
        final Thread.UncaughtExceptionHandler previous =
                Thread.getDefaultUncaughtExceptionHandler();
        Thread.setDefaultUncaughtExceptionHandler(
                new Thread.UncaughtExceptionHandler() {
                    @Override
                    public void uncaughtException(Thread thread,
                                                  Throwable throwable) {
                        CrashLogger.write(getApplicationContext(),
                                "uncaught:" + thread.getName(), throwable);
                        if (previous != null) {
                            previous.uncaughtException(thread, throwable);
                        } else {
                            android.os.Process.killProcess(
                                    android.os.Process.myPid());
                            System.exit(1);
                        }
                    }
                });
    }
}
