package com.gamer.data.file.report;

import javax.swing.JButton;
import javax.swing.JPanel;

import com.gamer.data.file.cmd.Logs;
import com.gamer.data.file.task.LogQueryPanel;
import com.gamer.data.file.task.TaskFields;
import com.gamer.data.ui.ViewUi;

/**
 * 下载日志：连接行、列出按钮和查日志选项。
 */
public final class RemoteJobs {

    /** 唯一的查日志面板。 */
    private static final LogQueryPanel QUERY = new LogQueryPanel();

    private RemoteJobs() {}

    /**
     * @return 连接、操作按钮，以及全部服务目录
     */
    public static JPanel panel() {
        JButton run = ViewUi.primary(Logs.boundButton("列出大小", Pull.LOG_KEY));
        return ViewUi.stack(ViewUi.line(TaskFields.sshConnRow(), run, QUERY.actions()), QUERY.options());
    }

    /**
     * @return 查日志面板，供读勾选和刷新路径
     */
    public static LogQueryPanel queryPanel() {
        return QUERY;
    }
}
