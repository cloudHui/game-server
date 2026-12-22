package com.gamer.data.file.reset;

import javax.swing.JDialog;
import javax.swing.JOptionPane;
import javax.swing.JScrollPane;
import javax.swing.JTextArea;
import javax.swing.SwingUtilities;

/** 新公告的非阻塞提示，同一时刻只保留一个提示框。 */
final class ResetNotice {
    /** 当前提示窗口，仅在界面线程访问。 */
    private static JDialog dialog;

    private ResetNotice() {}

    /** 在界面线程展示公告，查询线程立即返回。 */
    static void show(final String message) {
        SwingUtilities.invokeLater(new Runnable() {
            @Override
            public void run() {
                open(message);
            }
        });
    }

    private static void open(String message) {
        if (dialog != null) {
            dialog.dispose();
        }
        // 使用纯文本控件，公告内容不参与 Swing HTML 渲染。
        JTextArea text = new JTextArea(message, 12, 48);
        text.setEditable(false);
        text.setLineWrap(true);
        text.setWrapStyleWord(true);
        text.setCaretPosition(0);
        JOptionPane pane = new JOptionPane(new JScrollPane(text), JOptionPane.INFORMATION_MESSAGE);
        dialog = pane.createDialog("发现新的 Antigravity 重置公告");
        dialog.setModal(false);
        dialog.setDefaultCloseOperation(JDialog.DISPOSE_ON_CLOSE);
        dialog.setVisible(true);
    }
}
