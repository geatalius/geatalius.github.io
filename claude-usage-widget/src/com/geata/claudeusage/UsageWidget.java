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

public class UsageWidget extends AppWidgetProvider {
    private static final String REFRESH = "com.geata.claudeusage.REFRESH";
    private static final long STALE_MS = 60 * 60 * 1000;

    @Override public void onReceive(Context c, Intent i) {
        if (REFRESH.equals(i.getAction())) {
            RemoteViews v = build(c, true);
            v.setTextViewText(R.id.status, "갱신 중…");
            manager(c).updateAppWidget(new ComponentName(c, UsageWidget.class), v);
            RefreshJob.runNow(c);
        } else {
            super.onReceive(c, i);
        }
    }

    @Override public void onUpdate(Context c, AppWidgetManager m, int[] ids) {
        m.updateAppWidget(ids, build(c, false));
        RefreshJob.schedulePeriodic(c);
        RefreshJob.runNow(c);
    }

    @Override public void onDisabled(Context c) { RefreshJob.cancel(c); }

    static void renderAll(Context c) {
        manager(c).updateAppWidget(new ComponentName(c, UsageWidget.class), build(c, false));
    }

    private static AppWidgetManager manager(Context c) { return AppWidgetManager.getInstance(c); }

    /** showStatus가 false면 문제가 있거나 값이 오래됐을 때만 상태 줄을 보인다. */
    static RemoteViews build(Context c, boolean showStatus) {
        RemoteViews v = new RemoteViews(c.getPackageName(), R.layout.widget);
        Usage u = Store.usage(c);
        long now = System.currentTimeMillis();
        row(c, v, u == null ? null : u.fiveHour(), now, R.id.five_pct, R.id.five_reset, R.id.five_good, R.id.five_warn, R.id.five_bad);
        row(c, v, u == null ? null : u.weekly(), now, R.id.week_pct, R.id.week_reset, R.id.week_good, R.id.week_warn, R.id.week_bad);
        v.setTextViewText(R.id.status, status(c, now));
        boolean fine = Store.error(c).equals(Store.OK) && u != null && !u.windows.isEmpty()
                && now - Store.fetchedAt(c) < STALE_MS;
        v.setViewVisibility(R.id.status, showStatus || !fine ? View.VISIBLE : View.GONE);

        int flags = PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE;
        v.setOnClickPendingIntent(R.id.root, PendingIntent.getActivity(c, 0, new Intent(c, MainActivity.class), flags));
        v.setOnClickPendingIntent(R.id.refresh, PendingIntent.getBroadcast(c, 0,
                new Intent(c, UsageWidget.class).setAction(REFRESH), flags));
        return v;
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
