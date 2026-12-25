package com.geata.claudeusage;

import android.app.AlarmManager;
import android.app.Notification;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;

/** 마지막으로 읽은 초기화 시각에 맞춰 알림을 띄운다. 재부팅하면 알람이 지워지므로 부팅 때도 다시 맞춘다. */
public class ResetAlarm extends BroadcastReceiver {
    private static final String[] KEYS = {"five_hour", "seven_day"};
    private static final String CHANNEL = "reset";

    @Override public void onReceive(Context c, Intent i) {
        notifyDue(c);
        schedule(c);
        RefreshJob.sync(c);
        UsageWidget.renderAll(c);
        // 서버 쪽 초기화가 반영될 시간을 두고 새 값을 읽는다
        if (Store.fetchedAt(c) > 0) RefreshJob.runNow(c, 60000);
    }

    /** 이미 지난 초기화 중 아직 알리지 않은 것을 알린다. */
    static void notifyDue(Context c) {
        Usage u = Store.usage(c);
        long now = System.currentTimeMillis();
        for (String key : KEYS) {
            Usage.Window w = u == null ? null : u.windows.get(key);
            if (w == null || !Settings.alarm(c, key)) continue;
            if (!w.shouldNotify(now, Settings.prefs(c).getLong("notified_" + key, 0))) continue;
            markNotified(c, key, w);
            show(c, key, "초기화 전 사용량은 " + w.used + "%였습니다.");
        }
    }

    /** 알림을 켜기 전에 지나간 초기화는 알리지 않도록 표시한다. */
    static void skipPast(Context c, String key) {
        Usage u = Store.usage(c);
        Usage.Window w = u == null ? null : u.windows.get(key);
        if (w != null && w.expired(System.currentTimeMillis())) markNotified(c, key, w);
    }

    private static void markNotified(Context c, String key, Usage.Window w) {
        Settings.prefs(c).edit().putLong("notified_" + key, w.resetsAt).apply();
    }

    /** 다음 초기화 시각에 알람을 하나 맞춘다. 알릴 것이 없으면 기존 알람을 지운다. */
    static void schedule(Context c) {
        AlarmManager m = (AlarmManager) c.getSystemService(Context.ALARM_SERVICE);
        PendingIntent p = PendingIntent.getBroadcast(c, 0, new Intent(c, ResetAlarm.class),
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
        Usage u = Store.usage(c);
        long now = System.currentTimeMillis(), next = 0;
        for (String key : KEYS) {
            Usage.Window w = u == null ? null : u.windows.get(key);
            if (w == null || !Settings.alarm(c, key) || w.resetsAt <= now) continue;
            if (next == 0 || w.resetsAt < next) next = w.resetsAt;
        }
        m.cancel(p);
        if (next == 0) return;
        try {
            m.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, next, p);
        } catch (SecurityException e) { // 정확한 알람이 막힌 기기: 조금 늦을 수 있는 알람으로 대체
            m.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, next, p);
        }
    }

    static void show(Context c, String key, String text) {
        NotificationManager m = (NotificationManager) c.getSystemService(Context.NOTIFICATION_SERVICE);
        Notification.Builder b = new Notification.Builder(c)
                .setSmallIcon(R.drawable.ic_refresh)
                .setContentTitle(key.equals("five_hour") ? "Claude 5시간 한도가 초기화됐습니다" : "Claude 주간 한도가 초기화됐습니다")
                .setContentText(text)
                .setAutoCancel(true)
                .setContentIntent(PendingIntent.getActivity(c, 0, new Intent(c, MainActivity.class),
                        PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE));
        try {
            // 알림 채널은 API 26부터 있다. 빌드용 SDK가 23이라 리플렉션으로 부른다.
            Class<?> type = Class.forName("android.app.NotificationChannel");
            Object channel = type.getConstructor(String.class, CharSequence.class, int.class)
                    .newInstance(CHANNEL, "한도 초기화 알림", 4 /* IMPORTANCE_HIGH */);
            NotificationManager.class.getMethod("createNotificationChannel", type).invoke(m, channel);
            Notification.Builder.class.getMethod("setChannelId", String.class).invoke(b, CHANNEL);
        } catch (ReflectiveOperationException e) {
            return; // minSdk 26에서는 일어나지 않는다. 채널 없이는 알림이 표시되지 않는다.
        }
        m.notify(key.equals("five_hour") ? 1 : 2, b.build());
    }
}
