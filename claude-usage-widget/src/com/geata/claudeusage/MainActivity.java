package com.geata.claudeusage;

import android.app.Activity;
import android.appwidget.AppWidgetManager;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.ComponentName;
import android.content.Context;
import android.net.Uri;
import android.os.Bundle;
import android.view.View;
import android.view.ViewGroup;
import android.webkit.CookieManager;
import android.webkit.ValueCallback;
import android.webkit.WebSettings;
import android.webkit.WebStorage;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.TextView;
import android.widget.Toast;
import java.util.Map;

public class MainActivity extends Activity {
    private WebView web;

    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        setContentView(R.layout.main);
        on(R.id.login, new Runnable() { @Override public void run() { openLogin(); } });
        on(R.id.logout, new Runnable() { @Override public void run() { logout(); } });
        on(R.id.paste, new Runnable() { @Override public void run() { pasteLink(); } });
        on(R.id.add, new Runnable() { @Override public void run() { addWidget(); } });
    }

    @Override protected void onResume() {
        super.onResume();
        render();
        if (web == null && loggedIn()) refresh();
    }

    @Override protected void onDestroy() {
        closeLogin();
        super.onDestroy();
    }

    @Override public void onBackPressed() {
        if (web == null) super.onBackPressed();
        else if (web.canGoBack()) web.goBack();
        else closeLogin();
    }

    private void on(int id, final Runnable action) {
        findViewById(id).setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { action.run(); }
        });
    }

    private void show(int id, boolean visible) {
        findViewById(id).setVisibility(visible ? View.VISIBLE : View.GONE);
    }

    private void toast(String s) { Toast.makeText(this, s, Toast.LENGTH_LONG).show(); }

    private boolean loggedIn() {
        try {
            return Fetcher.loggedIn();
        } catch (RuntimeException e) { // WebView 사용 불가
            return false;
        }
    }

    private void refresh() {
        ((TextView) findViewById(R.id.status)).setText("갱신 중…");
        Fetcher.fetch(this, new Runnable() {
            @Override public void run() { if (!isDestroyed()) render(); }
        });
    }

    /** 위젯과 같은 레이아웃을 그대로 써서 표시가 어긋나지 않게 한다. */
    private void render() {
        ViewGroup card = (ViewGroup) findViewById(R.id.card);
        card.removeAllViews();
        card.addView(UsageWidget.build(this).apply(this, card));
        on(R.id.root, new Runnable() { @Override public void run() { } });
        on(R.id.refresh, new Runnable() {
            @Override public void run() { if (loggedIn()) refresh(); else openLogin(); }
        });

        StringBuilder extra = new StringBuilder();
        Usage u = Store.usage(this);
        long now = System.currentTimeMillis();
        if (u != null) for (Map.Entry<String, Usage.Window> e : u.windows.entrySet()) {
            Usage.Window w = e.getValue();
            if (!e.getKey().startsWith("seven_day_") || w.expired(now)) continue;
            if (extra.length() > 0) extra.append('\n');
            extra.append("주간 ").append(e.getKey().substring("seven_day_".length()).replace('_', ' '))
                    .append(": ").append(w.remaining).append("%  ").append(UsageWidget.resetText(this, w, now));
        }
        ((TextView) findViewById(R.id.extra)).setText(extra);
        show(R.id.extra, extra.length() > 0);
        boolean needLogin = !loggedIn() || Store.error(this).equals(Store.LOGIN);
        show(R.id.login, needLogin);
        show(R.id.logout, !needLogin);
    }

    private void openLogin() {
        try {
            web = new WebView(this);
        } catch (RuntimeException e) {
            web = null;
            toast("Android System WebView를 설치하거나 업데이트해 주세요.");
            return;
        }
        WebSettings s = web.getSettings();
        s.setJavaScriptEnabled(true);
        s.setDomStorageEnabled(true);
        web.setWebViewClient(new WebViewClient() {
            @Override public void onPageFinished(WebView v, String url) { checkLogin(v); }

            @Override public void doUpdateVisitedHistory(WebView v, String url, boolean reload) { checkLogin(v); }
        });
        ((ViewGroup) findViewById(R.id.web_holder)).addView(web, new ViewGroup.LayoutParams(-1, -1));
        show(R.id.login_pane, true);
        show(R.id.dashboard, false);
        // 만료된 쿠키가 남아 있으면 로그인 완료로 잘못 판단하므로, 다 지워진 뒤에 연다
        final WebView opened = web;
        clearSession(new ValueCallback<Boolean>() {
            @Override public void onReceiveValue(Boolean removed) {
                if (web == opened) opened.loadUrl(Fetcher.HOME + "/login");
            }
        });
    }

    private void checkLogin(WebView v) {
        if (v != web || !loggedIn()) return;
        CookieManager.getInstance().flush();
        Store.saveError(this, Store.OK);
        v.post(new Runnable() {
            @Override public void run() {
                if (web == null) return;
                closeLogin();
                render();
                refresh();
            }
        });
    }

    private void closeLogin() {
        if (web == null) return;
        ((ViewGroup) findViewById(R.id.web_holder)).removeAllViews();
        web.destroy();
        web = null;
        show(R.id.login_pane, false);
        show(R.id.dashboard, true);
    }

    private void pasteLink() {
        ClipData clip = ((ClipboardManager) getSystemService(Context.CLIPBOARD_SERVICE)).getPrimaryClip();
        String text = clip == null || clip.getItemCount() == 0 ? "" : String.valueOf(clip.getItemAt(0).coerceToText(this)).trim();
        Uri uri = Uri.parse(text);
        if (web != null && "https".equals(uri.getScheme()) && "claude.ai".equals(uri.getHost())) web.loadUrl(text);
        else toast("복사한 내용이 claude.ai 로그인 링크가 아닙니다.");
    }

    private void clearSession(final ValueCallback<Boolean> done) {
        CookieManager.getInstance().removeAllCookies(new ValueCallback<Boolean>() {
            @Override public void onReceiveValue(Boolean removed) {
                CookieManager.getInstance().flush();
                done.onReceiveValue(removed);
            }
        });
        WebStorage.getInstance().deleteAllData();
    }

    private void logout() {
        Store.clear(this);
        UsageWidget.renderAll(this);
        clearSession(new ValueCallback<Boolean>() {
            @Override public void onReceiveValue(Boolean removed) { if (!isDestroyed()) render(); }
        });
    }

    private void addWidget() {
        // API 26 메서드. 빌드용 SDK가 23이라 리플렉션으로 부른다.
        try {
            Object ok = AppWidgetManager.class
                    .getMethod("requestPinAppWidget", ComponentName.class, Bundle.class, android.app.PendingIntent.class)
                    .invoke(AppWidgetManager.getInstance(this), new ComponentName(this, UsageWidget.class), null, null);
            if (Boolean.TRUE.equals(ok)) return;
        } catch (ReflectiveOperationException e) {
            // 아래 안내로 대체
        }
        toast("홈 화면을 길게 눌러 위젯 목록에서 추가해 주세요.");
    }
}
