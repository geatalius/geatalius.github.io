package com.geatalius.vietlisten;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.ComponentName;
import android.content.DialogInterface;
import android.content.Intent;
import android.content.ServiceConnection;
import android.content.res.Configuration;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.content.res.ColorStateList;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.text.Editable;
import android.text.SpannableString;
import android.text.Spanned;
import android.text.TextUtils;
import android.text.TextWatcher;
import android.text.style.BackgroundColorSpan;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowManager;
import android.view.inputmethod.InputMethodManager;
import android.widget.AdapterView;
import android.widget.BaseAdapter;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.ScrollView;
import android.widget.SeekBar;
import android.widget.TextView;

import java.text.Normalizer;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

public class MainActivity extends Activity implements PlayerService.Listener {
    private static final int MP = ViewGroup.LayoutParams.MATCH_PARENT, WC = ViewGroup.LayoutParams.WRAP_CONTENT;
    static final String[] LEVELS = {"초급", "중급", "고급"};

    private List<Sentence> list;
    private PlayerService service;
    private boolean bound, autoPlay;
    private final Handler ui = new Handler(Looper.getMainLooper());

    private int bg, surface, ink, muted, viBg, viMark, koBg, koMark, accent, line;
    TextView level, topic, count, percent, before, after, vi, ko, viTag, koTag, status, play, speed, bulk;
    private final TextView[] tabs = new TextView[3];
    private LinearLayout viBox, koBox;
    private ScrollView scroll;
    private SeekBar seek;
    private FrameLayout root;
    private View listPanel;
    private ListView rows;
    private int shownIndex = -1, shownLang = -1;

    private final ServiceConnection link = new ServiceConnection() {
        @Override
        public void onServiceConnected(ComponentName n, IBinder b) {
            service = ((PlayerService.LocalBinder) b).get();
            service.setListener(MainActivity.this);
            onChanged();
            // 앱을 새로 열면 저장된 위치에서 바로 이어 읽는다
            if (autoPlay && !service.playing()) service.requestPlay();
            autoPlay = false;
            ui.removeCallbacks(tick);
            ui.post(tick);
        }

        @Override
        public void onServiceDisconnected(ComponentName n) {
            service = null;
        }
    };

    private final Runnable tick = new Runnable() {
        @Override
        public void run() {
            if (service == null) return;
            paintProgress();
            paintBulk();
            ui.postDelayed(this, 80);
        }
    };

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        autoPlay = state == null;
        list = Library.sentences(this);
        colors();
        build();
        if (Build.VERSION.SDK_INT >= 33 && checkSelfPermission("android.permission.POST_NOTIFICATIONS") != 0)
            requestPermissions(new String[]{"android.permission.POST_NOTIFICATIONS"}, 1);
    }

    @Override
    protected void onStart() {
        super.onStart();
        bound = bindService(new Intent(this, PlayerService.class), link, BIND_AUTO_CREATE);
    }

    @Override
    protected void onStop() {
        super.onStop();
        ui.removeCallbacks(tick);
        if (service != null) service.setListener(null);
        if (bound) unbindService(link);
        bound = false;
        service = null;
    }

    @Override
    public void onBackPressed() {
        if (listPanel != null) closeList();
        else super.onBackPressed();
    }

    // ---- 화면 구성 ----
    private void colors() {
        boolean night = (getResources().getConfiguration().uiMode & Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES;
        bg = night ? 0xFF15120F : 0xFFFFFFFF;
        surface = night ? 0xFF24201C : 0xFFF1F1EF;
        ink = night ? 0xFFF7F3EC : 0xFF17130F;
        muted = night ? 0xFFB3AAA0 : 0xFF66605A;
        line = night ? 0xFF3A342E : 0xFFDEDBD6;
        viBg = night ? 0xFF4A3900 : 0xFFFFE27A;
        viMark = night ? 0xFF8A6A00 : 0xFFFFB800;
        koBg = night ? 0xFF12395C : 0xFFCFE6FF;
        koMark = night ? 0xFF1F66A6 : 0xFF86C1FF;
        accent = 0xFFC8201E;
    }

    private int dp(float v) {
        return Math.round(v * getResources().getDisplayMetrics().density);
    }

    private TextView text(String s, float sp, int color, boolean bold) {
        TextView t = new TextView(this);
        t.setText(s);
        t.setTextSize(sp);
        t.setTextColor(color);
        if (bold) t.setTypeface(Typeface.DEFAULT_BOLD);
        return t;
    }

    private GradientDrawable shape(int color, float r) {
        GradientDrawable g = new GradientDrawable();
        g.setColor(color);
        g.setCornerRadius(dp(r));
        return g;
    }

    private TextView button(String s, float sp, int fill, int color, String description, View.OnClickListener l) {
        TextView t = text(s, sp, color, true);
        t.setGravity(Gravity.CENTER);
        t.setMinHeight(dp(48));
        t.setMaxLines(1);
        t.setBackground(new RippleDrawable(ColorStateList.valueOf(0x33888888), shape(fill, 14), null));
        t.setContentDescription(description);
        t.setOnClickListener(l);
        return t;
    }

    private LinearLayout.LayoutParams lp(int w, int h, float weight, int l, int t, int r, int b) {
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(w, h, weight);
        p.setMargins(dp(l), dp(t), dp(r), dp(b));
        return p;
    }

    private LinearLayout column() {
        LinearLayout c = new LinearLayout(this);
        c.setOrientation(LinearLayout.VERTICAL);
        return c;
    }

    private void build() {
        root = new FrameLayout(this);
        root.setBackgroundColor(bg);
        root.setFitsSystemWindows(true);
        getWindow().setStatusBarColor(bg);
        getWindow().setNavigationBarColor(bg);
        if (bg == Color.WHITE) getWindow().getDecorView().setSystemUiVisibility(
                View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR | (Build.VERSION.SDK_INT >= 27 ? View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR : 0));
        LinearLayout page = column();
        page.setPadding(dp(16), dp(10), dp(16), dp(12));
        root.addView(page, new FrameLayout.LayoutParams(MP, MP));

        // 위치 표시
        LinearLayout top = new LinearLayout(this);
        top.setGravity(Gravity.CENTER_VERTICAL);
        level = text("", 16, Color.WHITE, true);
        level.setPadding(dp(12), dp(4), dp(12), dp(4));
        level.setBackground(shape(accent, 10));
        top.addView(level);
        count = text("", 20, ink, true);
        top.addView(count, lp(0, WC, 1, 12, 0, 8, 0));
        percent = text("", 16, muted, false);
        top.addView(percent);
        page.addView(top);

        seek = new SeekBar(this);
        seek.setMax(list.size() - 1);
        seek.setMinimumHeight(dp(44));
        seek.setContentDescription("읽는 위치");
        seek.setProgressTintList(ColorStateList.valueOf(accent));
        seek.setThumbTintList(ColorStateList.valueOf(accent));
        seek.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override
            public void onProgressChanged(SeekBar b, int v, boolean user) {
                if (user) head(v);
            }

            @Override
            public void onStartTrackingTouch(SeekBar b) {
            }

            @Override
            public void onStopTrackingTouch(SeekBar b) {
                if (service != null) service.jump(b.getProgress());
            }
        });
        page.addView(seek, lp(MP, dp(44), 0, 0, 2, 0, 0));

        LinearLayout lv = new LinearLayout(this);
        for (int k = 0; k < 3; k++) {
            final int first = first(k);
            tabs[k] = button(LEVELS[k], 16, surface, ink, LEVELS[k] + " 처음으로 이동", new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    if (service != null) service.jump(first);
                }
            });
            lv.addView(tabs[k], lp(0, dp(48), 1, k == 0 ? 0 : 4, 0, k == 2 ? 0 : 4, 0));
        }
        page.addView(lv);
        topic = text("", 17, ink, true);
        topic.setGravity(Gravity.CENTER);
        page.addView(topic, lp(MP, WC, 0, 0, 8, 0, 0));

        // 문장
        scroll = new ScrollView(this);
        scroll.setFillViewport(true);
        LinearLayout mid = column();
        mid.setGravity(Gravity.CENTER_VERTICAL);
        before = text("", 16, muted, false);
        before.setMaxLines(1);
        before.setEllipsize(TextUtils.TruncateAt.END);
        mid.addView(before, lp(MP, WC, 0, 14, 10, 14, 10));
        viBox = box();
        viTag = text("", 14, ink, true);
        vi = text("", 34, ink, true);
        viBox.addView(viTag);
        viBox.addView(vi, lp(MP, WC, 0, 0, 4, 0, 0));
        mid.addView(viBox);
        koBox = box();
        koTag = text("", 14, ink, true);
        ko = text("", 26, ink, false);
        koBox.addView(koTag);
        koBox.addView(ko, lp(MP, WC, 0, 0, 4, 0, 0));
        mid.addView(koBox, lp(MP, WC, 0, 0, 10, 0, 0));
        after = text("", 16, muted, false);
        after.setMaxLines(1);
        after.setEllipsize(TextUtils.TruncateAt.END);
        mid.addView(after, lp(MP, WC, 0, 14, 10, 14, 10));
        scroll.addView(mid, new FrameLayout.LayoutParams(MP, WC));
        page.addView(scroll, lp(MP, 0, 1, 0, 6, 0, 6));

        status = text("", 15, accent, true);
        status.setGravity(Gravity.CENTER);
        status.setVisibility(View.GONE);
        page.addView(status, lp(MP, WC, 0, 0, 0, 0, 8));

        // 재생 조작
        LinearLayout ctl = new LinearLayout(this);
        ctl.setGravity(Gravity.CENTER);
        ctl.addView(button("이전", 20, surface, ink, "이전 문장", new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                if (service != null) service.move(-1);
            }
        }), lp(0, dp(72), 1, 0, 0, 5, 0));
        play = button("▶  재생", 24, accent, Color.WHITE, "재생", new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                if (service == null) return;
                if (service.playing()) service.pause();
                else service.requestPlay();
            }
        });
        ctl.addView(play, lp(0, dp(72), 1.7f, 5, 0, 5, 0));
        ctl.addView(button("다음", 20, surface, ink, "다음 문장", new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                if (service != null) service.move(1);
            }
        }), lp(0, dp(72), 1, 5, 0, 0, 0));
        page.addView(ctl);

        LinearLayout sub = new LinearLayout(this);
        speed = button("속도 1.0", 15, surface, ink, "읽는 속도", new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                chooseSpeed();
            }
        });
        sub.addView(speed, lp(0, dp(48), 1, 0, 0, 4, 0));
        sub.addView(button("목록·검색", 15, surface, ink, "문장 목록과 검색", new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                openList();
            }
        }), lp(0, dp(48), 1, 4, 0, 4, 0));
        bulk = button("전체 저장", 15, surface, ink, "모든 음성을 휴대폰에 저장", new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                askBulk();
            }
        });
        if (BuildInfo.REMOTE_MB > 0) sub.addView(bulk, lp(0, dp(48), 1, 4, 0, 0, 0)); // 음성을 모두 넣은 앱에는 필요 없음
        page.addView(sub, lp(MP, WC, 0, 0, 10, 0, 0));
        setContentView(root);
    }

    private LinearLayout box() {
        LinearLayout b = column();
        b.setPadding(dp(16), dp(12), dp(16), dp(16));
        return b;
    }

    private int first(int lv) {
        for (int k = 0; k < list.size(); k++) if (list.get(k).level.equals(LEVELS[lv])) return k;
        return 0;
    }

    // ---- 갱신 ----
    private void head(int i) {
        Sentence s = list.get(i);
        level.setText(s.level);
        topic.setText("상황: " + s.topic);
        count.setText(String.format(Locale.KOREA, "%,d / %,d", i + 1, list.size()));
        percent.setText(String.format(Locale.KOREA, "%.1f%%", (i + 1) * 100f / list.size()));
        for (int k = 0; k < 3; k++) {
            boolean on = LEVELS[k].equals(s.level);
            tabs[k].setBackground(new RippleDrawable(ColorStateList.valueOf(0x33888888), shape(on ? ink : surface, 14), null));
            tabs[k].setTextColor(on ? bg : ink);
        }
    }

    private static float size(int length, float big, float mid, float small) {
        return length <= 36 ? big : length <= 80 ? mid : small;
    }

    @Override
    public void onChanged() {
        if (service == null) return;
        int i = service.index();
        Sentence s = list.get(i);
        boolean on = service.playing();
        if (i != shownIndex) {
            shownIndex = i;
            shownLang = -1;
            head(i);
            seek.setProgress(i);
            before.setText(i > 0 ? list.get(i - 1).vi : "");
            after.setText(i + 1 < list.size() ? list.get(i + 1).vi : "");
            vi.setTextSize(size(s.vi.length(), 34, 28, 23));
            ko.setTextSize(size(s.ko.length(), 26, 23, 20));
            vi.setText(s.vi);
            ko.setText(s.ko);
            scroll.scrollTo(0, 0);
            if (rows != null) rows.invalidateViews();
        }
        final boolean v = on && service.lang() == PlayerService.VI, k = on && service.lang() == PlayerService.KO;
        viBox.setBackground(shape(v ? viBg : surface, 18));
        koBox.setBackground(shape(k ? koBg : surface, 18));
        viTag.setText(v ? "▶ 베트남어 읽는 중" : "베트남어");
        koTag.setText(k ? "▶ 한국어 읽는 중" : "한국어");
        viTag.setTextColor(v ? ink : muted);
        koTag.setTextColor(k ? ink : muted);
        if (shownLang != service.lang()) {
            shownLang = service.lang();
            vi.setText(s.vi);
            ko.setText(s.ko);
            if (k) scroll.post(new Runnable() {
                @Override
                public void run() {
                    if (koBox.getBottom() > scroll.getHeight()) scroll.smoothScrollTo(0, koBox.getTop());
                }
            });
        }
        play.setText(on ? "❚❚  멈춤" : "▶  재생");
        play.setContentDescription(on ? "멈춤" : "재생");
        speed.setText("속도 " + service.speed());
        String m = service.message();
        status.setText(m);
        status.setVisibility(m.isEmpty() ? View.GONE : View.VISIBLE);
        if (on) getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        else getWindow().clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
    }

    /** 읽은 만큼 글자 배경을 진하게 칠한다(음성 진행률로 어림한 위치). */
    private void paintProgress() {
        float p = service.progress();
        if (p < 0) return;
        boolean v = service.lang() == PlayerService.VI;
        Sentence s = list.get(service.index());
        String t = v ? s.vi : s.ko;
        (v ? vi : ko).setText(mark(t, p, v ? viMark : koMark));
    }

    static int spoken(String t, float p) {
        int n = Math.round(t.length() * p);
        if (n <= 0) return 0;
        int sp = t.indexOf(' ', Math.min(t.length(), n) - 1);
        return sp < 0 ? t.length() : sp;
    }

    private SpannableString mark(String t, float p, int color) {
        SpannableString s = new SpannableString(t);
        int n = spoken(t, p);
        if (n > 0) s.setSpan(new BackgroundColorSpan(color), 0, n, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        return s;
    }

    private void paintBulk() {
        if (service.bulkOn()) bulk.setText(service.bulkDone() * 100 / (list.size() * 2) + "% 저장 중");
        else if (service.bulkDone() >= list.size() * 2) bulk.setText("저장 완료");
        else bulk.setText(service.bulkFail() > 0 ? "다시 저장" : "전체 저장");
    }

    // ---- 대화상자 ----
    private void chooseSpeed() {
        if (service == null) return;
        final String[] names = {"0.7 느리게", "0.85 조금 느리게", "1.0 보통", "1.2 빠르게"};
        new AlertDialog.Builder(this).setTitle("읽는 속도").setItems(names, new DialogInterface.OnClickListener() {
            @Override
            public void onClick(DialogInterface d, int w) {
                if (service != null) service.setSpeed(PlayerService.SPEEDS[w]);
            }
        }).show();
    }

    private void askBulk() {
        if (service == null) return;
        if (service.bulkOn()) {
            service.toggleBulk();
            return;
        }
        new AlertDialog.Builder(this).setTitle("모든 음성 저장")
                .setMessage("초급 음성은 앱에 들어 있습니다. 중급·고급 음성(약 " + BuildInfo.REMOTE_MB + "MB)을 휴대폰에 저장하면 인터넷 없이도 끝까지 들을 수 있습니다. Wi-Fi에서 받는 것이 좋습니다.")
                .setPositiveButton("저장 시작", new DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(DialogInterface d, int w) {
                        if (service != null) service.toggleBulk();
                    }
                }).setNegativeButton("취소", null).show();
    }

    // ---- 목록 ----
    static String plain(String s) {
        return Normalizer.normalize(s.toLowerCase(Locale.ROOT), Normalizer.Form.NFD).replaceAll("\\p{M}", "").replace('đ', 'd');
    }

    private void openList() {
        if (service == null || listPanel != null) return;
        final List<Integer> shown = new ArrayList<>();
        for (int k = 0; k < list.size(); k++) shown.add(k);
        LinearLayout p = column();
        p.setBackgroundColor(bg);
        p.setClickable(true);
        p.setPadding(dp(16), dp(10), dp(16), 0);
        LinearLayout bar = new LinearLayout(this);
        final EditText find = new EditText(this);
        find.setHint("베트남어·한국어 또는 번호");
        find.setTextSize(18);
        find.setTextColor(ink);
        find.setHintTextColor(muted);
        find.setSingleLine(true);
        bar.addView(find, lp(0, dp(52), 1, 0, 0, 8, 0));
        bar.addView(button("닫기", 16, surface, ink, "목록 닫기", new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                closeList();
            }
        }), lp(dp(72), dp(48), 0, 0, 0, 0, 0));
        p.addView(bar);
        final TextView empty = text("찾는 문장이 없습니다", 18, muted, false);
        empty.setGravity(Gravity.CENTER);
        rows = new ListView(this);
        rows.setDivider(new android.graphics.drawable.ColorDrawable(line));
        rows.setDividerHeight(dp(1));
        rows.setFastScrollEnabled(true);
        final BaseAdapter ad = new BaseAdapter() {
            @Override
            public int getCount() {
                return shown.size();
            }

            @Override
            public Object getItem(int k) {
                return shown.get(k);
            }

            @Override
            public long getItemId(int k) {
                return shown.get(k);
            }

            @Override
            public View getView(int k, View old, ViewGroup parent) {
                LinearLayout r = (LinearLayout) old;
                if (r == null) {
                    r = column();
                    r.setPadding(dp(12), dp(12), dp(28), dp(12));
                    r.addView(text("", 13, muted, false));
                    r.addView(text("", 19, ink, true));
                    r.addView(text("", 16, ink, false));
                }
                int i = shown.get(k);
                Sentence s = list.get(i);
                boolean now = service != null && service.index() == i;
                ((TextView) r.getChildAt(0)).setText((now ? "▶ 현재 위치 · " : "") + (i + 1) + " · " + s.level + " · " + s.topic);
                ((TextView) r.getChildAt(1)).setText(s.vi);
                ((TextView) r.getChildAt(2)).setText(s.ko);
                r.setBackgroundColor(now ? viBg : bg);
                return r;
            }
        };
        rows.setAdapter(ad);
        rows.setSelection(Math.max(0, service.index() - 1));
        rows.setOnItemClickListener(new AdapterView.OnItemClickListener() {
            @Override
            public void onItemClick(AdapterView<?> a, View v, int k, long id) {
                closeList();
                if (service != null) service.jump((int) id);
            }
        });
        find.addTextChangedListener(new TextWatcher() {
            @Override
            public void beforeTextChanged(CharSequence s, int a, int b, int c) {
            }

            @Override
            public void onTextChanged(CharSequence s, int a, int b, int c) {
            }

            @Override
            public void afterTextChanged(Editable e) {
                String q = plain(e.toString().trim());
                shown.clear();
                for (int k = 0; k < list.size(); k++) {
                    Sentence s = list.get(k);
                    if (q.isEmpty() || String.valueOf(k + 1).equals(q) || plain(s.vi).contains(q) || plain(s.ko).contains(q) || plain(s.topic).contains(q)) shown.add(k);
                }
                ad.notifyDataSetChanged();
                rows.setSelection(0);
            }
        });
        FrameLayout f = new FrameLayout(this);
        f.addView(rows, new FrameLayout.LayoutParams(MP, MP));
        f.addView(empty, new FrameLayout.LayoutParams(MP, MP));
        rows.setEmptyView(empty);
        p.addView(f, lp(MP, 0, 1, 0, 6, 0, 0));
        listPanel = p;
        root.addView(p, new FrameLayout.LayoutParams(MP, MP));
    }

    private void closeList() {
        ((InputMethodManager) getSystemService(INPUT_METHOD_SERVICE)).hideSoftInputFromWindow(root.getWindowToken(), 0);
        root.removeView(listPanel);
        listPanel = null;
        rows = null;
    }
}
