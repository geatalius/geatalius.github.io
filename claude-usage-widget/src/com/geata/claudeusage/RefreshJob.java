package com.geata.claudeusage;

import android.app.job.JobInfo;
import android.app.job.JobParameters;
import android.app.job.JobScheduler;
import android.app.job.JobService;
import android.content.ComponentName;
import android.content.Context;

/** 백그라운드 갱신: 15분 주기 작업과 즉시 작업 */
public class RefreshJob extends JobService {
    private static final int PERIODIC = 1, NOW = 2;
    private static final long INTERVAL_MS = 15 * 60 * 1000;

    private static JobScheduler scheduler(Context c) {
        return (JobScheduler) c.getSystemService(Context.JOB_SCHEDULER_SERVICE);
    }

    private static JobInfo.Builder job(Context c, int id) {
        return new JobInfo.Builder(id, new ComponentName(c, RefreshJob.class))
                .setRequiredNetworkType(JobInfo.NETWORK_TYPE_ANY);
    }

    static void schedulePeriodic(Context c) {
        for (JobInfo j : scheduler(c).getAllPendingJobs()) if (j.getId() == PERIODIC) return;
        scheduler(c).schedule(job(c, PERIODIC).setPeriodic(INTERVAL_MS).setPersisted(true).build());
    }

    static void runNow(Context c) { scheduler(c).schedule(job(c, NOW).build()); }

    static void cancel(Context c) { scheduler(c).cancelAll(); }

    @Override public boolean onStartJob(final JobParameters params) {
        Fetcher.fetch(this, new Runnable() {
            @Override public void run() { jobFinished(params, false); }
        });
        return true;
    }

    @Override public boolean onStopJob(JobParameters params) { return false; }
}
