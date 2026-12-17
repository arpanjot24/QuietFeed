package com.example.igwrapper;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.TextView;
import android.widget.Toast;
import android.widget.VideoView;

import com.bumptech.glide.Glide;

import java.util.ArrayList;
import java.util.List;

/** Full-screen photos/videos: a post's slides, or one person's stories. Tap right = next, left = back. */
public class ViewerActivity extends Activity {
    private static final long PHOTO_STORY_MS = 5000;

    private final List<Api.Media> media = new ArrayList<>();
    private List<Api.Story> stories; // null when showing a post
    private Api.Reel reel;
    private int index;
    private ImageView image;
    private VideoView video;
    private TextView label;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private final Runnable advance = () -> show(index + 1);

    static void openPost(Context c, Api.Post p) {
        String[] images = new String[p.media.size()], videos = new String[p.media.size()];
        for (int i = 0; i < images.length; i++) {
            images[i] = p.media.get(i).image;
            videos[i] = p.media.get(i).video;
        }
        c.startActivity(new Intent(c, ViewerActivity.class)
                .putExtra("images", images).putExtra("videos", videos).putExtra("user", p.user));
    }

    static void openReel(Context c, Api.Reel r) {
        c.startActivity(new Intent(c, ViewerActivity.class)
                .putExtra("reelId", r.id).putExtra("ownerId", r.ownerId).putExtra("user", r.user));
    }

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        Session.init(this);
        FrameLayout root = new FrameLayout(this);
        image = new ImageView(this);
        image.setScaleType(ImageView.ScaleType.FIT_CENTER);
        video = new VideoView(this);
        label = new TextView(this);
        label.setTextColor(0xFFFFFFFF);
        label.setShadowLayer(4, 0, 0, 0xFF000000);
        label.setPadding(40, 40, 40, 40);
        root.addView(image, new FrameLayout.LayoutParams(-1, -1));
        root.addView(video, new FrameLayout.LayoutParams(-1, -1, Gravity.CENTER));
        root.addView(label, new FrameLayout.LayoutParams(-2, -2));
        root.setOnTouchListener((v, e) -> {
            if (e.getAction() == MotionEvent.ACTION_UP) show(e.getX() < v.getWidth() / 3f ? index - 1 : index + 1);
            return true;
        });
        setContentView(root);

        Intent in = getIntent();
        String reelId = in.getStringExtra("reelId");
        if (reelId == null) {
            String[] images = in.getStringArrayExtra("images"), videos = in.getStringArrayExtra("videos");
            for (int i = 0; i < images.length; i++) media.add(new Api.Media(images[i], videos[i]));
            show(0);
            return;
        }
        reel = new Api.Reel();
        reel.id = reelId;
        reel.ownerId = in.getStringExtra("ownerId");
        label.setText("Loading…");
        Bg.run(this, () -> Api.reel(reelId), list -> {
            if (list.isEmpty()) {
                Toast.makeText(this, "No stories right now", Toast.LENGTH_SHORT).show();
                finish();
                return;
            }
            stories = list;
            for (Api.Story s : list) media.add(s.media);
            show(0);
        }, null);
    }

    private void show(int i) {
        if (media.isEmpty()) return;
        if (i >= media.size()) { finish(); return; }
        index = Math.max(0, i);
        handler.removeCallbacks(advance);
        Api.Media m = media.get(index);
        String user = getIntent().getStringExtra("user");
        label.setText((user == null ? "" : user + "   ") + (index + 1) + "/" + media.size());

        if (m.isVideo()) {
            image.setVisibility(View.GONE);
            video.setVisibility(View.VISIBLE);
            video.setVideoURI(Uri.parse(m.video));
            video.setOnCompletionListener(mp -> { if (stories != null) show(index + 1); else video.start(); });
            video.start();
        } else {
            video.stopPlayback();
            video.setVisibility(View.GONE);
            image.setVisibility(View.VISIBLE);
            Glide.with(this).load(m.image).into(image);
            if (stories != null) handler.postDelayed(advance, PHOTO_STORY_MS);
        }

        if (stories != null && Session.sendSeen()) {
            Api.Story s = stories.get(index);
            Bg.run(this, () -> { Api.markSeen(reel, s); return true; }, ok -> { }, null);
        }
    }

    @Override
    protected void onPause() {
        super.onPause();
        handler.removeCallbacks(advance);
        video.pause();
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (!media.isEmpty()) show(index);
    }
}
