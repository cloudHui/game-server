package com.gamer.data.file.db;

import java.awt.BorderLayout;
import java.awt.Component;
import java.awt.Dimension;
import java.awt.FontMetrics;
import java.awt.Graphics;
import java.awt.Point;
import java.awt.Rectangle;
import java.awt.event.ComponentAdapter;
import java.awt.event.ComponentEvent;
import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.sql.Connection;
import java.util.ArrayList;
import java.util.List;

import javax.swing.JButton;
import javax.swing.JComponent;
import javax.swing.JFileChooser;
import javax.swing.JLabel;
import javax.swing.JMenuItem;
import javax.swing.JPanel;
import javax.swing.JPopupMenu;
import javax.swing.JScrollPane;
import javax.swing.JTabbedPane;
import javax.swing.JTable;
import javax.swing.JTextArea;
import javax.swing.SwingWorker;
import javax.swing.border.Border;
import javax.swing.border.CompoundBorder;
import javax.swing.border.TitledBorder;
import javax.swing.event.DocumentEvent;
import javax.swing.event.DocumentListener;
import javax.swing.filechooser.FileNameExtensionFilter;
import javax.swing.text.BadLocationException;

import com.gamer.data.file.config.DbConfig;
import com.gamer.data.file.config.PathConfig;
import com.gamer.data.ui.ViewUi;

/**
 * 右侧 SQL 执行区：输入、结果表、耗时与报错。
 */
final class SqlPanel {

    /** 查询最多展示的行数 */
    private static final int MAX_ROWS = 200;

    /** 父窗口 */
    private final Component owner;

    /** 外挂 jar */
    private final JarLoader jars;

    /** JDBC */
    private final JdbcClient jdbc;

    /** 根面板，标题为当前连接 */
    private final JPanel view;

    /** SQL 编辑区 */
    private final JTextArea editor = new JTextArea();

    /** 每条语句一个结果页，按分号顺序 */
    private final JTabbedPane pages = ViewUi.tabs();

    /** 耗时、条数、报错 */
    private final JLabel foot = new JLabel("未执行");

    /** 检查 */
    private final JButton checkBtn = ViewUi.click("检查", this::onCheck);

    /** 执行 */
    private final JButton runBtn = ViewUi.primary(ViewUi.click("执行", this::onRun));

    /** 清空编辑区与结果 */
    private final JButton clearBtn = ViewUi.click("清空", this::onClear);

    /** 右侧当前库，对应客户端里查询页右上角的连接和库 */
    private final JLabel target = ViewUi.label(new JLabel(" "));

    /** 底栏文案变化时通知页签 */
    private Runnable onFoot;

    /** 当前连接 */
    private ConnectionConfig config;

    /** 从文件打开时的文件名，页签标题用 */
    private String openedFile;

    /** 打开 SQL 文件的目录，默认 dev */
    private File lastDir = new File(PathConfig.SERVER_DIR, "sql/dev");

    /** 执行代数，避免旧任务刷新界面 */
    private int job;

    /** 执行中禁止再次提交 */
    private boolean busy;

    /**
     * @param owner
     *            父窗口
     * @param jars
     *            与浏览页共用的 jar 加载器
     * @param jdbc
     *            与浏览页共用的 JDBC
     */
    SqlPanel(Component owner, JarLoader jars, JdbcClient jdbc) {
        this.owner = owner;
        this.jars = jars;
        this.jdbc = jdbc;
        view = build();
    }

    /**
     * @return 右侧面板
     */
    JPanel view() {
        return view;
    }

    /**
     * @return 当前连接，还没打开时为 null
     */
    ConnectionConfig config() {
        return config;
    }

    /**
     * 底栏每次改文案时回调，用来同步外层状态条。
     *
     * @param listener
     *            回调
     */
    void onFoot(Runnable listener) {
        this.onFoot = listener;
    }

    /**
     * @return 执行区底部那一行
     */
    String footText() {
        String text = foot.getText();
        return text == null ? "" : text;
    }

    /**
     * @return 打开的文件名，不是从文件来的则为 null
     */
    String openedFile() {
        return openedFile;
    }

    /**
     * 预填语句，不执行。
     *
     * @param sql
     *            编辑区正文
     */
    void setSql(String sql) {
        editor.setText(sql == null ? "" : sql);
        editor.setCaretPosition(0);
    }

    /** 页签关闭时丢掉还没回到界面的结果。 */
    void dispose() {
        dropJob();
    }

    /**
     * 打开空的执行区，不自动执行。
     *
     * @param config
     *            右键的连接
     */
    void edit(ConnectionConfig config) {
        dropJob();
        this.config = config;
        openedFile = null;
        setTitle(config.getAlias());
        showTarget();
        editor.setText("");
        clearTable();
        setFoot("未执行");
    }

    /**
     * 选择 SQL 文件，读入编辑区并执行。取消选择时返回 false。
     *
     * @param config
     *            右键的连接
     * @return 是否已打开文件
     */
    boolean openFile(ConnectionConfig config) {
        JFileChooser chooser = new JFileChooser(lastDir);
        chooser.setFileFilter(new FileNameExtensionFilter("SQL 文件", "sql"));
        if (chooser.showOpenDialog(owner) != JFileChooser.APPROVE_OPTION) {
            return false;
        }
        File file = chooser.getSelectedFile();
        lastDir = file.getParentFile();
        this.config = config;
        openedFile = file.getName();
        setTitle(config.getAlias());
        showTarget();
        String text;
        try {
            byte[] data = Files.readAllBytes(file.toPath());
            text = new String(data, StandardCharsets.UTF_8);
            if (text.startsWith("\uFEFF")) {
                text = text.substring(1);
            }
        } catch (Exception e) {
            dropJob();
            clearTable();
            setFoot("读取文件失败 · " + one(e.getMessage()));
            return true;
        }
        dropJob();
        editor.setText(text);
        editor.setCaretPosition(0);
        onRun();
        return true;
    }

    /** 丢掉尚未回到界面的执行结果，并恢复按钮。 */
    private void dropJob() {
        job++;
        setBusy(false);
    }

    private JPanel build() {
        ViewUi.log(editor);
        editor.setLineWrap(false);
        editor.setWrapStyleWord(false);
        editor.setTabSize(4);
        JPopupMenu menu = new JPopupMenu();
        JMenuItem copy = new JMenuItem("复制");
        copy.addActionListener(e -> editor.copy());
        JMenuItem paste = new JMenuItem("粘贴");
        paste.addActionListener(e -> editor.paste());
        menu.add(paste);
        menu.add(copy);
        editor.setComponentPopupMenu(menu);
        ViewUi.statusBar(foot);

        JScrollPane editorScroll = ViewUi.scroll(editor);
        editorScroll.setRowHeaderView(new SqlGutter(editor));
        JPanel body = new JPanel(new BorderLayout(4, 4));
        body.setOpaque(false);
        body.add(ViewUi.westEast(ViewUi.row(runBtn, checkBtn, clearBtn), target), BorderLayout.NORTH);
        body.add(ViewUi.splitV(ViewUi.card("SQL", editorScroll), ViewUi.card("结果", pages), 0.42), BorderLayout.CENTER);
        body.add(foot, BorderLayout.SOUTH);
        return ViewUi.card("SQL", body);
    }

    private void onCheck() {
        if (busy) {
            return;
        }
        SqlCheck.Out out = SqlCheck.check(editor.getText());
        if (out.error != null) {
            setFoot(out.error);
            return;
        }
        int writes = writes(out.items);
        if (writes > 0) {
            setFoot("检查通过，" + out.items.size() + " 条，含 " + writes + " 条修改");
        } else {
            setFoot("检查通过，" + out.items.size() + " 条");
        }
    }

    private void onRun() {
        if (busy || config == null) {
            return;
        }
        SqlCheck.Out out = SqlCheck.check(editor.getText());
        if (out.error != null) {
            clearTable();
            setFoot(out.error);
            return;
        }
        run(out.items);
    }

    private void onClear() {
        if (busy) {
            return;
        }
        editor.setText("");
        clearTable();
        setFoot("未执行");
    }

    private void run(final List<SqlCheck.Item> items) {
        final int token = ++job;
        final ConnectionConfig cfg = config;
        setBusy(true);
        setFoot("正在执行...");
        new SwingWorker<Batch, Void>() {
            @Override
            protected Batch doInBackground() {
                return exec(cfg, items);
            }

            @Override
            protected void done() {
                if (token != job) {
                    return;
                }
                setBusy(false);
                try {
                    show(get());
                } catch (Exception e) {
                    clearTable();
                    setFoot("执行失败 · " + one(e.getMessage()));
                }
            }
        }.execute();
    }

    private Batch exec(ConnectionConfig cfg, List<SqlCheck.Item> items) {
        Batch batch = new Batch();
        long start = System.currentTimeMillis();
        boolean opened = false;
        try (Connection conn = jdbc.open(cfg, jars.getMysqlLoader(DbConfig.MYSQL_JAR))) {
            opened = true;
            for (SqlCheck.Item item : items) {
                Piece piece = new Piece();
                piece.sql = item.sql;
                try {
                    JdbcClient.Exec result = jdbc.run(conn, piece.sql, MAX_ROWS);
                    batch.done++;
                    if (result.query()) {
                        piece.table = result.table();
                        piece.truncated = result.truncated();
                    } else if (result.updateCount() >= 0) {
                        piece.updated = result.updateCount();
                    }
                    batch.pieces.add(piece);
                } catch (Exception e) {
                    piece.error = e.getMessage() == null ? e.toString() : e.getMessage();
                    batch.pieces.add(piece);
                    batch.failAt = batch.done + 1;
                    batch.error = piece.error;
                    break;
                }
            }
        } catch (Exception e) {
            batch.failAt = opened ? batch.done + 1 : 0;
            batch.error = e.getMessage() == null ? e.toString() : e.getMessage();
        } finally {
            batch.ms = System.currentTimeMillis() - start;
            // 关闭失败忽略
        }
        return batch;
    }

    private void show(Batch batch) {
        pages.removeAll();
        int updates = 0;
        boolean hasUpdate = false;
        boolean truncated = false;
        for (int i = 0; i < batch.pieces.size(); i++) {
            Piece piece = batch.pieces.get(i);
            JTable table = Grid.create();
            if (piece.error != null) {
                Grid.show(table, new Object[][] {{one(piece.error)}}, new Object[] {"报错"});
            } else if (piece.table != null) {
                Grid.show(table, piece.table, null, null);
                truncated = truncated || piece.truncated;
            } else if (piece.updated >= 0) {
                hasUpdate = true;
                updates += piece.updated;
                Grid.show(table, new Object[][] {{"影响 " + piece.updated + " 行"}}, new Object[] {"结果"});
            } else {
                Grid.show(table, new Object[][] {{"完成"}}, new Object[] {"结果"});
            }
            pages.addTab(tabTitle(i, piece), ViewUi.scroll(table));
            pages.setToolTipTextAt(i, tip(piece.sql));
        }
        if (pages.getTabCount() > 0) {
            pages.setSelectedIndex(0);
        }
        pages.revalidate();
        pages.repaint();
        if (batch.error != null) {
            String msg = one(batch.error);
            if (batch.failAt <= 0) {
                setFoot("连接失败 · " + msg + " · 耗时 " + batch.ms + "ms");
            } else if (batch.done > 0) {
                setFoot("第 " + batch.failAt + " 条 · " + msg + " · 前 " + batch.done + " 条已执行 · 耗时 " + batch.ms + "ms");
            } else {
                setFoot("第 " + batch.failAt + " 条 · " + msg + " · 耗时 " + batch.ms + "ms");
            }
            return;
        }
        StringBuilder line = new StringBuilder();
        line.append("耗时 ").append(batch.ms).append("ms · ").append(batch.done).append(" 条");
        if (truncated) {
            line.append(" · 有结果已截断至 ").append(MAX_ROWS).append(" 行");
        }
        if (hasUpdate) {
            line.append(" · 影响 ").append(updates).append(" 行");
        }
        line.append(" · 成功");
        setFoot(line.toString());
    }

    private void clearTable() {
        pages.removeAll();
        pages.revalidate();
        pages.repaint();
    }

    private static String tabTitle(int index, Piece piece) {
        String title = String.valueOf(index + 1);
        if (piece.error != null) {
            return title + " · 失败";
        }
        if (piece.table != null) {
            return piece.truncated ? title + " · " + MAX_ROWS + "行+"
                : title + " · " + piece.table.getRows().size() + "行";
        }
        if (piece.updated >= 0) {
            return title + " · 影响" + piece.updated + "行";
        }
        return title;
    }

    /** 页签提示用的语句摘要。 */
    private static String tip(String sql) {
        String text = one(sql);
        if (text.length() > 120) {
            return text.substring(0, 120) + "...";
        }
        return text;
    }

    private static int writes(List<SqlCheck.Item> items) {
        int n = 0;
        for (SqlCheck.Item item : items) {
            if (item.write) {
                n++;
            }
        }
        return n;
    }

    private static String one(String text) {
        if (text == null) {
            return "";
        }
        return text.replace('\r', ' ').replace('\n', ' ').trim();
    }

    private void setFoot(String text) {
        foot.setText(text);
        foot.setToolTipText(text);
        if (onFoot != null) {
            onFoot.run();
        }
    }

    /** 查询页右上角：别名和库名。 */
    private void showTarget() {
        if (config == null) {
            target.setText(" ");
            target.setToolTipText(null);
            return;
        }
        target.setText(config.getAlias() + "    " + config.getDatabase());
        target.setToolTipText(config.getHost() + ":" + config.getPort());
    }

    private void setBusy(boolean on) {
        busy = on;
        checkBtn.setEnabled(!on);
        runBtn.setEnabled(!on);
        clearBtn.setEnabled(!on);
        editor.setEditable(!on);
    }

    private void setTitle(String title) {
        Border border = view.getBorder();
        if (border instanceof CompoundBorder) {
            Border out = ((CompoundBorder)border).getOutsideBorder();
            if (out instanceof TitledBorder) {
                ((TitledBorder)out).setTitle(title);
                view.repaint();
            }
        }
    }

    /** 一次执行的汇总。 */
    private static final class Batch {
        /** 已成功的条数 */
        private int done;
        /** 失败条号，连接失败为 0 */
        private int failAt;
        /** 数据库或连接报错 */
        private String error;
        /** 按分号拆开的每条结果 */
        private final List<Piece> pieces = new ArrayList<>();
        /** 总耗时毫秒 */
        private long ms;
    }

    /**
     * SQL 编辑区行号。不换行，行号和逻辑行对齐。
     */
    private static final class SqlGutter extends JComponent {
        /** 对应的编辑区 */
        private final JTextArea area;

        /**
         * @param area
         *            SQL 编辑区
         */
        private SqlGutter(JTextArea area) {
            this.area = area;
            setFont(area.getFont());
            setBackground(ViewUi.STATUS);
            setOpaque(true);
            area.addComponentListener(new ComponentAdapter() {
                @Override
                public void componentResized(ComponentEvent e) {
                    refresh();
                }
            });
            area.getDocument().addDocumentListener(new DocumentListener() {
                @Override
                public void insertUpdate(DocumentEvent e) {
                    refresh();
                }

                @Override
                public void removeUpdate(DocumentEvent e) {
                    refresh();
                }

                @Override
                public void changedUpdate(DocumentEvent e) {
                    refresh();
                }
            });
        }

        /** 行数变化后让行号栏变宽。 */
        private void refresh() {
            revalidate();
            repaint();
        }

        @Override
        public Dimension getPreferredSize() {
            int lines = Math.max(1, area.getLineCount());
            int digits = Math.max(2, String.valueOf(lines).length());
            FontMetrics metrics = getFontMetrics(getFont());
            int width = metrics.charWidth('9') * digits + 16;
            int height = Math.max(area.getHeight(), metrics.getHeight() * lines + 8);
            return new Dimension(width, height);
        }

        @Override
        protected void paintComponent(Graphics g) {
            g.setColor(getBackground());
            g.fillRect(0, 0, getWidth(), getHeight());
            g.setColor(ViewUi.LINE);
            g.drawLine(getWidth() - 1, 0, getWidth() - 1, getHeight());
            g.setColor(ViewUi.HINT);
            g.setFont(getFont());
            FontMetrics metrics = g.getFontMetrics();
            Rectangle clip = g.getClipBounds();
            if (clip == null) {
                return;
            }
            int startLine;
            int endLine;
            try {
                startLine = area.getLineOfOffset(area.viewToModel(new Point(0, clip.y)));
                endLine = area.getLineOfOffset(area.viewToModel(new Point(0, clip.y + clip.height)));
            } catch (BadLocationException e) {
                return;
            }
            for (int line = startLine; line <= endLine; line++) {
                try {
                    Rectangle row = area.modelToView(area.getLineStartOffset(line));
                    if (row == null) {
                        continue;
                    }
                    String number = String.valueOf(line + 1);
                    int x = getWidth() - metrics.stringWidth(number) - 8;
                    g.drawString(number, x, row.y + row.height - metrics.getDescent());
                } catch (BadLocationException ignored) {
                    // 文本刚好被删掉时这一行不用画
                }
            }
        }
    }

    /** 一条语句的结果。 */
    private static final class Piece {
        /** 原语句，作页签提示 */
        private String sql;
        /** 查询结果，非查询为 null */
        private JdbcClient.QueryResult table;
        /** 查询行数超过上限 */
        private boolean truncated;
        /** 影响行数，非更新为 -1 */
        private int updated = -1;
        /** 本条报错 */
        private String error;
    }
}
