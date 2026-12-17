package com.example.igwrapper;

import android.app.Activity;
import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ArrayAdapter;
import android.widget.ImageView;
import android.widget.ListView;
import android.widget.TextView;

import com.bumptech.glide.Glide;

/** Who has stories, newest first. Only opened when you tap "Stories". */
public class StoriesActivity extends Activity {
    private ArrayAdapter<Api.Reel> adapter;

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        Session.init(this);
        adapter = new ArrayAdapter<Api.Reel>(this, 0) {
            @Override
            public View getView(int pos, View v, ViewGroup parent) {
                if (v == null) v = LayoutInflater.from(getContext()).inflate(R.layout.item_reel, parent, false);
                Api.Reel r = getItem(pos);
                Glide.with(StoriesActivity.this).load(r.avatar).circleCrop().into((ImageView) v.findViewById(R.id.avatar));
                ((TextView) v.findViewById(R.id.user)).setText(r.user);
                v.findViewById(R.id.fresh).setVisibility(r.unseen ? View.VISIBLE : View.INVISIBLE);
                return v;
            }
        };
        ListView list = new ListView(this);
        list.setAdapter(adapter);
        list.setOnItemClickListener((p, v, pos, id) -> ViewerActivity.openReel(this, adapter.getItem(pos)));
        TextView empty = new TextView(this);
        empty.setText("Loading…");
        empty.setPadding(48, 48, 48, 48);
        ((ViewGroup) getWindow().getDecorView().findViewById(android.R.id.content)).addView(empty);
        list.setEmptyView(empty);
        addContentView(list, new ViewGroup.LayoutParams(-1, -1));
    }

    @Override
    protected void onResume() {
        super.onResume();
        Bg.run(this, Api::reelsTray, tray -> {
            adapter.clear();
            adapter.addAll(tray);
        }, null);
    }
}
