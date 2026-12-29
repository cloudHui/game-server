package com.gamer.data.file.reset;

import java.awt.event.WindowAdapter;
import java.awt.event.WindowEvent;

import javax.swing.JDialog;
import javax.swing.JOptionPane;
import javax.swing.JScrollPane;
import javax.swing.JTextArea;
import javax.swing.SwingUtilities;

/** 新公告非阻塞提示框：同刻只留一个窗口，旧窗未关时追加内容防覆盖。 */
final class ResetNotice {
    /** 多条通知分隔线。 */
    static final String SEP = "\n\n----------------------------------------\n\n";
    /** 当前弹窗，仅在 EDT 访问。 */
    private static JDialog win;
    /** 弹窗文本区，仅在 EDT 访问。 */
    private static JTextArea area;

    private ResetNotice() {}

    /** 在界面线程弹出或追加公告。 */
    static void show(String title, String msg) {
        SwingUtilities.invokeLater(() -> open(title, msg));
    }

    private static void open(String title, String msg) {
        if (win != null && win.isVisible() && area != null) {
            area.append(SEP + msg);
            area.setCaretPosition(area.getDocument().getLength());
            win.setTitle("发现新的重置公告");
            win.toFront();
            return;
        }
        if (win != null) {
            win.dispose();
        }
        // 用纯文本区，避免 Swing HTML 渲染。
        JTextArea text = new JTextArea(msg, 14, 52);
        text.setEditable(false);
        text.setLineWrap(true);
        text.setWrapStyleWord(true);
        text.setCaretPosition(0);

        JDialog dialog = new JOptionPane(new JScrollPane(text), JOptionPane.INFORMATION_MESSAGE).createDialog(title);
        dialog.setModal(false);
        dialog.setDefaultCloseOperation(JDialog.DISPOSE_ON_CLOSE);
        dialog.addWindowListener(new WindowAdapter() {
            @Override
            public void windowClosed(WindowEvent e) {
                if (win == dialog) {
                    win = null;
                    area = null;
                }
            }
        });
        win = dialog;
        area = text;
        dialog.setVisible(true);
    }
}
