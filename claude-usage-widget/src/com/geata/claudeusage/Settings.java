package com.geata.claudeusage;

import android.content.Context;
import android.content.SharedPreferences;

/** 사용자 설정. 로그아웃해도 유지된다. */
final class Settings {
    /** 안드로이드가 허용하는 주기 작업의 최솟값이 15분이다. 0은 자동 갱신 안 함 */
    static final int[] INTERVALS = {15, 30, 60, 120, 180, 0};
    static final String[] INTERVAL_LABELS = {"15분", "30분", "1시간", "2시간", "3시간", "안 함"};

    static SharedPreferences prefs(Context c) { return c.getSharedPreferences("settings", Context.MODE_PRIVATE); }

    static int intervalMinutes(Context c) { return prefs(c).getInt("interval", 15); }

    static void setInterval(Context c, int minutes) { prefs(c).edit().putInt("interval", minutes).apply(); }

    /** key는 Usage.windows의 이름 */
    static boolean alarm(Context c, String key) { return prefs(c).getBoolean("alarm_" + key, true); }

    static void setAlarm(Context c, String key, boolean on) { prefs(c).edit().putBoolean("alarm_" + key, on).apply(); }

    static boolean anyAlarm(Context c) { return alarm(c, "five_hour") || alarm(c, "seven_day"); }
}
