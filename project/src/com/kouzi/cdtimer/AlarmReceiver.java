package com.kouzi.cdtimer;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.os.Build;

/**
 * AlarmManager 到点触发（幂等，带 tid）。
 * 启动 AlarmService 响铃前台服务——闹钟触发属 Android 12+ 后台启 FGS 豁免场景。
 */
public class AlarmReceiver extends BroadcastReceiver {

    @Override
    public void onReceive(Context context, Intent intent) {
        String tid = intent != null ? intent.getStringExtra(ControlReceiver.EXTRA_TID) : null;
        fire(context.getApplicationContext(), tid);
    }

    public static void fire(Context ctx, String tid) {
        try {
            NotifyHelper.createChannels(ctx);
            Timers data = new Timers(ctx);
            if (tid == null) return;
            Timers.T t = data.get(tid);
            if (t == null) return;
            if (t.state != Timers.RUNNING || !data.isTimeUp(t)) return; // 幂等

            data.markRinging(tid);
            NotifyHelper.cancelAlarm(ctx, tid);
            Widgets.updateAll(ctx);

            Intent svc = new Intent(ctx, AlarmService.class);
            svc.putExtra(ControlReceiver.EXTRA_TID, tid);
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                ctx.startForegroundService(svc);
            } else {
                ctx.startService(svc);
            }
        } catch (Exception ignored) {}
    }
}
