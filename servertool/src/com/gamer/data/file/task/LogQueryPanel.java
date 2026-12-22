package com.gamer.data.file.task;

import java.awt.BorderLayout;
import java.awt.Component;
import java.awt.Dimension;
import java.awt.GridBagConstraints;
import java.awt.GridBagLayout;
import java.awt.GridLayout;
import java.awt.Insets;
import java.awt.event.FocusAdapter;
import java.awt.event.FocusEvent;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

import javax.swing.BoxLayout;
import javax.swing.JCheckBox;
import javax.swing.JComponent;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.JTextField;
import javax.swing.Scrollable;

import com.gamer.data.file.cmd.Logs;
import com.gamer.data.file.cmd.TaskLogView;
import com.gamer.data.file.config.SshConfig;
import com.gamer.data.file.report.Hit;
import com.gamer.data.file.report.LogQuery;
import com.gamer.data.file.report.Pull;
import com.gamer.data.ui.ViewUi;

/**
 * 查日志：先列出大小，勾选后再下载。
 */
public final class LogQueryPanel {

    /** 起始日期，空则昨天。 */
    private final JTextField fromField = InputFields.date(true);
    /** 截止日期，空则今天。 */
    private final JTextField toField = InputFields.date(false);
    /** 内容关键字。空格分隔，同一行都要包含。 */
    private final JTextField keywordField = InputFields.text(18, "内容关键字，空格表示同一行都要包含");
    /** 远端暂存父目录。 */
    private final JTextField stageField = InputFields.text(22, "远端暂存目录");
    /** 本机下载目录。 */
    private final JTextField localField = InputFields.text(22, "本机下载目录");
    /** 服务勾选，默认都不勾。 */
    private final JCheckBox[] sourceBoxes;
    /** 日志目录，可改。 */
    private final JTextField[] logFields;
    /** nohup 目录，可改。空则不扫。 */
    private final JTextField[] extraFields;
    /** 下载后汇总。默认不勾。 */
    private final JCheckBox statsCheck = ViewUi.check("活跃统计", false);
    /** 服务行，切换连接后按有没有 nohup 重排。 */
    private final JPanel services = new JPanel();
    /** 命中文件，默认不勾。 */
    private final JPanel files = new JPanel();
    /** 当前勾选行。 */
    private final List<Row> rows = new ArrayList<>();
    /** 列出时的查询，下载沿用；仅在界面线程读写。 */
    private LogQuery listed;
    /** 连接每刷新一次递增，用于丢弃切服或编辑连接前发出的查询结果。仅在界面线程读写。 */
    private int serverVersion;
    /** 选项区。 */
    private final JPanel optionPanel;

    /**
     * 组装日期、服务目录和文件列表。
     */
    public LogQueryPanel() {
        SshConfig.Source[] sources = SshConfig.SOURCES;
        sourceBoxes = new JCheckBox[sources.length];
        logFields = new JTextField[sources.length];
        extraFields = new JTextField[sources.length];
        for (int i = 0; i < sources.length; i++) {
            sourceBoxes[i] = ViewUi.check(sources[i].label, sources[i].defaultOn);
            logFields[i] = path("日志目录", sources[i].logDir);
            extraFields[i] = path("nohup 目录，空则不扫", sources[i].nohupDir);
            watch(i);
        }
        stageField.setText(SshConfig.STAGE);
        localField.setText(SshConfig.localLog().getAbsolutePath());
        ViewUi.fillX(keywordField);
        ViewUi.fillX(stageField);
        ViewUi.fillX(localField);
        services.setLayout(new BoxLayout(services, BoxLayout.Y_AXIS));
        services.setOpaque(false);
        files.setLayout(new GridLayout(0, 2, 8, 2));
        files.setOpaque(false);
        fillServices();
        optionPanel = ViewUi.stack(dates(), dirs(), services);
    }

    /**
     * @return 日期、目录和服务选项
     */
    public JComponent options() {
        return optionPanel;
    }

    /**
     * 命中文件。放在下载页剩余高度里。
     *
     * @return 卡片
     */
    public JComponent hitCard() {
        return ViewUi.compactCard("命中文件", scroll(files, 160));
    }

    /**
     * 顶栏按钮：全选、全不选、下载勾选、活跃统计。
     *
     * @return 一行
     */
    public JComponent actions() {
        return ViewUi.line(ViewUi.click("全选", () -> pick(true)), ViewUi.click("全不选", () -> pick(false)),
            ViewUi.click("下载勾选", this::fetch), statsCheck);
    }

    /**
     * 勾上或清掉当前列出的全部文件。
     *
     * @param on
     *            是否选中
     */
    private void pick(boolean on) {
        for (Row row : rows) {
            row.box.setSelected(on);
        }
    }

    /**
     * 列出命中文件。
     *
     * @throws Exception
     *             失败
     */
    public void execute() throws Exception {
        LogQuery.Draft draft = new LogQuery.Draft();
        int[] version = new int[1];
        ViewUi.edtWait(() -> {
            commitAll();
            fill(draft);
            version[0] = serverVersion;
            listed = null;
            showHits(Collections.emptyList());
        });
        LogQuery query = draft.build();
        List<Hit> hits = Pull.listNow(query);
        ViewUi.edtWait(() -> {
            // 请求期间可能切服，旧连接的文件不能回填到新连接界面。
            if (version[0] == serverVersion) {
                listed = query;
                showHits(hits);
            }
        });
    }

    /**
     * 切换连接后，显示这台连接保存过的目录。勾选不写入源码。
     */
    public void refreshServer() {
        serverVersion++;
        SshConfig.Source[] now = SshConfig.sourcesNow();
        String server = SshConfig.currentName();
        for (int i = 0; i < logFields.length && i < now.length; i++) {
            setPath(logFields[i], SshConfig.dir(now[i].id, now[i].logDir, true), server);
            setPath(extraFields[i], SshConfig.dir(now[i].id, now[i].nohupDir, false), server);
            sourceBoxes[i].setToolTipText(logFields[i].getText());
        }
        fillServices();
        listed = null;
        showHits(Collections.emptyList());
    }

    /**
     * 在界面线程把控件写进稿。
     *
     * @param draft
     *            稿
     */
    private void fill(LogQuery.Draft draft) {
        draft.from = fromField.getText().trim();
        draft.to = toField.getText().trim();
        draft.keywords = LogQuery.words(keywordField.getText());
        draft.stage = stageField.getText().trim();
        draft.localDir = localField.getText().trim();
        draft.stats = statsCheck.isSelected();
        draft.roots = roots();
        draft.conn = TaskFields.resolveSshConn();
    }

    /**
     * 勾选的服务。必须在界面线程调用。
     *
     * @return 服务
     */
    private List<LogQuery.Root> roots() {
        List<LogQuery.Root> roots = new ArrayList<>();
        SshConfig.Source[] sources = SshConfig.SOURCES;
        for (int i = 0; i < sourceBoxes.length; i++) {
            if (!sourceBoxes[i].isSelected()) {
                continue;
            }
            roots.add(new LogQuery.Root(sources[i].outName, logFields[i].getText(), extraFields[i].getText(),
                sources[i].resin));
        }
        return roots;
    }

    /**
     * 下载列出时勾选的文件。
     */
    private void fetch() {
        TaskLogView logView = Logs.bindLogView(Pull.LOG_KEY, Pull.TAB_TITLE, false);
        if (listed == null) {
            Logs.appendLog(logView, "请先列出大小");
            return;
        }
        List<Hit> picked = selected();
        if (picked.isEmpty()) {
            Logs.appendLog(logView, "请勾选要下载的文件");
            return;
        }
        Pull.fetch(listed, picked);
    }

    /**
     * 必须在界面线程调用。
     *
     * @return 勾选的文件
     */
    private List<Hit> selected() {
        List<Hit> picked = new ArrayList<>();
        for (Row row : rows) {
            if (row.box.isSelected()) {
                picked.add(row.hit);
            }
        }
        return picked;
    }

    /**
     * 换成这一次的命中，勾选全部清掉。
     *
     * @param hits
     *            命中
     */
    private void showHits(List<Hit> hits) {
        rows.clear();
        files.removeAll();
        for (Hit hit : hits) {
            JCheckBox box = ViewUi.check(hit.label(), false);
            rows.add(new Row(box, hit));
            files.add(box);
        }
        files.revalidate();
        files.repaint();
    }

    /**
     * @return 日期和关键字
     */
    private JPanel dates() {
        return ViewUi.line(ViewUi.label("从"), fromField, ViewUi.label("至"), toField, ViewUi.label("条件"),
            keywordField);
    }

    /**
     * 远端暂存放压缩包，下载成功后删除。本机下载是解压目录。
     *
     * @return 两行目录
     */
    private JPanel dirs() {
        return ViewUi.line(hint("远端暂存", "压缩包先放这里，下载成功后连同本次目录删除"), stageField,
            hint("本机下载", "解压到这里，只覆盖同名文件"), localField);
    }

    /**
     * 按当前路径重画服务行。没有 nohup 的不放那一栏。
     */
    private void fillServices() {
        services.removeAll();
        for (int i = 0; i < sourceBoxes.length; i++) {
            services.add(serviceRow(i));
        }
        services.revalidate();
        services.repaint();
    }

    /**
     * @param index
     *            服务下标
     * @return 一行服务
     */
    private JPanel serviceRow(int index) {
        JPanel row = new JPanel(new GridBagLayout());
        row.setOpaque(false);
        row.setAlignmentX(Component.LEFT_ALIGNMENT);
        put(row, sourceBoxes[index], 0, 0);
        put(row, hint("日志", "统一日志目录，按文件名日期再按关键字"), 1, 0);
        put(row, logFields[index], 2, 1);
        if (hasNohup(index)) {
            put(row, hint("nohup", "只收 nohup*，不按日期筛"), 3, 0);
            put(row, extraFields[index], 4, 1);
        }
        Dimension pref = row.getPreferredSize();
        row.setMaximumSize(new Dimension(Integer.MAX_VALUE, pref.height));
        return row;
    }

    /**
     * @param index
     *            服务下标
     * @return 这条服务有 nohup 目录
     */
    private boolean hasNohup(int index) {
        return !extraFields[index].getText().trim().isEmpty();
    }

    /**
     * @param row
     *            行
     * @param child
     *            控件
     * @param x
     *            列
     * @param weight
     *            横向权重，0 为标签
     */
    private static void put(JPanel row, Component child, int x, double weight) {
        GridBagConstraints gbc = new GridBagConstraints();
        gbc.gridx = x;
        gbc.gridy = 0;
        gbc.weightx = weight;
        gbc.fill = weight > 0 ? GridBagConstraints.HORIZONTAL : GridBagConstraints.NONE;
        gbc.anchor = GridBagConstraints.WEST;
        gbc.insets = new Insets(1, x == 0 ? 0 : 4, 1, 0);
        row.add(child, gbc);
    }

    /**
     * @param text
     *            短名
     * @param tip
     *            说明
     * @return 标签
     */
    private static JLabel hint(String text, String tip) {
        JLabel label = ViewUi.label(text);
        label.setToolTipText(tip);
        return label;
    }

    /**
     * 可拉宽的路径框，光标停在开头，避免只看见路径尾巴。
     *
     * @param tip
     *            空内容时的提示
     * @param text
     *            初始路径
     * @return 输入框
     */
    private static JTextField path(String tip, String text) {
        JTextField field = new JTextField(text == null ? "" : text);
        ViewUi.compactField(field);
        field.setPreferredSize(new Dimension(160, 26));
        ViewUi.fillX(field);
        field.setToolTipText(tip);
        field.setCaretPosition(0);
        return field;
    }

    /**
     * 写回路径并把光标放回开头。
     *
     * @param field
     *            输入框
     * @param text
     *            路径
     * @param server
     *            目录所属连接名，失焦保存时使用
     */
    private static void setPath(JTextField field, String text, String server) {
        field.putClientProperty("server", server);
        field.setText(text == null ? "" : text);
        field.setCaretPosition(0);
    }

    /**
     * 路径离开输入框后记到当前连接，并写回 SshConfig.txt。
     *
     * @param index
     *            服务下标
     */
    private void watch(final int index) {
        FocusAdapter adapter = new FocusAdapter() {
            @Override
            public void focusLost(FocusEvent event) {
                commit(index);
            }
        };
        logFields[index].addFocusListener(adapter);
        extraFields[index].addFocusListener(adapter);
    }

    /**
     * 把这一行写回该连接的目录记录。没变不弹打包。
     *
     * @param index
     *            服务下标
     */
    private void commit(int index) {
        if (!save(index)) {
            return;
        }
        if (hasNohup(index) == (extraFields[index].getParent() == null)) {
            fillServices();
        }
    }

    /**
     * 列出前把当前界面上的目录都记下。按钮不抢焦点，否则改完直接点列出不会触发失焦保存。
     */
    private void commitAll() {
        boolean changed = false;
        for (int i = 0; i < sourceBoxes.length; i++) {
            changed = save(i) || changed;
        }
        if (changed) {
            SshConfig.save();
        }
    }

    /**
     * @param index
     *            服务下标
     * @return 这条目录和已保存的不同
     */
    private boolean save(int index) {
        Object server = logFields[index].getClientProperty("server");
        if (!(server instanceof String)) {
            server = SshConfig.currentName();
        }
        return SshConfig.saveDir((String)server, SshConfig.SOURCES[index].id, logFields[index].getText(),
            extraFields[index].getText());
    }

    /**
     * @param body
     *            内容
     * @return 与对面一样高的滚动区
     */
    private static JScrollPane scroll(JComponent body, int height) {
        JScrollPane pane = ViewUi.scroll(new Fit(body, height));
        pane.setPreferredSize(new Dimension(280, height));
        pane.setAlignmentX(Component.LEFT_ALIGNMENT);
        return pane;
    }

    /**
     * 滚动内容跟着视口变宽，路径框才能拉满，不再只露出尾巴。
     */
    private static final class Fit extends JPanel implements Scrollable {
        /** 序列化版本。 */
        private static final long serialVersionUID = 1L;
        /** 视口高度，避免把下面的轮询挤出窗口。 */
        private final int height;

        /**
         * @param body
         *            实际内容
         * @param height
         *            视口高度
         */
        private Fit(JComponent body, int height) {
            super(new BorderLayout());
            this.height = height;
            setOpaque(false);
            add(body, BorderLayout.NORTH);
        }

        /** @return 固定视口高度 */
        @Override
        public Dimension getPreferredScrollableViewportSize() {
            return new Dimension(280, height);
        }

        /** @return 滚一行的距离 */
        @Override
        public int getScrollableUnitIncrement(java.awt.Rectangle visible, int orientation, int direction) {
            return 26;
        }

        /** @return 翻一页的距离 */
        @Override
        public int getScrollableBlockIncrement(java.awt.Rectangle visible, int orientation, int direction) {
            return Math.max(visible.height - 26, 26);
        }

        /** @return 宽度跟视口走 */
        @Override
        public boolean getScrollableTracksViewportWidth() {
            return true;
        }

        /** @return 高度按内容，超出再滚动 */
        @Override
        public boolean getScrollableTracksViewportHeight() {
            return false;
        }
    }

    /**
     * 一条命中和它的勾选。
     */
    private static final class Row {
        /** 勾选。 */
        private final JCheckBox box;
        /** 文件。 */
        private final Hit hit;

        /**
         * @param box
         *            勾选
         * @param hit
         *            文件
         */
        private Row(JCheckBox box, Hit hit) {
            this.box = box;
            this.hit = hit;
        }
    }
}
