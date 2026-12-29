package com.gamer.data.file.reset;

import java.io.IOException;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collection;
import java.util.EnumMap;
import java.util.EnumSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.Consumer;

import javax.swing.JCheckBox;
import javax.swing.JPanel;
import javax.swing.SwingUtilities;
import javax.swing.Timer;

import com.fasterxml.jackson.databind.JsonNode;
import com.gamer.data.file.cmd.Logs;
import com.gamer.data.file.cmd.TaskLogView;
import com.gamer.data.task.BackgroundTasks;
import com.gamer.data.ui.ViewUi;

/** 重置公告监控：Antigravity / Codex 可选，启动查一次，此后每小时整点检查。 */
public final class ResetTask {
    /** 日志页签键。 */
    private static final String KEY = "RESET_NOTICE";
    /** 卡片与页签标题。 */
    private static final String TITLE = "重置公告";
    /** 整点延迟微调（毫秒），防止提前唤醒导致日志记为 59 分 59 秒。 */
    private static final long PAD_MS = 100L;
    /** 查询失败后的自动补查间隔（5 分钟）。 */
    private static final long RETRY_MS = 5 * 60_000L;
    /** 防止并发重复查询。 */
    private static final AtomicBoolean BUSY = new AtomicBoolean();
    /** 各来源内存状态（<来源, 状态>），仅串行查询读写。 */
    private static final Map<ResetSource, State> STATES = new EnumMap<>(ResetSource.class);
    /** 已勾选来源，仅在 EDT 访问。 */
    private static final EnumSet<ResetSource> PICKED = EnumSet.allOf(ResetSource.class);

    /** 共用日志视图。 */
    private static TaskLogView view;
    /** 是否开启整点定时，仅在 EDT 访问。 */
    private static boolean hourly = true;
    /** 单次整点定时器，仅在 EDT 访问。 */
    private static Timer timer;
    /** 下次整点或补查时刻（未开启为 null），仅在 EDT 访问。 */
    private static Instant nextAt;
    /** 当前排期是否为失败补查，仅在 EDT 访问。 */
    private static boolean retrying;
    /** 最近检查时刻，仅在 EDT 访问。 */
    private static Instant lastAt;
    /** 最近检查是否失败，仅在 EDT 访问。 */
    private static boolean lastFail;
    /** 查询中收到新触发时暂存的补查原因，仅在 EDT 访问。 */
    private static String pending;
    /** 上次接口级错误签名，仅串行查询读写。 */
    private static String feedErr;

    static {
        for (ResetSource src : ResetSource.values()) {
            STATES.put(src, new State());
        }
    }

    private ResetTask() {}

    /** 注册共用日志页签和底栏「执行」动作。 */
    public static void bind() {
        Logs.bindExecutable(KEY, TITLE, () -> ViewUi.edt(() -> run("手动检查")));
        view = Logs.bindLogView(KEY, TITLE, false);
        // 公告查询不看毫秒耗时，避免状态栏长期显示 0.0s。
        view.trackLastSuccessDuration = false;
    }

    /**
     * 创建重置公告配置卡片并启动首次检查。
     *
     * @return 配置卡片
     */
    public static JPanel panel() {
        JPanel row = ViewUi.line(
            Logs.boundButton("立即查询", KEY),
            check(ResetSource.ANTIGRAVITY.name, on -> toggleSource(ResetSource.ANTIGRAVITY, on)),
            check(ResetSource.CODEX.name, on -> toggleSource(ResetSource.CODEX, on)),
            check("每小时整点", ResetTask::toggleHourly));
        row.setToolTipText("启动查一次，之后每小时整点（北京时间）查所选来源；失败每 5 分钟自动补查。");
        ViewUi.edt(ResetTask::start);
        return ViewUi.compactCard(TITLE, row);
    }

    /** 构造勾选框，仅在用户切换时回调，避免构造期重复触发启动。 */
    private static JCheckBox check(String text, Consumer<Boolean> onChange) {
        JCheckBox box = ViewUi.check(text, true);
        box.addActionListener(e -> onChange.accept(box.isSelected()));
        return box;
    }

    /** 启动初始化：默认全选并开启整点定时，立即查一次。 */
    private static void start() {
        PICKED.clear();
        PICKED.addAll(EnumSet.allOf(ResetSource.class));
        hourly = true;
        Instant now = Instant.now();
        schedule(ResetFeed.nextHour(now), false);
        log(now, "监控已开启：" + names(PICKED, "、") + "，启动查一次 + 每小时整点查（失败每 5 分钟补查）" + nextText());
        setStatus(false);
        run("启动检查");
    }

    /** 切换单个来源勾选。 */
    private static void toggleSource(ResetSource src, boolean on) {
        Instant now = Instant.now();
        if (on) {
            PICKED.add(src);
        } else {
            PICKED.remove(src);
        }
        syncTimer(now);
        String cur = PICKED.isEmpty() ? "未选来源，暂停整点" : "当前：" + names(PICKED, "、");
        log(now, (on ? "启用 " : "取消 ") + src.name + "（" + cur + "）" + (on ? nextText() : ""));
        setStatus(false);
        if (on) {
            run("启用检查");
        }
    }

    /** 切换每小时整点开关。 */
    private static void toggleHourly(boolean on) {
        hourly = on;
        Instant now = Instant.now();
        syncTimer(now);
        String msg = !on ? "已关整点查询（仍可手动查询）"
            : PICKED.isEmpty() ? "已开整点查询（勾选来源后生效）"
            : "已开整点查询（当前：" + names(PICKED, "、") + "）" + nextText();
        log(now, msg);
        setStatus(false);
        if (on && !PICKED.isEmpty()) {
            run("启用检查");
        }
    }

    /** 按当前开关和勾选状态启停定时器。 */
    private static void syncTimer(Instant now) {
        if (!hourly || PICKED.isEmpty()) {
            stopTimer();
        } else if (timer == null) {
            schedule(ResetFeed.nextHour(now), false);
        }
    }

    /** 按指定时刻启动单次定时器（整点或失败补查）。 */
    private static void schedule(Instant target, boolean retry) {
        stopTimer();
        if (!hourly || PICKED.isEmpty()) {
            return;
        }
        nextAt = target;
        retrying = retry;
        long ms = Duration.between(Instant.now(), target).toMillis() + PAD_MS;
        int delay = (int) Math.max(PAD_MS, Math.min(ms, 3602_000L));
        timer = new Timer(delay, e -> onTick(target, retry));
        timer.setRepeats(false);
        timer.start();
    }

    /** 定时到点：先排定下个整点再查（若再次失败会在 done 里切到 5 分钟补查）。 */
    private static void onTick(Instant target, boolean retry) {
        timer = null;
        if (!hourly || PICKED.isEmpty()) {
            nextAt = null;
            retrying = false;
            setStatus(false);
            return;
        }
        Instant now = Instant.now();
        schedule(ResetFeed.nextHour(now.isAfter(target) ? now : target), false);
        setStatus(false);
        run(retry ? "自动补查" : "整点检查");
    }

    /** 停止定时器。 */
    private static void stopTimer() {
        if (timer != null) {
            timer.stop();
            timer = null;
        }
        nextAt = null;
        retrying = false;
    }

    /** 在 EDT 读取当前勾选项并派发后台查询。 */
    private static void run(String why) {
        boolean manual = isManual(why);
        if (PICKED.isEmpty()) {
            if (manual) {
                log("请先勾选来源（Antigravity / Codex）");
            }
            setStatus(false);
            return;
        }
        if (!BUSY.compareAndSet(false, true)) {
            if (manual) {
                pending = "手动检查";
                log("正在查询中，完成后自动补查一次");
            } else if ("启用检查".equals(why) && pending == null) {
                pending = "启用检查";
            }
            return;
        }
        EnumSet<ResetSource> srcs = EnumSet.copyOf(PICKED);
        setStatus(true);
        BackgroundTasks.start("reset-notice", () -> {
            fetch(srcs, why);
            return 0;
        });
    }

    /** 后台拉取全量归档并逐个比对目标来源。 */
    private static void fetch(EnumSet<ResetSource> srcs, String why) {
        Instant at = Instant.now();
        boolean fail = false;
        String summary = null;
        try {
            JsonNode feed = ResetFeed.load();
            at = Instant.now();
            if (feedErr != null) {
                log(at, "公告查询已恢复");
                feedErr = null;
            }
            List<String> parts = new ArrayList<>();
            Map<ResetSource, String> hits = new LinkedHashMap<>();
            for (ResetSource src : srcs) {
                if (checkOne(feed, src, at, why, parts, hits)) {
                    fail = true;
                }
            }
            if (!hits.isEmpty()) {
                ResetNotice.show("发现新的 " + names(hits.keySet(), " / ") + " 重置公告",
                    String.join(ResetNotice.SEP, hits.values()));
            }
            summary = String.join("、", parts);
        } catch (Exception e) {
            fail = true;
            at = Instant.now();
            feedErr = logErr(feedErr, at, e, why, why + "失败：");
        } finally {
            BUSY.set(false);
            Instant endAt = at;
            boolean endFail = fail;
            String endSummary = summary;
            SwingUtilities.invokeLater(() -> done(endAt, endFail, endSummary, why));
        }
    }

    /** 校验并比对单个来源，返回本次是否异常。 */
    private static boolean checkOne(JsonNode feed, ResetSource src, Instant at, String why,
        List<String> parts, Map<ResetSource, String> hits) {
        State st = STATES.get(src);
        try {
            JsonNode cur = ResetFeed.latest(feed, src);
            if (st.err != null) {
                log(at, "[" + src.name + "] 查询已恢复");
                st.err = null;
            }
            if (!st.ok) {
                String body = cur == null ? "平台 " + src.name + "\n来源暂无公告" : ResetFeed.text(src, cur);
                log(at, "[" + src.name + "] 首次检查（WhenReset）\n" + body);
                st.latest = cur;
                st.ok = true;
                parts.add(src.name + (cur == null ? " 无公告" : " 已同步"));
            } else if (changed(st.latest, cur)) {
                String body = ResetFeed.text(src, cur);
                log(at, "[" + src.name + "] 新公告（" + why + "，WhenReset）\n" + body);
                st.latest = cur;
                hits.put(src, body);
                parts.add(src.name + " 有新公告");
            } else {
                parts.add(src.name + " 无更新");
            }
            return false;
        } catch (Exception e) {
            st.err = logErr(st.err, at, e, why, "[" + src.name + "] 来源异常：");
            parts.add(src.name + " 异常");
            return true;
        }
    }

    /** 回到 EDT 更新计数、按成败调整排期、输出汇总并处理待补查请求。 */
    private static void done(Instant at, boolean fail, String summary, String why) {
        lastAt = at;
        lastFail = fail;
        if (view != null) {
            view.runCount++;
        }
        // 失败且开着定时：5 分钟后补查；若距下个整点不足 5 分钟则直接等整点。
        if (fail && hourly && !PICKED.isEmpty()) {
            Instant hour = ResetFeed.nextHour(at);
            Instant retryAt = at.plusMillis(RETRY_MS);
            if (retryAt.isBefore(hour)) {
                schedule(retryAt, true);
            } else if (retrying || timer == null) {
                schedule(hour, false);
            }
        } else if (!fail && retrying) {
            // 补查或手动恢复后切回整点节奏。
            schedule(ResetFeed.nextHour(at), false);
        }
        if (summary != null) {
            log(at, why + "完成：" + summary + nextText());
        }
        setStatus(false);
        if (pending != null) {
            String nextWhy = pending;
            pending = null;
            run(nextWhy);
        }
    }

    /** 刷新顶部状态栏：最近检查时间 + 下次整点或补查时间。 */
    private static void setStatus(boolean loading) {
        if (view == null) {
            return;
        }
        if (loading) {
            Logs.setLogPhaseDetail(view, "查询中");
            return;
        }
        String head = lastAt == null ? "等待检查" : (lastFail ? "查询失败 " : "最近检查 ") + ResetFeed.shortTime(lastAt);
        String tail = PICKED.isEmpty() ? "未选来源" : (nextAt != null ? nextLabel() + ResetFeed.shortTime(nextAt) : "整点已停");
        Logs.setLogPhaseDetail(view, head + "，" + tail);
    }

    /** 判断是否有更新（忽略来源回退，按时间或同时间不同编号识别）。 */
    static boolean changed(JsonNode oldEv, JsonNode newEv) throws IOException {
        if (newEv == null) {
            return false;
        }
        if (oldEv == null) {
            return true;
        }
        int cmp = ResetFeed.date(newEv, "date").compareTo(ResetFeed.date(oldEv, "date"));
        return cmp > 0 || (cmp == 0 && !newEv.path("id").asText().equals(oldEv.path("id").asText()));
    }

    private static String names(Collection<ResetSource> srcs, String sep) {
        List<String> list = new ArrayList<>(srcs.size());
        for (ResetSource src : srcs) {
            list.add(src.name);
        }
        return String.join(sep, list);
    }

    private static String nextLabel() {
        return retrying ? "下次补查 " : "下次整点 ";
    }

    private static String nextText() {
        return nextAt == null ? "（整点已停）" : "（" + nextLabel() + ResetFeed.time(nextAt) + "）";
    }

    private static boolean isManual(String why) {
        return "手动检查".equals(why);
    }

    /** 记录失败日志并合并连续相同自动失败；手动查询每次都提示。 */
    private static String logErr(String prev, Instant at, Exception e, String why, String prefix) {
        String err = e.getClass().getName() + ": " + e.getMessage();
        if (isManual(why) || !err.equals(prev)) {
            log(at, prefix + e.getMessage());
            return err;
        }
        return prev;
    }

    private static void log(String msg) {
        log(Instant.now(), msg);
    }

    private static void log(Instant at, String msg) {
        Logs.appendLog(view, "[" + ResetFeed.time(at) + "] " + msg);
    }

    /** 单个来源的内存观测状态。 */
    private static final class State {
        /** 最近一条公告。 */
        JsonNode latest;
        /** 是否已完成首次同步（首次只记日志不弹窗）。 */
        boolean ok;
        /** 上次异常签名，用于合并重复失败日志。 */
        String err;
    }
}
