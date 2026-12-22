package com.gamer.data.file.reset;

import java.awt.event.ActionEvent;
import java.awt.event.ActionListener;
import java.io.IOException;
import java.time.Instant;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.Consumer;

import javax.swing.JPanel;
import javax.swing.Timer;

import com.fasterxml.jackson.databind.JsonNode;
import com.gamer.data.file.cmd.Logs;
import com.gamer.data.file.cmd.TaskLogView;
import com.gamer.data.task.BackgroundTasks;
import com.gamer.data.ui.ViewUi;

/** 每小时检查最新公告，内存比较结果，变化时记录并通知。 */
public final class ResetTask {
    /** 日志唯一标识。 */
    private static final String KEY = "ANTIGRAVITY_RESET";
    /** 界面标题和调度名称。 */
    private static final String TITLE = "Antigravity 重置公告";
    /** 防止手动、启动和定时查询重叠。 */
    private static final AtomicBoolean RUNNING = new AtomicBoolean();
    /** 在任务页创建时绑定的日志视图。 */
    private static TaskLogView logView;
    /** 每小时触发，网络查询在后台执行；开关在界面线程操作。 */
    private static final Timer TIMER = new Timer(60 * 60 * 1000, new ActionListener() {
        @Override
        public void actionPerformed(ActionEvent event) {
            query();
        }
    });
    /** 最近成功观察到的公告，只在串行查询中访问。 */
    private static JsonNode latest;
    /** 是否已完成首次成功检查，首次仅记录日志。 */
    private static boolean checked;
    /** 上次失败类型和消息，用于合并连续相同失败。 */
    private static String lastError;

    private ResetTask() {}

    /** 在任务页的日志绑定上下文中注册。 */
    public static void bind() {
        Logs.bindExecutable(KEY, TITLE, new Runnable() {
            @Override
            public void run() {
                query();
            }
        });
        logView = Logs.bindLogView(KEY, TITLE, false);
    }

    /** 创建手动按钮和默认开启的每小时查询开关。 */
    public static JPanel panel() {
        JPanel row = ViewUi.line(Logs.boundButton("立即查询", KEY),
            ViewUi.check("每小时查询", true, new Consumer<Boolean>() {
                @Override
                public void accept(Boolean enabled) {
                    schedule(enabled);
                }
            }));
        row.setToolTipText("启动查询一次，此后每小时检查。相同公告静默，新公告弹出提示，时间为北京时间。");
        return ViewUi.compactCard(TITLE, row);
    }

    private static void schedule(boolean enabled) {
        if (!enabled) {
            TIMER.stop();
        } else if (!TIMER.isRunning()) {
            TIMER.start();
            query();
        }
    }

    private static void query() {
        if (!RUNNING.compareAndSet(false, true)) {
            return;
        }
        BackgroundTasks.start("antigravity-reset", new BackgroundTasks.Work() {
            @Override
            public int execute() {
                try {
                    Logs.setLogPhaseDetail(logView, "查询中");
                    JsonNode feed = ResetFeed.load();
                    report(feed);
                    Logs.setLogPhaseDetail(logView, "最近检查 " + ResetFeed.time(Instant.now()));
                } catch (Exception error) {
                    failed(error);
                    Logs.setLogPhaseDetail(logView, "查询失败");
                } finally {
                    RUNNING.set(false);
                }
                return 0;
            }
        });
    }

    private static void report(JsonNode feed) throws IOException {
        JsonNode current = ResetFeed.latest(feed);
        boolean changed = changed(current);
        if (lastError != null) {
            log("公告查询已恢复 " + ResetFeed.time(Instant.now()));
            lastError = null;
        }
        if (!checked || changed) {
            String message = current == null ? "来源暂无公告" : ResetFeed.describe(current);
            log("来源 WhenReset 第三方归档\n" + message);
            if (checked && changed) {
                ResetNotice.show(message);
            }
            latest = current;
        }
        checked = true;
    }

    /** 忽略来源短暂回退，仅以编号和发布时间识别新公告。 */
    private static boolean changed(JsonNode current) throws IOException {
        if (current == null) {
            return false;
        }
        if (latest == null) {
            return true;
        }
        int order = ResetFeed.date(current, "date").compareTo(ResetFeed.date(latest, "date"));
        return order > 0 || (order == 0 && !current.path("id").asText().equals(latest.path("id").asText()));
    }

    private static void failed(Exception error) {
        String failure = error.getClass().getName() + ": " + error.getMessage();
        if (!failure.equals(lastError)) {
            log("最新公告查询失败。" + error.getMessage());
            lastError = failure;
        }
    }

    private static void log(String message) {
        Logs.appendLog(logView, message);
    }
}
