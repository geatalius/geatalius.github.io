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

    static void saveUsage(Context c, String json) {
        prefs(c).edit().putString("json", json).putLong("at", System.currentTimeMillis()).putString("error", OK).apply();
    }

    static void saveError(Context c, String error) { prefs(c).edit().putString("error", error).apply(); }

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
