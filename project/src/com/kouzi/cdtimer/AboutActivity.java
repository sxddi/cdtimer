package com.kouzi.cdtimer;

import android.app.Activity;
import android.content.pm.PackageInfo;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.view.Gravity;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

/**
 * v2.15 新增：关于说明页。
 * 展示开发者署名与应用定位说明，风格与主界面保持一致（紫色顶栏 + 浅紫背景）。
 */
public class AboutActivity extends Activity {

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        buildUi();
    }

    private void buildUi() {
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(Color.parseColor("#F7F4FC"));

        root.addView(buildTopBar());

        ScrollView sv = new ScrollView(this);
        sv.setFillViewport(true);
        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setGravity(Gravity.CENTER_HORIZONTAL);
        col.setPadding(dp(24), dp(40), dp(24), dp(32));

        // ---- 应用图标（圆形浅紫底 + 时钟符号，无需额外资源）----
        TextView icon = new TextView(this);
        icon.setText("\u23F1");
        icon.setTextSize(40);
        icon.setGravity(Gravity.CENTER);
        GradientDrawable iconBg = new GradientDrawable();
        iconBg.setShape(GradientDrawable.OVAL);
        iconBg.setColor(Color.parseColor("#EADDFF"));
        icon.setBackground(iconBg);
        LinearLayout.LayoutParams iLp = new LinearLayout.LayoutParams(dp(88), dp(88));
        col.addView(icon, iLp);

        // ---- 应用名 ----
        TextView name = new TextView(this);
        name.setText("倒计时");
        name.setTextColor(Color.parseColor("#1C1B1F"));
        name.setTextSize(22);
        name.setTypeface(null, Typeface.BOLD);
        name.setGravity(Gravity.CENTER);
        LinearLayout.LayoutParams nLp = wrapParams();
        nLp.topMargin = dp(16);
        col.addView(name, nLp);

        // ---- 版本号（运行时读取，随构建自动变化）----
        TextView ver = new TextView(this);
        ver.setText("版本 " + versionName());
        ver.setTextColor(Color.parseColor("#6B6B6B"));
        ver.setTextSize(13);
        ver.setGravity(Gravity.CENTER);
        LinearLayout.LayoutParams vLp = wrapParams();
        vLp.topMargin = dp(6);
        col.addView(ver, vLp);

        // ---- 信息卡片 ----
        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setPadding(dp(20), dp(20), dp(20), dp(20));
        GradientDrawable cardBg = new GradientDrawable();
        cardBg.setCornerRadius(dp(16));
        cardBg.setColor(Color.WHITE);
        card.setBackground(cardBg);
        LinearLayout.LayoutParams cLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        cLp.topMargin = dp(32);

        // 开发
        card.addView(sectionLabel("开发"));
        TextView dev = new TextView(this);
        dev.setText("Nbx");
        dev.setTextColor(Color.parseColor("#4F378B"));
        dev.setTextSize(19);
        dev.setTypeface(null, Typeface.BOLD);
        LinearLayout.LayoutParams dLp = wrapParams();
        dLp.topMargin = dp(6);
        card.addView(dev, dLp);

        // 分隔线
        View line = new View(this);
        line.setBackgroundColor(Color.parseColor("#EFEAF7"));
        LinearLayout.LayoutParams lLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, dp(1));
        lLp.topMargin = dp(18);
        lLp.bottomMargin = dp(18);
        card.addView(line, lLp);

        // 说明
        card.addView(sectionLabel("说明"));
        TextView desc = new TextView(this);
        desc.setText("仅根据个人需求制作的小工具，无其它多余的功能");
        desc.setTextColor(Color.parseColor("#1C1B1F"));
        desc.setTextSize(15);
        desc.setLineSpacing(dp(6), 1f);
        LinearLayout.LayoutParams deLp = wrapParams();
        deLp.topMargin = dp(8);
        card.addView(desc, deLp);

        col.addView(card, cLp);

        // ---- 底部关闭按钮 ----
        TextView close = new TextView(this);
        close.setText("关闭");
        close.setTextColor(Color.WHITE);
        close.setTextSize(15);
        close.setTypeface(null, Typeface.BOLD);
        close.setGravity(Gravity.CENTER);
        GradientDrawable btnBg = new GradientDrawable();
        btnBg.setCornerRadius(dp(24));
        btnBg.setColor(Color.parseColor("#6750A4"));
        close.setBackground(btnBg);
        close.setOnClickListener(v -> finish());
        LinearLayout.LayoutParams bLp = new LinearLayout.LayoutParams(dp(160), dp(46));
        bLp.topMargin = dp(36);
        col.addView(close, bLp);

        sv.addView(col);
        root.addView(sv, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f));

        setContentView(root);
    }

    /** 顶栏：返回箭头 + 居中标题 */
    private LinearLayout buildTopBar() {
        LinearLayout bar = new LinearLayout(this);
        bar.setOrientation(LinearLayout.HORIZONTAL);
        bar.setGravity(Gravity.CENTER_VERTICAL);
        bar.setBackgroundColor(Color.parseColor("#6750A4"));
        bar.setPadding(dp(6), dp(16), dp(20), dp(16));

        TextView back = new TextView(this);
        back.setText("\u2190");
        back.setTextColor(Color.WHITE);
        back.setTextSize(22);
        back.setGravity(Gravity.CENTER);
        back.setPadding(dp(12), 0, dp(12), 0);
        back.setOnClickListener(v -> finish());
        bar.addView(back);

        TextView title = new TextView(this);
        title.setText("关于");
        title.setTextColor(Color.WHITE);
        title.setTextSize(20);
        title.setTypeface(null, Typeface.BOLD);
        bar.addView(title, new LinearLayout.LayoutParams(0,
                LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
        return bar;
    }

    private TextView sectionLabel(String text) {
        TextView tv = new TextView(this);
        tv.setText(text);
        tv.setTextColor(Color.parseColor("#6B6B6B"));
        tv.setTextSize(12);
        tv.setLetterSpacing(0.08f);
        return tv;
    }

    private String versionName() {
        try {
            PackageInfo pi = getPackageManager().getPackageInfo(getPackageName(), 0);
            return pi.versionName == null ? "" : pi.versionName;
        } catch (Exception e) {
            return "";
        }
    }

    private LinearLayout.LayoutParams wrapParams() {
        return new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT);
    }

    private int dp(int v) {
        return (int) (v * getResources().getDisplayMetrics().density + 0.5f);
    }
}
