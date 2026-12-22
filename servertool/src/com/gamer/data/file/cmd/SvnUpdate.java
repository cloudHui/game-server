package com.gamer.data.file.cmd;

import java.util.Locale;

/**
 * svn update 遇冲突时不进入选择提示。
 * <p>
 * 图形界面没有控制台，提示读到的是空输入，svn 会反复询问。进程不退出，状态栏一直计时，同目录后面的任务也起不来。
 */
public final class SvnUpdate {

    /** 普通输出。 */
    public static final int NONE = 0;
    /** 冲突已发生，但命令还能自己结束（推迟后的概要或状态行）。 */
    public static final int NOTE = 1;
    /** 停在选择提示上，需要结束进程。 */
    public static final int PROMPT = 2;

    private SvnUpdate() {}

    /**
     * 单条 svn update 补上非交互和推迟。已写过的参数、以及带管道或重定向的命令不动。
     *
     * @param command
     *            原始命令
     * @return 实际执行的命令；非更新命令原样返回
     */
    public static String executable(String command) {
        if (command == null) {
            return "";
        }
        String normalized = command.trim().replaceAll("\\s+", " ");
        if (!isPlainUpdate(normalized)) {
            return command;
        }
        String lower = normalized.toLowerCase(Locale.ROOT);
        StringBuilder sb = new StringBuilder(normalized);
        if (!lower.contains("--non-interactive")) {
            sb.append(" --non-interactive");
        }
        if (!lower.contains("--accept")) {
            sb.append(" --accept postpone");
        }
        return sb.toString();
    }

    /**
     * 是否为不带管道、重定向的 svn update。
     *
     * @param command
     *            命令
     * @return 是更新命令
     */
    public static boolean isUpdate(String command) {
        if (command == null) {
            return false;
        }
        return isPlainUpdate(command.trim().replaceAll("\\s+", " "));
    }

    /**
     * 分辨一行 svn 输出。
     *
     * @param line
     *            一行输出
     * @return {@link #NONE}、{@link #NOTE} 或 {@link #PROMPT}
     */
    public static int classify(String line) {
        if (line == null || line.isEmpty()) {
            return NONE;
        }
        if (isPrompt(line)) {
            return PROMPT;
        }
        if (isNote(line)) {
            return NOTE;
        }
        return NONE;
    }

    /** 不含 shell 串联符号的 svn update。 */
    private static boolean isPlainUpdate(String normalized) {
        String lower = normalized.toLowerCase(Locale.ROOT);
        if (!(lower.equals("svn update") || lower.startsWith("svn update "))) {
            return false;
        }
        return lower.indexOf('&') < 0 && lower.indexOf('|') < 0 && lower.indexOf('>') < 0 && lower.indexOf('<') < 0;
    }

    /** 冲突选择菜单。空输入时 svn 会把这一行反复打出来。 */
    private static boolean isPrompt(String line) {
        String lower = line.toLowerCase(Locale.ROOT);
        boolean postpone = lower.contains("postpone") || line.contains("推迟");
        if (lower.contains("(p)") && postpone) {
            return true;
        }
        boolean select = lower.contains("select:") || line.contains("选择:") || line.contains("选择：");
        return select && (postpone || lower.contains("mine-conflict") || line.contains("我的"));
    }

    /** 推迟成功后的概要，或状态列上的 C。数量为 0 的行不算。 */
    private static boolean isNote(String line) {
        String text = line.trim();
        String lower = text.toLowerCase(Locale.ROOT);
        if (lower.startsWith("summary of conflicts") || text.startsWith("冲突概要")) {
            return true;
        }
        if (lower.startsWith("text conflicts") || lower.startsWith("tree conflicts")
            || lower.startsWith("property conflicts") || text.startsWith("正文冲突") || text.startsWith("树冲突")
            || text.startsWith("属性冲突")) {
            return countAtEnd(text) > 0;
        }
        return isConflictStatus(line);
    }

    /** 行尾数字；没有数字时返回 1，让概要标题仍算冲突。 */
    private static int countAtEnd(String text) {
        int i = text.length() - 1;
        while (i >= 0 && Character.isWhitespace(text.charAt(i))) {
            i--;
        }
        if (i < 0 || !Character.isDigit(text.charAt(i))) {
            return 1;
        }
        int end = i + 1;
        while (i >= 0 && Character.isDigit(text.charAt(i))) {
            i--;
        }
        try {
            return Integer.parseInt(text.substring(i + 1, end));
        } catch (NumberFormatException e) {
            return 1;
        }
    }

    /**
     * 正文冲突是行首 C，树冲突是前面若干空格再 C。
     */
    private static boolean isConflictStatus(String line) {
        int i = 0;
        while (i < line.length() && line.charAt(i) == ' ') {
            i++;
        }
        if (i >= line.length() || line.charAt(i) != 'C') {
            return false;
        }
        int next = i + 1;
        return next >= line.length() || Character.isWhitespace(line.charAt(next));
    }
}
