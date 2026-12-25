package com.geata.claudeusage;

import android.app.PendingIntent;
import android.appwidget.AppWidgetManager;
import android.appwidget.AppWidgetProvider;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.res.Configuration;
import android.os.Bundle;
import android.text.format.DateFormat;
import android.text.format.DateUtils;
import android.util.TypedValue;
import android.view.View;
import android.widget.RemoteViews;

public class UsageWidget extends AppWidgetProvider {
    private static final String REFRESH = "com.geata.claudeusage.REFRESH";
    private static final long STALE_MS = 60 * 60 * 1000;

    @Override public void onReceive(Context c, Intent i) {
        if (REFRESH.equals(i.getAction())) {
            for (int id : ids(c)) {
                RemoteViews v = build(c, true, id);
                v.setTextViewText(R.id.status, "갱신 중…");
                manager(c).updateAppWidget(id, v);
            }
            RefreshJob.runNow(c, 0);
        } else {
            super.onReceive(c, i);
        }
    }

    @Override public void onUpdate(Context c, AppWidgetManager m, int[] ids) {
        for (int id : ids) m.updateAppWidget(id, build(c, false, id));
        RefreshJob.sync(c);
        RefreshJob.runNow(c, 0);
    }

    /** 사용자가 위젯 크기를 바꾸면 내용도 바로 그 크기에 맞춘다. */
    @Override public void onAppWidgetOptionsChanged(Context c, AppWidgetManager m, int id, Bundle options) {
        m.updateAppWidget(id, build(c, false, id));
    }

    @Override public void onDisabled(Context c) { RefreshJob.sync(c); }

    static void renderAll(Context c) {
        for (int id : ids(c)) manager(c).updateAppWidget(id, build(c, false, id));
    }

    private static AppWidgetManager manager(Context c) { return AppWidgetManager.getInstance(c); }

    static int[] ids(Context c) {
        return manager(c).getAppWidgetIds(new ComponentName(c, UsageWidget.class));
    }

    private static RemoteViews build(Context c, boolean showStatus, int id) {
        Bundle o = manager(c).getAppWidgetOptions(id);
        // 세로 화면은 최소 폭과 최대 높이, 가로 화면은 그 반대가 실제 크기다
        boolean land = c.getResources().getConfiguration().orientation == Configuration.ORIENTATION_LANDSCAPE;
        return build(c, showStatus,
                o.getInt(land ? AppWidgetManager.OPTION_APPWIDGET_MAX_WIDTH : AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH),
                o.getInt(land ? AppWidgetManager.OPTION_APPWIDGET_MIN_HEIGHT : AppWidgetManager.OPTION_APPWIDGET_MAX_HEIGHT));
    }

    /** 폭 150dp, 높이 68dp(상태 줄이 있으면 80dp)를 1배로 하는 글자 배율. 크기를 모르면(0) 1배 */
    private static float scale(int width, int height, boolean status) {
        if (width <= 0 || height <= 0) return 1;
        float s = Math.min(width / 150f, (height - 25) / (status ? 55f : 43f));
        return Math.max(0.75f, Math.min(2.5f, s));
    }

    /** showStatus가 false면 문제가 있거나 값이 오래됐을 때만 상태 줄을 보인다. */
    static RemoteViews build(Context c, boolean showStatus, int width, int height) {
        RemoteViews v = new RemoteViews(c.getPackageName(), R.layout.widget);
        Usage u = Store.usage(c);
        long now = System.currentTimeMillis();
        row(c, v, u == null ? null : u.fiveHour(), now, R.id.five_pct, R.id.five_reset, R.id.five_good, R.id.five_warn, R.id.five_bad);
        row(c, v, u == null ? null : u.weekly(), now, R.id.week_pct, R.id.week_reset, R.id.week_good, R.id.week_warn, R.id.week_bad);
        v.setTextViewText(R.id.status, status(c, now));
        boolean fine = Store.error(c).equals(Store.OK) && u != null && !u.windows.isEmpty()
                && now - Store.fetchedAt(c) < Math.max(STALE_MS, Settings.intervalMinutes(c) * 2 * 60000L);
        boolean status = showStatus || !fine;
        v.setViewVisibility(R.id.status, status ? View.VISIBLE : View.GONE);
        float s = scale(width, height, status);
        textSize(v, 10 * s, R.id.status, R.id.five_reset, R.id.week_reset);
        textSize(v, 12 * s, R.id.five_label, R.id.week_label);
        textSize(v, 14 * s, R.id.five_pct, R.id.week_pct);

        int flags = PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE;
        v.setOnClickPendingIntent(R.id.root, PendingIntent.getActivity(c, 0, new Intent(c, MainActivity.class), flags));
        v.setOnClickPendingIntent(R.id.refresh, PendingIntent.getBroadcast(c, 0,
                new Intent(c, UsageWidget.class).setAction(REFRESH), flags));
        return v;
    }

    private static void textSize(RemoteViews v, float dp, int... ids) {
        for (int id : ids) v.setTextViewTextSize(id, TypedValue.COMPLEX_UNIT_DIP, dp);
    }

    private static String status(Context c, long now) {
        String error = Store.error(c);
        if (error.equals(Store.LOGIN)) return "로그인 필요";
        long at = Store.fetchedAt(c);
        if (at == 0) return "불러오지 못함";
        Usage u = Store.usage(c);
        if (error.equals(Store.OK) && u != null && u.windows.isEmpty()) return "Claude가 사용량 값을 주지 않음";
        return time(at) + (error.equals(Store.OK) ? " 기준" : " 기준(갱신 실패)");
    }

    private static void row(Context c, RemoteViews v, Usage.Window w, long now, int pct, int reset, int good, int warn, int bad) {
        boolean known = w != null && !w.expired(now);
        int used = known ? w.used : 0;
        v.setTextViewText(pct, known ? used + "%" : "–");
        v.setTextViewText(reset, resetText(w, now));
        int shown = used < 50 ? good : used < 80 ? warn : bad;
        for (int id : new int[] {good, warn, bad}) {
            v.setViewVisibility(id, id == shown ? View.VISIBLE : View.GONE);
            v.setProgressBar(id, 100, used, false);
        }
    }

    static String resetText(Usage.Window w, long now) {
        if (w == null || w.resetsAt == 0) return "";
        if (w.expired(now)) return "갱신 대기";
        return "~" + time(w.resetsAt);
    }

    /** 좁은 폭에 맞춘 24시간 표기. 오늘이 아니면 요일을 붙인다. */
    private static String time(long t) {
        return DateFormat.format(DateUtils.isToday(t) ? "HH:mm" : "E HH:mm", t).toString();
    }
}
