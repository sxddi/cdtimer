package com.kouzi.cdtimer;

import android.content.Context;
import android.content.SharedPreferences;
import android.os.SystemClock;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * 多倒计时数据层（v1.2）。
 * 每个倒计时独立：id / 名称 / 设定时长 / 状态 / 时序基准 / 完成轮次（循环次数）/ 复位次数。
 * 双时序基准：endElapsed（运行中显示判定）+ endWall（墙钟，闹钟调度与开机恢复）。
 */
public class Timers {

    public static final int IDLE = 0, RUNNING = 1, PAUSED = 2, RINGING = 3;

    static final String PREF = "cdtimer_state";
    private static final String K_COUNT = "count";
    private static final String K_MIGRATED = "migrated_v12";
    /** v2.7：主程序总累计（独立于各倒计时段计数，删除倒计时不扣减，仅主界面清零开关可清零） */
    private static final String K_GRAND = "grand_loops";

    private final SharedPreferences sp;

    public static class T {
        public String id;
        public String name;
        public long duration;
        public int state;
        public long endElapsed;
        public long endWall;
        public long remainPaused;
        public int loops;   // 完成轮次（每次到点 +1）
    }

    public Timers(Context ctx) {
        sp = ctx.getApplicationContext().getSharedPreferences(PREF, Context.MODE_PRIVATE);
        migrate();
        migrateGrand();
    }

    private String k(String id, String f) { return id + "_" + f; }

    // ---------------- 读取 ----------------

    public synchronized List<T> all() {
        List<T> list = new ArrayList<>();
        int n = sp.getInt(K_COUNT, 0);
        for (int i = 0; i < n; i++) {
            String id = sp.getString("id_" + i, null);
            if (id == null) continue;
            T t = new T();
            t.id = id;
            t.name = sp.getString(k(id, "name"), "倒计时");
            t.duration = sp.getLong(k(id, "dur"), 5 * 60 * 1000L);
            t.state = sp.getInt(k(id, "st"), IDLE);
            t.endElapsed = sp.getLong(k(id, "endE"), 0L);
            t.endWall = sp.getLong(k(id, "endW"), 0L);
            t.remainPaused = sp.getLong(k(id, "rem"), t.duration);
            t.loops = sp.getInt(k(id, "loops"), 0);
            list.add(t);
        }
        return list;
    }

    public synchronized T get(String id) {
        if (id == null) return null;
        T t = new T();
        t.id = id;
        t.name = sp.getString(k(id, "name"), null);
        if (t.name == null) return null; // 不存在
        t.duration = sp.getLong(k(id, "dur"), 5 * 60 * 1000L);
        t.state = sp.getInt(k(id, "st"), IDLE);
        t.endElapsed = sp.getLong(k(id, "endE"), 0L);
        t.endWall = sp.getLong(k(id, "endW"), 0L);
        t.remainPaused = sp.getLong(k(id, "rem"), t.duration);
        t.loops = sp.getInt(k(id, "loops"), 0);
        return t;
    }

    public synchronized long remaining(T t) {
        try {
            switch (t.state) {
                case RUNNING:
                    return Math.max(0L, t.endElapsed - SystemClock.elapsedRealtime());
                case PAUSED:
                case RINGING:
                    return Math.max(0L, t.remainPaused);
                default:
                    return t.duration;
            }
        } catch (Exception e) { return t.duration; }
    }

    public synchronized boolean isTimeUp(T t) {
        return t.state == RUNNING && remaining(t) <= 0L;
    }

    /** v2.7：主程序总累计（独立持久化，不再求和各倒计时段计数）。 */
    public synchronized int totalLoops() {
        return sp.getInt(K_GRAND, 0);
    }

    /** 结算一轮：本段 loops+1、总累计 grand 置为传入的新值（调用方负责读/递增，兼容批量 Editor）。 */
    private void settleOne(SharedPreferences.Editor e, T t, int newGrand) {
        e.putInt(k(t.id, "loops"), t.loops + 1)
         .putInt(K_GRAND, newGrand);
    }

    // ---------------- 写入 ----------------

    public synchronized T create(String name, long durationMs) {
        T t = new T();
        t.id = UUID.randomUUID().toString().replace("-", "").substring(0, 12);
        t.name = (name == null || name.trim().isEmpty()) ? "倒计时" : name.trim();
        t.duration = durationMs > 0 ? durationMs : 5 * 60 * 1000L;
        t.state = IDLE;
        t.remainPaused = t.duration;
        t.loops = 0;
        persist(t);
        addIndex(t.id);
        return t;
    }

    public synchronized void delete(String id) {
        if (id == null) return;
        int n = sp.getInt(K_COUNT, 0);
        List<String> ids = new ArrayList<>();
        for (int i = 0; i < n; i++) {
            String x = sp.getString("id_" + i, null);
            if (x != null && !x.equals(id)) ids.add(x);
        }
        SharedPreferences.Editor e = sp.edit();
        for (int i = 0; i < ids.size(); i++) e.putString("id_" + i, ids.get(i));
        e.remove("id_" + ids.size());
        e.putInt(K_COUNT, ids.size());
        e.remove(k(id, "name")); e.remove(k(id, "dur")); e.remove(k(id, "st"));
        e.remove(k(id, "endE")); e.remove(k(id, "endW")); e.remove(k(id, "rem"));
        e.remove(k(id, "loops")); e.remove(k(id, "resets"));
        e.apply();
    }

    public synchronized void rename(String id, String name) {
        if (get(id) == null) return;
        sp.edit().putString(k(id, "name"),
                (name == null || name.trim().isEmpty()) ? "倒计时" : name.trim()).apply();
    }

    public synchronized void setDuration(String id, long durationMs) {
        T t = get(id);
        if (t == null || durationMs <= 0) return;
        if (t.state == RUNNING || t.state == PAUSED) return; // 运行中不改时长
        sp.edit().putLong(k(id, "dur"), durationMs)
                 .putLong(k(id, "rem"), durationMs).apply();
    }

    /** 开始（IDLE，按设定时长启动） */
    public synchronized void start(String id) {
        T t = get(id);
        if (t == null) return;
        long now = SystemClock.elapsedRealtime();
        sp.edit().putInt(k(id, "st"), RUNNING)
                 .putLong(k(id, "endE"), now + t.duration)
                 .putLong(k(id, "endW"), System.currentTimeMillis() + t.duration)
                 .putLong(k(id, "rem"), t.duration)
                 .apply();
    }

    public synchronized void pause(String id) {
        T t = get(id);
        if (t == null || t.state != RUNNING) return;
        sp.edit().putInt(k(id, "st"), PAUSED)
                 .putLong(k(id, "rem"), remaining(t)).apply();
    }

    public synchronized void resume(String id) {
        T t = get(id);
        if (t == null || t.state != PAUSED) return;
        sp.edit().putInt(k(id, "st"), RUNNING)
                 .putLong(k(id, "endE"), SystemClock.elapsedRealtime() + t.remainPaused)
                 .putLong(k(id, "endW"), System.currentTimeMillis() + t.remainPaused)
                 .apply();
    }

    /**
     * 复位：状态回 IDLE。v2.6 起只要本轮已启动（运行/暂停/响铃）均结算 loops+1，
     * 含提前复位；就绪态（未启动）复位不计数。
     */
    public synchronized void reset(String id) {
        T t = get(id);
        if (t == null) return;
        SharedPreferences.Editor e = sp.edit();
        if (t.state != IDLE) {
            settleOne(e, t, sp.getInt(K_GRAND, 0) + 1); // 运行/暂停/响铃中复位均结算（本段+总累计）
        }
        e.putInt(k(id, "resets"), sp.getInt(k(id, "resets"), 0) + 1);
        e.putInt(k(id, "st"), IDLE).putLong(k(id, "rem"), t.duration).apply();
    }

    /** 结束：停止回就绪。v2.6 起本轮已启动（运行/暂停/响铃）即结算一轮，含提前结束；就绪态不计数。 */
    public synchronized void stop(String id) {
        T t = get(id);
        if (t == null) return;
        SharedPreferences.Editor e = sp.edit();
        if (t.state != IDLE) {
            settleOne(e, t, sp.getInt(K_GRAND, 0) + 1); // 运行/暂停/响铃中结束均结算（本段+总累计）
        }
        e.putInt(k(id, "st"), IDLE).putLong(k(id, "rem"), t.duration).apply();
    }

    /**
     * 用户主动点「结束 / 停止响铃」：v2.7 语义 = 先按 stop 结算本轮（入总累计），
     * 再把该倒计时【本段计数清零】。主程序总累计不减少。
     * 就绪态点击：仅清本段（本就是 0），不增加任何计数。
     */
    public synchronized void finish(String id) {
        T t = get(id);
        if (t == null) return;
        stop(id);                 // 结算（若本轮已启动）回就绪
        sp.edit().putInt(k(id, "loops"), 0).apply(); // 本段清零，总累计不减少
    }

    /** 主界面「清零」：总累计清零，同时把所有倒计时的本段计数清零（显示与总数保持一致）。 */
    public synchronized void resetGrand() {
        SharedPreferences.Editor e = sp.edit().putInt(K_GRAND, 0);
        for (T t : all()) e.putInt(k(t.id, "loops"), 0);
        e.apply();
    }

    /** 到点进入响铃态 */
    public synchronized void markRinging(String id) {
        sp.edit().putInt(k(id, "st"), RINGING).putLong(k(id, "rem"), 0L).apply();
    }

    /** 开机重启后校准：墙钟重设 elapsed 基准 */
    public synchronized void rebaseAfterBoot() {
        SharedPreferences.Editor e = sp.edit();
        boolean changed = false;
        for (T t : all()) {
            if (t.state != RUNNING) continue;
            long remainWall = t.endWall - System.currentTimeMillis();
            if (remainWall < 0L) remainWall = 0L;
            e.putLong(k(t.id, "endE"), SystemClock.elapsedRealtime() + remainWall);
            changed = true;
        }
        if (changed) e.apply();
    }

    /** 崩溃恢复：残留的响铃态（服务没能跑完自动停）回就绪并结算（本段+总累计）。 */
    public synchronized void clearStaleRinging() {
        SharedPreferences.Editor e = sp.edit();
        boolean changed = false;
        int grand = sp.getInt(K_GRAND, 0);
        for (T t : all()) {
            if (t.state == RINGING) {
                e.putInt(k(t.id, "st"), IDLE)
                 .putLong(k(t.id, "rem"), t.duration);
                grand++;
                settleOne(e, t, grand);
                changed = true;
            }
        }
        if (changed) e.apply();
    }

    public synchronized boolean hasActive() {
        for (T t : all()) if (t.state == RUNNING || t.state == PAUSED) return true;
        return false;
    }

    public synchronized boolean hasRinging() {
        for (T t : all()) if (t.state == RINGING) return true;
        return false;
    }

    private void persist(T t) {
        sp.edit()
          .putString(k(t.id, "name"), t.name)
          .putLong(k(t.id, "dur"), t.duration)
          .putInt(k(t.id, "st"), t.state)
          .putLong(k(t.id, "endE"), t.endElapsed)
          .putLong(k(t.id, "endW"), t.endWall)
          .putLong(k(t.id, "rem"), t.remainPaused)
          .putInt(k(t.id, "loops"), t.loops)
          .apply();
    }

    private void addIndex(String id) {
        int n = sp.getInt(K_COUNT, 0);
        sp.edit().putString("id_" + n, id).putInt(K_COUNT, n + 1).apply();
    }

    // ---------------- v1.1 单倒计时迁移 ----------------

    private void migrate() {
        if (sp.getBoolean(K_MIGRATED, false)) return;
        try {
            int oldState = sp.getInt("state", -1);
            if (oldState >= 0) {
                long dur = sp.getLong("duration", 5 * 60 * 1000L);
                T t = create("倒计时", dur);
                // v1.1 运行中/暂停态：无墙钟基准不可信，统一回就绪（与 v1.1 行为一致）
                // 仅迁移时长与名称；不迁移进行中状态，避免误响铃。
            }
        } catch (Exception ignored) {}
        sp.edit().putBoolean(K_MIGRATED, true).apply();
    }

    /**
     * v2.7 一次性迁移：老版本总累计 = 各倒计时段计数之和；首次升级以该和初始化 grand_loops，
     * 之后总累计独立维护（删除倒计时不扣减，仅主界面清零开关可重置）。
     */
    private void migrateGrand() {
        if (sp.contains(K_GRAND)) return;
        int sum = 0;
        for (T t : all()) sum += t.loops;
        sp.edit().putInt(K_GRAND, sum).apply();
    }

    public static String format(long ms) {
        long totalSec = Math.max(0, ms) / 1000;
        long h = totalSec / 3600;
        long m = (totalSec % 3600) / 60;
        long s = totalSec % 60;
        if (h > 0) return String.format("%02d:%02d:%02d", h, m, s);
        return String.format("%02d:%02d", m, s);
    }

    public static String fmtDuration(long ms) {
        long totalSec = Math.max(0, ms) / 1000;
        long h = totalSec / 3600;
        long m = (totalSec % 3600) / 60;
        long s = totalSec % 60;
        StringBuilder sb = new StringBuilder();
        if (h > 0) sb.append(h).append("小时");
        if (m > 0) sb.append(m).append("分");
        if (s > 0 || sb.length() == 0) sb.append(s).append("秒");
        return sb.toString();
    }
}
