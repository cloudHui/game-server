package com.gamer.data.file.poll;

import java.time.LocalTime;
import java.time.format.DateTimeFormatter;

import javax.swing.JOptionPane;
import javax.swing.SwingUtilities;

import com.gamer.data.file.cmd.Logs;

/** 轮询输出接入公共日志，后台完成不切换页签。 */
final class PollCmdUi {
    /** 日志时间格式，线程安全。 */
    private static final DateTimeFormatter TIME = DateTimeFormatter.ofPattern("HH:mm:ss");

    private PollCmdUi() {}

    static void append(PollCmdTask task, String line) {
        Logs.appendLog(task.logView, LocalTime.now().format(TIME) + " " + line);
    }

    static void setStatus(PollCmdTask task, String status) {
        Logs.setLogPhaseDetail(task.logView, status);
    }

    /** 命中后通知；用户已停止时不再弹出迟到的提示。 */
    static void notifyHit(PollCmdTask task) {
        SwingUtilities.invokeLater(() -> {
            if (!task.cancelled.get()) {
                JOptionPane.showMessageDialog(null,
                    "轮询命中关键字：" + task.keyword + "\n命令：" + task.command,
                    "轮询完成", JOptionPane.INFORMATION_MESSAGE);
            }
        });
    }
}
