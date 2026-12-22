package com.gamer.data.file.db;

import java.awt.BorderLayout;
import java.awt.FlowLayout;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import javax.swing.BorderFactory;
import javax.swing.DefaultComboBoxModel;
import javax.swing.JButton;
import javax.swing.JComboBox;
import javax.swing.JLabel;
import javax.swing.JOptionPane;
import javax.swing.JPanel;
import javax.swing.JTable;
import javax.swing.JTextField;
import javax.swing.SwingConstants;
import javax.swing.SwingWorker;
import javax.swing.table.DefaultTableCellRenderer;
import javax.swing.table.TableColumn;

import com.gamer.data.file.config.DbConfig;
import com.gamer.data.ui.ViewUi;

/**
 * 表数据页。上面是路径和条件，中间是带行号的表，下面是总行数和翻页。
 */
final class TablePane extends JPanel implements WorkSheet {

    /** 筛选运算符：展示名、SQL */
    private static final String[][] OPS = {{"等于", "="}, {"不等于", "!="}, {"大于", ">"}, {"小于", "<"},
        {"大于等于", ">="}, {"小于等于", "<="}, {"包含", "LIKE"}, {"为空", "IS NULL"}, {"不为空", "IS NOT NULL"}};

    /** 不排序 */
    private static final String NO_ORDER = "无";

    /** 浏览模块 */
    private final BrowseModule module;

    /** 本页连接 */
    private final ConnectionConfig config;

    /** 本页表 */
    private final JdbcClient.TableInfo info;

    /** 路径：账号 / 库 / 表 / 字段数 */
    private final JLabel pathLabel = new JLabel();

    /** WHERE 列 */
    private final JComboBox<String> whereBox = new JComboBox<>();

    /** WHERE 运算符 */
    private final JComboBox<String> opBox = new JComboBox<>();

    /** WHERE 值 */
    private final JTextField whereValue = new JTextField(12);

    /** ORDER BY 列 */
    private final JComboBox<String> orderBox = new JComboBox<>();

    /** 数据表 */
    private final JTable grid = Grid.create();

    /** 底栏说明 */
    private final JLabel pageLabel = new JLabel("共 - 行");

    /** 上一页 */
    private final JButton prevBtn = new JButton("‹");

    /** 下一页 */
    private final JButton nextBtn = new JButton("›");

    /** 当前页，从 1 开始 */
    private int page = 1;

    /** 当前页原始结果，双击 BLOB 时用 */
    private JdbcClient.QueryResult rows;

    /** 查询代数，丢掉已关闭或已翻页的旧结果 */
    private int version;

    /** 当前查询任务 */
    private SwingWorker<JdbcClient.QueryResult, Void> worker;

    /** 全部列名 */
    private List<String> columns = new ArrayList<>();

    /** 勾选后仍显示的列，空表示全部 */
    private List<String> picked = new ArrayList<>();

    /** 列名 → 类型和注释，表头第二行 */
    private final Map<String, String> tips = new HashMap<>();

    /** 列注释是否已经查过。失败也不再反复查。 */
    private boolean tipsLoaded;

    /** 第一次渲染用默认列宽 */
    private boolean resetWidths = true;

    /** 刷新下拉时不要触发重新查询 */
    private boolean mute;

    /** 底栏文案 */
    private String lastNote = "";

    /**
     * @param module
     *            浏览模块
     * @param config
     *            连接
     * @param info
     *            表
     */
    TablePane(BrowseModule module, ConnectionConfig config, JdbcClient.TableInfo info) {
        super(new BorderLayout(0, 4));
        this.module = module;
        this.config = config;
        this.info = info;
        setOpaque(false);
        setBorder(BorderFactory.createEmptyBorder(2, 4, 2, 4));
        path();
        ops();
        grid.getTableHeader().setDefaultRenderer(new Head());
        grid.addMouseListener(new MouseAdapter() {
            @Override
            public void mouseClicked(MouseEvent e) {
                if (e.getClickCount() == 2) {
                    blob();
                }
            }
        });
        add(bar(), BorderLayout.NORTH);
        add(ViewUi.scroll(grid), BorderLayout.CENTER);
        add(pager(), BorderLayout.SOUTH);
        load();
    }

    /**
     * 同一连接、同一张表只开一个页签。
     *
     * @param alias
     *            连接别名
     * @param table
     *            表名
     * @return 是否这一页
     */
    boolean same(String alias, String table) {
        return config.getAlias().equals(alias) && info.getName().equals(table);
    }

    @Override
    public ConnectionConfig config() {
        return config;
    }

    /** 停掉还在跑的查询。 */
    @Override
    public void dispose() {
        stop();
    }

    @Override
    public String statusText() {
        return lastNote;
    }

    @Override
    public String tip() {
        String base = config.getAlias() + " / " + config.getDatabase() + " / " + info.getName();
        return info.getComment().isEmpty() ? base : base + " / " + info.getComment();
    }

    /** 顶部路径。字段数等查完再补。 */
    private void path() {
        ViewUi.label(pathLabel);
        title(info.getComment().isEmpty() ? "" : info.getComment());
    }

    /**
     * 写路径。有字段数时显示字段数，否则显示表注释。
     *
     * @param extra
     *            表注释或字段数
     */
    private void title(String extra) {
        pathLabel.setText(config.getAlias() + "   /   " + config.getDatabase() + "   /   " + info.getName()
            + (extra == null || extra.isEmpty() ? "" : "    " + extra));
    }

    /** 运算符下拉。空值运算符不用填值。 */
    private void ops() {
        DefaultComboBoxModel<String> model = new DefaultComboBoxModel<>();
        for (String[] op : OPS) {
            model.addElement(op[0]);
        }
        opBox.setModel(model);
        opBox.addActionListener(e -> whereValue.setEnabled(needValue()));
        whereValue.setEnabled(needValue());
        orderBox.addItem(NO_ORDER);
        orderBox.addActionListener(e -> {
            if (!mute) {
                find();
            }
        });
    }

    /**
     * @return 当前运算符要不要填值
     */
    private boolean needValue() {
        String sql = op();
        return !"IS NULL".equals(sql) && !"IS NOT NULL".equals(sql);
    }

    /**
     * @return 当前运算符的 SQL
     */
    private String op() {
        int index = opBox.getSelectedIndex();
        return index < 0 || index >= OPS.length ? "=" : OPS[index][1];
    }

    /**
     * @return 选中的排序列，不排序时 null
     */
    private String order() {
        Object item = orderBox.getSelectedItem();
        if (item == null || NO_ORDER.equals(item)) {
            return null;
        }
        return String.valueOf(item);
    }

    /**
     * 条件条：路径、WHERE、ORDER BY、字段。
     *
     * @return 条件条
     */
    private JPanel bar() {
        ViewUi.compactCombo(whereBox);
        ViewUi.compactCombo(opBox);
        ViewUi.compactCombo(orderBox);
        ViewUi.compactField(whereValue);
        whereValue.addActionListener(e -> find());
        JPanel row = new JPanel(new FlowLayout(FlowLayout.LEFT, 6, 2));
        row.setOpaque(false);
        row.add(ViewUi.label("WHERE"));
        row.add(whereBox);
        row.add(opBox);
        row.add(whereValue);
        row.add(ViewUi.click("查询", this::find));
        row.add(ViewUi.click("重置", this::reset));
        row.add(ViewUi.label("ORDER BY"));
        row.add(orderBox);
        row.add(ViewUi.click("字段", this::pick));
        JPanel wrap = new JPanel(new BorderLayout(0, 2));
        wrap.setOpaque(false);
        wrap.add(pathLabel, BorderLayout.NORTH);
        wrap.add(row, BorderLayout.CENTER);
        return wrap;
    }

    /**
     * 底栏：总行数和翻页。
     *
     * @return 底栏
     */
    private JPanel pager() {
        ViewUi.style(prevBtn);
        ViewUi.style(nextBtn);
        ViewUi.label(pageLabel);
        prevBtn.addActionListener(e -> go(page - 1));
        nextBtn.addActionListener(e -> go(page + 1));
        prevBtn.setEnabled(false);
        nextBtn.setEnabled(false);
        JPanel row = new JPanel(new FlowLayout(FlowLayout.LEFT, 6, 2));
        row.setOpaque(false);
        row.add(pageLabel);
        row.add(prevBtn);
        row.add(nextBtn);
        return row;
    }

    /** 按当前 WHERE 和 ORDER BY 加载这一页。 */
    private void load() {
        if (!module.ensureJars()) {
            note("驱动未加载");
            return;
        }
        stop();
        final int now = page;
        final int token = version;
        final QueryFilter filter = where();
        final String orderBy = order();
        note("正在读取 " + info.getName() + "  第 " + now + " 页");
        worker = new SwingWorker<JdbcClient.QueryResult, Void>() {
            @Override
            protected JdbcClient.QueryResult doInBackground() throws Exception {
                module.bindDecoder();
                if (!tipsLoaded) {
                    try {
                        tips.putAll(module.jdbc().columnTips(config, module.mysql(), info.getName()));
                    } catch (Exception ignored) {
                        // 没有列注释也不影响看数据
                    }
                    tipsLoaded = true;
                }
                int offset = (now - 1) * DbConfig.ROW_LIMIT;
                return module.jdbc().queryTablePage(config, module.mysql(), info.getName(), filter, orderBy, offset,
                    DbConfig.ROW_LIMIT);
            }

            @Override
            protected void done() {
                if (token != version) {
                    return;
                }
                try {
                    JdbcClient.QueryResult result = get();
                    rows = result;
                    columns = new ArrayList<>(result.getColumns());
                    if (picked.isEmpty()) {
                        picked = new ArrayList<>(columns);
                    } else {
                        picked.retainAll(columns);
                        if (picked.isEmpty()) {
                            picked = new ArrayList<>(columns);
                        }
                    }
                    cols();
                    paint();
                    int totalPages = pages(result.getTotalCount());
                    if (page > totalPages) {
                        page = totalPages;
                        load();
                        return;
                    }
                } catch (Exception e) {
                    if (isCancelled() || token != version) {
                        return;
                    }
                    note("读取失败");
                    module.showError("读取表失败", e);
                }
            }
        };
        worker.execute();
    }

    /** 取消未完成的查询，让它的结果作废。 */
    private void stop() {
        version++;
        if (worker != null && !worker.isDone()) {
            worker.cancel(true);
        }
        worker = null;
    }

    /**
     * 记下状态并通知底栏。
     *
     * @param message
     *            状态
     */
    private void note(String message) {
        lastNote = message == null ? "" : message;
        module.status(this, lastNote);
    }

    /**
     * 读 WHERE。值为空又不是空值运算符时，当成没有条件。
     *
     * @return 条件，没有时 null
     */
    private QueryFilter where() {
        QueryFilter filter = new QueryFilter();
        filter.setColumn((String) whereBox.getSelectedItem());
        filter.setOperator(op());
        filter.setValue(whereValue.getText());
        if (filter.isEmpty() || (!filter.isNullOperator()
            && (filter.getValue() == null || filter.getValue().trim().isEmpty()))) {
            return null;
        }
        return filter;
    }

    /** 用查到的列刷新 WHERE 和 ORDER BY，并写上字段数。 */
    private void cols() {
        mute = true;
        String whereCol = (String) whereBox.getSelectedItem();
        String orderCol = order();
        whereBox.setModel(model(columns, whereCol, false));
        orderBox.setModel(model(columns, orderCol, true));
        mute = false;
        title(columns.size() + " 字段");
    }

    /**
     * @param names
     *            列名
     * @param selected
     *            要保住的选中项
     * @param withNone
     *            是否在最前面加「无」
     * @return 下拉模型
     */
    private DefaultComboBoxModel<String> model(List<String> names, String selected, boolean withNone) {
        DefaultComboBoxModel<String> model = new DefaultComboBoxModel<>();
        if (withNone) {
            model.addElement(NO_ORDER);
        }
        for (String name : names) {
            model.addElement(name);
        }
        if (selected != null && model.getIndexOf(selected) >= 0) {
            model.setSelectedItem(selected);
        }
        return model;
    }

    /** 画当前页。左侧行号，表头带类型和注释，列宽沿用上次。 */
    private void paint() {
        if (rows == null) {
            return;
        }
        List<String> show = shown();
        Map<String, Integer> widths = resetWidths ? new HashMap<>() : widths();
        Grid.showPage(grid, rows, show, info.getName(), module.decoder(), (page - 1) * DbConfig.ROW_LIMIT + 1);
        grid.getColumnModel().getColumn(0).setPreferredWidth(46);
        grid.getColumnModel().getColumn(0).setMaxWidth(56);
        putWidths(widths);
        resetWidths = false;
    }

    /**
     * @return 当前列宽，键是列名
     */
    private Map<String, Integer> widths() {
        Map<String, Integer> map = new HashMap<>();
        for (int i = 0; i < grid.getColumnModel().getColumnCount(); i++) {
            TableColumn column = grid.getColumnModel().getColumn(i);
            map.put(String.valueOf(column.getHeaderValue()), column.getWidth());
        }
        return map;
    }

    /**
     * 同名列恢复上次宽度。
     *
     * @param map
     *            列名到宽度
     */
    private void putWidths(Map<String, Integer> map) {
        for (int i = 0; i < grid.getColumnModel().getColumnCount(); i++) {
            TableColumn column = grid.getColumnModel().getColumn(i);
            Integer width = map.get(String.valueOf(column.getHeaderValue()));
            if (width != null && width > 0) {
                column.setPreferredWidth(width);
            }
        }
    }

    /**
     * @return 要画出来的数据列，不含行号
     */
    private List<String> shown() {
        if (picked.isEmpty()) {
            return new ArrayList<>(columns);
        }
        List<String> show = new ArrayList<>();
        for (String name : columns) {
            if (picked.contains(name)) {
                show.add(name);
            }
        }
        return show.isEmpty() ? new ArrayList<>(columns) : show;
    }

    /**
     * 刷新总行数和翻页按钮。
     *
     * @param total
     *            总行数
     * @return 总页数
     */
    private int pages(long total) {
        int size = DbConfig.ROW_LIMIT;
        int count = total <= 0 ? 1 : (int) ((total + size - 1) / size);
        String text = "共 " + total + " 行    " + size + " 行/页    " + page + " / " + count;
        pageLabel.setText(text);
        note(text);
        prevBtn.setEnabled(page > 1);
        nextBtn.setEnabled(page < count);
        return count;
    }

    /**
     * 翻到指定页。
     *
     * @param next
     *            页码，从 1 开始
     */
    private void go(int next) {
        if (next < 1) {
            return;
        }
        page = next;
        load();
    }

    /** 按当前条件从第 1 页重新查。 */
    private void find() {
        page = 1;
        load();
    }

    /** 清空 WHERE 和排序后再查。 */
    private void reset() {
        whereValue.setText("");
        if (opBox.getItemCount() > 0) {
            opBox.setSelectedIndex(0);
        }
        mute = true;
        orderBox.setSelectedItem(NO_ORDER);
        mute = false;
        whereValue.setEnabled(needValue());
        find();
    }

    /** 勾选要显示的字段。 */
    private void pick() {
        if (columns.isEmpty()) {
            JOptionPane.showMessageDialog(module.owner(), "请等数据加载完成", "提示", JOptionPane.INFORMATION_MESSAGE);
            return;
        }
        List<String> selected = ColumnSelectDialog.show(module.owner(), columns, picked.isEmpty() ? columns : picked);
        if (selected != null && !selected.isEmpty()) {
            picked = selected;
            paint();
        }
    }

    /** 双击 BLOB 单元格，弹出只读详情。行号列忽略。 */
    private void blob() {
        if (rows == null) {
            return;
        }
        int row = grid.getSelectedRow();
        int col = grid.getSelectedColumn();
        if (row < 0 || col <= 0 || row >= rows.getRows().size()) {
            return;
        }
        List<String> show = shown();
        if (col - 1 >= show.size()) {
            return;
        }
        String column = show.get(col - 1);
        Object raw = rows.getRows().get(row).get(column);
        if (!(raw instanceof byte[])) {
            return;
        }
        String detail = CellFormatter.formatForDetail(raw, info.getName(), column, module.decoder());
        FormDialogs.showDetailDialog(module.owner(), info.getName() + "." + column, detail);
    }

    /** 表头两行：列名，下面是类型和注释。 */
    private final class Head extends DefaultTableCellRenderer {

        /**
         * @return 表头单元格
         */
        @Override
        public java.awt.Component getTableCellRendererComponent(JTable table, Object value, boolean selected,
            boolean focus, int row, int column) {
            String name = value == null ? "" : String.valueOf(value);
            String tip = tips.get(name);
            String text = tip == null || tip.isEmpty() ? name
                : "<html>" + esc(name) + "<br><span style='font-weight:normal;color:#6e7682'>" + esc(tip)
                    + "</span></html>";
            JLabel label = (JLabel) super.getTableCellRendererComponent(table, text, false, false, row, column);
            label.setVerticalAlignment(SwingConstants.TOP);
            label.setBackground(ViewUi.STATUS);
            label.setForeground(ViewUi.TITLE);
            return label;
        }

        /**
         * @param text
         *            原文
         * @return 可放进 HTML 的文本
         */
        private String esc(String text) {
            return text.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;");
        }
    }
}
