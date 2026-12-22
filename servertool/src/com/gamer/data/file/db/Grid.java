package com.gamer.data.file.db;

import java.util.List;

import javax.swing.JTable;
import javax.swing.table.DefaultTableModel;

import com.gamer.data.ui.ViewUi;

/**
 * 数据库只读表。浏览页和 SQL 结果页共用。
 */
final class Grid {

    private Grid() {}

    /**
     * 按格复制的只读表，列宽不自动撑满。
     *
     * @return 表格
     */
    static JTable create() {
        JTable table = new JTable();
        table.setAutoResizeMode(JTable.AUTO_RESIZE_OFF);
        ViewUi.table(table);
        ViewUi.enableCellCopy(table);
        return table;
    }

    /**
     * 填入查询结果。能对上 BLOB 规则时走 {@link CellFormatter}。
     *
     * @param table
     *            表格
     * @param result
     *            查询结果
     * @param dbTable
     *            表名，没有则不解析 proto
     * @param decoder
     *            proto 解码器，可为 null
     */
    static void show(JTable table, JdbcClient.QueryResult result, String dbTable, ProtoBlobDecoder decoder) {
        fill(table, result, result.getColumns(), dbTable, decoder, 0);
    }

    /**
     * 数据页：第一列是行号。
     *
     * @param table
     *            表格
     * @param result
     *            查询结果
     * @param columns
     *            要显示的列
     * @param dbTable
     *            表名，用来解 BLOB
     * @param decoder
     *            proto 解码器
     * @param firstRow
     *            本页第一行行号，从 1 计
     */
    static void showPage(JTable table, JdbcClient.QueryResult result, List<String> columns, String dbTable,
                         ProtoBlobDecoder decoder, int firstRow) {
        fill(table, result, columns, dbTable, decoder, firstRow);
    }

    /**
     * 格式化并填入表格。firstRow 大于 0 时最左一列是行号。
     *
     * @param table
     *            表格
     * @param result
     *            查询结果
     * @param columns
     *            列
     * @param dbTable
     *            表名
     * @param decoder
     *            proto 解码器
     * @param firstRow
     *            行号起点，0 表示不要行号
     */
    private static void fill(JTable table, JdbcClient.QueryResult result, List<String> columns, String dbTable,
                             ProtoBlobDecoder decoder, int firstRow) {
        int extra = firstRow > 0 ? 1 : 0;
        Object[] headers = new Object[columns.size() + extra];
        if (extra == 1) {
            headers[0] = "#";
        }
        for (int c = 0; c < columns.size(); c++) {
            headers[c + extra] = columns.get(c);
        }
        Object[][] rows = new Object[result.getRows().size()][headers.length];
        for (int r = 0; r < rows.length; r++) {
            if (extra == 1) {
                rows[r][0] = firstRow + r;
            }
            JdbcClient.RowData row = result.getRows().get(r);
            for (int c = 0; c < columns.size(); c++) {
                String column = columns.get(c);
                rows[r][c + extra] = CellFormatter.formatForTable(row.get(column), dbTable, column, decoder);
            }
        }
        show(table, rows, headers);
    }

    /**
     * 填入已格式化的单元格。
     *
     * @param table
     *            表格
     * @param rows
     *            行
     * @param columns
     *            列名
     */
    static void show(JTable table, final Object[][] rows, final Object[] columns) {
        table.setModel(new DefaultTableModel(rows, columns) {
            @Override
            public boolean isCellEditable(int row, int column) {
                return false;
            }
        });
    }
}
