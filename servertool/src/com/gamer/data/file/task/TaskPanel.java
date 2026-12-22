package com.gamer.data.file.task;

import java.awt.BorderLayout;
import java.awt.GridBagConstraints;
import java.awt.GridBagLayout;
import java.awt.Insets;

import javax.swing.JComponent;
import javax.swing.JPanel;
import javax.swing.JTabbedPane;

import com.gamer.data.file.client.deploy.DeployModule;
import com.gamer.data.file.client.download.ClientDownloader;
import com.gamer.data.file.client.download.Log;
import com.gamer.data.file.client.workday.Scheduler;
import com.gamer.data.file.cmd.Logs;
import com.gamer.data.file.mcp.CleanLog;
import com.gamer.data.file.mcp.LogCleaner;
import com.gamer.data.file.poll.PollCmdPanel;
import com.gamer.data.file.port.Port;
import com.gamer.data.file.report.Pull;
import com.gamer.data.file.report.RemoteJobs;
import com.gamer.data.file.reset.ResetTask;
import com.gamer.data.file.sync.SyncPanel;
import com.gamer.data.ui.ViewUi;

/**
 * 「任务」页：常用任务与同步到其他服。
 */
public final class TaskPanel {

    /** 页签标题。 */
    public static final String TAB_TITLE = "任务";
    /** 三页共用：左功能、右日志。 */
    private static final double SPLIT = 0.55;

    private TaskPanel() {}

    /**
     * 组装任务页。须在 CMD 页创建之后调用。
     *
     * @return 面板
     */
    public static JPanel create() {
        JTabbedPane logs = ViewUi.logTabs();
        Logs.bindTo(logs, () -> {
            Logs.bindExecutable(CleanLog.LOG_KEY, CleanLog.TAB_TITLE, LogCleaner::run);
            Logs.bindExecutable(Log.LOG_KEY, Log.TAB_TITLE, ClientDownloader::download);
            Logs.bindExecutable(DeployModule.LOG_KEY, DeployModule.TAB_TITLE, DeployModule::run);
            Logs.bindExecutable(Port.KEY, Port.TITLE, Port::queryInput);
            ResetTask.bind();
        });

        JTabbedPane pages = ViewUi.tabs();
        pages.addTab("常用任务", split(buildTop(logs), logPane(logs, "点按钮或下方执行。")));
        pages.addTab("下载日志", downloadPage());
        pages.addTab("同步到其他服", new SyncPanel());
        JPanel page = new JPanel(new BorderLayout());
        page.add(pages, BorderLayout.CENTER);
        Scheduler.start();
        return page;
    }

    /**
     * 左边功能，右边日志。
     *
     * @param form
     *            功能
     * @param logs
     *            日志
     * @return 分栏
     */
    private static JPanel split(JComponent form, JComponent logs) {
        JPanel page = new JPanel(new BorderLayout());
        ViewUi.page(page);
        page.add(ViewUi.splitH(form, logs, SPLIT), BorderLayout.CENTER);
        return page;
    }

    /**
     * 日志栏加底部执行、清空。
     *
     * @param logs
     *            页签
     * @param hint
     *            提示
     * @return 右侧
     */
    private static JPanel logPane(JTabbedPane logs, String hint) {
        JPanel pane = new JPanel(new BorderLayout(0, 4));
        pane.setOpaque(false);
        pane.add(logs, BorderLayout.CENTER);
        pane.add(Logs.execBar(logs, hint, null), BorderLayout.SOUTH);
        return pane;
    }

    /**
     * 左边条件与命中文件，右边本次下载日志。
     *
     * @return 页
     */
    private static JPanel downloadPage() {
        JTabbedPane logs = ViewUi.logTabs();
        Logs.bindTo(logs, () -> Logs.bindExecutable(Pull.LOG_KEY, Pull.TAB_TITLE, Pull::run));
        JPanel form = new JPanel(new BorderLayout(0, 6));
        form.setOpaque(false);
        form.add(ViewUi.compactCard("下载日志", RemoteJobs.panel()), BorderLayout.NORTH);
        form.add(RemoteJobs.queryPanel().hitCard(), BorderLayout.CENTER);
        return split(form, Logs.side(logs));
    }

    /**
     * 客户端、端口、定时、轮询。
     *
     * @param logs
     *            任务日志栏，轮询页签挂这里
     * @return 上区
     */
    private static JPanel buildTop(JTabbedPane logs) {
        JPanel client = ViewUi.stack(
            ViewUi.line(Logs.boundButton("客户端下载", Log.LOG_KEY), Logs.boundButton("解压并部署", DeployModule.LOG_KEY),
                Logs.boundButton("清理以前日志", CleanLog.LOG_KEY)),
            TaskFields.clientRow());
        JPanel grid = new JPanel(new GridBagLayout());
        grid.setOpaque(false);
        place(grid, ViewUi.compactCard("客户端", client), 0, 0, 1, 1, 1.45);
        place(grid, Port.card(), 1, 0, 1, 1, 0.75);
        place(grid, buildSchedule(), 0, 1, 2, 1, 0);
        place(grid, PollCmdPanel.form(logs), 0, 2, 2, 1, 0);
        place(grid, ResetTask.panel(), 0, 3, 2, 1, 0);
        // 权重全是 0 时，多出来的高度会拆到卡片上下两边。最后一行吃掉，空白只留在下面。
        GridBagConstraints rest = new GridBagConstraints();
        rest.gridy = 4;
        rest.gridwidth = 2;
        rest.weightx = 1;
        rest.weighty = 1;
        JPanel pad = new JPanel();
        pad.setOpaque(false);
        grid.add(pad, rest);
        return grid;
    }

    /**
     * 按内容高度放进格子，横向仍按权重分宽。
     *
     * @param grid
     *            上区
     * @param card
     *            卡片
     * @param x
     *            列
     * @param y
     *            行
     * @param w
     *            占列数
     * @param h
     *            占行数
     * @param weightx
     *            横向权重，0 表示不改列宽
     */
    private static void place(JPanel grid, JComponent card, int x, int y, int w, int h, double weightx) {
        GridBagConstraints gbc = new GridBagConstraints();
        gbc.gridx = x;
        gbc.gridy = y;
        gbc.gridwidth = w;
        gbc.gridheight = h;
        gbc.weightx = weightx;
        gbc.weighty = 0;
        gbc.fill = GridBagConstraints.HORIZONTAL;
        gbc.anchor = GridBagConstraints.NORTHWEST;
        gbc.insets = new Insets(y == 0 ? 0 : 4, x == 0 ? 0 : 6, 0, 0);
        grid.add(ViewUi.hug(card), gbc);
    }

    /**
     * 工作日 10:00。勾选才登记，默认只清日志。
     *
     * @return 一行
     */
    private static JPanel buildSchedule() {
        JPanel row = ViewUi.line(ViewUi.check("客户端下载", false, ClientDownloader::setScheduled),
            ViewUi.check("清理以前日志", true, LogCleaner::setScheduled));
        row.setToolTipText("勾着才在工作日 10:00 执行。默认只清日志。日志下载只手动。重启恢复默认。");
        return ViewUi.compactCard("定时 工作日 10:00", row);
    }
}
