package com.gamer.data.file.poll;

import java.io.File;

import javax.swing.JButton;
import javax.swing.JFileChooser;
import javax.swing.JOptionPane;
import javax.swing.JPanel;
import javax.swing.JTabbedPane;
import javax.swing.JTextField;
import javax.swing.SwingUtilities;

import com.gamer.data.file.cmd.Logs;
import com.gamer.data.file.cmd.TaskLogView;
import com.gamer.data.ui.ViewUi;

/**
 * 间隔轮询命令：挂到任务页日志栏，命中关键字后通知并结束。
 */
public final class PollCmdPanel {

    /** 常驻日志键。 */
    private static final String LOG_KEY = "POLL_CMD";
    /** 共用日志视图。 */
    private TaskLogView logView;
    /** 当前任务，仅在 EDT 读写；结束前禁止重启。 */
    private PollCmdTask current;
    /** 运行期间禁用开始，避免重复创建会话。 */
    private final JButton start = ViewUi.click("开始", this::onStart);
    /** 停止所属任务，保留常驻日志。 */
    private final JButton stop = ViewUi.danger(ViewUi.click("停止", this::onStop));
    /** 工作目录。 */
    private final JTextField pathField = new JTextField(14);
    /** cmd 命令。 */
    private final JTextField cmdField = new JTextField(10);
    /** 间隔秒。 */
    private final JTextField intervalField = new JTextField("60", 3);
    /** 期望关键字。 */
    private final JTextField keywordField = new JTextField(8);

    private PollCmdPanel() {}

    /**
     * 把新建轮询表单挂到共用日志页签栏（关程序即丢）。
     *
     * @param hostTabs
     *            任务页日志栏
     * @return 表单
     */
    public static JPanel form(JTabbedPane hostTabs) {
        PollCmdPanel panel = new PollCmdPanel();
        Logs.bindTo(hostTabs, () -> {
            Logs.bindExecutable(LOG_KEY, "轮询", panel::onStart);
            panel.logView = Logs.bindLogView(LOG_KEY, "轮询", false);
        });
        panel.logView.trackLastSuccessDuration = false;
        Logs.setLogPhaseDetail(panel.logView, "空闲");
        panel.stop.setEnabled(false);
        Logs.addStatusAction(panel.logView, panel.stop);
        return panel.buildForm();
    }

    private JPanel buildForm() {
        ViewUi.compactField(pathField);
        ViewUi.compactField(cmdField);
        ViewUi.compactField(intervalField);
        ViewUi.compactField(keywordField);
        JPanel body = ViewUi.line(ViewUi.label("目录"), ViewUi.fillX(pathField), ViewUi.click("选择", this::browse),
            ViewUi.label("命令"), ViewUi.fillX(cmdField), ViewUi.label("间隔"), intervalField, ViewUi.label("关键字"),
            keywordField, start);
        return ViewUi.compactCard("轮询（关程序即丢）", body);
    }

    private void browse() {
        JFileChooser chooser = new JFileChooser(pathField.getText().trim());
        chooser.setFileSelectionMode(JFileChooser.DIRECTORIES_ONLY);
        if (chooser.showOpenDialog(pathField) == JFileChooser.APPROVE_OPTION) {
            pathField.setText(chooser.getSelectedFile().getAbsolutePath());
        }
    }

    private void onStart() {
        if (current != null) {
            return;
        }
        PollCmdTask task = parseForm();
        if (task == null) {
            return;
        }
        current = task;
        start.setEnabled(false);
        stop.setEnabled(true);
        Logs.setExecuteEnabled(logView, false);
        Logs.bindLogView(LOG_KEY, "轮询", true);
        PollCmdEngine.start(task, () -> SwingUtilities.invokeLater(() -> {
            current = null;
            start.setEnabled(true);
            stop.setEnabled(false);
            Logs.setExecuteEnabled(logView, true);
        }));
    }

    private void onStop() {
        if (current != null) {
            PollCmdUi.setStatus(current, "停止中");
            current.cancel();
            stop.setEnabled(false);
        }
    }

    /** 校验并构造任务；失败弹窗并返回 null。 */
    private PollCmdTask parseForm() {
        String path = pathField.getText().trim();
        String cmd = cmdField.getText().trim();
        String keyword = keywordField.getText().trim();
        int interval;
        try {
            interval = Integer.parseInt(intervalField.getText().trim());
        } catch (NumberFormatException e) {
            alert("间隔必须是正整数秒");
            return null;
        }
        File dir = new File(path);
        if (path.isEmpty() || !dir.isDirectory()) {
            alert("请填写有效工作目录");
            return null;
        }
        if (cmd.isEmpty()) {
            alert("请填写 cmd 命令");
            return null;
        }
        if (interval <= 0) {
            alert("间隔必须大于 0");
            return null;
        }
        if (keyword.isEmpty()) {
            alert("请填写期望关键字");
            return null;
        }
        return new PollCmdTask(dir, cmd, interval, keyword, logView);
    }

    private void alert(String msg) {
        JOptionPane.showMessageDialog(pathField.getTopLevelAncestor(), msg, "提示", JOptionPane.WARNING_MESSAGE);
    }
}
