package io.github.richeptz.sixam;

import android.app.job.JobInfo;
import android.app.job.JobParameters;
import android.app.job.JobScheduler;
import android.app.job.JobService;
import android.content.ComponentName;
import android.content.Context;
import android.os.SystemClock;

/** รีเฟรชเบื้องหลังทุกราว 15 นาที (ถี่สุดที่ Android อนุญาต) */
public class RefreshJob extends JobService {
    private static final int ID = 1, NOW = 2;

    static void schedule(Context context) {
        JobScheduler jobs = context.getSystemService(JobScheduler.class);
        if (jobs.getPendingJob(ID) != null) return;
        jobs.schedule(new JobInfo.Builder(ID, new ComponentName(context, RefreshJob.class))
                .setPeriodic(15 * 60 * 1000L)
                .setRequiredNetworkType(JobInfo.NETWORK_TYPE_ANY)
                .build());
    }

    /** รีเฟรชทันทีครั้งเดียว */
    static void now(Context context) {
        context.getSystemService(JobScheduler.class).schedule(
                new JobInfo.Builder(NOW, new ComponentName(context, RefreshJob.class)).setExpedited(true).build());
    }

    static void cancel(Context context) {
        context.getSystemService(JobScheduler.class).cancel(ID);
    }

    @Override
    public boolean onStartJob(JobParameters params) {
        new Thread(() -> {
            try {
                // งานด่วนได้รับยกเว้นจากโหมดประหยัดแบต แต่ระบบใช้เวลาครู่หนึ่งกว่าจะเปิดเน็ตให้
                int tries = params.getJobId() == NOW ? 5 : 1;
                do {
                    if (tries > 1) SystemClock.sleep(1000);
                } while (!Repo.refresh(getApplicationContext(), () -> {}) && --tries > 0);
            } finally {
                jobFinished(params, false);
            }
        }).start();
        return true;
    }

    @Override
    public boolean onStopJob(JobParameters params) {
        return false;
    }
}
