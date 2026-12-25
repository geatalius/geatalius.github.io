package com.geata.claudeusage;

import android.content.Context;
import android.os.Handler;
import android.os.Looper;
import android.webkit.CookieManager;
import android.webkit.ValueCallback;
import android.webkit.WebResourceError;
import android.webkit.WebResourceRequest;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import java.util.ArrayList;
import java.util.List;
import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

/**
 * 로그인된 WebView에서 claude.ai 페이지를 열고, 그 안에서 사용량을 요청해 읽는다. 메인 스레드 전용.
 * 먼저 가벼운 페이지로 시도하고, 안 되면 실제 사용량 설정 페이지에서 다시 시도한다.
 */
final class Fetcher {
    static final String HOME = "https://claude.ai";
    private static final String LIGHT = HOME + "/robots.txt", FULL = HOME + "/settings/usage";
    private static final String ORGS = "/api/organizations";
    private static final long TIMEOUT_MS = 60000, POLL_MS = 300, RETRY_MS = 3000;
    private static final String REQUEST = "(function(){window.__usage=null;function done(s,b){window.__usage=JSON.stringify({s:s,b:b})}fetch('%s',{credentials:'include',cache:'no-store',headers:{accept:'application/json'}}).then(function(r){return r.text().then(function(t){done(r.status,t)})}).catch(function(e){done(0,String(e))})})()";
    private static final String POLL = "window.__usage||''";

    private static Fetcher running;

    private final Context context;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private final List<Runnable> callbacks = new ArrayList<Runnable>();
    private WebView web;
    private String page;
    private List<String> orgs;
    private int org;
    /** 새 요청이나 페이지 이동 뒤에 늦게 온 이전 응답을 버리기 위한 번호 */
    private int turn;
    private String emptyBody;
    private String detail = "";
    private boolean done;

    private Fetcher(Context context) { this.context = context; }

    static boolean loggedIn() {
        return Usage.cookie(CookieManager.getInstance().getCookie(HOME), "sessionKey") != null;
    }

    /** 결과는 Store에 저장하고 위젯을 다시 그린 뒤 onDone을 부른다. 진행 중이면 그 조회에 합류한다. */
    static void fetch(Context c, Runnable onDone) {
        if (running != null) {
            running.callbacks.add(onDone);
            return;
        }
        running = new Fetcher(c.getApplicationContext());
        running.callbacks.add(onDone);
        running.start();
    }

    private void start() {
        try {
            if (!loggedIn()) {
                finish(Store.LOGIN);
                return;
            }
            web = new WebView(context);
            web.layout(0, 0, 1080, 1920); // 화면에 붙지 않은 WebView도 크기가 있어야 페이지가 정상 동작한다
            WebSettings s = web.getSettings();
            s.setJavaScriptEnabled(true);
            s.setDomStorageEnabled(true);
            CookieManager.getInstance().setAcceptThirdPartyCookies(web, true);
            web.setWebViewClient(new WebViewClient() {
                @Override public void onPageFinished(WebView v, String url) {
                    if (done || url == null || !url.startsWith(HOME + "/")) return;
                    // 가벼운 페이지가 늦게 끝났다는 알림은 무시
                    if (page.equals(FULL) && url.equals(LIGHT)) return;
                    request();
                }

                @Override public void onReceivedError(WebView v, WebResourceRequest r, WebResourceError e) {
                    if (!r.isForMainFrame() || done) return;
                    detail = "연결 " + e.getDescription();
                    finish(Store.FAILED);
                }
            });
            handler.postDelayed(new Runnable() {
                @Override public void run() {
                    detail = "시간 초과 " + detail;
                    finish(Store.FAILED);
                }
            }, TIMEOUT_MS);
            open(LIGHT);
        } catch (RuntimeException e) { // WebView 구성 요소가 없거나 업데이트 중
            detail = "WebView " + e.getClass().getSimpleName();
            finish(Store.FAILED);
        }
    }

    private void open(String url) {
        turn++;
        page = url;
        orgs = null;
        org = 0;
        web.loadUrl(url);
    }

    private void request() {
        final int t = ++turn;
        String path = orgs == null ? ORGS : ORGS + "/" + orgs.get(org) + "/usage";
        web.evaluateJavascript(REQUEST.replace("%s", path), null);
        poll(t);
    }

    private void poll(final int t) {
        handler.postDelayed(new Runnable() {
            @Override public void run() {
                if (done || t != turn) return;
                web.evaluateJavascript(POLL, new ValueCallback<String>() {
                    @Override public void onReceiveValue(String v) {
                        if (done || t != turn) return;
                        try {
                            String r = new JSONArray("[" + v + "]").optString(0);
                            if (r.isEmpty()) {
                                poll(t);
                                return;
                            }
                            JSONObject o = new JSONObject(r);
                            handle(o.getInt("s"), o.getString("b"));
                        } catch (JSONException e) {
                            failed("앱 내부 오류", false);
                        }
                    }
                });
            }
        }, POLL_MS);
    }

    private void handle(int status, String body) {
        String step = orgs == null ? "조직" : "사용량";
        if (status != 200) {
            String type = "";
            try {
                JSONObject error = new JSONObject(body).optJSONObject("error");
                if (error != null) type = " " + error.optString("type");
            } catch (JSONException e) {
                type = " (JSON 아님)";
            }
            boolean auth = status == 401 || body.contains("account_session_invalid") || type.contains("authentication_error");
            failed(step + " HTTP " + status + type, auth);
            return;
        }
        try {
            if (orgs == null) {
                orgs = Usage.orgs(body, Usage.cookie(CookieManager.getInstance().getCookie(HOME), "lastActiveOrg"));
                request();
                return;
            }
            if (Usage.parse(body).windows.isEmpty()) {
                // 이 조직에는 값이 없음: 다음 조직을 확인하고, 모두 없으면 그대로 알린다
                if (emptyBody == null) emptyBody = body;
                if (++org < orgs.size()) request();
                else save(emptyBody, "사용량 값이 비어 있음(무료 요금제일 수 있음) · " + Usage.describe(emptyBody));
                return;
            }
            save(body, "");
        } catch (JSONException e) {
            String keys = "";
            try {
                keys = " · " + Usage.describe(body);
            } catch (JSONException ignored) {
                // JSON 객체가 아니면 항목 이름을 알 수 없다
            }
            failed(step + " 응답 형식이 다름" + keys, false);
        }
    }

    private void failed(String why, boolean auth) {
        detail = why;
        if (page.equals(LIGHT)) {
            open(FULL);
        } else if (auth) {
            finish(Store.LOGIN);
        } else {
            // 브라우저 확인이 진행 중일 수 있으므로 제한 시간까지 다시 시도
            final int t = turn;
            handler.postDelayed(new Runnable() {
                @Override public void run() { if (!done && t == turn) request(); }
            }, RETRY_MS);
        }
    }

    private void save(String body, String note) {
        // 조회 중에 로그아웃했으면 이전 계정 값을 저장하지 않는다
        if (!loggedIn()) {
            finish(Store.LOGIN);
            return;
        }
        Store.saveUsage(context, body, note);
        finish(Store.OK);
    }

    private void finish(String error) {
        if (done) return;
        done = true;
        handler.removeCallbacksAndMessages(null);
        if (!error.equals(Store.OK)) Store.saveError(context, error, detail);
        running = null;
        // WebViewClient 콜백 안에서 바로 파괴하지 않는다
        final WebView w = web;
        if (w != null) handler.post(new Runnable() {
            @Override public void run() { w.destroy(); }
        });
        UsageWidget.renderAll(context);
        for (Runnable r : callbacks) r.run();
    }
}
