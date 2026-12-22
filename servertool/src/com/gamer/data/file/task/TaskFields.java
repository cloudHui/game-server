package com.gamer.data.file.task;

import java.awt.Dimension;

import javax.swing.JComboBox;
import javax.swing.JPanel;
import javax.swing.JTextField;
import javax.swing.event.DocumentEvent;
import javax.swing.event.DocumentListener;

import com.gamer.data.file.client.download.ClientDownloader;
import com.gamer.data.file.client.download.Log;
import com.gamer.data.file.cmd.TaskLogView;
import com.gamer.data.file.config.SshConfig;
import com.gamer.data.file.keep.RowEdit;
import com.gamer.data.file.report.RemoteJobs;
import com.gamer.data.ui.ViewUi;

/**
 * 任务页输入：测服连接下拉 / 客户端下载。改动写回对应 txt。
 */
public final class TaskFields {

    /** 客户端下载五个输入框。 */
    private static JTextField[] clientFields;
    /** 测服连接。 */
    private static JComboBox<String> serverCombo;
    /** 正在用配置回填输入框，避免回填再写文件。 */
    private static boolean applying;

    private TaskFields() {}

    /**
     * 公共 SSH：连接下拉和编辑。
     *
     * @return 一行
     */
    public static JPanel sshConnRow() {
        ensureInit();
        return ViewUi.line(ViewUi.label("连接"), serverCombo, ViewUi.click("编辑", TaskFields::editServers));
    }

    /**
     * 客户端下载参数分两行，避免日期和计数框被端口卡片挤窄。
     *
     * @return 两行参数
     */
    public static JPanel clientRow() {
        ensureInit();
        JTextField[] f = clientFields;
        return ViewUi.stack(
            ViewUi.line(ViewUi.label("日期"), f[0], ViewUi.label("构建号"), f[1], ViewUi.label("序号"), f[2]),
            ViewUi.line(ViewUi.label("+构建"), f[3], ViewUi.label("+序号"), f[4]));
    }

    /**
     * 当前下拉选中的连接。
     *
     * @return 连接
     */
    public static SshConfig.Conn resolveSshConn() {
        ensureInit();
        return SshConfig.Conn.defaults();
    }

    /**
     * 客户端五个输入框的当前文本。须在界面线程调用。
     *
     * @return 日期、构建号、序号、+构建、+序号
     */
    public static String[] clientTexts() {
        ensureInit();
        String[] texts = new String[clientFields.length];
        for (int i = 0; i < clientFields.length; i++) {
            texts[i] = clientFields[i].getText().trim();
        }
        return texts;
    }

    /**
     * 按当前输入框解析客户端下载参数，非法项回退默认值并一次写回输入框。
     *
     * @param logView
     *            下载日志页签
     * @return 解析后的下载参数
     */
    public static ClientDownloader.Params resolveClientDownloadParams(TaskLogView logView) {
        ensureInit();
        final String[] texts = new String[clientFields.length];
        ViewUi.edtWait(() -> {
            for (int i = 0; i < clientFields.length; i++) {
                texts[i] = clientFields[i].getText();
            }
        });
        ClientDownloader.ParseResult parsed = ClientDownloader.parseFields(texts);
        if (!parsed.warnings.isEmpty()) {
            ViewUi.edtWait(() -> applyClientTexts(parsed.fieldTexts));
            for (String warning : parsed.warnings) {
                Log.append(logView, warning);
            }
        }
        return parsed.params;
    }

    /**
     * 初始化控件。
     */
    private static void ensureInit() {
        if (clientFields != null) {
            return;
        }
        clientFields = new JTextField[] {InputFields.text(10, null), InputFields.text(4, null),
            InputFields.text(4, null), InputFields.text(4, null), InputFields.text(4, null)};
        serverCombo = new JComboBox<>();
        ViewUi.compactCombo(serverCombo);
        serverCombo.setPreferredSize(new Dimension(140, 26));
        serverCombo.addActionListener(e -> onServer());
        applyClientTexts(ClientDownloader.getDefaults().toFieldTexts());
        for (JTextField clientField : clientFields) {
            clientField.getDocument().addDocumentListener(new ClientWatch());
        }
        refillServers(SshConfig.currentName());
    }

    /**
     * 编辑全部测服连接。取消不改。
     */
    private static void editServers() {
        String[] headers = {"名字", "地址", "端口", "用户", "密码", "密钥", "区服根"};
        String[][] rows = RowEdit.open(serverCombo, "测服连接", headers, SshConfig.grid(), 2, 1, 1);
        if (rows == null) {
            return;
        }
        String selected = (String)serverCombo.getSelectedItem();
        SshConfig.replace(rows);
        refillServers(selected);
    }

    /**
     * 按下拉名字重填，并选中原来的名字；没有则第一条。
     *
     * @param selected
     *            希望选中的名字
     */
    private static void refillServers(String selected) {
        String[][] rows = SshConfig.grid();
        serverCombo.removeAllItems();
        int index = 0;
        for (int i = 0; i < rows.length; i++) {
            serverCombo.addItem(rows[i][0]);
            if (rows[i][0].equals(selected)) {
                index = i;
            }
        }
        serverCombo.setSelectedIndex(index);
        onServer();
    }

    /**
     * 把下拉同步到当前连接，并刷新日志目录。
     */
    private static void onServer() {
        int index = serverCombo.getSelectedIndex();
        if (index < 0) {
            return;
        }
        SshConfig.select(index);
        RemoteJobs.queryPanel().refreshServer();
    }

    /**
     * 按当前配置重填测服下拉和客户端输入。
     */
    public static void reloadFromConfig() {
        if (clientFields == null) {
            return;
        }
        applying = true;
        try {
            applyClientTexts(ClientDownloader.getDefaults().toFieldTexts());
            refillServers(SshConfig.currentName());
        } finally {
            applying = false;
        }
    }

    /**
     * 客户端输入写回 ClientConfig.txt。
     */
    private static void rememberClient() {
        if (applying || clientFields == null) {
            return;
        }
        ClientDownloader.remember(clientTexts());
    }

    /**
     * 客户端输入一改就写回配置文件。
     */
    private static final class ClientWatch implements DocumentListener {

        /** 输入时写回。 */
        @Override
        public void insertUpdate(DocumentEvent event) {
            rememberClient();
        }

        /** 删除时写回。 */
        @Override
        public void removeUpdate(DocumentEvent event) {
            rememberClient();
        }

        /** 属性变化时同样写回。 */
        @Override
        public void changedUpdate(DocumentEvent event) {
            rememberClient();
        }
    }

    /**
     * 写回客户端输入。
     *
     * @param texts
     *            五个框
     */
    private static void applyClientTexts(String[] texts) {
        applying = true;
        try {
            for (int i = 0; i < clientFields.length; i++) {
                clientFields[i].setText(texts[i]);
            }
        } finally {
            applying = false;
        }
    }
}
