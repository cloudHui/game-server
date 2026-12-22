package com.gamer.data.file.script;

import java.awt.BorderLayout;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

import javax.swing.DefaultListModel;
import javax.swing.JButton;
import javax.swing.JFileChooser;
import javax.swing.JLabel;
import javax.swing.JList;
import javax.swing.JMenuItem;
import javax.swing.JOptionPane;
import javax.swing.JPanel;
import javax.swing.JPopupMenu;
import javax.swing.JTextArea;
import javax.swing.JTextField;
import javax.swing.ListSelectionModel;

import com.gamer.data.file.config.ScriptConfig;
import com.gamer.data.file.script.ScriptStore.Entry;
import com.gamer.data.file.utils.SysFiles;
import com.gamer.data.ui.ViewUi;

/** 脚本管理页：创建、查看、编辑、导出；没有脚本执行入口。 */
public final class ScriptPanel extends JPanel {

    /** Swing 序列化版本。 */
    private static final long serialVersionUID = 1L;
    /** 主页签标题。 */
    public static final String TAB_TITLE = "脚本管理";
    /** 当前打开的脚本页，重载时刷新列表。 */
    private static ScriptPanel current;
    /** 脚本库。 */
    private final ScriptStore store;
    /** 列表数据，只显示条目的中文名。 */
    private final DefaultListModel<Entry> model = new DefaultListModel<>();
    /** 单选脚本列表。 */
    private final JList<Entry> list = new JList<>(model);
    /** 当前正文，切换条目时直接丢弃未保存内容。 */
    private final JTextArea body = textArea(24, 72);
    /** 只读展示原本文件名。 */
    private final JLabel fileName = ViewUi.label("原本文件名：未选择");
    /** 操作结果提示。 */
    private final JLabel status = ViewUi.hint("新建脚本，或单击中文名打开正文。");
    /** 保存当前正文到脚本配置源码。 */
    private final JButton save = ViewUi.primary(ViewUi.click("保存", this::save));
    /** 中文名编辑入口，不增加右键菜单项。 */
    private final JButton rename = ViewUi.click("改名", this::rename);
    /** 当前正文对应条目；读取失败时置空，避免误写另一条正文。 */
    private Entry opened;

    /**
     * @return 脚本管理页
     */
    public static JPanel create() {
        current = new ScriptPanel(new ScriptStore());
        return current;
    }

    /**
     * 按 ScriptConfig.txt 重新填列表。
     */
    public static void reloadFromConfig() {
        if (current == null) {
            return;
        }
        current.store.reload(ScriptConfig.SCRIPTS);
        current.model.clear();
        for (Entry entry : current.store.entries()) {
            current.model.addElement(entry);
        }
        current.openSelection();
        current.status.setText("已从 ScriptConfig.txt 重新加载。");
    }

    /** @param store 本页使用的存储 */
    ScriptPanel(ScriptStore store) {
        super(new BorderLayout(8, 8));
        this.store = store;
        // 列表仅维护当前条目；新增、改名、删除直接更新对应项。
        ViewUi.page(this);
        ViewUi.list(list);
        list.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
        list.setVisibleRowCount(18);
        list.addListSelectionListener(e -> {
            if (!e.getValueIsAdjusting()) {
                openSelection();
            }
        });
        list.addMouseListener(new MouseAdapter() {
            /** @param e 鼠标按下事件，兼容按下时弹出菜单的平台 */
            @Override
            public void mousePressed(MouseEvent e) {
                popup(e);
            }

            /** @param e 鼠标释放事件，兼容 Windows 释放时弹出菜单的行为 */
            @Override
            public void mouseReleased(MouseEvent e) {
                popup(e);
            }
        });

        // 沿用工具共用外观，右侧只读文件名与可编辑正文分开显示。
        JPanel editor = new JPanel(new BorderLayout(6, 6));
        editor.setOpaque(false);
        editor.add(fileName, BorderLayout.NORTH);
        editor.add(ViewUi.scroll(body), BorderLayout.CENTER);
        add(ViewUi.row(ViewUi.click("新建", this::createScript), rename, save), BorderLayout.NORTH);
        add(ViewUi.splitH(ViewUi.card("脚本列表", ViewUi.scroll(list)), ViewUi.card("正文", editor), 0.22),
            BorderLayout.CENTER);
        add(status, BorderLayout.SOUTH);
        openSelection();
        for (Entry entry : store.entries()) {
            model.addElement(entry);
        }
    }

    /** 每次切换重新从库读取，不缓存编辑中的正文，也不自动保存。 */
    private void openSelection() {
        Entry selected = list.getSelectedValue();
        opened = null;
        String content = "";
        // 只有完整读取成功才允许保存和导出，防止误用上一条正文。
        try {
            if (selected != null) {
                content = store.read(selected);
                opened = selected;
                status.setText("切换脚本会丢弃未保存的正文；导出使用文本框当前正文。");
            }
        } catch (IOException e) {
            status.setText("打开脚本失败：" + e.getMessage());
        }
        // 文本和按钮统一更新一次，避免切换时先清空正文再重新填入。
        body.setText(content);
        body.setCaretPosition(0);
        body.setEditable(opened != null);
        save.setEnabled(opened != null);
        rename.setEnabled(selected != null);
        fileName.setText("原本文件名：" + (selected == null ? "未选择" : selected.fileName));
    }

    /** 在同一对话框一次填写中文名、完整文件名及正文，失败时保留输入。 */
    private void createScript() {
        JTextField nameInput = new JTextField(24);
        JTextField fileInput = new JTextField(24);
        JTextArea content = textArea(18, 65);
        ViewUi.compactField(nameInput);
        ViewUi.compactField(fileInput);
        JPanel form = new JPanel(new BorderLayout(8, 8));
        ViewUi.page(form);
        form.add(ViewUi.stack(ViewUi.line(ViewUi.label("中文名"), ViewUi.fillX(nameInput)),
            ViewUi.line(ViewUi.label("原本文件名（含后缀）"), ViewUi.fillX(fileInput))), BorderLayout.NORTH);
        form.add(ViewUi.card("正文", ViewUi.scroll(content)), BorderLayout.CENTER);
        // 校验或写入失败时复用同一份输入，用户可以就地修正后再创建。
        while (JOptionPane.showConfirmDialog(this, form, "新建脚本", JOptionPane.OK_CANCEL_OPTION,
            JOptionPane.PLAIN_MESSAGE) == JOptionPane.OK_OPTION) {
            try {
                Entry created = store.create(nameInput.getText(), fileInput.getText(), content.getText());
                model.addElement(created);
                list.setSelectedValue(created, true);
                status.setText("已创建：" + created.name);
                return;
            } catch (IOException | IllegalArgumentException e) {
                failure("新建失败", e);
            }
        }
    }

    /** 保存当前正文到 Java 源码；失败时保留文本框中的编辑。 */
    private void save() {
        if (opened == null) {
            return;
        }
        try {
            store.save(opened, body.getText());
            status.setText("已保存到 ScriptConfig.txt：" + opened.name);
        } catch (IOException e) {
            failure("保存失败", e);
        }
    }

    /** 中文名修改回写源码，列表原位更新，不触发正文重新加载。 */
    private void rename() {
        Entry selected = list.getSelectedValue();
        if (selected == null) {
            return;
        }
        String name = (String)JOptionPane.showInputDialog(this, "中文名", "修改中文名",
            JOptionPane.PLAIN_MESSAGE, null, null, selected.name);
        if (name == null) {
            return;
        }
        try {
            Entry changed = store.rename(selected, name);
            // 改名只更新条目与列表，不重读正文，保留文本框尚未保存的编辑。
            model.set(list.getSelectedIndex(), changed);
            if (opened != null) {
                opened = changed;
            }
            status.setText("中文名已修改，原本文件名保持为：" + changed.fileName);
        } catch (IOException | IllegalArgumentException e) {
            failure("改名失败", e);
        }
    }

    /** 右键必须命中实际行；选中其它行后才操作，不能错用上一条的正文。 */
    private void popup(MouseEvent e) {
        if (!e.isPopupTrigger()) {
            return;
        }
        int index = list.locationToIndex(e.getPoint());
        if (index < 0 || !list.getCellBounds(index, index).contains(e.getPoint())) {
            return;
        }
        list.setSelectedIndex(index);
        JPopupMenu menu = new JPopupMenu();
        JMenuItem export = menu.add("导出");
        export.setEnabled(opened != null);
        export.addActionListener(event -> export());
        menu.add("删除").addActionListener(event -> delete());
        menu.show(list, e.getX(), e.getY());
    }

    /** 默认在工具 jar 同级目录导出，使用原文件名；IDE 启动时使用工作目录。 */
    private void export() {
        if (opened == null) {
            return;
        }
        File jar = SysFiles.runningJar();
        File directory = jar == null ? SysFiles.workDir() : jar.getParentFile();
        JFileChooser chooser = new JFileChooser(directory);
        chooser.setDialogTitle("导出脚本");
        chooser.setSelectedFile(new File(directory, opened.fileName));
        if (chooser.showSaveDialog(this) != JFileChooser.APPROVE_OPTION) {
            return;
        }
        // 只把编辑框当前字符串写入选定文件，不创建任何专用目录。
        try {
            Path target = chooser.getSelectedFile().toPath();
            Files.write(target, body.getText().getBytes(StandardCharsets.UTF_8));
            status.setText("已导出：" + target);
        } catch (IOException e) {
            failure("导出失败", e);
        }
    }

    /** 从源码删除条目后移除列表项，保留已导出的文件。 */
    private void delete() {
        Entry selected = list.getSelectedValue();
        if (selected == null) {
            return;
        }
        try {
            store.delete(selected);
            model.removeElement(selected);
            status.setText("已删除库内脚本：" + selected.name);
        } catch (IOException e) {
            failure("删除失败", e);
        }
    }

    /** 所有操作共用失败提示，状态栏和弹窗保持一致。 */
    private void failure(String action, Exception e) {
        String message = action + "：" + e.getMessage();
        status.setText(message);
        JOptionPane.showMessageDialog(this, message, TAB_TITLE, JOptionPane.WARNING_MESSAGE);
    }

    /** 复用工具文本区外观，关闭折行以保留脚本排版。 */
    private static JTextArea textArea(int rows, int columns) {
        JTextArea area = new JTextArea(rows, columns);
        ViewUi.log(area);
        area.setEditable(true);
        area.setLineWrap(false);
        area.setTabSize(4);
        return area;
    }
}
