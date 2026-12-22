package com.gamer.data.file.task;

import java.awt.Dimension;
import java.awt.Graphics;
import java.awt.Insets;
import java.awt.event.MouseEvent;
import java.time.LocalDate;

import javax.swing.JTextField;

import com.gamer.data.ui.ViewUi;

/**
 * 任务页共用输入框。
 */
final class InputFields {

    private InputFields() {}

    /**
     * 日期框：空时淡色显示昨天或今天，不写入文本。
     *
     * @param from
     *            true 为起始（昨天），false 为截止（今天）
     * @return 输入框
     */
    static JTextField date(final boolean from) {
        String tip = from ? "yyyy-MM-dd，空则昨天" : "yyyy-MM-dd，空则今天（含当天）";
        JTextField f = new JTextField(10) {
            @Override
            protected void paintComponent(Graphics g) {
                super.paintComponent(g);
                if (!getText().isEmpty()) {
                    return;
                }
                Graphics g2 = g.create();
                try {
                    Insets in = getInsets();
                    g2.setColor(ViewUi.HINT);
                    g2.setFont(getFont());
                    String prompt = from ? LocalDate.now().minusDays(1).toString() : LocalDate.now().toString();
                    int y = (getHeight() + g2.getFontMetrics().getAscent() - g2.getFontMetrics().getDescent()) / 2;
                    g2.drawString(prompt, in.left, y);
                } finally {
                    g2.dispose();
                }
            }

            @Override
            public String getToolTipText(MouseEvent event) {
                return getText().isEmpty() ? super.getToolTipText(event) : getText();
            }
        };
        size(f, 10);
        f.setToolTipText(tip);
        return f;
    }

    /**
     * 统一高度的输入框。
     *
     * @param cols
     *            列宽
     * @param tip
     *            提示，可空
     * @return 输入框
     */
    static JTextField text(int cols, String tip) {
        JTextField f = new JTextField(cols) {
            @Override
            public String getToolTipText(MouseEvent event) {
                return getText().isEmpty() ? super.getToolTipText(event) : getText();
            }
        };
        size(f, cols);
        f.setToolTipText(tip == null ? "" : tip);
        return f;
    }

    /**
     * 按数字字宽锁宽，避免默认 m 字宽挤掉相邻框。
     *
     * @param f
     *            输入框
     * @param cols
     *            列数
     */
    private static void size(JTextField f, int cols) {
        ViewUi.compactField(f);
        Dimension size = new Dimension(Math.max(40, f.getFontMetrics(f.getFont()).charWidth('0') * cols + 12), 26);
        f.setPreferredSize(size);
        f.setMinimumSize(size);
        f.setMaximumSize(size);
    }
}
