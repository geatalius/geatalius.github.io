package com.geata.claudeusage;

import android.content.Context;
import android.content.SharedPreferences;
import org.json.JSONException;

/** 마지막 조회 결과 보관 */
final class Store {
    static final String OK = "", LOGIN = "login", FAILED = "failed";

    private static SharedPreferences prefs(Context c) {
        return c.getSharedPreferences("usage", Context.MODE_PRIVATE);
    }

    static void saveUsage(Context c, String json, String detail) {
        ResetAlarm.notifyDue(c); // 새 값으로 덮기 전에 지난 초기화를 확인
        prefs(c).edit().putString("json", json).putLong("at", System.currentTimeMillis())
                .putString("error", OK).putString("detail", detail).apply();
        ResetAlarm.schedule(c);
    }

    static void saveError(Context c, String error, String detail) {
        prefs(c).edit().putString("error", error).putString("detail", detail).apply();
    }

    /** 실패 원인. 화면 캡처로 공유할 수 있으므로 계정 정보는 넣지 않는다. */
    static String detail(Context c) { return prefs(c).getString("detail", ""); }

    static void clear(Context c) { prefs(c).edit().clear().apply(); }

    static String error(Context c) { return prefs(c).getString("error", LOGIN); }

    static long fetchedAt(Context c) { return prefs(c).getLong("at", 0); }

    static Usage usage(Context c) {
        String json = prefs(c).getString("json", null);
        if (json == null) return null;
        try {
            return Usage.parse(json);
        } catch (JSONException e) {
            return null;
        }
    }
}
