package com.example.igwrapper;

import android.app.Activity;
import android.util.Log;
import android.widget.Toast;

import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** Runs network work off the main thread and reports back on it. */
final class Bg {
    interface Job<T> { T run() throws Exception; }
    interface Done<T> { void accept(T value); }

    private static final ExecutorService POOL = Executors.newFixedThreadPool(2);

    /** done runs on success; after (may be null) runs either way. */
    static <T> void run(Activity a, Job<T> job, Done<T> done, Runnable after) {
        POOL.execute(() -> {
            try {
                T value = job.run();
                a.runOnUiThread(() -> {
                    if (after != null) after.run();
                    if (!a.isDestroyed()) done.accept(value);
                });
            } catch (Exception e) {
                Log.w("QuietFeed", "Background job failed", e);
                a.runOnUiThread(() -> {
                    if (after != null) after.run();
                    Toast.makeText(a, "Something went wrong: " + e.getMessage(), Toast.LENGTH_LONG).show();
                });
            }
        });
    }
}
