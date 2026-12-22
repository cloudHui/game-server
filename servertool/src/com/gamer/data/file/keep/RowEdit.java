package com.gamer.data.file.keep;

import java.awt.BorderLayout;
import java.awt.Component;
import java.awt.Dimension;
import java.awt.FlowLayout;

import javax.swing.JButton;
import javax.swing.JDialog;
import javax.swing.JOptionPane;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.JTable;
import javax.swing.table.DefaultTableModel;

import com.gamer.data.ui.ViewUi;

/**
 * 通用表格编辑。测服连接、数据库连接、BLOB 规则共用。
 */
public final class RowEdit {

    private RowEdit() {}

    /**
     * 打开模态表格。确定返回副本，取消返回 null。
     *
     * @param parent
     *            父组件
     * @param title
     *            标题
     * @param headers
     *            列名
     * @param data
     *            初始行
     * @param portCol
     *            端口列，-1 表示不校验
     * @param keyCols
     *            从第 0 列起的主键列数，用于查重和非空
     * @param minRows
     *            最少保留行数
     * @return 新行；取消为 null
     */
    public static String[][] open(Component parent, String title, String[] headers, String[][] data, int portCol,
        int keyCols, int minRows) {
        DefaultTableModel model = new DefaultTableModel(copy(data), headers);
        JTable table = new JTable(model);
        ViewUi.table(table);
        JScrollPane scroll = ViewUi.scroll(table);
        scroll.setPreferredSize(new Dimension(640, 240));
        JDialog dialog = new JDialog(JOptionPane.getFrameForComponent(parent), title, true);
        JPanel south = new JPanel(new FlowLayout(FlowLayout.RIGHT, 6, 4));
        south.setOpaque(false);
        JButton add = ViewUi.click("增加", () -> model.addRow(new String[headers.length]));
        JButton del = ViewUi.click("删除", () -> {
            int row = table.getSelectedRow();
            if (row >= 0) {
                model.removeRow(row);
            }
        });
        JButton ok = ViewUi.click("确定", () -> finish(dialog, table, model, portCol, keyCols, minRows));
        JButton cancel = ViewUi.click("取消", dialog::dispose);
        south.add(add);
        south.add(del);
        south.add(ok);
        south.add(cancel);
        JPanel root = new JPanel(new BorderLayout(6, 6));
        ViewUi.page(root, 8, 8, 8, 8);
        root.add(scroll, BorderLayout.CENTER);
        root.add(south, BorderLayout.SOUTH);
        dialog.setContentPane(root);
        dialog.pack();
        dialog.setLocationRelativeTo(parent);
        dialog.setVisible(true);
        Object done = dialog.getRootPane().getClientProperty("rows");
        if (!(done instanceof String[][])) {
            return null;
        }
        return (String[][])done;
    }

    /**
     * 结束编辑：校验通过才关闭并带回行。
     *
     * @param dialog
     *            对话框
     * @param table
     *            表格
     * @param model
     *            模型
     * @param portCol
     *            端口列
     * @param keyCols
     *            主键列数
     * @param minRows
     *            最少行数
     */
    private static void finish(JDialog dialog, JTable table, DefaultTableModel model, int portCol, int keyCols,
        int minRows) {
        if (table.isEditing()) {
            table.getCellEditor().stopCellEditing();
        }
        String[][] rows = read(model);
        String error = check(rows, portCol, keyCols, minRows);
        if (error != null) {
            JOptionPane.showMessageDialog(dialog, error, "无法保存", JOptionPane.WARNING_MESSAGE);
            return;
        }
        dialog.getRootPane().putClientProperty("rows", rows);
        dialog.dispose();
    }

    /**
     * 读出全部单元格。空单元格当空串。
     *
     * @param model
     *            模型
     * @return 行
     */
    private static String[][] read(DefaultTableModel model) {
        int cols = model.getColumnCount();
        String[][] rows = new String[model.getRowCount()][cols];
        for (int r = 0; r < rows.length; r++) {
            for (int c = 0; c < cols; c++) {
                Object value = model.getValueAt(r, c);
                rows[r][c] = value == null ? "" : String.valueOf(value).trim();
            }
        }
        return rows;
    }

    /**
     * 校验行数、主键、端口。
     *
     * @param rows
     *            行
     * @param portCol
     *            端口列
     * @param keyCols
     *            主键列数
     * @param minRows
     *            最少行数
     * @return 错误文案；通过为 null
     */
    private static String check(String[][] rows, int portCol, int keyCols, int minRows) {
        if (rows.length < minRows) {
            return "至少保留 " + minRows + " 行";
        }
        java.util.HashSet<String> seen = new java.util.HashSet<>();
        for (int i = 0; i < rows.length; i++) {
            String key = key(rows[i], keyCols);
            if (key.isEmpty()) {
                return "第 " + (i + 1) + " 行主键为空";
            }
            if (!seen.add(key)) {
                return "重复：" + key;
            }
            if (portCol >= 0 && !portOk(rows[i][portCol])) {
                return "第 " + (i + 1) + " 行端口非法";
            }
        }
        return null;
    }

    /**
     * 拼主键。
     *
     * @param row
     *            一行
     * @param keyCols
     *            列数
     * @return 主键；有空列则空串
     */
    private static String key(String[] row, int keyCols) {
        StringBuilder text = new StringBuilder();
        for (int i = 0; i < keyCols; i++) {
            if (row[i].isEmpty()) {
                return "";
            }
            if (i > 0) {
                text.append('.');
            }
            text.append(row[i]);
        }
        return text.toString();
    }

    /**
     * 端口是否在 1 到 65535。
     *
     * @param text
     *            单元格
     * @return 合法
     */
    private static boolean portOk(String text) {
        try {
            int port = Integer.parseInt(text);
            return port > 0 && port <= 65535;
        } catch (NumberFormatException e) {
            return false;
        }
    }

    /**
     * 拷贝初始行，避免编辑直接改到调用方。
     *
     * @param data
     *            原行
     * @return 副本
     */
    private static String[][] copy(String[][] data) {
        String[][] rows = new String[data.length][];
        for (int i = 0; i < data.length; i++) {
            rows[i] = data[i].clone();
        }
        return rows;
    }
}
