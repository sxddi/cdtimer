package com.kouzi.cdtimer;

import android.app.Notification;
import android.app.PendingIntent;
import android.app.Service;
import android.content.Intent;
import android.os.Build;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;

import java.util.List;

/**
 * 计时前台服务（多倒计时）：每秒刷新所有活动倒计时的通知与小组件，兜底检测到点响铃。
 * START_NOT_STICKY：被杀后不重建（闹钟由 AlarmManager 独立调度，开机由 BootReceiver 恢复）。
 */
public class TimerService extends Service {

    private Handler handler;
    private Timers data;

    private final Runnable tick = new Runnable() {
        @Override public void run() {
            try {
                boolean anyActive = false;
                List<Timers.T> all = data.all();
                for (Timers.T t : all) {
                    if (t.state == Timers.RUNNING) {
                        anyActive = true;
                        if (data.isTimeUp(t)) {
                            AlarmReceiver.fire(TimerService.this, t.id);
                        } else {
                            NotifyHelper.refreshNotification(TimerService.this, data.get(t.id), data);
                        }
                    } else if (t.state == Timers.PAUSED) {
                        anyActive = true;
                        NotifyHelper.refreshNotification(TimerService.this, data.get(t.id), data);
                    } else {
                        NotifyHelper.refreshNotification(TimerService.this, data.get(t.id), data);
                    }
                }
                Widgets.updateAll(TimerService.this);
                if (!anyActive) { stopSelfSafely(); return; }
            } catch (Exception ignored) {}
            handler.postDelayed(this, 1000);
        }
    };

    @Override
    public void onCreate() {
        super.onCreate();
        data = new Timers(this);
        handler = new Handler(Looper.getMainLooper());
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        try {
            NotifyHelper.createChannels(this);
            startAsForeground();
            handler.removeCallbacks(tick);
            handler.post(tick);
        } catch (Exception e) {
            stopSelfSafely();
        }
        return START_NOT_STICKY;
    }

    private void startAsForeground() {
        try {
            Intent open = new Intent(this, MainActivity.class);
            open.setFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP);
            PendingIntent pi = PendingIntent.getActivity(this, 0, open, NotifyHelper.piFlags());

            Notification.Builder b;
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                // v2.13：FGS 占位通知走 MIN 渠道沉底，无正文（各倒计时剩余时间另有独立通知展示）
                b = new Notification.Builder(this, NotifyHelper.CH_TIMER_FGS);
            } else {
                b = new Notification.Builder(this);
            }
            b.setContentTitle("倒计时运行中")
             .setSmallIcon(android.R.drawable.ic_menu_recent_history)
             .setOngoing(true)
             .setContentIntent(pi)
             .setPriority(Notification.PRIORITY_MIN); // 老版本（<8）沉底
            Notification n = b.build();
            if (Build.VERSION.SDK_INT >= 34) {
                // Android 14+ 前台服务必须带类型；计时刷新用 specialUse
                startForeground(NotifyHelper.NOTIF_RUNNING_BASE, n,
                        android.content.pm.ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE);
            } else {
                startForeground(NotifyHelper.NOTIF_RUNNING_BASE, n);
            }
        } catch (Exception e) {
            stopSelfSafely();
        }
    }

    private void stopSelfSafely() {
        try { if (handler != null) handler.removeCallbacks(tick); } catch (Exception ignored) {}
        try { stopForeground(true); } catch (Exception ignored) {}
        try { stopSelf(); } catch (Exception ignored) {}
    }

    @Override
    public void onDestroy() {
        try { if (handler != null) handler.removeCallbacks(tick); } catch (Exception ignored) {}
        super.onDestroy();
    }

    @Override
    public IBinder onBind(Intent intent) { return null; }
}
