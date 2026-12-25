package com.geata.claudeusage;

import android.app.PendingIntent;
import android.appwidget.AppWidgetManager;
import android.appwidget.AppWidgetProvider;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.text.format.DateFormat;
import android.text.format.DateUtils;
import android.view.View;
import android.widget.RemoteViews;
import java.util.Date;

public class UsageWidget extends AppWidgetProvider {
    private static final String REFRESH = "com.geata.claudeusage.REFRESH";

    @Override public void onReceive(Context c, Intent i) {
        if (REFRESH.equals(i.getAction())) {
            RemoteViews v = build(c);
            v.setTextViewText(R.id.status, "갱신 중…");
            manager(c).updateAppWidget(new ComponentName(c, UsageWidget.class), v);
            RefreshJob.runNow(c);
        } else {
            super.onReceive(c, i);
        }
    }

    @Override public void onUpdate(Context c, AppWidgetManager m, int[] ids) {
        m.updateAppWidget(ids, build(c));
        RefreshJob.schedulePeriodic(c);
        RefreshJob.runNow(c);
    }

    @Override public void onDisabled(Context c) { RefreshJob.cancel(c); }

    static void renderAll(Context c) {
        manager(c).updateAppWidget(new ComponentName(c, UsageWidget.class), build(c));
    }

    private static AppWidgetManager manager(Context c) { return AppWidgetManager.getInstance(c); }

    static RemoteViews build(Context c) {
        RemoteViews v = new RemoteViews(c.getPackageName(), R.layout.widget);
        Usage u = Store.usage(c);
        long now = System.currentTimeMillis();
        row(c, v, u == null ? null : u.fiveHour(), now, R.id.five_pct, R.id.five_reset, R.id.five_good, R.id.five_warn, R.id.five_bad);
        row(c, v, u == null ? null : u.weekly(), now, R.id.week_pct, R.id.week_reset, R.id.week_good, R.id.week_warn, R.id.week_bad);
        v.setTextViewText(R.id.status, status(c, now));

        int flags = PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE;
        v.setOnClickPendingIntent(R.id.root, PendingIntent.getActivity(c, 0, new Intent(c, MainActivity.class), flags));
        v.setOnClickPendingIntent(R.id.refresh, PendingIntent.getBroadcast(c, 0,
                new Intent(c, UsageWidget.class).setAction(REFRESH), flags));
        return v;
    }

    private static String status(Context c, long now) {
        String error = Store.error(c);
        if (error.equals(Store.LOGIN)) return "로그인 필요 · 눌러서 열기";
        long at = Store.fetchedAt(c);
        if (at == 0) return "불러오지 못함";
        Usage u = Store.usage(c);
        if (error.equals(Store.OK) && u != null && u.windows.isEmpty()) return "Claude가 사용량 값을 주지 않음";
        return "남은 사용량 · " + time(c, at, now) + (error.equals(Store.OK) ? " 기준" : " 기준(갱신 실패)");
    }

    private static void row(Context c, RemoteViews v, Usage.Window w, long now, int pct, int reset, int good, int warn, int bad) {
        boolean known = w != null && !w.expired(now);
        int left = known ? w.remaining : 0;
        v.setTextViewText(pct, known ? left + "%" : "–");
        v.setTextViewText(reset, resetText(c, w, now));
        int shown = left > 50 || !known ? good : left > 20 ? warn : bad;
        for (int id : new int[] {good, warn, bad}) {
            v.setViewVisibility(id, id == shown ? View.VISIBLE : View.GONE);
            v.setProgressBar(id, 100, left, false);
        }
    }

    static String resetText(Context c, Usage.Window w, long now) {
        if (w == null || w.resetsAt == 0) return "";
        if (w.expired(now)) return "초기화됨 · 갱신 대기";
        return time(c, w.resetsAt, now) + " 초기화";
    }

    /** 오늘이면 시각만, 아니면 날짜와 요일도 표시 */
    private static String time(Context c, long t, long now) {
        String clock = DateFormat.getTimeFormat(c).format(new Date(t));
        return DateUtils.isToday(t) ? clock : DateFormat.format("M/d(E) ", t) + clock;
    }
}
