package com.lumen.launcher;

import android.app.Application;
import android.content.Context;
import android.content.Intent;

import java.io.PrintWriter;
import java.io.StringWriter;

/** Catches any crash, and shows the error on a plain page so it can be screenshotted instead of just closing. */
final class CrashReporter implements Thread.UncaughtExceptionHandler {
    private final Application app;
    private final Thread.UncaughtExceptionHandler old;

    private CrashReporter(Application a) {
        app = a;
        old = Thread.getDefaultUncaughtExceptionHandler();
    }

    static void install(Application a) {
        Thread.setDefaultUncaughtExceptionHandler(new CrashReporter(a));
    }

    @Override
    public void uncaughtException(Thread t, Throwable e) {
        try {
            StringWriter sw = new StringWriter();
            e.printStackTrace(new PrintWriter(sw));
            String trace = sw.toString();
            if (trace.length() > 3500) {
                trace = trace.substring(0, 3500);
            }
            try {
                app.getSharedPreferences("crash", Context.MODE_PRIVATE).edit().putString("trace", trace).commit();
            } catch (Throwable ignored) {
                // best effort
            }
            Intent i = new Intent(app, CrashActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK)
                    .putExtra("trace", trace);
            app.startActivity(i);
        } catch (Throwable ignored) {
            // fall through
        }
        if (old != null) {
            old.uncaughtException(t, e);
        } else {
            android.os.Process.killProcess(android.os.Process.myPid());
        }
    }
}
