package com.example.igwrapper;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Intent;
import android.graphics.Color;
import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.Menu;
import android.view.MenuItem;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageView;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;
import androidx.swiperefreshlayout.widget.SwipeRefreshLayout;

import com.bumptech.glide.Glide;

import java.io.File;
import java.util.ArrayList;
import java.util.List;

/** Home feed (ads removed). Stories are never shown here: they sit behind the "Stories" button. */
public class FeedActivity extends Activity {
    private static final int STORIES = 1, SEEN = 2, REFRESH = 3, LOGOUT = 4;

    private final List<Api.Post> posts = new ArrayList<>();
    private String next;
    private boolean loading, end;
    private int newStories = -1;
    private SwipeRefreshLayout swipe;
    private final Adapter adapter = new Adapter();
    private File pendingUpdate; // downloaded, waiting for "allow installs from this app"

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        Session.init(this);
        if (!Session.loggedIn()) {
            startActivity(new Intent(this, LoginActivity.class));
            finish();
            return;
        }
        setTitle("Quiet Feed");

        RecyclerView list = new RecyclerView(this);
        list.setLayoutManager(new LinearLayoutManager(this));
        list.setAdapter(adapter);
        list.addOnScrollListener(new RecyclerView.OnScrollListener() {
            @Override
            public void onScrolled(@NonNull RecyclerView rv, int dx, int dy) {
                if (!rv.canScrollVertically(1)) loadMore();
            }
        });
        swipe = new SwipeRefreshLayout(this);
        swipe.setColorSchemeColors(Color.parseColor("#E1306C"));
        swipe.addView(list);
        swipe.setOnRefreshListener(this::refresh);
        setContentView(swipe);
        refresh();
        checkForUpdate();
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (pendingUpdate != null && Updater.canInstall(this)) {
            Updater.install(this, pendingUpdate);
            pendingUpdate = null;
        }
    }

    private void checkForUpdate() {
        Bg.run(this, () -> {
            try { return Updater.check(BuildConfig.VERSION_CODE); } catch (Exception e) { return null; } // offline: try next launch
        }, u -> {
            if (u == null) return;
            new AlertDialog.Builder(this)
                    .setTitle("Update available")
                    .setMessage("Version " + u.code + " is ready (you have " + BuildConfig.VERSION_CODE + "). You stay logged in.")
                    .setPositiveButton("Update", (d, w) -> downloadUpdate(u))
                    .setNegativeButton("Later", null)
                    .show();
        }, null);
    }

    private void downloadUpdate(Updater.Update u) {
        AlertDialog progress = new AlertDialog.Builder(this).setTitle("Downloading update").setMessage("0%").setCancelable(false).show();
        Bg.run(this, () -> Updater.download(this, u.url, p -> runOnUiThread(() -> progress.setMessage(p + "%"))), f -> {
            if (!Updater.install(this, f)) {
                pendingUpdate = f;
                Toast.makeText(this, "Allow installs from Quiet Feed, then come back", Toast.LENGTH_LONG).show();
            }
        }, progress::dismiss);
    }

    @Override
    protected void onRestart() {
        super.onRestart();
        loadTray(); // you may have just watched some stories
    }

    private void refresh() {
        posts.clear();
        adapter.notifyDataSetChanged();
        next = null;
        end = false;
        loadMore();
        loadTray();
    }

    private void loadMore() {
        if (loading || end) return;
        loading = true;
        swipe.setRefreshing(true);
        String from = next;
        Bg.run(this, () -> Api.timeline(from), page -> {
            int start = posts.size();
            posts.addAll(page.posts);
            adapter.notifyItemRangeInserted(start, page.posts.size());
            next = page.next;
            end = next == null;
        }, () -> { loading = false; swipe.setRefreshing(false); });
    }

    private void loadTray() {
        Bg.run(this, Api::reelsTray, tray -> {
            int n = 0;
            for (Api.Reel r : tray) if (r.unseen) n++;
            newStories = n;
            invalidateOptionsMenu();
        }, null);
    }

    @Override
    public boolean onCreateOptionsMenu(Menu m) {
        m.add(0, STORIES, 0, newStories > 0 ? "Stories · " + newStories + " new" : "Stories")
                .setShowAsAction(MenuItem.SHOW_AS_ACTION_ALWAYS | MenuItem.SHOW_AS_ACTION_WITH_TEXT);
        m.add(0, SEEN, 0, "Let people see I viewed their story").setCheckable(true).setChecked(Session.sendSeen());
        m.add(0, REFRESH, 0, "Refresh");
        m.add(0, LOGOUT, 0, "Log out");
        return true;
    }

    @Override
    public boolean onOptionsItemSelected(MenuItem item) {
        switch (item.getItemId()) {
            case STORIES: startActivity(new Intent(this, StoriesActivity.class)); return true;
            case SEEN: Session.setSendSeen(!Session.sendSeen()); item.setChecked(Session.sendSeen()); return true;
            case REFRESH: refresh(); return true;
            case LOGOUT:
                Session.logout(() -> runOnUiThread(() -> {
                    startActivity(new Intent(this, LoginActivity.class));
                    finish();
                }));
                return true;
        }
        return super.onOptionsItemSelected(item);
    }

    private static final class Holder extends RecyclerView.ViewHolder {
        final ImageView avatar, media;
        final TextView user, badge, like, likes, caption;
        Holder(View v) {
            super(v);
            avatar = v.findViewById(R.id.avatar);
            media = v.findViewById(R.id.media);
            user = v.findViewById(R.id.user);
            badge = v.findViewById(R.id.badge);
            like = v.findViewById(R.id.like);
            likes = v.findViewById(R.id.likes);
            caption = v.findViewById(R.id.caption);
        }
    }

    private final class Adapter extends RecyclerView.Adapter<Holder> {
        @NonNull @Override
        public Holder onCreateViewHolder(@NonNull ViewGroup parent, int type) {
            return new Holder(LayoutInflater.from(parent.getContext()).inflate(R.layout.item_post, parent, false));
        }

        @Override
        public int getItemCount() { return posts.size(); }

        @Override
        public void onBindViewHolder(@NonNull Holder h, int pos) {
            Api.Post p = posts.get(pos);
            Api.Media first = p.media.get(0);
            Glide.with(FeedActivity.this).load(p.avatar).circleCrop().into(h.avatar);
            Glide.with(FeedActivity.this).load(first.image).into(h.media);
            h.user.setText(p.user);
            String badge = p.media.size() > 1 ? "1/" + p.media.size() : first.isVideo() ? "▶ Video" : "";
            h.badge.setText(badge);
            h.badge.setVisibility(badge.isEmpty() ? View.GONE : View.VISIBLE);
            h.media.setOnClickListener(v -> ViewerActivity.openPost(FeedActivity.this, p));

            h.like.setText(p.liked ? "♥" : "♡");
            h.like.setTextColor(p.liked ? Color.parseColor("#E1306C") : Color.parseColor("#111111"));
            h.like.setContentDescription(p.liked ? "Unlike" : "Like");
            h.likes.setText(p.likes == 1 ? "1 like" : p.likes + " likes");
            h.like.setOnClickListener(v -> {
                // shortcut: updates the screen right away and only shows a message if Instagram refuses.
                p.liked = !p.liked;
                p.likes += p.liked ? 1 : -1;
                notifyItemChanged(h.getBindingAdapterPosition());
                boolean liked = p.liked;
                Bg.run(FeedActivity.this, () -> { Api.like(p.id, liked); return true; }, ok -> { }, null);
            });

            String cap = p.caption == null ? "" : p.caption;
            h.caption.setText(cap);
            h.caption.setVisibility(cap.isEmpty() ? View.GONE : View.VISIBLE);
        }
    }
}
