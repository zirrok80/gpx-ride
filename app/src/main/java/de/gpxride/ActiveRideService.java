package de.gpxride;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.Intent;
import android.content.pm.ServiceInfo;
import android.os.Build;
import android.os.IBinder;
import android.os.PowerManager;

/** Keeps the active ride process and its trainer connection available across app switches. */
public final class ActiveRideService extends Service {
    static final String SIMULATED = "simulated";
    private static final String CHANNEL = "active_ride";
    private PowerManager.WakeLock wakeLock;

    @Override public int onStartCommand(Intent intent, int flags, int startId) {
        var notifications = getSystemService(NotificationManager.class);
        notifications.createNotificationChannel(new NotificationChannel(
            CHANNEL, "Laufende Fahrt", NotificationManager.IMPORTANCE_LOW));

        var openRide = new Intent(this, MainActivity.class).setAction(Intent.ACTION_MAIN);
        var tap = PendingIntent.getActivity(this, 0, openRide, PendingIntent.FLAG_IMMUTABLE);
        var notification = new Notification.Builder(this, CHANNEL)
            .setSmallIcon(android.R.drawable.ic_media_play)
            .setContentTitle("GPX Ride")
            .setContentText("Fahrt läuft")
            .setContentIntent(tap)
            .setOngoing(true)
            .build();

        if (Build.VERSION.SDK_INT >= 34) {
            startForeground(1, notification, intent.getBooleanExtra(SIMULATED, false)
                ? ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE
                : ServiceInfo.FOREGROUND_SERVICE_TYPE_CONNECTED_DEVICE);
        } else {
            startForeground(1, notification);
        }

        if (wakeLock == null) {
            wakeLock = getSystemService(PowerManager.class)
                .newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "GPXRide:ActiveRide");
            wakeLock.acquire();
        }
        return START_NOT_STICKY;
    }

    @Override public IBinder onBind(Intent intent) {
        return null;
    }

    @Override public void onDestroy() {
        if (wakeLock != null) wakeLock.release();
        super.onDestroy();
    }
}
