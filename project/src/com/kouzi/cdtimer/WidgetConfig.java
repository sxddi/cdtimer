package com.kouzi.cdtimer;

import android.app.Activity;
import android.appwidget.AppWidgetManager;
import android.content.Intent;
import android.graphics.Color;
import android.os.Bundle;
import android.view.Gravity;
import android.view.View;
import android.widget.Button;
import android.widget.CheckBox;
import android.widget.CompoundButton;
import android.widget.LinearLayout;
import android.widget.RadioButton;
import android.widget.RadioGroup;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import java.util.ArrayList;
import java.util.List;

/**
 * 小组件配置页（单组件选 1 个倒计时；双组件选 2 个）。
 * 纯代码构建界面，避免额外布局文件。
 */
public class WidgetConfig extends Activity {

    private int widgetId = AppWidgetManager.INVALID_APPWIDGET_ID;
    private boolean isDouble;
    private final List<Timers.T> timers = new ArrayList<>();
    private final List<CompoundButton> boxes = new ArrayList<>();

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setResult(RESULT_CANCELED);

        Intent intent = getIntent();
        Bundle extras = intent != null ? intent.getExtras() : null;
        if (extras != null) {
            widgetId = extras.getInt(AppWidgetManager.EXTRA_APPWIDGET_ID, AppWidgetManager.INVALID_APPWIDGET_ID);
        }
        // 子类 WidgetConfigDouble 直接代表双组件；单组件配置页传 extra 时也识别
        isDouble = (this instanceof WidgetConfigDouble)
                || (extras != null && extras.getBoolean("isDouble", false));

        Timers data = new Timers(this);
        timers.addAll(data.all());

        buildUi();
    }

    private void buildUi() {
        int pad = dp(20);
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(Color.parseColor("#F7F4FC"));
        root.setPadding(pad, pad, pad, pad);

        TextView title = new TextView(this);
        title.setText(isDouble ? "选择要显示的两个倒计时" : "选择要显示的倒计时");
        title.setTextSize(20);
        title.setTextColor(Color.parseColor("#4F378B"));
        title.setGravity(Gravity.CENTER_HORIZONTAL);
        title.setPadding(0, dp(10), 0, dp(8));
        root.addView(title);

        TextView hint = new TextView(this);
        hint.setText(isDouble ? "最多勾选 2 个，未选满时自动取前两个" : "选择 1 个倒计时绑定到小组件");
        hint.setTextSize(13);
        hint.setTextColor(Color.parseColor("#6B6B6B"));
        hint.setPadding(0, 0, 0, dp(12));
        root.addView(hint);

        ScrollView sv = new ScrollView(this);
        LinearLayout list = new LinearLayout(this);
        list.setOrientation(LinearLayout.VERTICAL);
        sv.addView(list);
        LinearLayout.LayoutParams svLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f);
        root.addView(sv, svLp);

        if (timers.isEmpty()) {
            TextView empty = new TextView(this);
            empty.setText("还没有倒计时，请先回到应用新建一个。");
            empty.setTextSize(15);
            empty.setPadding(0, dp(30), 0, 0);
            empty.setGravity(Gravity.CENTER);
            list.addView(empty);
        } else if (isDouble) {
            for (final Timers.T t : timers) {
                CheckBox cb = new CheckBox(this);
                cb.setText(t.name + "（" + Timers.fmtDuration(t.duration) + "）");
                cb.setTextSize(16);
                cb.setPadding(dp(8), dp(10), dp(8), dp(10));
                cb.setOnCheckedChangeListener((b, checked) -> {
                    if (checked && checkedCount() > 2) {
                        b.setChecked(false);
                        Toast.makeText(this, "双组件最多选择 2 个", Toast.LENGTH_SHORT).show();
                    }
                });
                boxes.add(cb);
                list.addView(cb);
            }
        } else {
            RadioGroup rg = new RadioGroup(this);
            rg.setOrientation(RadioGroup.VERTICAL);
            for (Timers.T t : timers) {
                RadioButton rb = new RadioButton(this);
                rb.setText(t.name + "（" + Timers.fmtDuration(t.duration) + "）");
                rb.setTextSize(16);
                rb.setPadding(dp(8), dp(10), dp(8), dp(10));
                rb.setTag(t.id);
                boxes.add(rb);
                rg.addView(rb);
            }
            list.addView(rg);
        }

        Button ok = new Button(this);
        ok.setText("确定");
        ok.setTextColor(Color.WHITE);
        ok.setTextSize(16);
        ok.setBackgroundColor(Color.parseColor("#6750A4"));
        ok.setPadding(0, dp(12), 0, dp(12));
        LinearLayout.LayoutParams okLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        okLp.topMargin = dp(16);
        root.addView(ok, okLp);
        ok.setOnClickListener(v -> finishConfig());

        setContentView(root);
    }

    private int checkedCount() {
        int n = 0;
        for (CompoundButton b : boxes) if (b.isChecked()) n++;
        return n;
    }

    private void finishConfig() {
        List<String> picked = new ArrayList<>();
        for (CompoundButton b : boxes) {
            if (b.isChecked()) {
                Object tag = b.getTag();
                if (tag instanceof String) picked.add((String) tag);
            }
        }
        // CheckBox 没带 tag，按顺序映射 timers
        if (isDouble) {
            picked.clear();
            int idx = 0;
            for (int i = 0; i < boxes.size() && idx < timers.size(); i++) {
                if (boxes.get(i).isChecked()) { picked.add(timers.get(i).id); idx++; }
            }
            if (picked.isEmpty()) {
                Toast.makeText(this, "请至少选择 1 个倒计时", Toast.LENGTH_SHORT).show();
                return;
            }
            StringBuilder csv = new StringBuilder(picked.get(0));
            if (picked.size() > 1) csv.append(",").append(picked.get(1));
            Widgets.setDouble(this, widgetId, csv.toString());
        } else {
            if (picked.isEmpty()) {
                Toast.makeText(this, "请选择 1 个倒计时", Toast.LENGTH_SHORT).show();
                return;
            }
            Widgets.setSingle(this, widgetId, picked.get(0));
        }

        Widgets.updateAll(this);

        Intent result = new Intent();
        result.putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, widgetId);
        setResult(RESULT_OK, result);
        finish();
    }

    private int dp(int v) {
        return (int) (v * getResources().getDisplayMetrics().density + 0.5f);
    }
}
