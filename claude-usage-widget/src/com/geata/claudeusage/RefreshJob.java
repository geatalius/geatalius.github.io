package com.geata.claudeusage;

import android.app.job.JobInfo;
import android.app.job.JobParameters;
import android.app.job.JobScheduler;
import android.app.job.JobService;
import android.content.ComponentName;
import android.content.Context;

/** 백그라운드 갱신: 주기 작업과 즉시 작업 */
public class RefreshJob extends JobService {
    private static final int PERIODIC = 1, NOW = 2;

    private static JobScheduler scheduler(Context c) {
        return (JobScheduler) c.getSystemService(Context.JOB_SCHEDULER_SERVICE);
    }

    private static JobInfo.Builder job(Context c, int id) {
        return new JobInfo.Builder(id, new ComponentName(c, RefreshJob.class))
                .setRequiredNetworkType(JobInfo.NETWORK_TYPE_ANY);
    }

    /** 주기 작업을 현재 설정에 맞춘다. 위젯도 알림도 쓰지 않으면 돌리지 않는다. */
    static void sync(Context c) {
        long interval = Settings.intervalMinutes(c) * 60000L;
        boolean needed = UsageWidget.ids(c).length > 0 || (Settings.anyAlarm(c) && Store.fetchedAt(c) > 0);
        if (interval == 0 || !needed) {
            scheduler(c).cancel(PERIODIC);
            return;
        }
        for (JobInfo j : scheduler(c).getAllPendingJobs())
            if (j.getId() == PERIODIC && j.getIntervalMillis() == interval) return;
        scheduler(c).schedule(job(c, PERIODIC).setPeriodic(interval).setPersisted(true).build());
    }

    static void runNow(Context c, long delayMs) {
        scheduler(c).schedule(job(c, NOW).setMinimumLatency(delayMs).build());
    }

    @Override public boolean onStartJob(final JobParameters params) {
        Fetcher.fetch(this, new Runnable() {
            @Override public void run() { jobFinished(params, false); }
        });
        return true;
    }

    @Override public boolean onStopJob(JobParameters params) { return false; }
}
