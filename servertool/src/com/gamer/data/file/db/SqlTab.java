package com.gamer.data.file.db;

import java.awt.BorderLayout;

import javax.swing.JPanel;

/**
 * SQL 页签。多个页签各用一个 {@link SqlPanel}。
 */
final class SqlTab extends JPanel implements WorkSheet {

    /** SQL 编辑和执行 */
    private final SqlPanel panel;

    /**
     * @param module
     *            浏览模块
     * @param config
     *            连接
     * @param editBlank
     *            true 时打开空白编辑区；选文件时不要先清空
     */
    SqlTab(BrowseModule module, ConnectionConfig config, boolean editBlank) {
        super(new BorderLayout());
        setOpaque(false);
        panel = new SqlPanel(module.owner(), module.jars(), module.jdbc());
        panel.onFoot(() -> module.status(SqlTab.this, panel.footText()));
        if (editBlank) {
            panel.edit(config);
        }
        add(panel.view(), BorderLayout.CENTER);
    }

    /**
     * @return 内部 SQL 面板
     */
    SqlPanel panel() {
        return panel;
    }

    @Override
    public ConnectionConfig config() {
        return panel.config();
    }

    @Override
    public void dispose() {
        panel.dispose();
    }

    @Override
    public String statusText() {
        return panel.footText();
    }

    @Override
    public String tip() {
        ConnectionConfig current = panel.config();
        if (current == null) {
            return "SQL";
        }
        String file = panel.openedFile();
        return file == null || file.isEmpty() ? current.summary() : file + " · " + current.summary();
    }
}
