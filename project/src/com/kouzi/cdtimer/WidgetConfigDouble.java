package com.kouzi.cdtimer;

import android.appwidget.AppWidgetManager;
import android.content.Intent;
import android.os.Bundle;

/**
 * 双倒计时小组件专用配置页（单选两个倒计时）。
 * 配置 Activity 由系统组件宿主启动，intent 不携带 provider 类型，故用独立子类区分。
 */
public class WidgetConfigDouble extends WidgetConfig {

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        // 强制走双组件流程
        Intent wrapped = getIntent();
        if (wrapped != null) {
            wrapped.putExtra("isDouble", true);
            Bundle b = wrapped.getExtras();
            if (b != null) b.putBoolean("isDouble", true);
        }
        super.onCreate(savedInstanceState);
    }
}
