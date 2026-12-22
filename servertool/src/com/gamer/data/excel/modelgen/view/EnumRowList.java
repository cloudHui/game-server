package com.gamer.data.excel.modelgen.view;

import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Component;
import java.awt.event.KeyAdapter;
import java.awt.event.KeyEvent;
import java.io.File;
import java.util.ArrayList;
import java.util.List;

import javax.swing.BoxLayout;
import javax.swing.JCheckBox;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.JTextField;
import javax.swing.SwingWorker;
import javax.swing.event.DocumentEvent;
import javax.swing.event.DocumentListener;

import com.gamer.data.excel.modelgen.domain.ConstType;
import com.gamer.data.excel.modelgen.generator.Generator;
import com.gamer.data.log.Log;
import com.gamer.data.ui.ViewUi;

/**
 * 枚举行勾选。检索同时匹配编号、英文名和中文注释。
 */
public class EnumRowList extends JPanel {

    private final Log log;
    private final JTextField search = new JTextField();
    private final JCheckBox visibleAll = ViewUi.check("可见行", false);
    private final JLabel state = ViewUi.label("选择数据枚举名后读取行");
    private final JPanel rows = new JPanel();
    private String loaded = "";
    private int ticket;

    /**
     * @param log
     *            日志
     */
    public EnumRowList(Log log) {
        super(new BorderLayout(0, 4));
        this.log = log;
        setOpaque(false);
        rows.setLayout(new BoxLayout(rows, BoxLayout.Y_AXIS));
        rows.setOpaque(false);
        JLabel caption = ViewUi.label("检索");
        caption.setForeground(Color.RED);
        search.setForeground(Color.RED);
        search.setToolTipText("编号、英文名或中文，Esc 清空");
        search.addKeyListener(new KeyAdapter() {
            @Override
            public void keyPressed(KeyEvent event) {
                if (event.getKeyCode() == KeyEvent.VK_ESCAPE && !search.getText().isEmpty()) {
                    search.setText("");
                    event.consume();
                }
            }
        });
        search.getDocument().addDocumentListener(new DocumentListener() {
            @Override
            public void insertUpdate(DocumentEvent event) {
                filter();
            }

            @Override
            public void removeUpdate(DocumentEvent event) {
                filter();
            }

            @Override
            public void changedUpdate(DocumentEvent event) {
                filter();
            }
        });
        visibleAll.addActionListener(event -> toggleVisible());
        JPanel top = new JPanel(new BorderLayout(6, 0));
        top.setOpaque(false);
        top.add(caption, BorderLayout.WEST);
        top.add(search, BorderLayout.CENTER);
        top.add(visibleAll, BorderLayout.EAST);
        JScrollPane scroll = ViewUi.scroll(rows);
        int rowHeight = Math.max(visibleAll.getPreferredSize().height, 16);
        scroll.getVerticalScrollBar().setUnitIncrement(rowHeight + rowHeight / 2);
        add(top, BorderLayout.NORTH);
        add(scroll, BorderLayout.CENTER);
        add(state, BorderLayout.SOUTH);
    }

    /**
     * 打开这张表的行。同一文件不重复读。
     *
     * @param excel
     *            配置表
     */
    public void open(File excel) {
        String name = excel.getName();
        if (name.equals(loaded)) {
            filter();
            return;
        }
        final int token = ++ticket;
        rows.removeAll();
        state.setText("正在读取行");
        new SwingWorker<List<ConstType>, Void>() {
            @Override
            protected List<ConstType> doInBackground() throws Exception {
                return Generator.readConstRows(excel);
            }

            @Override
            protected void done() {
                if (token != ticket) {
                    return;
                }
                try {
                    fill(name, get());
                } catch (Exception ex) {
                    state.setText("读取失败");
                    log.logMessage("读取枚举行失败: " + ex.getMessage());
                }
            }
        }.execute();
    }

    /** 取消全部勾选。 */
    public void clearChecks() {
        for (int i = 0; i < rows.getComponentCount(); i++) {
            ((JCheckBox) rows.getComponent(i)).setSelected(false);
        }
        visibleAll.setSelected(false);
    }

    /**
     * @return 当前勾选行，按表中的顺序
     */
    public List<ConstType> checked() {
        List<ConstType> picked = new ArrayList<ConstType>();
        for (int i = 0; i < rows.getComponentCount(); i++) {
            JCheckBox box = (JCheckBox) rows.getComponent(i);
            if (box.isSelected()) {
                picked.add((ConstType) box.getClientProperty(ROW));
            }
        }
        return picked;
    }

    private void fill(String name, List<ConstType> data) {
        loaded = name;
        for (int i = 0; i < data.size(); i++) {
            ConstType item = data.get(i);
            JCheckBox box = ViewUi.check(item.getId() + "  " + item.getName() + "  " + item.getDes(), false);
            box.putClientProperty(ROW, item);
            box.setAlignmentX(Component.LEFT_ALIGNMENT);
            rows.add(box);
        }
        state.setText("共 " + data.size() + " 行");
        filter();
        revalidate();
        repaint();
    }

    private void filter() {
        String text = search.getText().trim();
        String lower = text.toLowerCase();
        int shown = 0;
        for (int i = 0; i < rows.getComponentCount(); i++) {
            JCheckBox box = (JCheckBox) rows.getComponent(i);
            ConstType item = (ConstType) box.getClientProperty(ROW);
            boolean hit = text.isEmpty() || String.valueOf(item.getId()).contains(text)
                || item.getName().toLowerCase().contains(lower) || item.getDes().contains(text);
            box.setVisible(hit);
            if (hit) {
                shown++;
            }
        }
        if (rows.getComponentCount() > 0) {
            state.setText("显示 " + shown + " / " + rows.getComponentCount());
        }
        rows.revalidate();
        rows.repaint();
    }

    private void toggleVisible() {
        boolean on = visibleAll.isSelected();
        for (int i = 0; i < rows.getComponentCount(); i++) {
            JCheckBox box = (JCheckBox) rows.getComponent(i);
            if (box.isVisible()) {
                box.setSelected(on);
            }
        }
    }

    private static final String ROW = "row";
}
