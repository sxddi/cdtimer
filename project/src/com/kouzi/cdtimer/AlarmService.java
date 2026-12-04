package com.kouzi.cdtimer;

import android.app.Notification;
import android.app.PendingIntent;
import android.app.Service;
import android.content.Intent;
import android.media.AudioAttributes;
import android.media.MediaPlayer;
import android.media.RingtoneManager;
import android.net.Uri;
import android.os.Build;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.os.PowerManager;
import android.os.VibrationEffect;
import android.os.Vibrator;

import java.util.List;

/**
 * 响铃前台服务（多倒计时）。
 * 声音/震动/唤醒由服务保证；多个倒计时先后响铃时共用本服务（不重复播音），
 * 每 1.5s 自检：已无 RINGING 倒计时则自行停止；单次触发 150s 无人处理自动结算停止。
 *
 * v2.4 通知模型：startForeground 始终绑定【固定 ID 的汇总通知】（NotifyHelper.FGS_ALARM_ID）。
 * Android 12+ 同一 FGS 若每次 startForeground 换通知 ID，系统会取消上一条前台通知，
 * 旧版本因此在多响铃时只剩最后一条通知，前面的倒计时无法从通知栏复位。
 * 现在每个响铃另发一条独立普通通知（9000+hash），各自带复位/停止，不会被 FGS 机制吞掉。
 */
public class AlarmService extends Service {

    private MediaPlayer player;
    private Vibrator vibrator;
    private PowerManager.WakeLock wakeLock;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private String currentTid;
    private boolean playing = false;

    private final Runnable selfCheck = new Runnable() {
        @Override public void run() {
            try {
                Timers data = new Timers(AlarmService.this);
                if (!data.hasRinging()) {
                    stopRinging();
                    return;
                }
            } catch (Exception ignored) {}
            handler.postDelayed(this, 1500);
        }
    };

    private final Runnable autoStop = new Runnable() {
        @Override public void run() {
            try {
                Timers data = new Timers(AlarmService.this);
                // 先收集所有响铃 id（置 IDLE 后无法反查通知 id），逐个停止并取消独立通知
                java.util.List<String> ringingIds = new java.util.ArrayList<>();
                for (Timers.T t : data.all()) {
                    if (t.state == Timers.RINGING) ringingIds.add(t.id);
                }
                android.app.NotificationManager nm =
                        (android.app.NotificationManager) getSystemService(NOTIFICATION_SERVICE);
                for (String rid : ringingIds) {
                    data.stop(rid); // 无人处理：结算本轮回就绪
                    if (nm != null) nm.cancel(NotifyHelper.alarmNotifId(rid));
                }
                Widgets.updateAll(AlarmService.this);
            } catch (Exception ignored) {}
            stopRinging();
        }
    };

    @Override
    public void onCreate() {
        super.onCreate();
        NotifyHelper.createChannels(this);
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        NotifyHelper.createChannels(this);
        String tid = intent != null ? intent.getStringExtra(ControlReceiver.EXTRA_TID) : null;
        Timers data = new Timers(this);
        Timers.T t = tid != null ? data.get(tid) : null;
        if (t == null || t.state != Timers.RINGING) {
            // 非响铃触发（无有效 tid）：若已有铃在响则忽略，否则停止
            if (!playing) stopSelf();
            return START_NOT_STICKY;
        }
        currentTid = tid;

        try {
            // FGS 固定汇总通知（计数 = 当前全部响铃数），不随 tid 换 ID，
            // 避免 Android12+ 多次 startForeground 换 ID 时旧前台通知被系统取消。
            int n = NotifyHelper.ringingList(data).size();
            Notification notif = NotifyHelper.buildFgsSummaryNotification(this, t, Math.max(1, n));
            if (Build.VERSION.SDK_INT >= 34) {
                // Android 14+：后台（锁屏/黑屏）由闹钟触发启动 FGS 必须带类型。
                // systemExempted 是持有精确闹钟权限的定时类应用的合法类型，可后台启动并在锁屏发声。
                startForeground(NotifyHelper.FGS_ALARM_ID, notif,
                        android.content.pm.ServiceInfo.FOREGROUND_SERVICE_TYPE_SYSTEM_EXEMPTED);
            } else {
                startForeground(NotifyHelper.FGS_ALARM_ID, notif);
            }
            // 本倒计时的独立操作通知（复位/停止）：普通通知，不被 FGS 通知机制取消
            NotifyHelper.notifyRinging(this, t);
        } catch (Exception e) {
            stopSelf();
            return START_NOT_STICKY;
        }

        if (!playing) {
            acquireWakeLock();
            startSound();
            startVibration();
            playing = true;
        }

        // 弹出响铃小卡片（v2.14：屏幕中央 300dp 卡片，锁屏也弹；
        // 闹钟 FGS 具备后台启动 Activity 豁免，失败靠全屏通知兜底）
        try {
            Intent act = new Intent(this, AlarmActivity.class);
            act.putExtra(ControlReceiver.EXTRA_TID, tid);
            act.setFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP);
            startActivity(act);
        } catch (Exception ignored) {}

        handler.removeCallbacks(selfCheck);
        handler.postDelayed(selfCheck, 1500);
        handler.removeCallbacks(autoStop);
        handler.postDelayed(autoStop, 150_000L);
        return START_NOT_STICKY;
    }

    private void acquireWakeLock() {
        try {
            PowerManager pm = (PowerManager) getSystemService(POWER_SERVICE);
            if (pm != null) {
                wakeLock = pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "cdtimer:alarm");
                wakeLock.acquire(160_000L);
            }
        } catch (Exception ignored) {}
    }

    private void startSound() {
        try {
            Uri uri = RingtoneManager.getActualDefaultRingtoneUri(this, RingtoneManager.TYPE_ALARM);
            if (uri == null) uri = RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM);
            if (uri == null) uri = RingtoneManager.getDefaultUri(RingtoneManager.TYPE_RINGTONE);
            if (uri == null) uri = RingtoneManager.getDefaultUri(RingtoneManager.TYPE_NOTIFICATION);
            if (uri == null) return;
            // v2.5：不能用 MediaPlayer.create()（内部已 prepare，之后再 setAudioAttributes
            // 在多数 ROM 上不生效，播放仍按 MEDIA 路由，音量键显示"多媒体"而非"闹钟"）。
            // 正确顺序：new → setAudioAttributes(USAGE_ALARM) → setDataSource → prepare → start，
            // 这样音量键调的是闹钟/铃声音量通道。
            player = new MediaPlayer();
            player.setAudioAttributes(new AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_ALARM)
                    .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                    .build());
            player.setLooping(true);
            player.setDataSource(this, uri);
            player.prepare();
            player.start();
        } catch (Exception ignored) {}
    }

    private void startVibration() {
        try {
            vibrator = (Vibrator) getSystemService(VIBRATOR_SERVICE);
            if (vibrator != null && vibrator.hasVibrator()) {
                long[] pattern = {0, 900, 700, 900, 700};
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    vibrator.vibrate(VibrationEffect.createWaveform(pattern, 0));
                } else {
                    vibrator.vibrate(pattern, 0);
                }
            }
        } catch (Exception ignored) {}
    }

    public void stopRinging() {
        handler.removeCallbacks(selfCheck);
        handler.removeCallbacks(autoStop);
        release();
        try { stopForeground(true); } catch (Exception ignored) {}
        try { stopSelf(); } catch (Exception ignored) {}
        playing = false;
    }

    private void release() {
        try { if (player != null) { try { if (player.isPlaying()) player.stop(); } catch (Exception ignored) {} player.release(); player = null; } } catch (Exception ignored) {}
        try { if (vibrator != null) vibrator.cancel(); } catch (Exception ignored) {}
        try { if (wakeLock != null && wakeLock.isHeld()) wakeLock.release(); } catch (Exception ignored) {}
        try {
            // 清掉各响铃的独立通知（按真实 RINGING 列表逐个取消）+ FGS 汇总通知。
            // stopForeground(true) 也会移除 FGS 绑定的固定 ID 通知，这里再显式兜底。
            android.app.NotificationManager nm =
                    (android.app.NotificationManager) getSystemService(NOTIFICATION_SERVICE);
            if (nm != null) {
                Timers data = new Timers(AlarmService.this);
                for (Timers.T x : data.all()) {
                    if (x.state == Timers.RINGING) nm.cancel(NotifyHelper.alarmNotifId(x.id));
                }
                nm.cancel(NotifyHelper.FGS_ALARM_ID);
            }
        } catch (Exception ignored) {}
    }

    @Override
    public void onDestroy() {
        handler.removeCallbacks(selfCheck);
        handler.removeCallbacks(autoStop);
        release();
        super.onDestroy();
    }

    @Override
    public IBinder onBind(Intent intent) { return null; }
}
