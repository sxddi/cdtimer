package com.kouzi.cdtimer;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.os.Build;

/** 小组件 / 主界面 / 通知栏 / 响铃页 的操作入口：开始·暂停、复位、结束（均带 tid）。 */
public class ControlReceiver extends BroadcastReceiver {

    public static final String ACTION_TOGGLE = "com.kouzi.cdtimer.TOGGLE";
    public static final String ACTION_RESET  = "com.kouzi.cdtimer.RESET";
    public static final String ACTION_STOP   = "com.kouzi.cdtimer.STOP";
    /** 响铃汇总通知「全部停止」：无 tid，结束并结算所有响铃中的倒计时。 */
    public static final String ACTION_STOP_ALL = "com.kouzi.cdtimer.STOP_ALL";
    public static final String EXTRA_TID = "tid";

    @Override
    public void onReceive(Context context, Intent intent) {
        try {
            if (intent == null) return;
            String action = intent.getAction();
            if (action == null) return;
            // 透明度调节：无 tid，点击小组件「透明」按钮触发
            if (Widgets.ACTION_OPACITY.equals(action)) {
                Widgets.adjustOpacity(context);
                return;
            }
            // 全部停止：无 tid
            if (ACTION_STOP_ALL.equals(action)) {
                stopAllRinging(context);
                return;
            }
            String tid = intent.getStringExtra(EXTRA_TID);
            if (tid == null) return;
            handle(context, action, tid);
        } catch (Exception ignored) {}
    }

    /** 汇总通知一键全部停止：所有响铃倒计时结算回就绪，取消其通知并停止响铃服务。 */
    private static void stopAllRinging(Context ctx) {
        try {
            NotifyHelper.createChannels(ctx);
            Timers data = new Timers(ctx);
            java.util.List<Timers.T> ringing = NotifyHelper.ringingList(data);
            for (Timers.T t : ringing) {
                NotifyHelper.cancelAlarm(ctx, t.id);
                data.finish(t.id); // 用户「全部停止」：结算入总累计后本段清零
                NotifyHelper.cancelRunningNotification(ctx, t.id);
                NotifyHelper.cancelAlarmNotification(ctx, t.id);
            }
            NotifyHelper.cancelFgsSummary(ctx);
            try { ctx.stopService(new Intent(ctx, AlarmService.class)); } catch (Exception ignored) {}
            Widgets.updateAll(ctx);
            if (!new Timers(ctx).hasActive()) stopTimerService(ctx);
        } catch (Exception ignored) {}
    }

    public static void handle(Context ctx, String action, String tid) {
        try {
            NotifyHelper.createChannels(ctx);
            Timers data = new Timers(ctx);
            Timers.T t = data.get(tid);
            if (t == null) { syncAll(ctx); return; }

            switch (action) {
                case ACTION_TOGGLE: {
                    if (t.state == Timers.RUNNING) {
                        data.pause(tid);
                        NotifyHelper.cancelAlarm(ctx, tid);
                    } else if (t.state == Timers.PAUSED) {
                        data.resume(tid);
                        Timers.T nt = data.get(tid);
                        NotifyHelper.scheduleAlarm(ctx, tid, nt.endWall);
                    } else if (t.state == Timers.RINGING) {
                        // 响铃中按"停止响铃" = 结束并清零本段计数（总累计不减）
                        finishRinging(ctx, data, tid);
                        return;
                    } else {
                        data.start(tid);
                        Timers.T nt = data.get(tid);
                        NotifyHelper.scheduleAlarm(ctx, tid, nt.endWall);
                    }
                    syncAll(ctx);
                    ensureTimerService(ctx);
                    break;
                }
                case ACTION_RESET: {
                    NotifyHelper.cancelAlarm(ctx, tid);
                    data.reset(tid); // 响铃中复位结算本轮，运行/暂停中复位放弃本轮
                    NotifyHelper.cancelRunningNotification(ctx, tid);
                    settleAlarmService(ctx, tid); // 响铃中复位：立即停铃清通知（不等 1.5s 自检）
                    // 复位后立即以相同设定重新开始（最常用：重置并重启）
                    Timers.T nt = data.get(tid);
                    if (nt != null && nt.duration > 0) {
                        data.start(tid);
                        Timers.T rt = data.get(tid);
                        NotifyHelper.scheduleAlarm(ctx, tid, rt.endWall);
                    }
                    syncAll(ctx);
                    ensureTimerService(ctx);
                    break;
                }
                case ACTION_STOP: {
                    NotifyHelper.cancelAlarm(ctx, tid);
                    data.finish(tid); // 用户主动结束：结算入总累计 + 本段计数清零
                    NotifyHelper.cancelRunningNotification(ctx, tid);
                    settleAlarmService(ctx, tid); // 响铃中结束：立即停铃清通知
                    syncAll(ctx);
                    if (!data.hasActive()) stopTimerService(ctx);
                    break;
                }
                default:
                    break;
            }
        } catch (Exception ignored) {}
    }

    /** 主界面"开始"用：以指定时长创建并开始一个新倒计时。返回新倒计时 id。 */
    public static String createAndStart(Context ctx, String name, long durationMs) {
        try {
            NotifyHelper.createChannels(ctx);
            Timers data = new Timers(ctx);
            Timers.T t = data.create(name, durationMs);
            data.start(t.id);
            Timers.T nt = data.get(t.id);
            NotifyHelper.scheduleAlarm(ctx, t.id, nt.endWall);
            syncAll(ctx);
            ensureTimerService(ctx);
            return t.id;
        } catch (Exception e) { return null; }
    }

    private static void finishRinging(Context ctx, Timers data, String tid) {
        data.finish(tid); // 用户主动停止响铃 = 结算入总累计 + 本段清零
        NotifyHelper.cancelRunningNotification(ctx, tid);
        settleAlarmService(ctx, tid); // 立即停铃清通知（不等 1.5s 自检）
        syncAll(ctx);
        if (!new Timers(ctx).hasActive()) stopTimerService(ctx);
    }

    /**
     * 响铃被复位/停止/启停处理后立即收尾：
     * 先取消本倒计时的独立响铃通知；若已无其它响铃中的倒计时，立即停止响铃前台服务
     * （服务 onDestroy 会停止铃声/震动、释放唤醒锁并清掉通知）；
     * 若还有别的响铃，则刷新 FGS 汇总通知上的数量（v2.4）。
     * 不再依赖服务端 1.5s 自检，避免「点了复位铃声还在响、通知还在」。
     */
    private static void settleAlarmService(Context ctx, String tid) {
        try {
            NotifyHelper.cancelAlarmNotification(ctx, tid);
            if (!new Timers(ctx).hasRinging()) {
                ctx.stopService(new Intent(ctx, AlarmService.class));
            } else {
                NotifyHelper.refreshFgsSummary(ctx);
            }
        } catch (Exception ignored) {}
    }

    private static void stopTimerService(Context ctx) {
        try { ctx.stopService(new Intent(ctx, TimerService.class)); } catch (Exception ignored) {}
    }

    private static void ensureTimerService(Context ctx) {
        try {
            Intent svc = new Intent(ctx, TimerService.class);
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) ctx.startForegroundService(svc);
            else ctx.startService(svc);
        } catch (Exception ignored) {}
    }

    private static void syncAll(Context ctx) {
        try { Widgets.updateAll(ctx); } catch (Exception ignored) {}
    }
}
