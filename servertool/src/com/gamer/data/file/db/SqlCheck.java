package com.gamer.data.file.db;

import java.util.ArrayList;
import java.util.List;

/**
 * 本地检查 SQL：去注释、按分号拆句、限制语句类型。不连库。
 */
final class SqlCheck {

    /** 一条可执行语句。 */
    static final class Item {
        /** 去掉注释后的语句 */
        final String sql;
        /** 是否修改语句 */
        final boolean write;

        private Item(String sql, boolean write) {
            this.sql = sql;
            this.write = write;
        }
    }

    /** 检查结果。失败时 {@link #error} 有值。 */
    static final class Out {
        /** 失败原因，通过时为 null */
        final String error;
        /** 通过时的语句 */
        final List<Item> items;

        private Out(String error, List<Item> items) {
            this.error = error;
            this.items = items;
        }
    }

    private SqlCheck() {}

    /**
     * 检查文本。写语句在未允许时直接失败。
     *
     * @param text
     *            编辑区内容
     * @return 检查结果
     */
    static Out check(String text) {
        if (text != null && text.startsWith("\uFEFF")) {
            text = text.substring(1);
        }
        List<String> parts = new ArrayList<>();
        String splitError = split(text == null ? "" : text, parts);
        if (splitError != null) {
            return fail(splitError);
        }
        if (parts.isEmpty()) {
            return fail("没有可执行语句");
        }
        List<Item> items = new ArrayList<>();
        for (int i = 0; i < parts.size(); i++) {
            List<String> words = words(parts.get(i));
            String reason = classify(words);
            if (reason != null) {
                return fail("第 " + (i + 1) + " 条" + reason);
            }
            boolean write = isWrite(words);
            items.add(new Item(parts.get(i), write));
        }
        return new Out(null, items);
    }

    private static Out fail(String error) {
        return new Out(error, new ArrayList<>());
    }

    /**
     * 按引号外的分号拆句。返回错误信息，通过时返回 null。
     */
    private static String split(String text, List<String> out) {
        StringBuilder buf = new StringBuilder();
        char quote = 0;
        boolean line = false;
        boolean block = false;
        int n = text.length();
        for (int i = 0; i < n; i++) {
            char c = text.charAt(i);
            if (line) {
                if (c == '\n') {
                    line = false;
                }
                continue;
            }
            if (block) {
                if (c == '*' && i + 1 < n && text.charAt(i + 1) == '/') {
                    block = false;
                    i++;
                }
                continue;
            }
            if (quote != 0) {
                buf.append(c);
                if (c == '\\' && i + 1 < n) {
                    buf.append(text.charAt(++i));
                    continue;
                }
                if (c == quote) {
                    // MySQL 用连续两个引号表示转义
                    if (i + 1 < n && text.charAt(i + 1) == quote) {
                        buf.append(text.charAt(++i));
                    } else {
                        quote = 0;
                    }
                }
                continue;
            }
            if (c == '\'' || c == '"' || c == '`') {
                quote = c;
                buf.append(c);
                continue;
            }
            if (c == '#') {
                line = true;
                continue;
            }
            // MySQL 的 -- 注释必须后接空白
            if (c == '-' && i + 1 < n && text.charAt(i + 1) == '-' && (i + 2 >= n || isGap(text.charAt(i + 2)))) {
                line = true;
                i++;
                continue;
            }
            if (c == '/' && i + 1 < n && text.charAt(i + 1) == '*') {
                block = true;
                i++;
                continue;
            }
            if (c == ';') {
                push(buf, out);
                continue;
            }
            buf.append(c);
        }
        if (quote != 0) {
            return "引号未闭合";
        }
        if (block) {
            return "注释未闭合";
        }
        push(buf, out);
        return null;
    }

    private static boolean isGap(char c) {
        return c == ' ' || c == '\t' || c == '\r' || c == '\n';
    }

    private static void push(StringBuilder buf, List<String> out) {
        String sql = buf.toString().trim();
        buf.setLength(0);
        if (!sql.isEmpty()) {
            out.add(sql);
        }
    }

    /**
     * 返回失败原因（已带中文说明，不含「第 n 条」）。通过时返回 null。
     */
    private static String classify(List<String> words) {
        if (words.isEmpty()) {
            return "没有可执行语句";
        }
        String first = words.get(0);
        if ("DELIMITER".equals(first)) {
            return "不支持 DELIMITER";
        }
        if ("CALL".equals(first)) {
            return "不支持 CALL";
        }
        if ("LOAD".equals(first)) {
            return "不支持 LOAD";
        }
        if (hasExport(words)) {
            return "不支持导出文件";
        }
        if ("CREATE".equals(first) && words.size() > 1) {
            String second = words.get(1);
            if ("PROCEDURE".equals(second) || "FUNCTION".equals(second) || "TRIGGER".equals(second)) {
                return "不支持存储过程";
            }
        }
        if (isRead(first)) {
            return null;
        }
        if (isMutate(first)) {
            if ("CREATE".equals(first) || "ALTER".equals(first) || "DROP".equals(first)) {
                if (!isTableDdl(first, words)) {
                    return "仅允许 CREATE/ALTER/DROP TABLE";
                }
            }
            return null;
        }
        return "不允许: " + first;
    }

    private static boolean isRead(String word) {
        return "SELECT".equals(word) || "SHOW".equals(word) || "DESC".equals(word) || "DESCRIBE".equals(word)
            || "EXPLAIN".equals(word) || "WITH".equals(word);
    }

    /** 首词是修改，或 WITH 后面跟着修改语句。 */
    private static boolean isWrite(List<String> words) {
        if (words.isEmpty()) {
            return false;
        }
        if ("WITH".equals(words.get(0))) {
            for (int i = 1; i < words.size(); i++) {
                if (isMutate(words.get(i))) {
                    return true;
                }
            }
            return false;
        }
        return isMutate(words.get(0));
    }

    private static boolean isMutate(String word) {
        return "INSERT".equals(word) || "UPDATE".equals(word) || "DELETE".equals(word) || "REPLACE".equals(word)
            || "CREATE".equals(word) || "ALTER".equals(word) || "DROP".equals(word);
    }

    private static boolean isTableDdl(String first, List<String> words) {
        if (words.size() < 2) {
            return false;
        }
        if ("CREATE".equals(first) && "TEMPORARY".equals(words.get(1))) {
            return words.size() >= 3 && "TABLE".equals(words.get(2));
        }
        return "TABLE".equals(words.get(1));
    }

    private static boolean hasExport(List<String> words) {
        for (int i = 0; i + 1 < words.size(); i++) {
            if ("INTO".equals(words.get(i))
                && ("OUTFILE".equals(words.get(i + 1)) || "DUMPFILE".equals(words.get(i + 1)))) {
                return true;
            }
        }
        return false;
    }

    /**
     * 取引号外的单词，关键字转成大写。
     */
    private static List<String> words(String sql) {
        List<String> list = new ArrayList<>();
        StringBuilder buf = new StringBuilder();
        char quote = 0;
        int n = sql.length();
        for (int i = 0; i < n; i++) {
            char c = sql.charAt(i);
            if (quote != 0) {
                if (c == '\\' && i + 1 < n) {
                    i++;
                    continue;
                }
                if (c == quote) {
                    if (i + 1 < n && sql.charAt(i + 1) == quote) {
                        i++;
                    } else {
                        quote = 0;
                    }
                }
                continue;
            }
            if (c == '\'' || c == '"' || c == '`') {
                flush(buf, list);
                quote = c;
                continue;
            }
            if (isWord(c)) {
                buf.append(c >= 'a' && c <= 'z' ? (char) (c - 32) : c);
                continue;
            }
            flush(buf, list);
        }
        flush(buf, list);
        return list;
    }

    private static boolean isWord(char c) {
        return (c >= 'A' && c <= 'Z') || (c >= 'a' && c <= 'z') || (c >= '0' && c <= '9') || c == '_';
    }

    private static void flush(StringBuilder buf, List<String> list) {
        if (buf.length() > 0) {
            list.add(buf.toString());
            buf.setLength(0);
        }
    }
}
