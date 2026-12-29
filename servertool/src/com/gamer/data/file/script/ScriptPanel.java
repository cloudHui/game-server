package com.gamer.data.file.script;

import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Component;
import java.awt.Toolkit;
import java.awt.datatransfer.StringSelection;
import java.awt.event.KeyEvent;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.IOException;
import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalTime;
import java.time.format.DateTimeFormatter;
import java.util.Locale;

import javax.swing.AbstractAction;
import javax.swing.BorderFactory;
import javax.swing.DefaultListModel;
import javax.swing.JButton;
import javax.swing.JComponent;
import javax.swing.JFileChooser;
import javax.swing.JLabel;
import javax.swing.JList;
import javax.swing.JMenuItem;
import javax.swing.JOptionPane;
import javax.swing.JPanel;
import javax.swing.JPopupMenu;
import javax.swing.JTextArea;
import javax.swing.JTextField;
import javax.swing.KeyStroke;
import javax.swing.ListCellRenderer;
import javax.swing.ListSelectionModel;
import javax.swing.event.DocumentEvent;
import javax.swing.event.DocumentListener;

import com.gamer.data.file.config.ScriptConfig;
import com.gamer.data.file.script.ScriptStore.Entry;
import com.gamer.data.file.utils.SysFiles;
import com.gamer.data.ui.ViewUi;

/** 脚本管理页：新建、查看、编辑、复制、导出与本地运行（支持 .ps1/.bat/.cmd）。 */
public final class ScriptPanel extends JPanel {

    /** Swing 序列化版本。 */
    private static final long serialVersionUID = 1L;
    /** 主页签标题。 */
    public static final String TAB_TITLE = "脚本管理";
    /** UTF-8 BOM，确保 PowerShell 5.1 正确识别中文脚本。 */
    private static final byte[] UTF8_BOM = {(byte)0xEF, (byte)0xBB, (byte)0xBF};
    /** 状态栏时间格式。 */
    private static final DateTimeFormatter TIME_FMT = DateTimeFormatter.ofPattern("HH:mm:ss");
    /** 当前打开的脚本页，重载配置时刷新。 */
    private static ScriptPanel current;

    /** 脚本存储。 */
    private final ScriptStore store;
    /** 列表数据模型。 */
    private final DefaultListModel<Entry> model = new DefaultListModel<>();
    /** 左侧脚本列表。 */
    private final JList<Entry> list = new JList<>(model);
    /** 右侧正文编辑区。 */
    private final JTextArea body = textArea(18, 40);
    /** 当前文件名。 */
    private final JLabel title = ViewUi.label("未选择脚本");
    /** 脚本类型提示标签。 */
    private final JLabel typeTag = ViewUi.hint("");
    /** 行数与保存状态。 */
    private final JLabel metaTag = ViewUi.hint("");
    /** 底部状态栏。 */
    private final JLabel status = new JLabel(" ");

    /** 顶栏按钮。 */
    private final JButton renameBtn = ViewUi.click("改名", this::rename);
    private final JButton copyBtn = ViewUi.click("复制", this::copy);
    private final JButton exportBtn = ViewUi.click("导出", this::export);
    private final JButton deleteBtn = ViewUi.danger(ViewUi.click("删除", this::remove));
    private final JButton runBtn = ViewUi.warn(ViewUi.click("运行", this::run));
    private final JButton saveBtn = ViewUi.primary(ViewUi.click("保存", this::save));

    /** 当前已加载的条目。 */
    private Entry opened;
    /** 当前条目上次保存的正文。 */
    private String savedBody = "";
    /** 切换条目填充正文时置 true，避免触发脏标记。 */
    private boolean loading;

    /** @return 脚本管理页 */
    public static JPanel create() {
        current = new ScriptPanel(new ScriptStore());
        return current;
    }

    /** 按 ScriptConfig.txt 重新加载列表。 */
    public static void reloadFromConfig() {
        if (current == null) {
            return;
        }
        String keep = current.opened == null ? null : current.opened.fileName;
        current.store.reload(ScriptConfig.SCRIPTS);
        current.opened = null;
        current.savedBody = "";
        current.refreshList(keep);
        current.tip("已从 ScriptConfig.txt 重新加载", ViewUi.LINK);
    }

    /** @param store 脚本存储 */
    ScriptPanel(ScriptStore store) {
        super(new BorderLayout(8, 8));
        this.store = store;
        ViewUi.page(this);
        ViewUi.list(list);
        ViewUi.statusBar(status);
        title.setFont(ViewUi.FONT_B);

        list.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
        list.setFixedCellHeight(-1);
        list.setCellRenderer(new CellRenderer());
        list.addListSelectionListener(e -> {
            if (!e.getValueIsAdjusting()) {
                selectChanged();
            }
        });
        list.addMouseListener(new MouseAdapter() {
            @Override
            public void mousePressed(MouseEvent e) {
                popup(e);
            }

            @Override
            public void mouseReleased(MouseEvent e) {
                popup(e);
            }
        });

        // 监听正文改动并绑定 Ctrl+S 快捷保存。
        onChange(body, this::onEdit);
        body.getInputMap(JComponent.WHEN_FOCUSED).put(KeyStroke.getKeyStroke(KeyEvent.VK_S, KeyEvent.CTRL_DOWN_MASK),
            "save");
        body.getActionMap().put("save", new AbstractAction() {
            private static final long serialVersionUID = 1L;

            @Override
            public void actionPerformed(java.awt.event.ActionEvent e) {
                if (saveBtn.isEnabled()) {
                    save();
                }
            }
        });

        // 顶栏左管理、右执行与保存；右侧编辑区顶部显示文件信息、类型和实时状态。
        JPanel toolbar = ViewUi.westEast(
            ViewUi.row(ViewUi.click("新建", this::createScript), renameBtn, copyBtn, exportBtn, deleteBtn),
            ViewUi.row(runBtn, saveBtn));
        JPanel header = ViewUi.westEast(ViewUi.row(8, 0, title, typeTag), metaTag);
        header.setBorder(BorderFactory.createMatteBorder(0, 0, 1, 0, ViewUi.LINE));

        JPanel editor = new JPanel(new BorderLayout(6, 6));
        editor.setOpaque(false);
        editor.add(header, BorderLayout.NORTH);
        editor.add(ViewUi.scroll(body), BorderLayout.CENTER);

        add(toolbar, BorderLayout.NORTH);
        add(ViewUi.splitH(ViewUi.card("脚本列表", ViewUi.scroll(list)), ViewUi.card("脚本内容", editor), 0.26),
            BorderLayout.CENTER);
        add(status, BorderLayout.SOUTH);

        refreshList(null);
        tip("就绪：Ctrl+S 快捷保存，Windows 脚本（.ps1/.bat/.cmd）可直接运行", ViewUi.HINT);
    }

    /** 刷新列表并尽量恢复选中指定文件名。 */
    private void refreshList(String file) {
        model.clear();
        Entry match = null;
        for (Entry entry : store.entries()) {
            model.addElement(entry);
            if (file != null && entry.fileName.equals(file)) {
                match = entry;
            }
        }
        if (match != null) {
            list.setSelectedValue(match, true);
            open(match);
        } else if (!model.isEmpty()) {
            list.setSelectedIndex(0);
            open(model.getElementAt(0));
        } else {
            open(null);
        }
    }

    /** 切换选中项前检测未保存修改，防止误切丢代码。 */
    private void selectChanged() {
        Entry target = list.getSelectedValue();
        if (target == opened) {
            return;
        }
        if (dirty()) {
            int ans = JOptionPane.showConfirmDialog(this, "当前脚本有未保存修改，切换前是否保存？", TAB_TITLE,
                JOptionPane.YES_NO_CANCEL_OPTION, JOptionPane.QUESTION_MESSAGE);
            if (ans == JOptionPane.CANCEL_OPTION || ans == JOptionPane.CLOSED_OPTION) {
                list.setSelectedValue(opened, true);
                return;
            }
            if (ans == JOptionPane.YES_OPTION && !save()) {
                list.setSelectedValue(opened, true);
                return;
            }
        }
        open(target);
    }

    /** 加载指定条目到编辑区。 */
    private void open(Entry entry) {
        opened = null;
        savedBody = "";
        String content = "";
        if (entry != null) {
            try {
                content = store.read(entry);
                opened = entry;
                savedBody = content;
            } catch (IOException e) {
                failure("打开失败", e);
            }
        }
        loading = true;
        body.setText(content);
        body.setCaretPosition(0);
        loading = false;
        syncState();
    }

    /** 正文编辑回调。 */
    private void onEdit() {
        if (!loading) {
            syncState();
        }
    }

    /** 当前是否存在未保存改动。 */
    private boolean dirty() {
        return opened != null && !body.getText().equals(savedBody);
    }

    /** 统一刷新按钮状态、头部标签与实时行数。 */
    private void syncState() {
        boolean has = opened != null;
        boolean runnable = has && canRun(opened.fileName);
        boolean changed = dirty();

        body.setEditable(has);
        renameBtn.setEnabled(has);
        copyBtn.setEnabled(has);
        exportBtn.setEnabled(has);
        deleteBtn.setEnabled(has);
        saveBtn.setEnabled(changed);
        runBtn.setEnabled(runnable);
        runBtn.setToolTipText(runnable ? "在新终端窗口运行当前脚本" : "仅 Windows 下的 .ps1 / .bat / .cmd 支持直接运行");

        if (!has) {
            title.setText("未选择脚本");
            typeTag.setText("");
            metaTag.setText("");
            return;
        }
        title.setText(opened.fileName);
        typeTag.setText(runnable ? "可本地运行" : "仅查看/导出");
        typeTag.setForeground(runnable ? ViewUi.LINK : ViewUi.HINT);
        metaTag.setText(body.getLineCount() + " 行  ·  " + (changed ? "未保存 *" : "已保存"));
        metaTag.setForeground(changed ? ViewUi.DANGER : ViewUi.HINT);
    }

    /** 弹窗新建脚本条目。 */
    private void createScript() {
        JTextField nameField = new JTextField(24);
        JTextField fileField = new JTextField(24);
        JTextArea content = textArea(18, 65);
        ViewUi.compactField(nameField);
        ViewUi.compactField(fileField);
        JPanel form = new JPanel(new BorderLayout(8, 8));
        ViewUi.page(form);
        form.add(ViewUi.stack(ViewUi.line(ViewUi.label("中文名"), ViewUi.fillX(nameField)),
            ViewUi.line(ViewUi.label("文件名（含后缀）"), ViewUi.fillX(fileField))), BorderLayout.NORTH);
        form.add(ViewUi.card("脚本内容", ViewUi.scroll(content)), BorderLayout.CENTER);
        while (JOptionPane.showConfirmDialog(this, form, "新建脚本", JOptionPane.OK_CANCEL_OPTION,
            JOptionPane.PLAIN_MESSAGE) == JOptionPane.OK_OPTION) {
            try {
                Entry created = store.create(nameField.getText(), fileField.getText(), content.getText());
                refreshList(created.fileName);
                tip("已创建：" + created.name, ViewUi.LINK);
                return;
            } catch (IOException | IllegalArgumentException e) {
                failure("新建失败", e);
            }
        }
    }

    /** 保存当前正文到 ScriptConfig.txt。 */
    private boolean save() {
        if (opened == null) {
            return false;
        }
        try {
            String text = body.getText();
            store.save(opened, text);
            savedBody = text;
            syncState();
            tip("已保存：" + opened.name, ViewUi.LINK);
            return true;
        } catch (IOException e) {
            failure("保存失败", e);
            return false;
        }
    }

    /** 修改当前脚本中文名，保留编辑中正文。 */
    private void rename() {
        if (opened == null) {
            return;
        }
        String name = (String)JOptionPane.showInputDialog(this, "中文名", "修改中文名", JOptionPane.PLAIN_MESSAGE,
            null, null, opened.name);
        if (name == null) {
            return;
        }
        try {
            Entry changed = store.rename(opened, name);
            int idx = list.getSelectedIndex();
            opened = changed;
            if (idx >= 0) {
                model.set(idx, changed);
            }
            syncState();
            tip("已改名：" + changed.name, ViewUi.LINK);
        } catch (IOException | IllegalArgumentException e) {
            failure("改名失败", e);
        }
    }

    /** 一键复制当前脚本正文到剪贴板。 */
    private void copy() {
        if (opened == null) {
            return;
        }
        Toolkit.getDefaultToolkit().getSystemClipboard().setContents(new StringSelection(body.getText()), null);
        tip("已复制「" + opened.name + "」正文（" + body.getLineCount() + " 行）", ViewUi.LINK);
    }

    /** 在独立终端窗口中本地运行当前 Windows 脚本。 */
    private void run() {
        if (opened == null || !canRun(opened.fileName)) {
            return;
        }
        String msg = "确认在新窗口运行脚本？\n\n名称：" + opened.name + "\n文件：" + opened.fileName
            + (dirty() ? "\n\n（将运行当前未保存的编辑内容）" : "");
        if (!confirm("运行脚本", msg, JOptionPane.QUESTION_MESSAGE)) {
            return;
        }
        try {
            File temp = writeTemp(opened.fileName, body.getText());
            String path = temp.getAbsolutePath();
            if (isPs1(opened.fileName)) {
                new ProcessBuilder("cmd", "/c", "start", "\"\"", "powershell", "-NoProfile", "-ExecutionPolicy",
                    "Bypass", "-File", path).start();
            } else {
                new ProcessBuilder("cmd", "/c", "start", "\"\"", "cmd", "/k", path).start();
            }
            tip("已在新窗口启动：" + opened.name, ViewUi.LINK);
        } catch (IOException e) {
            failure("运行失败", e);
        }
    }

    /** 默认在工具 jar 同级目录导出当前正文。 */
    private void export() {
        if (opened == null) {
            return;
        }
        File jar = SysFiles.runningJar();
        File dir = jar == null ? SysFiles.workDir() : jar.getParentFile();
        JFileChooser chooser = new JFileChooser(dir);
        chooser.setDialogTitle("导出脚本");
        chooser.setSelectedFile(new File(dir, opened.fileName));
        if (chooser.showSaveDialog(this) != JFileChooser.APPROVE_OPTION) {
            return;
        }
        try {
            Path target = chooser.getSelectedFile().toPath();
            Files.write(target, body.getText().getBytes(StandardCharsets.UTF_8));
            tip("已导出：" + target, ViewUi.LINK);
        } catch (IOException e) {
            failure("导出失败", e);
        }
    }

    /** 确认后删除当前脚本，并尽量保持相邻选中位置。 */
    private void remove() {
        if (opened == null || !confirm(TAB_TITLE, "确认删除脚本「" + opened.name + "」？", JOptionPane.WARNING_MESSAGE)) {
            return;
        }
        try {
            int idx = list.getSelectedIndex();
            String name = opened.name;
            store.delete(opened);
            opened = null;
            savedBody = "";
            model.remove(idx);
            if (!model.isEmpty()) {
                int next = Math.min(idx, model.size() - 1);
                list.setSelectedIndex(next);
                open(model.getElementAt(next));
            } else {
                open(null);
            }
            tip("已删除：" + name, ViewUi.HINT);
        } catch (IOException e) {
            failure("删除失败", e);
        }
    }

    /** 列表右键菜单。 */
    private void popup(MouseEvent e) {
        if (!e.isPopupTrigger()) {
            return;
        }
        int idx = list.locationToIndex(e.getPoint());
        if (idx < 0 || !list.getCellBounds(idx, idx).contains(e.getPoint())) {
            return;
        }
        list.setSelectedIndex(idx);
        JPopupMenu menu = new JPopupMenu();
        addItem(menu, "运行", runBtn.isEnabled(), this::run);
        addItem(menu, "复制正文", copyBtn.isEnabled(), this::copy);
        addItem(menu, "导出", exportBtn.isEnabled(), this::export);
        addItem(menu, "改名", renameBtn.isEnabled(), this::rename);
        addItem(menu, "删除", deleteBtn.isEnabled(), this::remove);
        menu.show(list, e.getX(), e.getY());
    }

    /** 写入临时脚本文件；.ps1 带 UTF-8 BOM 防止 PowerShell 5.1 中文乱码。 */
    private static File writeTemp(String file, String content) throws IOException {
        File temp = SysFiles.temp("wt_" + file);
        if (isPs1(file)) {
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            out.write(UTF8_BOM);
            out.write(content.getBytes(StandardCharsets.UTF_8));
            Files.write(temp.toPath(), out.toByteArray());
        } else {
            Files.write(temp.toPath(), content.getBytes(Charset.defaultCharset()));
        }
        return temp;
    }

    /** 是否为 PowerShell 脚本。 */
    private static boolean isPs1(String file) {
        return file != null && file.toLowerCase(Locale.ROOT).endsWith(".ps1");
    }

    /** 仅 Windows 下允许直接运行 .ps1 / .bat / .cmd。 */
    private static boolean canRun(String file) {
        if (!SysFiles.windows() || file == null) {
            return false;
        }
        String lower = file.toLowerCase(Locale.ROOT);
        return lower.endsWith(".ps1") || lower.endsWith(".bat") || lower.endsWith(".cmd");
    }

    /** 统一确认弹窗。 */
    private boolean confirm(String dialogTitle, String msg, int type) {
        return JOptionPane.showConfirmDialog(this, msg, dialogTitle, JOptionPane.OK_CANCEL_OPTION,
            type) == JOptionPane.OK_OPTION;
    }

    /** 添加右键菜单项。 */
    private static void addItem(JPopupMenu menu, String text, boolean enabled, Runnable action) {
        JMenuItem item = menu.add(text);
        item.setEnabled(enabled);
        item.addActionListener(e -> action.run());
    }

    /** 监听文本区内容变化。 */
    private static void onChange(JTextArea area, Runnable action) {
        area.getDocument().addDocumentListener(new DocumentListener() {
            @Override
            public void insertUpdate(DocumentEvent e) {
                action.run();
            }

            @Override
            public void removeUpdate(DocumentEvent e) {
                action.run();
            }

            @Override
            public void changedUpdate(DocumentEvent e) {
                action.run();
            }
        });
    }

    /** 更新底部状态提示并附带时间戳。 */
    private void tip(String msg, Color color) {
        status.setForeground(color);
        status.setText("[" + LocalTime.now().format(TIME_FMT) + "] " + msg);
    }

    /** 统一失败提示。 */
    private void failure(String action, Exception e) {
        String msg = action + "：" + e.getMessage();
        tip(msg, ViewUi.DANGER);
        JOptionPane.showMessageDialog(this, msg, TAB_TITLE, JOptionPane.WARNING_MESSAGE);
    }

    /** 复用工具文本区外观，关闭折行以保留脚本排版。 */
    private static JTextArea textArea(int rows, int cols) {
        JTextArea area = new JTextArea(rows, cols);
        ViewUi.log(area);
        area.setEditable(true);
        area.setLineWrap(false);
        area.setTabSize(4);
        return area;
    }

    /** 左侧列表项渲染：主行中文名，副行原文件名与可运行标识。 */
    private static final class CellRenderer extends JPanel implements ListCellRenderer<Entry> {

        private static final long serialVersionUID = 1L;
        private final JLabel nameLbl = ViewUi.label("");
        private final JLabel fileLbl = ViewUi.hint("");
        private final JLabel runLbl = ViewUi.hint("可运行");

        CellRenderer() {
            super(new BorderLayout(4, 2));
            setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createMatteBorder(0, 0, 1, 0, ViewUi.LINE),
                BorderFactory.createEmptyBorder(6, 8, 6, 8)));
            runLbl.setForeground(ViewUi.LINK);
            JPanel sub = new JPanel(new BorderLayout(6, 0));
            sub.setOpaque(false);
            sub.add(fileLbl, BorderLayout.CENTER);
            sub.add(runLbl, BorderLayout.EAST);
            add(nameLbl, BorderLayout.NORTH);
            add(sub, BorderLayout.SOUTH);
        }

        @Override
        public Component getListCellRendererComponent(JList<? extends Entry> jlist, Entry entry, int idx,
            boolean selected, boolean focused) {
            nameLbl.setText(entry.name);
            nameLbl.setFont(selected ? ViewUi.FONT_B : ViewUi.FONT);
            fileLbl.setText(entry.fileName);
            runLbl.setVisible(canRun(entry.fileName));
            setBackground(selected ? ViewUi.SELECT : Color.WHITE);
            return this;
        }
    }
}
