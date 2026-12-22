package com.gamer.data.file.sync;

import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Component;
import java.awt.Container;
import java.awt.event.ActionListener;
import java.awt.event.FocusAdapter;
import java.awt.event.FocusEvent;
import java.io.File;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.function.Consumer;

import javax.swing.BoxLayout;
import javax.swing.JButton;
import javax.swing.JCheckBox;
import javax.swing.JComboBox;
import javax.swing.JFileChooser;
import javax.swing.JLabel;
import javax.swing.JOptionPane;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.JTabbedPane;
import javax.swing.JTextArea;
import javax.swing.JTextField;
import javax.swing.SwingWorker;

import com.gamer.data.file.cmd.Logs;
import com.gamer.data.file.cmd.TaskLogView;
import com.gamer.data.file.config.SshConfig;
import com.gamer.data.file.config.SyncConfig;
import com.gamer.data.file.keep.RowEdit;
import com.gamer.data.file.ssh.Ssh;
import com.gamer.data.file.sync.SyncFiles.Change;
import com.gamer.data.ui.ViewUi;

/** 单选服务、勾选文件、确认执行；确认窗口中的任务就是本次执行的快照。 */
public final class SyncPanel extends JPanel {

    /** Swing 序列化版本。 */
    private static final long serialVersionUID = 1L;
    /** 新增文件和成功状态。 */
    private static final Color SUCCESS = new Color(28, 145, 65);
    /** 内容不同的文件。 */
    private static final Color MODIFIED = new Color(180, 135, 0);
    /** 左右复用同一套连接表单。 */
    private final Side source = new Side(true);
    /** 目标连接。 */
    private final Side target = new Side(false);
    /** 当前服务；下拉顺序与 SERVICES 配置一致。 */
    private final JComboBox<String> serviceBox = new JComboBox<>();
    /** 当前服务的路径、文件与进程按钮。 */
    private final JPanel services = new JPanel(new BorderLayout());
    /** 当前服务的完整对比；null 表示需要刷新，不缓存其他服务。 */
    private List<Change> comparison;
    /** 是否展开当前服务的相同文件。 */
    private boolean showSame;
    /** 复用 CMD、任务页的日志和清空功能。 */
    private TaskLogView logView;
    /** 后台任务运行时冻结输入，防止混用两次配置。 */
    private boolean busy;
    /** 当前同步页，重载时刷新下拉。 */
    private static SyncPanel current;

    /** 创建同步页；连接、日志和后台执行均沿用现有工具。 */
    public SyncPanel() {
        super(new BorderLayout(6, 6));
        current = this;
        ViewUi.page(this);
        ViewUi.compactCombo(serviceBox);
        String saved = null;
        for (String[] row : SyncConfig.SERVICES) {
            serviceBox.addItem(row[0]);
            if (saved == null && SyncConfig.SELECTED.contains("service:" + row[0])) saved = row[0];
        }
        serviceBox.setSelectedItem(saved);
        serviceBox.addActionListener(e -> onService());
        JPanel controls = ViewUi.row(ViewUi.label("服务"), serviceBox,
            ViewUi.click("刷新文件", this::scan), ViewUi.click("同步文件", () -> run("sync", currentService())),
            ViewUi.click("一键停止全部", () -> run("stop", null)));
        JPanel form = new JPanel(new BorderLayout(0, 6));
        form.setOpaque(false);
        form.add(ViewUi.stack(ViewUi.topCards(source.panel(), target.panel()), controls), BorderLayout.NORTH);
        form.add(ViewUi.scroll(services), BorderLayout.CENTER);
        JTabbedPane logs = ViewUi.logTabs();
        Logs.bindTo(logs, () -> logView = Logs.bindLogView("sync-server", "同步", true));
        add(ViewUi.splitH(form, Logs.side(logs), 0.55), BorderLayout.CENTER);
        onService();
    }

    private String[] currentRow() {
        int index = serviceBox.getSelectedIndex();
        return index < 0 ? null : SyncConfig.SERVICES[index];
    }

    private String currentService() {
        String[] row = currentRow();
        return row == null ? null : row[0];
    }

    /** 服务单选，只保留一个服务选择键；切换后重新读取文件。 */
    private void onService() {
        SyncConfig.SELECTED.removeIf(key -> key.startsWith("service:"));
        if (currentService() != null) SyncConfig.SELECTED.add("service:" + currentService());
        showSame = false;
        scan();
    }

    private void log(String text) {
        Logs.appendLogChunk(logView, text);
    }

    /**
     * 按 SyncConfig.txt 重填连接和服务下拉。
     */
    public static void reloadFromConfig() {
        if (current == null) {
            return;
        }
        current.reloadNow();
    }

    /**
     * 重填下拉，不触发扫描。
     */
    private void reloadNow() {
        ActionListener[] listeners = serviceBox.getActionListeners();
        for (int i = 0; i < listeners.length; i++) {
            serviceBox.removeActionListener(listeners[i]);
        }
        serviceBox.removeAllItems();
        String saved = null;
        for (int i = 0; i < SyncConfig.SERVICES.length; i++) {
            String name = SyncConfig.SERVICES[i][0];
            serviceBox.addItem(name);
            if (saved == null && SyncConfig.SELECTED.contains("service:" + name)) {
                saved = name;
            }
        }
        if (saved != null) {
            serviceBox.setSelectedItem(saved);
        }
        source.refillQuiet();
        target.refillQuiet();
        for (int i = 0; i < listeners.length; i++) {
            serviceBox.addActionListener(listeners[i]);
        }
        comparison = null;
        render();
    }

    /** 连接或路径改变后，旧对比不能再用于勾选和执行。 */
    private void configurationChanged() {
        comparison = null;
        showSame = false;
        render();
        SyncConfig.save();
    }

    private void render() {
        services.removeAll();
        String[] row = currentRow();
        if (row != null) {
            JPanel files = new JPanel();
            files.setLayout(new BoxLayout(files, BoxLayout.Y_AXIS));
            files.setOpaque(false);
            if (comparison == null) {
                files.add(ViewUi.label(row[2].isEmpty() ? "目标目录待定" : "尚未对比，请刷新文件"));
            } else if (comparison.isEmpty()) {
                files.add(ViewUi.label("没有文件"));
            } else {
                int same = 0;
                for (Change file : comparison) {
                    if (file.kind == '=') same++;
                    else files.add(fileBox(row, file));
                }
                if (same > 0) {
                    files.add(ViewUi.click((showSame ? "收起无变化" : "更多无变化") + " (" + same + ")", () -> {
                        showSame = !showSame;
                        render();
                    }));
                    if (showSame) {
                        for (Change file : comparison) if (file.kind == '=') files.add(fileBox(row, file));
                    }
                }
            }
            JPanel body = ViewUi.stack(ViewUi.line(ViewUi.label("源"), edit(row, 1)),
                ViewUi.line(ViewUi.label("目标"), edit(row, 2)), files);
            if (SyncFiles.process(row[0])) {
                JPanel actions = SyncFiles.website(row[0])
                    ? ViewUi.line(ViewUi.click("发布", () -> run("publish", row[0])),
                        ViewUi.click("启动", () -> run("start", row[0])), ViewUi.click("停止", () -> run("stop", row[0])))
                    : ViewUi.line(ViewUi.click("启动", () -> run("start", row[0])),
                        ViewUi.click("停止", () -> run("stop", row[0])), ViewUi.click("重启", () -> run("restart", row[0])));
                body = ViewUi.stack(body, actions);
            }
            services.add(ViewUi.compactCard("文件：a 新增 / m 覆盖 / d 删除", body), BorderLayout.NORTH);
        }
        services.revalidate();
        services.repaint();
    }

    private JCheckBox fileBox(String[] row, Change file) {
        String key = fileKey(row, file);
        JCheckBox box = ViewUi.check(file.label(), SyncConfig.SELECTED.contains(key));
        if (file.kind != '=') box.setForeground(file.kind == 'a' ? SUCCESS : file.kind == 'm' ? MODIFIED : ViewUi.DANGER);
        box.addActionListener(e -> {
            if (box.isSelected()) SyncConfig.SELECTED.add(key);
            else SyncConfig.SELECTED.remove(key);
        });
        return box;
    }

    /** 路径在回车或失焦时提交；相同内容不重复保存和重建界面。 */
    private JTextField edit(String[] row, int column) {
        JTextField field = new JTextField(row[column], Math.max(8, Math.min(56, row[column].length())));
        ViewUi.compactField(field);
        field.setMaximumSize(field.getPreferredSize());
        Runnable save = () -> {
            String value = field.getText().trim();
            if (!row[column].equals(value)) {
                row[column] = value;
                configurationChanged();
            }
        };
        field.addActionListener(e -> save.run());
        field.addFocusListener(new FocusAdapter() {
            @Override
            public void focusLost(FocusEvent e) {
                save.run();
            }
        });
        return field;
    }

    /** 选择绑定两侧连接、目录和内容摘要，不能套用到其他服或其他版本。 */
    private String fileKey(String[] row, Change file) {
        return "file:" + source.identity() + "|" + target.identity() + "|" + row[0] + "|" + row[1]
            + "|" + row[2] + "|" + file.key();
    }

    /** 一次只读取当前服务；确认和执行不再扫描整目录。 */
    private void scan() {
        comparison = null;
        render();
        String[] selected = currentRow();
        if (selected == null) return;
        String[] row = selected.clone();
        if (row[2].trim().isEmpty()) {
            log("[待定] " + row[0] + " 目标目录还空着\n");
            return;
        }
        SshConfig.Conn from = source.connection();
        SshConfig.Conn to = target.connection();
        if (from == null || to == null) return;
        work(() -> {
            try (Ssh left = new Ssh(from); Ssh right = new Ssh(to)) {
                return SyncFiles.compare(left, right, row, this::log);
            }
        }, files -> {
            comparison = files;
            log("[成功] 对比 " + row[0] + "\n");
            render();
        });
    }

    private static String label(String action) {
        switch (action) {
            case "start": return "启动";
            case "stop": return "停止";
            case "restart": return "重启（先停再起）";
            case "publish": return "发布";
            default: return "同步文件";
        }
    }

    /** 确认窗口与执行共用同一份局部快照，不保留可重复使用的全局计划。 */
    private void run(String action, String service) {
        List<Job> jobs = jobs(action, service);
        if (jobs.isEmpty()) return;
        JTextArea area = new JTextArea(describe(jobs), 12, 48);
        area.setEditable(false);
        area.setFont(ViewUi.FONT);
        int choice = JOptionPane.showConfirmDialog(this, new JScrollPane(area), "确认" + label(action),
            JOptionPane.OK_CANCEL_OPTION, JOptionPane.PLAIN_MESSAGE);
        if (choice == JOptionPane.OK_OPTION) execute(jobs);
        else log("已取消\n");
    }

    /** 单项操作用所选服务；一键停止沿用当前版本的全部进程服务范围。 */
    private List<Job> jobs(String action, String service) {
        List<Job> jobs = new ArrayList<>();
        if (service == null && !"stop".equals(action)) {
            log("请先选择服务\n");
            return jobs;
        }
        boolean files = "sync".equals(action) || "publish".equals(action);
        SshConfig.Conn from = files ? source.connection() : null;
        SshConfig.Conn to = target.connection();
        if (to == null || files && from == null) return jobs;
        for (String[] row : SyncConfig.SERVICES) {
            if (service != null && !service.equals(row[0]) || !files && !SyncFiles.process(row[0])) continue;
            if (row[2].trim().isEmpty()) {
                log("[待定] " + row[0] + " 目标目录还空着\n");
                continue;
            }
            Job job = new Job(row, from, to, label(action));
            if (files && comparison != null && row[0].equals(currentService())) {
                for (Change file : comparison) if (SyncConfig.SELECTED.contains(fileKey(row, file))) job.files.add(file);
            }
            if (!"sync".equals(action)) {
                try {
                    job.command = SyncFiles.control(row[2], action, row);
                } catch (RuntimeException e) {
                    job.error = e.getMessage();
                }
            }
            if (!job.files.isEmpty() || !job.command.isEmpty() || !job.error.isEmpty()) jobs.add(job);
        }
        if (jobs.isEmpty()) log("没有勾选文件\n");
        else if (jobs.stream().noneMatch(job -> job.error.isEmpty())) {
            log(describe(jobs));
            jobs.clear();
        }
        return jobs;
    }

    private static String describe(List<Job> jobs) {
        StringBuilder text = new StringBuilder();
        for (Job job : jobs) {
            for (Change file : job.files) text.append(file.describe(job.row));
            if (!job.command.isEmpty()) text.append(job.action).append(' ').append(job.row[0]).append('\n').append(job.command);
            if (!job.error.isEmpty()) text.append("[失败] ").append(job.row[0]).append(' ').append(job.error).append('\n');
        }
        return text.toString();
    }

    /** 每服务单独记结果；配置错误项不连接远端，也不能被标为执行成功。 */
    private void execute(List<Job> jobs) {
        work(() -> {
            for (Job job : jobs) {
                if (!job.error.isEmpty()) {
                    log("[失败] " + job.row[0] + " " + job.error + "\n");
                    continue;
                }
                boolean needsSource = job.files.stream().anyMatch(file -> file.kind != 'd');
                try (Ssh left = needsSource ? new Ssh(job.source) : null; Ssh right = new Ssh(job.target)) {
                    log(job.action + " " + job.row[0] + "\n");
                    for (Change file : job.files) SyncFiles.copy(left, right, job.row, file, this::log);
                    if (!job.command.isEmpty()) {
                        SyncFiles.record(job.action + " " + job.row[0], right.execute(job.command), this::log);
                    }
                } catch (Exception e) {
                    log("[失败] " + job.row[0] + " " + e.getMessage() + "\n");
                }
            }
            return null;
        }, ignored -> render());
    }

    /** 后台执行期间只冻结原先可用的输入，完成后恢复；日志继续沿用公共组件。 */
    private <T> void work(Callable<T> task, Consumer<T> done) {
        if (busy) {
            log("上一项还在进行\n");
            return;
        }
        busy = true;
        List<Component> disabled = new ArrayList<>();
        disable(this, disabled);
        new SwingWorker<T, Void>() {
            @Override
            protected T doInBackground() throws Exception {
                return task.call();
            }

            @Override
            protected void done() {
                busy = false;
                for (Component component : disabled) component.setEnabled(true);
                try {
                    done.accept(get());
                } catch (Exception e) {
                    Throwable cause = e.getCause() == null ? e : e.getCause();
                    log("[失败] " + cause.getMessage() + "\n");
                }
            }
        }.execute();
    }

    private static void disable(Container parent, List<Component> disabled) {
        for (Component component : parent.getComponents()) {
            if (component.isEnabled() && (component instanceof JButton || component instanceof JCheckBox
                || component instanceof JComboBox || component instanceof JTextField)) {
                disabled.add(component);
                component.setEnabled(false);
            }
            if (component instanceof Container) disable((Container)component, disabled);
        }
    }

    /** 地址、认证统一在连接管理编辑；页面只显示摘要和密钥文件名。 */
    private final class Side {
        /** true 为源。 */
        private final boolean left;
        /** 连接选择。 */
        private final JComboBox<String> names = new JComboBox<>();
        /** 当前地址与密钥摘要。 */
        private final JPanel fields = new JPanel(new BorderLayout());
        /** 连接测试结果。 */
        private final JLabel result = ViewUi.label("未测试");

        private Side(boolean left) { this.left = left; }
        private String[][] rows() { return left ? SyncConfig.SOURCES : SyncConfig.TARGETS; }
        private String prefix() { return left ? "source:" : "target:"; }
        private String[] row() { return rows()[Math.max(0, names.getSelectedIndex())]; }

        private SshConfig.Conn connection() {
            try {
                return SyncConfig.connection(row());
            } catch (IllegalArgumentException e) {
                result.setText("配置无效");
                log("[失败] " + (left ? "源" : "目标") + "连接 " + e.getMessage() + "\n");
                return null;
            }
        }

        private String identity() {
            String[] row = row();
            return row[0] + "@" + row[1] + ":" + row[2] + ":" + row[3];
        }

        private JPanel panel() {
            fill();
            names.addActionListener(e -> {
                SyncConfig.SELECTED.removeIf(key -> key.startsWith(prefix()));
                SyncConfig.SELECTED.add(prefix() + row()[0]);
                showFields();
                configurationChanged();
            });
            return ViewUi.compactCard(left ? "源" : "目标", ViewUi.stack(
                ViewUi.line(names, ViewUi.click("连接管理", this::manage), ViewUi.click("测试连接", this::test), result), fields));
        }

        private void refillQuiet() {
            ActionListener[] listeners = names.getActionListeners();
            for (int i = 0; i < listeners.length; i++) {
                names.removeActionListener(listeners[i]);
            }
            fill();
            for (int i = 0; i < listeners.length; i++) {
                names.addActionListener(listeners[i]);
            }
        }

        private void fill() {
            names.removeAllItems();
            for (String[] row : rows()) names.addItem(row[0]);
            for (String[] row : rows()) if (SyncConfig.SELECTED.contains(prefix() + row[0])) names.setSelectedItem(row[0]);
            showFields();
        }

        private void showFields() {
            String[] row = row();
            String resolved = SshConfig.resolveKey(row[5]);
            JLabel key = ViewUi.label(row[5].isEmpty() ? "密码登录" : new File(resolved).getName());
            key.setToolTipText(row[5].isEmpty() ? "在连接管理中修改认证" : resolved);
            JButton choose = ViewUi.click("选择密钥", () -> {
                File sshDir = SshConfig.sshDir();
                JFileChooser chooser = new JFileChooser(sshDir.isDirectory() ? sshDir : sshDir.getParentFile());
                if (!resolved.isEmpty()) {
                    chooser.setSelectedFile(new File(resolved));
                }
                if (chooser.showOpenDialog(SyncPanel.this) == JFileChooser.APPROVE_OPTION) {
                    row[5] = SshConfig.storeKey(chooser.getSelectedFile());
                    showFields();
                    configurationChanged();
                }
            });
            result.setText("未测试");
            result.setForeground(ViewUi.HINT);
            fields.setOpaque(false);
            fields.removeAll();
            fields.add(ViewUi.stack(ViewUi.line(ViewUi.label(row[3] + "@" + row[1] + ":" + row[2])),
                ViewUi.line(key, choose)), BorderLayout.CENTER);
            fields.revalidate();
            fields.repaint();
        }

        /** 复用原有表格管理新增和修改，整表校验通过后才替换。 */
        private void manage() {
            String[][] edited = RowEdit.open(SyncPanel.this, left ? "源连接" : "目标连接",
                new String[] {"名称", "地址", "端口", "用户", "密码", "密钥文件路径"}, rows(), 2, 1, 1);
            if (edited == null) return;
            try {
                for (String[] row : edited) SyncConfig.connection(row);
            } catch (IllegalArgumentException e) {
                log("[失败] 连接 " + e.getMessage() + "\n");
                return;
            }
            if (left) SyncConfig.SOURCES = edited;
            else SyncConfig.TARGETS = edited;
            // 刷新下拉时暂停监听，避免空列表或恢复选择触发多次保存。
            ActionListener[] listeners = names.getActionListeners();
            for (ActionListener listener : listeners) names.removeActionListener(listener);
            fill();
            for (ActionListener listener : listeners) names.addActionListener(listener);
            configurationChanged();
        }

        private void test() {
            SshConfig.Conn conn = connection();
            if (conn == null) return;
            work(() -> {
                try (Ssh ssh = new Ssh(conn)) {
                    SyncFiles.record((left ? "源" : "目标") + " 测试连接", ssh.execute("printf 'SSH_OK\\n'\n"), SyncPanel.this::log);
                    return true;
                } catch (Exception e) {
                    log("[失败] 测试连接 " + e.getMessage() + "\n");
                    return false;
                }
            }, success -> {
                result.setText(success ? "成功" : "失败（见日志）");
                result.setForeground(success ? SUCCESS : ViewUi.DANGER);
            });
        }
    }

    /** 确认后只读的服务快照，源连接仅在复制文件时使用。 */
    private static final class Job {
        /** 服务配置副本。 */
        private final String[] row;
        /** 源认证快照，进程操作可为空。 */
        private final SshConfig.Conn source;
        /** 目标认证快照。 */
        private final SshConfig.Conn target;
        /** 本次操作名。 */
        private final String action;
        /** 本次明确勾选的文件。 */
        private final List<Change> files = new ArrayList<>();
        /** 进程或发布命令。 */
        private String command = "";
        /** 配置错误，确认时展示且执行时单独记失败。 */
        private String error = "";

        private Job(String[] row, SshConfig.Conn source, SshConfig.Conn target, String action) {
            this.row = row.clone();
            this.source = source;
            this.target = target;
            this.action = action;
        }
    }
}
