package com.kouzi.cdtimer;

import android.Manifest;
import android.app.Activity;
import android.app.AlertDialog;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.graphics.Color;
import android.graphics.Typeface;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.PowerManager;
import android.provider.Settings;
import android.text.InputType;
import android.view.Gravity;
import android.view.View;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import java.util.List;

public class MainActivity extends Activity {

    private Timers data;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private LinearLayout listContainer;
    private TextView tvTotalLoops, tvEmpty;

    private final Runnable ticker = new Runnable() {
        @Override public void run() {
            renderCards();
            handler.postDelayed(this, 500);
        }
    };

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        try {
            NotifyHelper.createChannels(this);
            data = new Timers(this);
            data.clearStaleRinging(); // 崩溃残留响铃态回就绪
            buildUi();
            requestNotificationPermission();
            maybeShowBatteryGuide();
        } catch (Exception e) {
            Toast.makeText(this, "初始化失败：" + e.getMessage(), Toast.LENGTH_LONG).show();
        }
    }

    private void buildUi() {
        int pad = dp(16);
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(Color.parseColor("#F7F4FC"));

        // 顶部标题栏
        LinearLayout bar = new LinearLayout(this);
        bar.setOrientation(LinearLayout.VERTICAL);
        bar.setBackgroundColor(Color.parseColor("#6750A4"));
        bar.setPadding(dp(20), dp(20), dp(20), dp(16));
        LinearLayout barRow = new LinearLayout(this);
        barRow.setOrientation(LinearLayout.HORIZONTAL);
        barRow.setGravity(Gravity.CENTER_VERTICAL);
        TextView title = new TextView(this);
        title.setText("倒计时");
        title.setTextColor(Color.WHITE);
        title.setTextSize(22);
        title.setTypeface(null, Typeface.BOLD);
        LinearLayout.LayoutParams tLp = new LinearLayout.LayoutParams(0,
                LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
        barRow.addView(title, tLp);

        // v2.15 关于入口：顶栏 ⓘ 图标，点击进入关于说明页
        TextView about = new TextView(this);
        about.setText("\u24D8");
        about.setTextColor(Color.parseColor("#E8DEF8"));
        about.setTextSize(22);
        about.setGravity(Gravity.CENTER);
        about.setPadding(dp(10), dp(6), dp(10), dp(6));
        about.setOnClickListener(v ->
                startActivity(new Intent(MainActivity.this, AboutActivity.class)));
        LinearLayout.LayoutParams abLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT);
        abLp.rightMargin = dp(6);
        barRow.addView(about, abLp);

        Button add = new Button(this);
        add.setText("＋ 新建");
        add.setTextColor(Color.parseColor("#4F378B"));
        add.setTextSize(14);
        add.setTypeface(null, Typeface.BOLD);
        add.setBackgroundColor(Color.parseColor("#EADDFF"));
        add.setPadding(dp(14), dp(6), dp(14), dp(6));
        add.setOnClickListener(v -> showCreateDialog());
        barRow.addView(add);
        bar.addView(barRow);

        tvTotalLoops = new TextView(this);
        tvTotalLoops.setTextColor(Color.parseColor("#E8DEF8"));
        tvTotalLoops.setTextSize(13);

        // v2.8 汇总行：左侧总累计文案（weight1），右侧醒目的「清零」白底紫字胶囊按钮
        LinearLayout totalRow = new LinearLayout(this);
        totalRow.setOrientation(LinearLayout.HORIZONTAL);
        totalRow.setGravity(Gravity.CENTER_VERTICAL);
        totalRow.setPadding(0, dp(8), 0, dp(2));
        totalRow.addView(tvTotalLoops, new LinearLayout.LayoutParams(0,
                LinearLayout.LayoutParams.WRAP_CONTENT, 1f));

        Button btnClearGrand = new Button(this);
        btnClearGrand.setText("⟲ 总累计清零");
        btnClearGrand.setTextColor(Color.parseColor("#4F378B"));
        btnClearGrand.setTextSize(12);
        btnClearGrand.setTypeface(null, Typeface.BOLD);
        btnClearGrand.setAllCaps(false);
        btnClearGrand.setStateListAnimator(null);
        btnClearGrand.setBackgroundColor(Color.parseColor("#FFFFFF"));
        btnClearGrand.setMinHeight(0);
        btnClearGrand.setMinimumHeight(0);
        btnClearGrand.setPadding(dp(12), dp(4), dp(12), dp(4));
        btnClearGrand.setOnClickListener(v -> confirmClearGrand());
        totalRow.addView(btnClearGrand);
        bar.addView(totalRow);
        root.addView(bar);

        // 列表
        ScrollView sv = new ScrollView(this);
        listContainer = new LinearLayout(this);
        listContainer.setOrientation(LinearLayout.VERTICAL);
        listContainer.setPadding(pad, pad, pad, pad);
        sv.addView(listContainer);
        root.addView(sv, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f));

        tvEmpty = new TextView(this);
        tvEmpty.setText("还没有倒计时，点右上角「＋ 新建」添加一个吧～");
        tvEmpty.setTextSize(15);
        tvEmpty.setTextColor(Color.parseColor("#6B6B6B"));
        tvEmpty.setGravity(Gravity.CENTER);
        tvEmpty.setPadding(0, dp(60), 0, 0);
        listContainer.addView(tvEmpty);

        setContentView(root);
    }

    private void renderCards() {
        if (data == null || listContainer == null) return;
        listContainer.removeAllViews();
        List<Timers.T> all = data.all();

        tvTotalLoops.setText("总累计 " + data.totalLoops() + " 轮 · 共 " + all.size() + " 个倒计时");

        if (all.isEmpty()) {
            listContainer.addView(tvEmpty);
            return;
        }
        for (Timers.T t : all) {
            listContainer.addView(buildCard(t));
        }
    }

    private View buildCard(final Timers.T t) {
        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setBackgroundColor(Color.WHITE);
        card.setPadding(dp(16), dp(14), dp(16), dp(14));
        LinearLayout.LayoutParams cLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        cLp.bottomMargin = dp(14);
        card.setLayoutParams(cLp);
        card.setElevation(dp(2));

        // 第一行：名称 + 状态
        LinearLayout row1 = new LinearLayout(this);
        row1.setOrientation(LinearLayout.HORIZONTAL);
        row1.setGravity(Gravity.CENTER_VERTICAL);
        TextView name = new TextView(this);
        name.setText(t.name);
        name.setTextSize(17);
        name.setTypeface(null, Typeface.BOLD);
        name.setTextColor(Color.parseColor("#4F378B"));
        row1.addView(name, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));

        TextView status = new TextView(this);
        status.setTextSize(13);
        final String stText;
        switch (t.state) {
            case Timers.RUNNING: stText = "● 运行中 · 已完成 " + t.loops + " 轮"; status.setTextColor(Color.parseColor("#6750A4")); break;
            case Timers.PAUSED:  stText = "❚❚ 已暂停 · 已完成 " + t.loops + " 轮"; status.setTextColor(Color.parseColor("#6B6B6B")); break;
            case Timers.RINGING: stText = "⏰ 时间到 · 已完成 " + (t.loops + 1) + " 轮"; status.setTextColor(Color.parseColor("#D7263D")); break;
            default: stText = "就绪 · 已完成 " + t.loops + " 轮"; status.setTextColor(Color.parseColor("#6B6B6B"));
        }
        status.setText(stText);
        row1.addView(status);
        card.addView(row1);

        // 大字时间
        TextView big = new TextView(this);
        big.setTextSize(40);
        big.setTypeface(Typeface.MONOSPACE, Typeface.BOLD);
        big.setGravity(Gravity.CENTER);
        big.setPadding(0, dp(8), 0, dp(4));
        big.setTextColor(t.state == Timers.RINGING ? Color.parseColor("#D7263D") : Color.parseColor("#1C1B1F"));
        String time;
        if (t.state == Timers.RUNNING || t.state == Timers.PAUSED) time = Timers.format(data.remaining(t));
        else if (t.state == Timers.RINGING) time = "00:00";
        else time = Timers.format(t.duration);
        big.setText(time);
        card.addView(big);

        TextView dur = new TextView(this);
        dur.setText("设定 " + Timers.fmtDuration(t.duration));
        dur.setTextSize(12);
        dur.setTextColor(Color.parseColor("#6B6B6B"));
        dur.setGravity(Gravity.CENTER);
        dur.setPadding(0, 0, 0, dp(10));
        card.addView(dur);

        // 复位键：全宽突出
        Button reset = makeButton("复  位", "#6750A4", "#FFFFFF", 16);
        reset.setOnClickListener(v -> {
            ControlReceiver.handle(this, ControlReceiver.ACTION_RESET, t.id);
            renderCards();
        });
        card.addView(reset, btnLp(true, 0, 0));

        // 开始/暂停 + 结束
        LinearLayout row3 = new LinearLayout(this);
        row3.setOrientation(LinearLayout.HORIZONTAL);
        row3.setPadding(0, dp(10), 0, 0);
        String toggleLabel;
        switch (t.state) {
            case Timers.RUNNING: toggleLabel = "暂停"; break;
            case Timers.PAUSED: toggleLabel = "继续"; break;
            case Timers.RINGING: toggleLabel = "停止响铃"; break;
            default: toggleLabel = "开始";
        }
        Button toggle = makeButton(toggleLabel, "#EADDFF", "#4F378B", 15);
        toggle.setOnClickListener(v -> {
            String action = t.state == Timers.RINGING ? ControlReceiver.ACTION_STOP : ControlReceiver.ACTION_TOGGLE;
            ControlReceiver.handle(this, action, t.id);
            renderCards();
        });
        row3.addView(toggle, btnLp(false, 0, dp(7)));

        Button stop = makeButton("结束", "#D7263D", "#FFFFFF", 15);
        stop.setOnClickListener(v -> {
            ControlReceiver.handle(this, ControlReceiver.ACTION_STOP, t.id);
            renderCards();
        });
        row3.addView(stop, btnLp(false, dp(7), 0));
        card.addView(row3);

        // 编辑（改名/改时长）与删除
        LinearLayout row4 = new LinearLayout(this);
        row4.setOrientation(LinearLayout.HORIZONTAL);
        row4.setPadding(0, dp(8), 0, 0);
        TextView edit = makeLink("✎ 改名 / 改时长");
        edit.setOnClickListener(v -> showEditDialog(t.id));
        row4.addView(edit, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
        TextView del = makeLink("🗑 删除");
        del.setTextColor(Color.parseColor("#D7263D"));
        del.setOnClickListener(v -> confirmDelete(t.id, t.name));
        row4.addView(del);
        card.addView(row4);

        return card;
    }

    private Button makeButton(String text, String bg, String fg, int sp) {
        Button b = new Button(this);
        b.setText(text);
        b.setTextSize(sp);
        b.setTypeface(null, Typeface.BOLD);
        b.setTextColor(Color.parseColor(fg));
        b.setBackgroundColor(Color.parseColor(bg));
        b.setAllCaps(false);
        b.setStateListAnimator(null);
        return b;
    }

    private TextView makeLink(String text) {
        TextView tv = new TextView(this);
        tv.setText(text);
        tv.setTextSize(13);
        tv.setTextColor(Color.parseColor("#6750A4"));
        tv.setPadding(dp(6), dp(8), dp(6), dp(8));
        return tv;
    }

    private LinearLayout.LayoutParams btnLp(boolean full, int l, int r) {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                full ? LinearLayout.LayoutParams.MATCH_PARENT : 0,
                dp(full ? 52 : 48),
                full ? 0 : 1f);
        lp.leftMargin = l; lp.rightMargin = r; lp.topMargin = dp(4);
        return lp;
    }

    // ---------------- 对话框 ----------------

    private void showCreateDialog() {
        LinearLayout box = dialogBox();
        final EditText name = input("名称（如：泡面、开会）", false);
        final EditText h = input("时", true);
        final EditText m = input("分", true);
        final EditText s = input("秒", true);
        h.setText("0"); m.setText("5"); s.setText("0");
        box.addView(name);
        box.addView(hmsRow(h, m, s));
        new AlertDialog.Builder(this)
                .setTitle("新建倒计时")
                .setView(box)
                .setPositiveButton("创建并开始", (d, w) -> {
                    long ms = hms(h, m, s);
                    if (ms <= 0) { Toast.makeText(this, "请设置时长", Toast.LENGTH_SHORT).show(); return; }
                    String nm = name.getText().toString().trim();
                    if (nm.isEmpty()) nm = "倒计时 " + (data.all().size() + 1);
                    ControlReceiver.createAndStart(this, nm, ms);
                    renderCards();
                })
                .setNegativeButton("取消", null)
                .show();
    }

    private void showEditDialog(final String tid) {
        final Timers.T t = data.get(tid);
        if (t == null) return;
        LinearLayout box = dialogBox();
        final EditText name = input("名称", false);
        name.setText(t.name);
        final EditText h = input("时", true);
        final EditText m = input("分", true);
        final EditText s = input("秒", true);
        long sec = t.duration / 1000;
        h.setText(String.valueOf(sec / 3600));
        m.setText(String.valueOf((sec % 3600) / 60));
        s.setText(String.valueOf(sec % 60));
        box.addView(name);
        box.addView(hmsRow(h, m, s));
        boolean running = t.state == Timers.RUNNING || t.state == Timers.PAUSED;
        new AlertDialog.Builder(this)
                .setTitle("编辑倒计时" + (running ? "\n（运行中不可改时长，可改名）" : ""))
                .setView(box)
                .setPositiveButton("保存", (d, w) -> {
                    data.rename(tid, name.getText().toString());
                    if (!running) {
                        long ms = hms(h, m, s);
                        if (ms > 0) data.setDuration(tid, ms);
                    }
                    Widgets.updateAll(this);
                    renderCards();
                })
                .setNegativeButton("取消", null)
                .show();
    }

    /** v2.7：顶部「清零」— 总累计归零，同时清空各倒计时的本段计数（删除倒计时不会减少总累计）。 */
    private void confirmClearGrand() {
        new AlertDialog.Builder(this)
                .setTitle("总累计清零")
                .setMessage("将把主程序总累计和所有倒计时的本段计数都清零（不影响正在运行的倒计时）。确定吗？")
                .setPositiveButton("清零", (d, w) -> {
                    data.resetGrand();
                    Widgets.updateAll(this);
                    renderCards();
                    Toast.makeText(this, "总累计已清零", Toast.LENGTH_SHORT).show();
                })
                .setNegativeButton("取消", null)
                .show();
    }

    private void confirmDelete(final String tid, String name) {
        new AlertDialog.Builder(this)
                .setTitle("删除倒计时")
                .setMessage("确定删除「" + name + "」吗？")
                .setPositiveButton("删除", (d, w) -> {
                    NotifyHelper.cancelAlarm(this, tid);
                    NotifyHelper.cancelRunningNotification(this, tid);
                    data.delete(tid);
                    Widgets.updateAll(this);
                    if (!data.hasActive()) {
                        try { stopService(new Intent(this, TimerService.class)); } catch (Exception ignored) {}
                    }
                    renderCards();
                })
                .setNegativeButton("取消", null)
                .show();
    }

    private LinearLayout dialogBox() {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(dp(20), dp(10), dp(20), 0);
        return box;
    }

    private EditText input(String hint, boolean number) {
        EditText e = new EditText(this);
        e.setHint(hint);
        if (number) { e.setInputType(InputType.TYPE_CLASS_NUMBER); e.setGravity(Gravity.CENTER); }
        e.setPadding(dp(8), dp(12), dp(8), dp(12));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        lp.bottomMargin = dp(10);
        e.setLayoutParams(lp);
        return e;
    }

    private LinearLayout hmsRow(EditText h, EditText m, EditText s) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER);
        h.setMaxWidth(dp(90)); m.setMaxWidth(dp(90)); s.setMaxWidth(dp(90));
        row.addView(h, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
        row.addView(label(":"));
        row.addView(m, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
        row.addView(label(":"));
        row.addView(s, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
        return row;
    }

    private TextView label(String c) {
        TextView tv = new TextView(this);
        tv.setText(c);
        tv.setTextSize(22);
        tv.setTypeface(null, Typeface.BOLD);
        tv.setPadding(dp(6), 0, dp(6), 0);
        return tv;
    }

    private long hms(EditText h, EditText m, EditText s) {
        long hh = parseNum(h), mm = parseNum(m), ss = parseNum(s);
        if (mm > 59) mm = 59;
        if (ss > 59) ss = 59;
        return (hh * 3600 + mm * 60 + ss) * 1000L;
    }

    private long parseNum(EditText e) {
        try { return Long.parseLong(e.getText().toString().trim()); }
        catch (Exception ex) { return 0L; }
    }

    private int dp(int v) {
        return (int) (v * getResources().getDisplayMetrics().density + 0.5f);
    }

    // ---------------- 权限与生命周期 ----------------

    private void requestNotificationPermission() {
        if (Build.VERSION.SDK_INT >= 33) {
            if (checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
                requestPermissions(new String[]{Manifest.permission.POST_NOTIFICATIONS}, 1);
            }
        }
    }

    private void maybeShowBatteryGuide() {
        try {
            if (getSharedPreferences("cdtimer_guide", MODE_PRIVATE).getBoolean("battery_guide_shown", false)) return;
            boolean needAsk = true;
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                PowerManager pm = (PowerManager) getSystemService(POWER_SERVICE);
                if (pm != null && pm.isIgnoringBatteryOptimizations(getPackageName())) needAsk = false;
            }
            if (needAsk && Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                try {
                    startActivity(new Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS,
                            Uri.parse("package:" + getPackageName())));
                } catch (Exception e) {
                    try { startActivity(new Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS)); }
                    catch (Exception ignored) {}
                }
            }
            new AlertDialog.Builder(this)
                    .setTitle("保证锁屏到点响铃")
                    .setMessage("为防止系统在黑屏/后台时冻结本应用，请在系统设置中：\n\n"
                            + "1. 通知权限选择「允许」；\n"
                            + "2. 应用信息 → 耗电管理 / 电池：允许后台运行、允许自启动；\n"
                            + "3. 多任务界面把本应用下拉加锁。\n\n"
                            + "（realme：长按应用图标 → 应用信息 → 耗电管理）")
                    .setPositiveButton("知道了", null)
                    .show();
            getSharedPreferences("cdtimer_guide", MODE_PRIVATE).edit().putBoolean("battery_guide_shown", true).apply();
        } catch (Exception ignored) {}
    }

    @Override
    protected void onResume() {
        super.onResume();
        data = new Timers(this);
        data.clearStaleRinging();
        renderCards();
        handler.post(ticker);
        ensureServiceAndAlarm();
    }

    private void ensureServiceAndAlarm() {
        try {
            if (data.hasActive()) {
                Intent svc = new Intent(this, TimerService.class);
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) startForegroundService(svc);
                else startService(svc);
                // 补调度可能丢失的闹钟（如被强制停止后重新打开）
                for (Timers.T t : data.all()) {
                    if (t.state == Timers.RUNNING) NotifyHelper.scheduleAlarm(this, t.id, t.endWall);
                }
            }
            if (data.hasRinging()) {
                Timers.T ring = null;
                for (Timers.T t : data.all()) if (t.state == Timers.RINGING) { ring = t; break; }
                if (ring != null) {
                    Intent a = new Intent(this, AlarmActivity.class);
                    a.putExtra(ControlReceiver.EXTRA_TID, ring.id);
                    a.setFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                    try { startActivity(a); } catch (Exception ignored) {}
                }
            }
        } catch (Exception ignored) {}
    }

    @Override
    protected void onPause() {
        handler.removeCallbacks(ticker);
        super.onPause();
    }
}
