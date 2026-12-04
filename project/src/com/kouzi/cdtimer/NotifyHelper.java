package com.kouzi.cdtimer;

import android.app.AlarmManager;
import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.os.Build;

import java.util.ArrayList;
import java.util.List;

/**
 * 通知渠道 + AlarmManager 调度（多倒计时版）。
 * 闹钟 PI：requestCode = 20000 + tidHash；每个倒计时独立闹钟。
 * 运行通知：NOTIF_RUNNING_BASE + tidHash；响铃通知：NOTIF_ALARM_BASE + tidHash。
 */
public class NotifyHelper {

    public static final String CH_TIMER = "cdtimer_running";
    /** v2.13：前台服务常驻通知专用 MIN 渠道（无正文、无提示音、沉到通知栏底部），
     *  各倒计时的剩余时间通知仍走 CH_TIMER（LOW），两者互不影响 */
    public static final String CH_TIMER_FGS = "cdtimer_fgs";
    public static final String CH_ALARM = "cdtimer_alarm";
    public static final int NOTIF_RUNNING_BASE = 10000;
    public static final int NOTIF_ALARM_BASE = 9000;
    /**
     * 响铃前台服务的固定通知 ID（v2.4）。
     * Android 12+ 同一 FGS 多次 startForeground 若换通知 ID，系统会自动取消上一条，
     * 导致多个倒计时响铃时通知栏只剩最后一条（点它的复位只处理一个，其余 RINGING 无法操作）。
     * 故 FGS 始终绑定这一条汇总通知；每个响铃另发 9000+hash 的独立操作通知（不会被吞）。
     */
    public static final int FGS_ALARM_ID = 9900;

    static int hash(String s) {
        if (s == null) return 0;
        int h = 0;
        for (int i = 0; i < s.length(); i++) h = 31 * h + s.charAt(i);
        return Math.abs(h);
    }

    public static int runningNotifId(String tid) { return NOTIF_RUNNING_BASE + hash(tid); }
    public static int alarmNotifId(String tid)   { return NOTIF_ALARM_BASE + hash(tid); }

    public static void createChannels(Context ctx) {
        try {
            NotificationManager nm = (NotificationManager) ctx.getSystemService(Context.NOTIFICATION_SERVICE);
            if (nm == null) return;
            NotificationChannel timer = new NotificationChannel(
                    CH_TIMER, "倒计时进行中", NotificationManager.IMPORTANCE_LOW);
            timer.setShowBadge(false);
            timer.setSound(null, null);
            timer.enableVibration(false);
            nm.createNotificationChannel(timer);

            // v2.13：FGS 常驻占位通知，MIN 级静默沉底，用户不再看到多余的操作引导正文
            NotificationChannel fgs = new NotificationChannel(
                    CH_TIMER_FGS, "后台运行提示", NotificationManager.IMPORTANCE_MIN);
            fgs.setShowBadge(false);
            fgs.setSound(null, null);
            fgs.enableVibration(false);
            nm.createNotificationChannel(fgs);

            NotificationChannel alarm = new NotificationChannel(
                    CH_ALARM, "倒计时响铃", NotificationManager.IMPORTANCE_HIGH);
            alarm.setDescription("倒计时结束时的响铃提醒");
            alarm.setSound(null, null);
            alarm.enableVibration(false);
            alarm.setBypassDnd(true);
            nm.createNotificationChannel(alarm);
        } catch (Exception ignored) {}
    }

    static int piFlags() {
        int f = PendingIntent.FLAG_UPDATE_CURRENT;
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) f |= PendingIntent.FLAG_IMMUTABLE;
        return f;
    }

    /** 设置某倒计时的到点闹钟（墙钟触发，setAlarmClock 闹钟级）。 */
    public static void scheduleAlarm(Context ctx, String tid, long triggerAtWall) {
        AlarmManager am = (AlarmManager) ctx.getSystemService(Context.ALARM_SERVICE);
        if (am == null) return;
        try {
            long t = triggerAtWall;
            if (t < System.currentTimeMillis() + 50L) t = System.currentTimeMillis() + 50L;
            Intent show = new Intent(ctx, AlarmActivity.class);
            show.putExtra("tid", tid);
            show.setFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP);
            PendingIntent showPi = PendingIntent.getActivity(
                    ctx, 30000 + hash(tid), show, piFlags());
            am.setAlarmClock(new AlarmManager.AlarmClockInfo(t, showPi), alarmPending(ctx, tid, true));
        } catch (Exception e) {
            try {
                am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerAtWall,
                        alarmPending(ctx, tid, true));
            } catch (Exception ignored) {}
        }
    }

    public static void cancelAlarm(Context ctx, String tid) {
        try {
            AlarmManager am = (AlarmManager) ctx.getSystemService(Context.ALARM_SERVICE);
            if (am != null) am.cancel(alarmPending(ctx, tid, false));
        } catch (Exception ignored) {}
    }

    private static PendingIntent alarmPending(Context ctx, String tid, boolean create) {
        Intent i = new Intent(ctx, AlarmReceiver.class);
        i.setAction("com.kouzi.cdtimer.FIRE");
        i.putExtra("tid", tid);
        int flags = create ? piFlags() : (piFlags() | PendingIntent.FLAG_NO_CREATE);
        return PendingIntent.getBroadcast(ctx, 20000 + hash(tid), i, flags);
    }

    /** 刷新/取消某倒计时的运行通知。 */
    public static void refreshNotification(Context ctx, Timers.T t, Timers data) {
        try {
            NotificationManager nm = (NotificationManager) ctx.getSystemService(Context.NOTIFICATION_SERVICE);
            if (nm == null) return;
            int id = runningNotifId(t.id);
            if (t.state != Timers.RUNNING && t.state != Timers.PAUSED) {
                nm.cancel(id);
                return;
            }
            Intent open = new Intent(ctx, MainActivity.class);
            open.setFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP);
            PendingIntent pi = PendingIntent.getActivity(ctx, 0, open, piFlags());

            Notification.Builder b;
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                b = new Notification.Builder(ctx, CH_TIMER);
            } else {
                b = new Notification.Builder(ctx);
            }
            b.setContentTitle(t.name + (t.state == Timers.PAUSED ? "（已暂停）" : " 进行中"))
             .setContentText("剩余 " + Timers.format(data.remaining(t)))
             .setSmallIcon(android.R.drawable.ic_menu_recent_history)
             .setOngoing(true)
             .setOnlyAlertOnce(true)
             .setContentIntent(pi);
            nm.notify(id, b.build());
        } catch (Exception ignored) {}
    }

    public static void cancelRunningNotification(Context ctx, String tid) {
        try {
            NotificationManager nm = (NotificationManager) ctx.getSystemService(Context.NOTIFICATION_SERVICE);
            if (nm != null) nm.cancel(runningNotifId(tid));
        } catch (Exception ignored) {}
    }

    /** 立即取消某倒计时的响铃通知（9000 段）；复位/停止时同步清掉，不等服务自检。 */
    public static void cancelAlarmNotification(Context ctx, String tid) {
        try {
            NotificationManager nm = (NotificationManager) ctx.getSystemService(Context.NOTIFICATION_SERVICE);
            if (nm != null) nm.cancel(alarmNotifId(tid));
        } catch (Exception ignored) {}
    }

    // ---------------- 响铃服务通知（v2.4：汇总 FGS 通知 + 每响铃独立操作通知） ----------------

    private static Notification.Builder alarmBuilder(Context ctx) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            return new Notification.Builder(ctx, CH_ALARM);
        }
        return new Notification.Builder(ctx);
    }

    /** 当前所有响铃中的倒计时。 */
    public static List<Timers.T> ringingList(Timers data) {
        List<Timers.T> r = new ArrayList<>();
        for (Timers.T t : data.all()) if (t.state == Timers.RINGING) r.add(t);
        return r;
    }

    /**
     * FGS 固定汇总通知：标题显示响铃数量，提供「全部停止」一键收尾。
     * 由 AlarmService.startForeground(FGS_ALARM_ID, ...) 绑定；仍有响铃时也可用 NotificationManager 刷新。
     */
    public static Notification buildFgsSummaryNotification(Context ctx, Timers.T representative, int ringingCount) {
        // 点击汇总通知 → 打开其中一个响铃的全屏页（无有效 tid 时开主界面兜底）
        PendingIntent openPi;
        if (representative != null) {
            Intent act = new Intent(ctx, AlarmActivity.class);
            act.putExtra(ControlReceiver.EXTRA_TID, representative.id);
            act.setFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP);
            openPi = PendingIntent.getActivity(ctx, 70000, act, piFlags());
        } else {
            Intent open = new Intent(ctx, MainActivity.class);
            open.setFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_SINGLE_TOP);
            openPi = PendingIntent.getActivity(ctx, 70001, open, piFlags());
        }
        Intent stopAll = new Intent(ctx, ControlReceiver.class);
        stopAll.setAction(ControlReceiver.ACTION_STOP_ALL);
        PendingIntent stopAllPi = PendingIntent.getBroadcast(ctx, 70002, stopAll, piFlags());

        String title = ringingCount > 1
                ? "⏰ " + ringingCount + " 个倒计时结束"
                : "⏰ 时间到：" + (representative != null ? representative.name : "倒计时");
        Notification.Builder b = alarmBuilder(ctx)
                .setContentTitle(title)
                .setContentText("点击查看，可在下方通知逐个复位，或一键全部停止")
                .setSmallIcon(android.R.drawable.ic_lock_idle_alarm)
                .setColor(0xFF6750A4)
                .setContentIntent(openPi)
                .setOngoing(true)
                .setAutoCancel(false)
                .setCategory(Notification.CATEGORY_ALARM)
                .setPriority(Notification.PRIORITY_MAX)
                .addAction(new Notification.Action.Builder(null, "全部停止", stopAllPi).build());
        // v2.5：全屏意图必须挂在 FGS 前台通知上（与 v2.3 已验证的锁屏路径一致）。
        // v2.4 误把它挪到独立普通通知，realme/ColorOS 黑屏 Doze 下不再按闹钟放行，导致锁屏不响。
        if (representative != null) b.setFullScreenIntent(openPi, true);
        return b.build();
    }

    /**
     * 发送某一个响铃倒计时的独立操作通知（普通通知，非 FGS 通知，不会被 FGS 换绑通知机制取消）。
     * 多响铃时每个 tid 一条，各自带复位/停止，用户可逐个处理。
     */
    public static void notifyRinging(Context ctx, Timers.T t) {
        try {
            NotificationManager nm = (NotificationManager) ctx.getSystemService(Context.NOTIFICATION_SERVICE);
            if (nm == null) return;

            Intent act = new Intent(ctx, AlarmActivity.class);
            act.putExtra(ControlReceiver.EXTRA_TID, t.id);
            act.setFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP);
            PendingIntent fullPi = PendingIntent.getActivity(ctx, 40000 + hash(t.id), act, piFlags());

            Intent reset = new Intent(ctx, ControlReceiver.class);
            reset.setAction(ControlReceiver.ACTION_RESET);
            reset.putExtra(ControlReceiver.EXTRA_TID, t.id);
            PendingIntent resetPi = PendingIntent.getBroadcast(ctx, 50000 + hash(t.id), reset, piFlags());

            Intent stop = new Intent(ctx, ControlReceiver.class);
            stop.setAction(ControlReceiver.ACTION_STOP);
            stop.putExtra(ControlReceiver.EXTRA_TID, t.id);
            PendingIntent stopPi = PendingIntent.getBroadcast(ctx, 60000 + hash(t.id), stop, piFlags());

            // 独立操作通知：仅点击打开响铃页 + 复位/停止；全屏意图只挂在 FGS 汇总通知上，避免双全屏
            // v2.8：复位 action 突显（带旋转图标+置首+主题紫着色+Android13 contextual 标记，部分 ROM 内联高亮）
            Notification.Action.Builder resetAb = new Notification.Action.Builder(
                    android.R.drawable.ic_menu_rotate, "复位（重新计时）", resetPi);
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) resetAb.setContextual(true);
            Notification.Action.Builder stopAb = new Notification.Action.Builder(
                    null, "停止", stopPi)
                    .setSemanticAction(Notification.Action.SEMANTIC_ACTION_DELETE);

            Notification n = alarmBuilder(ctx)
                    .setContentTitle("⏰ 时间到：" + t.name)
                    .setContentText("点「复位」立即重新计时")
                    .setSmallIcon(android.R.drawable.ic_lock_idle_alarm)
                    .setColor(0xFF6750A4)
                    .setContentIntent(fullPi)
                    .setOngoing(true)
                    .setAutoCancel(false)
                    .setOnlyAlertOnce(true)
                    .setCategory(Notification.CATEGORY_ALARM)
                    .setPriority(Notification.PRIORITY_MAX)
                    .addAction(resetAb.build())
                    .addAction(stopAb.build())
                    .build();
            nm.notify(alarmNotifId(t.id), n);
        } catch (Exception ignored) {}
    }

    /** 刷新 FGS 汇总通知（处理掉一个响铃后，剩余数量更新）。 */
    public static void refreshFgsSummary(Context ctx) {
        try {
            NotificationManager nm = (NotificationManager) ctx.getSystemService(Context.NOTIFICATION_SERVICE);
            if (nm == null) return;
            Timers data = new Timers(ctx);
            List<Timers.T> r = ringingList(data);
            if (r.isEmpty()) { nm.cancel(FGS_ALARM_ID); return; }
            nm.notify(FGS_ALARM_ID, buildFgsSummaryNotification(ctx, r.get(0), r.size()));
        } catch (Exception ignored) {}
    }

    /** 取消 FGS 汇总通知（服务停止收尾时）。 */
    public static void cancelFgsSummary(Context ctx) {
        try {
            NotificationManager nm = (NotificationManager) ctx.getSystemService(Context.NOTIFICATION_SERVICE);
            if (nm != null) nm.cancel(FGS_ALARM_ID);
        } catch (Exception ignored) {}
    }
}
