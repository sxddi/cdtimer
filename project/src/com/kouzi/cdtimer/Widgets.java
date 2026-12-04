package com.kouzi.cdtimer;

import android.app.PendingIntent;
import android.appwidget.AppWidgetManager;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.os.Build;
import android.widget.RemoteViews;

import java.util.List;

/**
 * 小组件统一渲染（v2.2）：
 * - 单倒计时组件（WidgetSingle）：复位键全宽突出 + 开始/暂停、结束
 * - 双倒计时组件（WidgetDouble）：上下两块，各自显示一个倒计时
 * - v2.1 修复 v2.0「添加倒计时闪退」：v2.0 用 setInt("setColorFilter", color) 反射调用，
 *   参数数量/类型与 RemoteViews.setInt(int viewId, String methodName, int value) 签名不符，
 *   ART 类校验抛 VerifyError（属 Error，catch(Exception) 抓不住）导致崩溃；
 *   同时 v2.0 透明度读/写键不一致（读用 timerId、写用按钮常量）、未绑定计时器时 str=null 触发 NPE。
 *   本版改为：根布局内放独立背景层（wsBg/wdBg），透明度为全局单值（键 opa_global），点击循环 100→80→60→40→20→100。
 * - v2.2 修复「载入窗口小部件时出现问题」：v2.1 背景层/分隔线用了裸 <View>，RemoteViews 有 View 白名单
 *   （仅 @RemoteView 标注的控件可 inflate，裸 android.view.View 不在其中），Launcher 拒绝加载。
 *   全部改用白名单内的 FrameLayout；透明度改用 setFloat(bgId,"setAlpha",α) 调节，保留 widget_bg 圆角描边。
 * 关联的倒计时 id 存于 prefs cdtimer_widget：single_<id> / double_<id>
 */
public class Widgets {

    /** 透明度调节广播 action（由 ControlReceiver 处理，点击小组件「透明」按钮触发）。 */
    public static final String ACTION_OPACITY = "com.kouzi.cdtimer.OPACITY";
    private static final String KEY_OPA = "opa_global";

    private static SharedPreferences cfg(Context ctx) {
        return ctx.getSharedPreferences("cdtimer_widget", Context.MODE_PRIVATE);
    }

    // ---------------- 透明度 ----------------

    /** 当前全局背景透明度（百分比 0~100，默认 100 全不透明）。 */
    static int getOpacity(Context ctx) {
        try {
            int v = cfg(ctx).getInt(KEY_OPA, 100);
            if (v < 10) v = 10;
            if (v > 100) v = 100;
            return v;
        } catch (Exception e) {
            return 100;
        }
    }

    /** 点击「透明」按钮：透明度循环下调 100→80→60→40→20→100。 */
    public static void adjustOpacity(Context ctx) {
        try {
            int cur = getOpacity(ctx);
            int next = cur - 20;
            if (next < 20) next = 100;
            cfg(ctx).edit().putInt(KEY_OPA, next).apply();
            updateAll(ctx);
        } catch (Exception ignored) {}
    }

    /** 把当前透明度应用到指定背景层。
     *  用 RemoteViews.setFloat 反射调用 View.setAlpha(float)（标准 API，签名匹配），
     *  直接调节整个背景层的 alpha——能保留 widget_bg 的圆角与描边，比铺纯色背景更自然。 */
    private static void applyOpacity(RemoteViews rv, int bgViewId, int opacityPct) {
        float alpha = opacityPct / 100f;
        if (alpha < 0.1f) alpha = 0.1f;
        if (alpha > 1f) alpha = 1f;
        rv.setFloat(bgViewId, "setAlpha", alpha);
    }

    private static String opacityLabel(int opacityPct) {
        return "背景" + opacityPct + "%";
    }

    private static PendingIntent opacityPendingIntent(Context ctx) {
        Intent i = new Intent(ctx, ControlReceiver.class).setAction(ACTION_OPACITY);
        return PendingIntent.getBroadcast(ctx, 0, i, piFlags(PendingIntent.FLAG_UPDATE_CURRENT));
    }

    // ---------------- 绑定配置 ----------------

    static String getSingle(Context ctx, int widgetId) {
        return cfg(ctx).getString("single_" + widgetId, null);
    }
    static String getDouble(Context ctx, int widgetId) {
        return cfg(ctx).getString("double_" + widgetId, null);
    }
    static void setSingle(Context ctx, int widgetId, String tid) {
        cfg(ctx).edit().putString("single_" + widgetId, tid).apply();
    }
    static void setDouble(Context ctx, int widgetId, String csv) {
        cfg(ctx).edit().putString("double_" + widgetId, csv).apply();
    }

    private static int piFlags(int base) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) return base | PendingIntent.FLAG_IMMUTABLE;
        return base;
    }

    private static PendingIntent ctrl(Context ctx, String tid, String action, int code) {
        Intent i = new Intent(ctx, ControlReceiver.class).setAction(action);
        i.putExtra(ControlReceiver.EXTRA_TID, tid);
        return PendingIntent.getBroadcast(ctx, code, i, piFlags(PendingIntent.FLAG_UPDATE_CURRENT));
    }

    private static PendingIntent openMain(Context ctx) {
        Intent open = new Intent(ctx, MainActivity.class);
        open.setFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_SINGLE_TOP);
        return PendingIntent.getActivity(ctx, 0, open, piFlags(PendingIntent.FLAG_UPDATE_CURRENT));
    }

    private static int code(String tid, String action) {
        // 10000 段：复位键；20000 段：开始/暂停；30000 段：结束
        int seg;
        if (ControlReceiver.ACTION_RESET.equals(action)) seg = 10000;
        else if (ControlReceiver.ACTION_TOGGLE.equals(action)) seg = 20000;
        else seg = 30000;
        return seg + (NotifyHelper.hash(tid) % 8000);
    }

    /** 刷新所有小组件（直接渲染，不走自发广播）。 */
    public static void updateAll(Context ctx) {
        try {
            AppWidgetManager mgr = AppWidgetManager.getInstance(ctx);
            if (mgr == null) return;
            Timers data = new Timers(ctx);
            List<Timers.T> all = data.all();
            int opa = getOpacity(ctx);

            ComponentName cs = new ComponentName(ctx, WidgetSingle.class);
            int[] sids = mgr.getAppWidgetIds(cs);
            if (sids != null) for (int id : sids)
                mgr.updateAppWidget(id, buildSingle(ctx, data, all, getSingle(ctx, id), opa));

            ComponentName cd = new ComponentName(ctx, WidgetDouble.class);
            int[] dids = mgr.getAppWidgetIds(cd);
            if (dids != null) for (int id : dids)
                mgr.updateAppWidget(id, buildDouble(ctx, data, all, getDouble(ctx, id), opa));
        } catch (Exception ignored) {}
    }

    private static Timers.T find(List<Timers.T> all, String tid) {
        if (tid == null) return null;
        for (Timers.T t : all) if (t.id.equals(tid)) return t;
        return null;
    }

    private static Timers.T first(List<Timers.T> all) {
        return all.isEmpty() ? null : all.get(0);
    }

    // ---------------- 单倒计时组件 ----------------

    static RemoteViews buildSingle(Context ctx, Timers data, List<Timers.T> all, String tid) {
        return buildSingle(ctx, data, all, tid, getOpacity(ctx));
    }

    static RemoteViews buildSingle(Context ctx, Timers data, List<Timers.T> all, String tid, int opa) {
        RemoteViews rv = new RemoteViews(ctx.getPackageName(), R.layout.widget_single);
        applyOpacity(rv, R.id.wsBg, opa);
        rv.setOnClickPendingIntent(R.id.wsOpacity, opacityPendingIntent(ctx));
        rv.setTextViewText(R.id.wsOpacity, opacityLabel(opa));

        Timers.T t = find(all, tid);
        if (t == null) t = first(all);

        if (t == null) {
            rv.setTextViewText(R.id.wsTime, "--:--");
            rv.setTextViewText(R.id.wsStatus, "点击添加倒计时");
            rv.setTextViewText(R.id.wsLoops, "");
            rv.setOnClickPendingIntent(R.id.wsTime, openMain(ctx));
            return rv;
        }

        bindBlock(ctx, rv, t, data,
                R.id.wsTime, R.id.wsStatus, R.id.wsLoops,
                R.id.wsReset, R.id.wsToggle, R.id.wsStop);
        // v2.10：单组件顶行左侧改显示倒计时标题（bindBlock 默认写入的是“就绪/运行中”状态词，
        // 运行状态已由中间大按钮“开始/暂停/继续/停止”表达，顶行让位给标题，标题过长自动省略）
        rv.setTextViewText(R.id.wsStatus, t.state == Timers.RINGING ? "🔔 " + t.name : t.name);
        return rv;
    }

    /** 把一个倒计时块的文本与按钮绑定到 RemoteViews（单/双组件共用）。 */
    private static void bindBlock(Context ctx, RemoteViews rv, Timers.T t, Timers data,
                                  int idTime, int idStatus, int idLoops,
                                  int idReset, int idToggle, int idStop) {
        String time, status, toggle;
        switch (t.state) {
            case Timers.RUNNING:
                time = Timers.format(data.remaining(t));
                status = "运行中";
                toggle = "暂停";
                break;
            case Timers.PAUSED:
                time = Timers.format(data.remaining(t));
                status = "已暂停";
                toggle = "继续";
                break;
            case Timers.RINGING:
                time = "00:00";
                status = "时间到";
                toggle = "停止";
                break;
            default:
                time = Timers.format(t.duration);
                status = "就绪";
                toggle = "开始";
                break;
        }
        rv.setTextViewText(idTime, time);
        rv.setTextViewText(idStatus, status);
        // v2.4：轮次上移到顶行（状态右侧），用短文案避免挤占状态/透明按钮
        rv.setTextViewText(idLoops, t.loops > 0 ? (t.loops + " 轮") : "");
        rv.setTextViewText(idToggle, toggle);

        rv.setOnClickPendingIntent(idReset, ctrl(ctx, t.id, ControlReceiver.ACTION_RESET, code(t.id, ControlReceiver.ACTION_RESET)));
        rv.setOnClickPendingIntent(idToggle, ctrl(ctx, t.id, ControlReceiver.ACTION_TOGGLE, code(t.id, ControlReceiver.ACTION_TOGGLE)));
        rv.setOnClickPendingIntent(idStop, ctrl(ctx, t.id, ControlReceiver.ACTION_STOP, code(t.id, ControlReceiver.ACTION_STOP)));
        rv.setOnClickPendingIntent(idTime, openMain(ctx));
    }

    // ---------------- 双倒计时组件 ----------------

    static RemoteViews buildDouble(Context ctx, Timers data, List<Timers.T> all, String csv) {
        return buildDouble(ctx, data, all, csv, getOpacity(ctx));
    }

    static RemoteViews buildDouble(Context ctx, Timers data, List<Timers.T> all, String csv, int opa) {
        RemoteViews rv = new RemoteViews(ctx.getPackageName(), R.layout.widget_double);
        applyOpacity(rv, R.id.wdBg, opa);
        // v2.5：透明度为全局单值，双组件只保留第一块上的一个开关（两块共用），去掉冗余第二开关
        PendingIntent opaPi = opacityPendingIntent(ctx);
        rv.setOnClickPendingIntent(R.id.wdOpacity1, opaPi);
        rv.setTextViewText(R.id.wdOpacity1, opacityLabel(opa));

        Timers.T t1 = null, t2 = null;
        if (csv != null) {
            String[] parts = csv.split(",");
            if (parts.length >= 1) t1 = find(all, parts[0]);
            if (parts.length >= 2) t2 = find(all, parts[1]);
        }
        // 未配置或已删除时，自动取列表中的前两个
        if (t1 == null) t1 = all.size() > 0 ? all.get(0) : null;
        if (t2 == null) {
            for (Timers.T x : all) { if (t1 == null || !x.id.equals(t1.id)) { t2 = x; break; } }
        }

        bindDoubleBlock(ctx, rv, data, t1, true,
                R.id.wd1Name, R.id.wd1Time, R.id.wd1Status, R.id.wd1Reset, R.id.wd1Toggle, R.id.wd1Stop);
        bindDoubleBlock(ctx, rv, data, t2, false,
                R.id.wd2Name, R.id.wd2Time, R.id.wd2Status, R.id.wd2Reset, R.id.wd2Toggle, R.id.wd2Stop);
        rv.setOnClickPendingIntent(R.id.wdRoot, openMain(ctx));
        return rv;
    }

    private static void bindDoubleBlock(Context ctx, RemoteViews rv, Timers data, Timers.T t,
                                        boolean first, int idName, int idTime, int idStatus,
                                        int idReset, int idToggle, int idStop) {
        if (t == null) {
            rv.setTextViewText(idName, first ? "（点击主程序添加倒计时）" : "（无第二个倒计时）");
            rv.setTextViewText(idTime, "--:--");
            rv.setTextViewText(idStatus, "");
            rv.setViewVisibility(idReset, android.view.View.INVISIBLE);
            rv.setViewVisibility(idToggle, android.view.View.INVISIBLE);
            rv.setViewVisibility(idStop, android.view.View.INVISIBLE);
            return;
        }
        rv.setViewVisibility(idReset, android.view.View.VISIBLE);
        rv.setViewVisibility(idToggle, android.view.View.VISIBLE);
        rv.setViewVisibility(idStop, android.view.View.VISIBLE);
        rv.setTextViewText(idName, t.name);

        String time, status, toggle;
        // v2.4：状态上移到顶行（名称右侧），用紧凑短文案：运行/暂停/到点/就绪，轮次以 ·N 轮 附后
        String loops = t.loops > 0 ? (" ·" + t.loops + "轮") : "";
        switch (t.state) {
            case Timers.RUNNING:
                time = Timers.format(data.remaining(t)); status = "运行" + loops; toggle = "暂停"; break;
            case Timers.PAUSED:
                time = Timers.format(data.remaining(t)); status = "暂停" + loops; toggle = "继续"; break;
            case Timers.RINGING:
                time = "00:00"; status = "到点" + loops; toggle = "停止"; break;
            default:
                time = Timers.format(t.duration); status = "就绪" + loops; toggle = "开始"; break;
        }
        rv.setTextViewText(idTime, time);
        rv.setTextViewText(idStatus, status);
        rv.setTextViewText(idToggle, toggle);
        rv.setOnClickPendingIntent(idReset, ctrl(ctx, t.id, ControlReceiver.ACTION_RESET, code(t.id, ControlReceiver.ACTION_RESET) + (first ? 0 : 1000)));
        rv.setOnClickPendingIntent(idToggle, ctrl(ctx, t.id, ControlReceiver.ACTION_TOGGLE, code(t.id, ControlReceiver.ACTION_TOGGLE) + (first ? 0 : 1000)));
        rv.setOnClickPendingIntent(idStop, ctrl(ctx, t.id, ControlReceiver.ACTION_STOP, code(t.id, ControlReceiver.ACTION_STOP) + (first ? 0 : 1000)));
    }
}
