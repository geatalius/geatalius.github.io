package com.geata.claudeusage;

import android.content.Context;
import android.os.Handler;
import android.os.Looper;
import android.webkit.CookieManager;
import android.webkit.WebResourceError;
import android.webkit.WebResourceRequest;
import android.webkit.WebResourceResponse;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.webkit.ValueCallback;
import java.util.ArrayList;
import java.util.List;
import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

/**
 * 로그인된 WebView 세션으로 claude.ai 사용량 주소를 열어 읽는다. 메인 스레드 전용.
 * 사이트가 브라우저 확인 페이지를 먼저 띄우면 JSON이 나올 때까지 제한 시간 안에서 기다린다.
 */
final class Fetcher {
    static final String HOME = "https://claude.ai";
    private static final String ORGS = HOME + "/api/organizations";
    private static final long TIMEOUT_MS = 45000;
    private static final String READ =
            "(function(){var p=document.querySelector('pre');return p?p.textContent:(document.body?document.body.innerText:'')})()";

    private static Fetcher running;

    private final Context context;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private final List<Runnable> callbacks = new ArrayList<Runnable>();
    private WebView web;
    private String target;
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
            WebSettings s = web.getSettings();
            s.setJavaScriptEnabled(true);
            s.setDomStorageEnabled(true);
            s.setCacheMode(WebSettings.LOAD_NO_CACHE);
            web.setWebViewClient(new WebViewClient() {
                @Override public void onPageFinished(WebView v, String url) { read(url); }

                @Override public void onReceivedError(WebView v, WebResourceRequest r, WebResourceError e) {
                    if (!r.isForMainFrame()) return;
                    detail = step() + " " + e.getDescription();
                    finish(Store.FAILED);
                }

                @Override public void onReceivedHttpError(WebView v, WebResourceRequest r, WebResourceResponse e) {
                    if (r.isForMainFrame()) detail = step() + " HTTP " + e.getStatusCode();
                }
            });
            handler.postDelayed(new Runnable() {
                @Override public void run() { finish(Store.FAILED); }
            }, TIMEOUT_MS);
            open(ORGS);
        } catch (RuntimeException e) { // WebView 구성 요소가 없거나 업데이트 중
            finish(Store.FAILED);
        }
    }

    private String step() { return ORGS.equals(target) ? "조직" : "사용량"; }

    private void open(String url) {
        target = url;
        web.loadUrl(url);
    }

    private void read(String url) {
        if (done) return;
        if (url != null && url.startsWith(HOME + "/login")) {
            finish(Store.LOGIN);
            return;
        }
        final String page = target;
        if (url == null || !url.startsWith(page)) return;
        web.evaluateJavascript(READ, new ValueCallback<String>() {
            @Override public void onReceiveValue(String v) {
                if (done || !page.equals(target)) return;
                try {
                    handle(new JSONArray("[" + v + "]").optString(0).trim());
                } catch (JSONException e) {
                    detail = step() + " 응답 형식이 다름";
                    finish(Store.FAILED);
                }
            }
        });
    }

    private void handle(String body) throws JSONException {
        if (!body.startsWith("{") && !body.startsWith("[")) return; // 확인 페이지: 다음 로딩을 기다림
        if (body.startsWith("{")) {
            JSONObject error = new JSONObject(body).optJSONObject("error");
            if (error != null) {
                String type = error.optString("type");
                detail += " " + type;
                boolean auth = type.equals("authentication_error") || body.contains("account_session_invalid")
                        || (type.equals("permission_error") && target.equals(ORGS));
                finish(auth ? Store.LOGIN : Store.FAILED);
                return;
            }
        }
        if (target.equals(ORGS)) {
            String last = Usage.cookie(CookieManager.getInstance().getCookie(HOME), "lastActiveOrg");
            open(ORGS + "/" + Usage.pickOrg(body, last) + "/usage");
        } else {
            Usage.parse(body); // 형식 확인
            // 조회 중에 로그아웃했으면 이전 계정 값을 저장하지 않는다
            if (loggedIn()) Store.saveUsage(context, body);
            finish(loggedIn() ? Store.OK : Store.LOGIN);
        }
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
