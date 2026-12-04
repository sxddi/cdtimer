package com.kouzi.cdtimer;

import android.appwidget.AppWidgetManager;
import android.appwidget.AppWidgetProvider;
import android.content.Context;

/** 单倒计时小组件 Provider（配置页 WidgetConfig）。 */
public class WidgetSingle extends AppWidgetProvider {
    @Override
    public void onUpdate(Context context, AppWidgetManager mgr, int[] ids) {
        try { Widgets.updateAll(context); } catch (Exception ignored) {}
    }
}
