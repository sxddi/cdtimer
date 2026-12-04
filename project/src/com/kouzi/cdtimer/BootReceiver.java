package com.kouzi.cdtimer;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.os.Build;

/**
 * 开机/升级后恢复：墙钟重设 elapsed 基准；到点的直接响铃，未到点的重新调度闹钟并拉起计时服务。
 */
public class BootReceiver extends BroadcastReceiver {

    @Override
    public void onReceive(Context context, Intent intent) {
        try {
            String action = intent != null ? intent.getAction() : null;
            if (action == null) return;
            if (!Intent.ACTION_BOOT_COMPLETED.equals(action)
                    && !Intent.ACTION_LOCKED_BOOT_COMPLETED.equals(action)
                    && !"android.intent.action.MY_PACKAGE_REPLACED".equals(action)) {
                return;
            }
            NotifyHelper.createChannels(context);
            Timers data = new Timers(context);
            data.rebaseAfterBoot();

            boolean needService = false;
            for (Timers.T t : data.all()) {
                if (t.state != Timers.RUNNING) continue;
                if (data.isTimeUp(t)) {
                    AlarmReceiver.fire(context, t.id);
                } else {
                    NotifyHelper.scheduleAlarm(context, t.id, t.endWall);
                    needService = true;
                }
            }
            if (needService) {
                Intent svc = new Intent(context, TimerService.class);
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    context.startForegroundService(svc);
                } else {
                    context.startService(svc);
                }
            }
        } catch (Exception ignored) {}
    }
}
