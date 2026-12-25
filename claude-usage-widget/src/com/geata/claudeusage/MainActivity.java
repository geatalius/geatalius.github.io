package com.geata.claudeusage;

import android.app.Activity;
import android.app.AlertDialog;
import android.appwidget.AppWidgetManager;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.ComponentName;
import android.content.Context;
import android.content.DialogInterface;
import android.content.pm.PackageManager;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.text.InputType;
import android.view.View;
import android.view.ViewGroup;
import android.webkit.CookieManager;
import android.webkit.ValueCallback;
import android.webkit.WebResourceError;
import android.webkit.WebResourceRequest;
import android.webkit.WebResourceResponse;
import android.webkit.WebSettings;
import android.webkit.WebStorage;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.AdapterView;
import android.widget.ArrayAdapter;
import android.widget.CompoundButton;
import android.widget.EditText;
import android.widget.Spinner;
import android.widget.Switch;
import android.widget.TextView;
import android.widget.Toast;
import java.util.Map;

public class MainActivity extends Activity {
    private static final String NOTIFY = "android.permission.POST_NOTIFICATIONS";

    private WebView web;

    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        setContentView(R.layout.main);
        on(R.id.login, new Runnable() { @Override public void run() { openLogin(); } });
        on(R.id.logout, new Runnable() { @Override public void run() { logout(); } });
        on(R.id.paste, new Runnable() { @Override public void run() { pasteLink(); } });
        on(R.id.key, new Runnable() { @Override public void run() { askSessionKey(); } });
        setUpSettings();
        on(R.id.alarm_test, new Runnable() {
            @Override public void run() {
                if (canNotify()) ResetAlarm.show(MainActivity.this, "five_hour", "테스트 알림입니다.");
                else askNotify();
            }
        });
        on(R.id.add, new Runnable() { @Override public void run() { addWidget(); } });
    }

    @Override protected void onResume() {
        super.onResume();
        render();
        if (web == null && loggedIn()) {
            refresh();
            // 알림이 기본으로 켜져 있으므로 권한을 한 번만 먼저 묻는다
            if (Settings.anyAlarm(this) && !canNotify() && !Settings.prefs(this).getBoolean("asked", false)) askNotify();
        }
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

    private void setUpSettings() {
        Spinner spinner = (Spinner) findViewById(R.id.interval);
        ArrayAdapter<String> adapter = new ArrayAdapter<String>(this, android.R.layout.simple_spinner_item, Settings.INTERVAL_LABELS);
        adapter.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item);
        spinner.setAdapter(adapter);
        for (int i = 0; i < Settings.INTERVALS.length; i++)
            if (Settings.INTERVALS[i] == Settings.intervalMinutes(this)) spinner.setSelection(i);
        spinner.setOnItemSelectedListener(new AdapterView.OnItemSelectedListener() {
            @Override public void onItemSelected(AdapterView<?> p, View v, int position, long id) {
                Settings.setInterval(MainActivity.this, Settings.INTERVALS[position]);
                RefreshJob.sync(MainActivity.this);
            }

            @Override public void onNothingSelected(AdapterView<?> p) { }
        });
        alarmSwitch(R.id.alarm_five, "five_hour");
        alarmSwitch(R.id.alarm_week, "seven_day");
    }

    private void alarmSwitch(int id, final String key) {
        Switch s = (Switch) findViewById(id);
        s.setSaveEnabled(false); // 화면 복원이 아니라 저장된 설정을 따른다
        s.setChecked(Settings.alarm(this, key));
        s.setOnCheckedChangeListener(new CompoundButton.OnCheckedChangeListener() {
            @Override public void onCheckedChanged(CompoundButton b, boolean on) {
                if (on) ResetAlarm.skipPast(MainActivity.this, key);
                Settings.setAlarm(MainActivity.this, key, on);
                ResetAlarm.schedule(MainActivity.this);
                RefreshJob.sync(MainActivity.this);
                if (on && !canNotify()) askNotify();
            }
        });
    }

    private boolean canNotify() {
        return Build.VERSION.SDK_INT < 33 || checkSelfPermission(NOTIFY) == PackageManager.PERMISSION_GRANTED;
    }

    private void askNotify() {
        Settings.prefs(this).edit().putBoolean("asked", true).apply();
        requestPermissions(new String[] {NOTIFY}, 1);
    }

    @Override public void onRequestPermissionsResult(int code, String[] permissions, int[] results) {
        if (results.length > 0 && results[0] != PackageManager.PERMISSION_GRANTED)
            toast("알림이 꺼져 있습니다. 폰 설정 → 애플리케이션 → Claude 사용량 → 알림에서 허용해 주세요.");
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
            @Override public void run() {
                RefreshJob.sync(getApplicationContext());
                if (!isDestroyed()) render();
            }
        });
    }

    /** 위젯과 같은 레이아웃을 그대로 써서 표시가 어긋나지 않게 한다. */
    private void render() {
        ViewGroup card = (ViewGroup) findViewById(R.id.card);
        card.removeAllViews();
        card.addView(UsageWidget.build(this, true, getResources().getConfiguration().screenWidthDp - 40, 110).apply(this, card));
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
                    .append(": ").append(w.used).append("%  ").append(UsageWidget.resetText(w, now));
        }
        ((TextView) findViewById(R.id.extra)).setText(extra);
        String detail = Store.detail(this);
        if (!detail.isEmpty())
            ((TextView) findViewById(R.id.extra)).append((extra.length() > 0 ? "\n" : "") + "오류 정보: " + detail);
        show(R.id.extra, !detail.isEmpty() || extra.length() > 0);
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
        // 로그인 화면의 사람 확인(다른 도메인의 iframe)이 쿠키를 쓸 수 있어야 한다
        CookieManager.getInstance().setAcceptThirdPartyCookies(web, true);
        show(R.id.login_error, false);
        web.setWebViewClient(new WebViewClient() {
            @Override public void onReceivedHttpError(WebView v, WebResourceRequest r, WebResourceResponse e) {
                Uri u = r.getUrl();
                if (v == web && "claude.ai".equals(u.getHost()) && String.valueOf(u.getPath()).contains("/api/"))
                    loginError("HTTP " + e.getStatusCode() + " " + u.getPath());
            }

            @Override public void onReceivedError(WebView v, WebResourceRequest r, WebResourceError e) {
                if (v == web && r.isForMainFrame()) loginError(String.valueOf(e.getDescription()));
            }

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
        Store.saveError(this, Store.FAILED, "");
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

    private void loginError(String detail) {
        ((TextView) findViewById(R.id.login_error)).setText("요청 실패: " + detail);
        show(R.id.login_error, true);
    }

    private void askSessionKey() {
        final EditText input = new EditText(this);
        input.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD);
        input.setHint("sk-ant-…");
        new AlertDialog.Builder(this).setTitle(R.string.session_key).setMessage(R.string.session_help).setView(input)
                .setNegativeButton(android.R.string.cancel, null)
                .setPositiveButton(android.R.string.ok, new DialogInterface.OnClickListener() {
                    @Override public void onClick(DialogInterface d, int which) {
                        String key = Usage.sessionKey(input.getText().toString());
                        if (key == null) toast("세션 키 형식이 아닙니다. sk-ant-로 시작하는 값 전체를 복사해 주세요.");
                        else useSessionKey(key);
                    }
                }).show();
    }

    private void useSessionKey(String key) {
        CookieManager.getInstance().setCookie(Fetcher.HOME,
                "sessionKey=" + key + "; Domain=.claude.ai; Path=/; Max-Age=2419200; Secure; HttpOnly; SameSite=Lax",
                new ValueCallback<Boolean>() {
                    @Override public void onReceiveValue(Boolean ok) { if (web != null) checkLogin(web); }
                });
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
        ResetAlarm.schedule(this);
        RefreshJob.sync(this);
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
