package com.example.igwrapper;

import android.app.Activity;
import android.content.Intent;
import android.widget.Toast;

import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** Runs network work off the main thread and reports back on it. */
final class Bg {
    interface Job<T> { T run() throws Exception; }
    interface Done<T> { void accept(T value); }

    private static final ExecutorService POOL = Executors.newFixedThreadPool(3);

    /** done runs on success; after (may be null) runs either way. */
    static <T> void run(Activity a, Job<T> job, Done<T> done, Runnable after) {
        POOL.execute(() -> {
            try {
                T value = job.run();
                a.runOnUiThread(() -> {
                    if (after != null) after.run();
                    if (!a.isDestroyed()) done.accept(value);
                });
            } catch (Api.AuthException e) {
                // Clear the dead session first, or the login page would think we're still logged in.
                Session.logout(() -> a.runOnUiThread(() -> {
                    a.startActivity(new Intent(a, LoginActivity.class)
                            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK));
                }));
            } catch (Api.CheckException e) {
                a.runOnUiThread(() -> a.startActivity(new Intent(a, LoginActivity.class).putExtra("url", e.url)));
            } catch (Exception e) {
                a.runOnUiThread(() -> {
                    if (after != null) after.run();
                    Toast.makeText(a, "Something went wrong: " + e.getMessage(), Toast.LENGTH_LONG).show();
                });
            }
        });
    }
}
