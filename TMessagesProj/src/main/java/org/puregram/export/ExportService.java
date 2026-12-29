package org.puregram.export;

import static org.puregram.core.PureStrings.get;

import android.app.Notification;
import android.app.PendingIntent;
import android.app.Service;
import android.content.Context;
import android.content.Intent;
import android.content.pm.ServiceInfo;
import android.os.Build;
import android.os.IBinder;
import android.os.PowerManager;

import androidx.core.app.NotificationCompat;
import androidx.core.app.NotificationManagerCompat;
import androidx.core.app.ServiceCompat;
import androidx.core.content.ContextCompat;

import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.ApplicationLoader;
import org.telegram.messenger.FileLog;
import org.telegram.messenger.NotificationsController;
import org.telegram.tgnet.ConnectionsManager;
import org.telegram.ui.LaunchActivity;

public class ExportService extends Service {

    private static final int ID = 7430;
    private static final int TICK = 5000;
    private static ExportService instance;

    private PowerManager.WakeLock wakeLock;
    private long shownAt;
    private final Runnable tick = this::tick;

    static void start() {
        if (instance != null) {
            return;
        }
        try {
            final Context context = ApplicationLoader.applicationContext;
            ContextCompat.startForegroundService(context, new Intent(context, ExportService.class));
        } catch (Exception e) {
            FileLog.e(e);
        }
    }

    static void update() {
        final ExportService service = instance;
        if (service == null) {
            return;
        }
        if (!Exports.isBusy()) {
            service.finish();
        } else if (System.currentTimeMillis() - service.shownAt > 1000) {
            service.show();
        }
    }

    @Override
    public IBinder onBind(Intent intent) {
        return null;
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        try {
            ServiceCompat.startForeground(this, ID, notification(), Build.VERSION.SDK_INT >= 29 ? ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC : 0);
        } catch (Exception e) {
            FileLog.e(e);
            stopSelf();
            return START_NOT_STICKY;
        }
        instance = this;
        if (!Exports.isBusy()) {
            finish();
            return START_NOT_STICKY;
        }
        if (wakeLock == null) {
            wakeLock = ((PowerManager) getSystemService(POWER_SERVICE)).newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "puregram:export");
            wakeLock.setReferenceCounted(false);
        }
        AndroidUtilities.cancelRunOnUIThread(tick);
        tick();
        return START_NOT_STICKY;
    }

    private void tick() {
        final Job job = Exports.current();
        if (job == null || !job.isRunning()) {
            finish();
            return;
        }
        wakeLock.acquire(TICK * 6);
        ConnectionsManager.getInstance(job.account).resumeNetworkMaybe();
        AndroidUtilities.runOnUIThread(tick, TICK);
    }

    @Override
    public void onTimeout(int startId, int type) {
        Exports.pause();
        finish();
    }

    private void show() {
        shownAt = System.currentTimeMillis();
        try {
            NotificationManagerCompat.from(this).notify(ID, notification());
        } catch (SecurityException e) {
            FileLog.e(e);
        }
    }

    private Notification notification() {
        NotificationsController.checkOtherNotificationsChannel();
        final Job job = Exports.current();
        final NotificationCompat.Builder builder = new NotificationCompat.Builder(this, NotificationsController.OTHER_NOTIFICATIONS_CHANNEL)
            .setSmallIcon(android.R.drawable.stat_sys_download)
            .setContentTitle(get("chatExport.progress.title"))
            .setOnlyAlertOnce(true)
            .setSilent(true)
            .setOngoing(true)
            .setContentIntent(PendingIntent.getActivity(this, 0, new Intent(this, LaunchActivity.class).setAction(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER), PendingIntent.FLAG_IMMUTABLE));
        if (job != null) {
            final Journal journal = job.journal;
            builder.setContentText(get("chatExport.progress.stats", "messages", journal.messages, "files", journal.files, "size", AndroidUtilities.formatFileSize(journal.bytes)));
            builder.setProgress(Math.max(1, journal.chats.size()), journal.chat, journal.chats.size() < 2);
        }
        return builder.build();
    }

    private void finish() {
        AndroidUtilities.cancelRunOnUIThread(tick);
        instance = null;
        if (wakeLock != null && wakeLock.isHeld()) {
            wakeLock.release();
        }
        ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE);
        stopSelf();
    }

    @Override
    public void onDestroy() {
        AndroidUtilities.cancelRunOnUIThread(tick);
        if (instance == this) {
            instance = null;
        }
        if (wakeLock != null && wakeLock.isHeld()) {
            wakeLock.release();
        }
        super.onDestroy();
    }
}
