package com.ridepromax.ui;

import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import androidx.appcompat.app.AppCompatActivity;

import com.ridepromax.R;

import java.util.List;

/**
 * The guide videos in their own screen: the chosen video plays at the top, the others are listed below with their
 * pictures. Everything plays inside the app. The list comes from the admin panel (any number of videos).
 */
public class VideosActivity extends AppCompatActivity {
    private LinearLayout root;
    private LinearLayout listBox;
    private TextView heroTitle;
    private HomeVideo.Hero hero;
    private List<HomeVideo.V> videos;
    private int selected = 0;

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        ScrollView sv = new ScrollView(this);
        sv.setBackgroundColor(Ui.col(this, R.color.bg));
        sv.setFillViewport(true);
        root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        int pad = Ui.dp(this, 16);
        root.setPadding(pad, Ui.dp(this, 40), pad, pad);
        sv.addView(root, new ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        setContentView(sv);
        build();
        HomeVideo.refreshConfig(this, () -> { if (!isFinishing() && !isDestroyed()) build(); });
    }

    private void build() {
        videos = HomeVideo.list(this);
        root.removeAllViews();

        LinearLayout head = new LinearLayout(this);
        head.setOrientation(LinearLayout.HORIZONTAL);
        head.setGravity(Gravity.CENTER_VERTICAL);
        TextView back = Ui.text(this, "←", 26, R.color.text, true);
        back.setPadding(0, 0, Ui.dp(this, 14), 0);
        back.setOnClickListener(v -> finish());
        head.addView(back);
        head.addView(Ui.text(this, "Guide videos", 22, R.color.text, true));
        root.addView(head);

        if (videos.isEmpty()) {
            root.addView(Ui.dim(this, "No videos yet."), Ui.lp(this, 16));
            return;
        }
        if (selected >= videos.size()) selected = 0;

        if (hero == null) hero = HomeVideo.newHero(this);
        ViewGroup old = (ViewGroup) hero.getParent();
        if (old != null) old.removeView(hero);
        if (!hero.isShowing(videos.get(selected))) hero.show(videos.get(selected));
        root.addView(hero, Ui.lp(this, 16));

        heroTitle = Ui.text(this, videos.get(selected).title, 16, R.color.text, true);
        heroTitle.setPadding(Ui.dp(this, 4), Ui.dp(this, 10), Ui.dp(this, 4), 0);
        heroTitle.setVisibility(videos.get(selected).title.isEmpty() ? View.GONE : View.VISIBLE);
        root.addView(heroTitle);

        for (HomeVideo.V x : videos) {
            if (x.ytId != null) HomeVideo.checkEmbeddable(x.ytId, () -> {
                if (!isFinishing() && !isDestroyed() && listBox != null) renderList();
            });
        }
        if (videos.size() > 1) {
            listBox = new LinearLayout(this);
            listBox.setOrientation(LinearLayout.VERTICAL);
            root.addView(listBox, Ui.lp(this, 18));
            renderList();
        }
    }

    private void renderList() {
        listBox.removeAllViews();
        for (int i = 0; i < videos.size(); i++) {
            final int idx = i;
            HomeVideo.V v = videos.get(i);

            LinearLayout card = new LinearLayout(this);
            card.setOrientation(LinearLayout.HORIZONTAL);
            card.setGravity(Gravity.CENTER_VERTICAL);
            int p = Ui.dp(this, 10);
            card.setPadding(p, p, p, p);
            GradientDrawable g = new GradientDrawable();
            g.setColor(Ui.col(this, R.color.card));
            g.setCornerRadius(Ui.dp(this, 14));
            g.setStroke(Ui.dp(this, 2), i == selected ? 0xFFFFD600 : Ui.col(this, R.color.stroke));
            card.setBackground(g);

            FrameLayout pic = new FrameLayout(this);
            GradientDrawable pg = new GradientDrawable();
            pg.setColor(0xFF0F1220);
            pg.setCornerRadius(Ui.dp(this, 10));
            pic.setBackground(pg);
            pic.setClipToOutline(true);
            ImageView iv = new ImageView(this);
            iv.setScaleType(ImageView.ScaleType.CENTER_CROP);
            pic.addView(iv, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
            if (!v.thumb.isEmpty()) HomeVideo.loadThumb(v.thumb, iv);
            TextView play = new TextView(this);
            play.setText("▶");
            play.setTextColor(Color.WHITE);
            play.setGravity(Gravity.CENTER);
            pic.addView(play, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
            card.addView(pic, new LinearLayout.LayoutParams(Ui.dp(this, 128), Ui.dp(this, 72)));

            LinearLayout texts = new LinearLayout(this);
            texts.setOrientation(LinearLayout.VERTICAL);
            texts.setPadding(Ui.dp(this, 12), 0, 0, 0);
            texts.addView(Ui.text(this, v.title.isEmpty() ? "Video " + (i + 1) : v.title, 15, R.color.text, i == selected));
            if (v.ytId != null && Boolean.FALSE.equals(HomeVideo.embeddable(v.ytId))) {
                TextView tag = Ui.text(this, "▶ Opens in YouTube", 12, R.color.red, false);
                tag.setPadding(0, Ui.dp(this, 4), 0, 0);
                texts.addView(tag);
            }
            card.addView(texts, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

            card.setOnClickListener(x -> {
                selected = idx;
                HomeVideo.V cur = videos.get(idx);
                hero.show(cur);
                hero.play();
                heroTitle.setText(cur.title);
                heroTitle.setVisibility(cur.title.isEmpty() ? View.GONE : View.VISIBLE);
                renderList();
            });
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            lp.bottomMargin = Ui.dp(this, 10);
            listBox.addView(card, lp);
        }
    }
}
