package com.kouzi.cdtimer;

import android.app.Activity;
import android.content.Intent;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.View;
import android.view.WindowManager;
import android.widget.Button;
import android.widget.TextView;

import java.util.List;

/**
 * 响铃小卡片（v2.14）。
 * 参考系统自带闹钟的弹层思路：不再整屏铺红，只在屏幕中央弹一张 300dp 小卡，
 * 卡片上只有「复位 / 停止」两个大按钮，点完即收，不跳主界面、不留残页。
 * 多个倒计时同时响铃时，底部多一行「另有 N 个 · 全部停止」。
 * 声音/震动/唤醒由 AlarmService 承担，按钮通过广播控制，服务自检后自停。
 */
public class AlarmActivity extends Activity {

    private String tid;
    private TextView nameView, durView, moreView;
    private Button resetBtn, stopBtn;

    private final Handler handler = new Handler(Looper.getMainLooper());

    /** 600ms 自检：卡片跟随真实响铃状态（含从通知栏处理、150s 自动停止、多个先后响铃）。 */
    private final Runnable selfCheck = new Runnable() {
        @Override public void run() {
            if (!refresh()) {
                finishAndRemoveTask();
                return;
            }
            handler.postDelayed(this, 600);
        }
    };

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O_MR1) {
            setShowWhenLocked(true);
            setTurnScreenOn(true);
            try {
                android.app.KeyguardManager km = (android.app.KeyguardManager)
                        getSystemService(android.content.Context.KEYGUARD_SERVICE);
                if (km != null) km.requestDismissKeyguard(this, null);
            } catch (Exception ignored) {}
        }
        getWindow().addFlags(
                WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED |
                WindowManager.LayoutParams.FLAG_TURN_SCREEN_ON |
                WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON |
                WindowManager.LayoutParams.FLAG_DISMISS_KEYGUARD);

        setContentView(R.layout.activity_alarm);

        nameView = findViewById(R.id.alarmName);
        durView = findViewById(R.id.alarmDuration);
        moreView = findViewById(R.id.alarmMore);
        resetBtn = findViewById(R.id.btnAlarmReset);
        stopBtn = findViewById(R.id.btnStopAlarm);

        tid = getIntent() != null ? getIntent().getStringExtra(ControlReceiver.EXTRA_TID) : null;

        // 复位：结算本轮并以相同时长立即重新计时，卡片随即关闭
        resetBtn.setOnClickListener(v -> {
            sendControl(ControlReceiver.ACTION_RESET);
            finishAndRemoveTask();
        });

        // 停止：结束本轮（计入累计），关掉铃声与卡片
        stopBtn.setOnClickListener(v -> {
            sendControl(ControlReceiver.ACTION_STOP);
            finishAndRemoveTask();
        });

        // 多个倒计时同时在响：一键全部停止
        moreView.setOnClickListener(v -> {
            try {
                Intent i = new Intent(this, ControlReceiver.class);
                i.setAction(ControlReceiver.ACTION_STOP_ALL);
                sendBroadcast(i);
            } catch (Exception ignored) {}
            finishAndRemoveTask();
        });

        refresh();
    }

    /**
     * 按真实响铃列表刷新卡片内容。
     * @return false 表示已无倒计时在响铃，卡片应关闭。
     */
    private boolean refresh() {
        try {
            Timers data = new Timers(this);
            List<Timers.T> ring = NotifyHelper.ringingList(data);
            if (ring.isEmpty()) return false;

            Timers.T t = null;
            for (Timers.T x : ring) {
                if (x.id != null && x.id.equals(tid)) { t = x; break; }
            }
            if (t == null) {           // 当前这条已被处理，卡片自动切到还在响的那条
                t = ring.get(0);
                tid = t.id;
            }

            if (nameView != null) nameView.setText(t.name);
            if (durView != null) durView.setText(Timers.format(t.duration));
            if (moreView != null) {
                if (ring.size() > 1) {
                    moreView.setText("另有 " + (ring.size() - 1) + " 个倒计时在响 · 全部停止");
                    moreView.setVisibility(View.VISIBLE);
                } else {
                    moreView.setVisibility(View.GONE);
                }
            }
            return true;
        } catch (Exception e) {
            return false;
        }
    }

    /** 响铃期间再有倒计时到点（服务重复 startActivity）：卡片原地刷新，不叠窗口。 */
    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        setIntent(intent);
        String t = intent != null ? intent.getStringExtra(ControlReceiver.EXTRA_TID) : null;
        if (t != null) tid = t;
        refresh();
    }

    /** 返回键不处理：卡片必须通过「复位 / 停止」收尾，避免误按后铃声继续却看不到入口。 */
    @Override
    public void onBackPressed() {
        // no-op
    }

    @Override
    protected void onResume() {
        super.onResume();
        handler.removeCallbacks(selfCheck);
        handler.postDelayed(selfCheck, 600);
    }

    @Override
    protected void onPause() {
        super.onPause();
        handler.removeCallbacks(selfCheck);
    }

    @Override
    protected void onDestroy() {
        handler.removeCallbacks(selfCheck);
        super.onDestroy();
    }

    private void sendControl(String action) {
        try {
            Intent i = new Intent(this, ControlReceiver.class);
            i.setAction(action);
            if (tid != null) i.putExtra(ControlReceiver.EXTRA_TID, tid);
            sendBroadcast(i);
        } catch (Exception ignored) {}
    }
}
