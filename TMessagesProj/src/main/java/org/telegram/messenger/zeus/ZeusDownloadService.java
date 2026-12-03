package org.telegram.messenger.zeus;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.Context;
import android.content.Intent;
import android.content.pm.ServiceInfo;
import android.os.Build;
import android.os.IBinder;

import androidx.annotation.Nullable;
import androidx.core.app.NotificationCompat;

import org.telegram.messenger.ApplicationLoader;
import org.telegram.messenger.DownloadController;
import org.telegram.messenger.FileLog;
import org.telegram.messenger.R;
import org.telegram.messenger.UserConfig;
import org.telegram.ui.LaunchActivity;

public class ZeusDownloadService extends Service {

    private static final String CHANNEL_ID = "zeus_download_manager";
    private static final int NOTIFICATION_ID = 9941;

    public static final String ACTION_START_OR_UPDATE = "org.telegram.messenger.zeus.DOWNLOAD_UPDATE";
    public static final String ACTION_PAUSE_ALL = "org.telegram.messenger.zeus.DOWNLOAD_PAUSE_ALL";
    public static final String ACTION_RESUME_ALL = "org.telegram.messenger.zeus.DOWNLOAD_RESUME_ALL";
    public static final String ACTION_STOP = "org.telegram.messenger.zeus.DOWNLOAD_STOP";

    public static final String EXTRA_TITLE = "title";
    public static final String EXTRA_SUBTITLE = "subtitle";
    public static final String EXTRA_PROGRESS = "progress";
    public static final String EXTRA_PAUSED = "paused";

    private static volatile boolean isRunning = false;

    public static boolean isRunning() {
        return isRunning;
    }

    public static void startOrUpdate(String title, String subtitle, int progress, boolean paused) {
        try {
            Context ctx = ApplicationLoader.applicationContext;
            if (ctx == null) {
                return;
            }
            Intent intent = new Intent(ctx, ZeusDownloadService.class);
            intent.setAction(ACTION_START_OR_UPDATE);
            intent.putExtra(EXTRA_TITLE, title);
            intent.putExtra(EXTRA_SUBTITLE, subtitle);
            intent.putExtra(EXTRA_PROGRESS, progress);
            intent.putExtra(EXTRA_PAUSED, paused);
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && !isRunning) {
                ctx.startForegroundService(intent);
            } else {
                ctx.startService(intent);
            }
        } catch (Throwable e) {
            FileLog.e(e);
        }
    }

    public static void stopService() {
        if (!isRunning) {
            return;
        }
        try {
            Context ctx = ApplicationLoader.applicationContext;
            if (ctx != null) {
                Intent intent = new Intent(ctx, ZeusDownloadService.class);
                intent.setAction(ACTION_STOP);
                ctx.startService(intent);
            }
        } catch (Throwable e) {
            FileLog.e(e);
        }
    }

    @Override
    public void onCreate() {
        super.onCreate();
        createChannel();
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        if (intent == null) {
            stopSelfSafely();
            return START_NOT_STICKY;
        }
        String action = intent.getAction();
        if (ACTION_STOP.equals(action)) {
            stopSelfSafely();
            return START_NOT_STICKY;
        }
        if (ACTION_PAUSE_ALL.equals(action)) {
            int account = UserConfig.selectedAccount;
            DownloadController.getInstance(account).pauseAllDownloads();
            return START_STICKY;
        }
        if (ACTION_RESUME_ALL.equals(action)) {
            int account = UserConfig.selectedAccount;
            DownloadController.getInstance(account).resumeAllDownloads();
            return START_STICKY;
        }

        String title = intent.getStringExtra(EXTRA_TITLE);
        String subtitle = intent.getStringExtra(EXTRA_SUBTITLE);
        int progress = intent.getIntExtra(EXTRA_PROGRESS, 0);
        boolean paused = intent.getBooleanExtra(EXTRA_PAUSED, false);

        if (title == null) {
            title = "مدیریت دانلود زئوس";
        }
        if (subtitle == null) {
            subtitle = "در حال دانلود...";
        }

        Notification notification = buildNotification(title, subtitle, progress, paused);
        if (!isRunning) {
            isRunning = true;
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                startForeground(NOTIFICATION_ID, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC);
            } else {
                startForeground(NOTIFICATION_ID, notification);
            }
        } else {
            NotificationManager nm = (NotificationManager) getSystemService(NOTIFICATION_SERVICE);
            if (nm != null) {
                nm.notify(NOTIFICATION_ID, notification);
            }
        }
        return START_STICKY;
    }

    private Notification buildNotification(String title, String subtitle, int progress, boolean paused) {
        Intent openIntent = new Intent(this, LaunchActivity.class);
        openIntent.setAction("org.telegram.messenger.zeus.OPEN_DOWNLOADS");
        openIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_SINGLE_TOP);
        PendingIntent openPending = PendingIntent.getActivity(
                this, 0, openIntent, PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE
        );

        Intent toggleIntent = new Intent(this, ZeusDownloadService.class);
        toggleIntent.setAction(paused ? ACTION_RESUME_ALL : ACTION_PAUSE_ALL);
        PendingIntent togglePending = PendingIntent.getService(
                this, 1, toggleIntent, PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE
        );

        NotificationCompat.Builder builder = new NotificationCompat.Builder(this, CHANNEL_ID)
                .setSmallIcon(R.drawable.msg_download)
                .setContentTitle(title)
                .setContentText(subtitle)
                .setContentIntent(openPending)
                .setOngoing(!paused)
                .setOnlyAlertOnce(true)
                .setPriority(NotificationCompat.PRIORITY_LOW)
                .setProgress(100, Math.max(0, Math.min(100, progress)), progress < 0)
                .addAction(
                        paused ? R.drawable.msg_play : R.drawable.msg_pause,
                        paused ? "ادامه" : "توقف",
                        togglePending
                );

        return builder.build();
    }

    private void createChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            NotificationManager nm = (NotificationManager) getSystemService(NOTIFICATION_SERVICE);
            if (nm != null && nm.getNotificationChannel(CHANNEL_ID) == null) {
                NotificationChannel channel = new NotificationChannel(
                        CHANNEL_ID,
                        "مدیریت دانلود زئوس",
                        NotificationManager.IMPORTANCE_LOW
                );
                channel.setDescription("نمایش وضعیت دانلود فایل‌ها در پس‌زمینه");
                channel.setShowBadge(false);
                nm.createNotificationChannel(channel);
            }
        }
    }

    private void stopSelfSafely() {
        isRunning = false;
        try {
            stopForeground(true);
        } catch (Throwable ignore) {
        }
        stopSelf();
    }

    @Override
    public void onDestroy() {
        isRunning = false;
        super.onDestroy();
    }

    @Nullable
    @Override
    public IBinder onBind(Intent intent) {
        return null;
    }
}
