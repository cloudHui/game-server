package com.gamer.data.file.config;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.logging.Level;
import java.util.logging.Logger;

/**
 * 脚本库。条目在 ScriptConfig.txt：中文名、原文件名、正文。
 */
public final class ScriptConfig {

    private static final Logger LOGGER = Logger.getLogger(ScriptConfig.class.getName());

    /** 当前脚本。 */
    public static String[][] SCRIPTS;

    static {
        load();
    }

    /** 配置类不需要实例化。 */
    private ScriptConfig() {}

    /**
     * 从 ScriptConfig.txt 装入。
     */
    public static void load() {
        String text;
        try {
            text = ConfigFiles.require("ScriptConfig.txt");
        } catch (IOException e) {
            throw new IllegalStateException(e.getMessage());
        }
        SCRIPTS = parse(text);
    }

    /**
     * 用界面结果替换当前脚本并写回文件。
     *
     * @param rows 中文名、原文件名、正文
     */
    public static void replace(String[][] rows) {
        SCRIPTS = rows == null ? new String[0][] : rows;
        save();
    }

    /**
     * 写回 ScriptConfig.txt。正文里单独一行 @@end 会截断该脚本。
     */
    public static void save() {
        StringBuilder sb = new StringBuilder();
        sb.append("# 脚本库。每条以 @@script 开始，@@end 结束。改完点「重载配置」。\n");
        if (SCRIPTS != null) {
            for (int i = 0; i < SCRIPTS.length; i++) {
                String[] row = SCRIPTS[i];
                sb.append("@@script\n");
                sb.append("@@name ").append(row[0] == null ? "" : row[0].replace('\n', ' ')).append('\n');
                sb.append("@@file ").append(row[1] == null ? "" : row[1].replace('\n', ' ')).append('\n');
                sb.append("@@body\n");
                sb.append(row[2] == null ? "" : row[2]);
                if (row[2] != null && !row[2].endsWith("\n")) {
                    sb.append('\n');
                }
                sb.append("@@end\n");
            }
        }
        try {
            ConfigFiles.write(ConfigFiles.file("ScriptConfig.txt"), sb.toString());
        } catch (IOException e) {
            LOGGER.log(Level.WARNING, "写入 ScriptConfig.txt 失败", e);
        }
    }

    /**
     * @param text 文件全文
     * @return 脚本行
     */
    private static String[][] parse(String text) {
        List<String[]> rows = new ArrayList<String[]>();
        String[] lines = text.split("\r?\n", -1);
        int i = 0;
        while (i < lines.length) {
            if (!"@@script".equals(lines[i])) {
                i++;
                continue;
            }
            i++;
            String name = "";
            String file = "";
            while (i < lines.length && !"@@body".equals(lines[i]) && !"@@end".equals(lines[i])
                && !"@@script".equals(lines[i])) {
                if (lines[i].startsWith("@@name ")) {
                    name = lines[i].substring("@@name ".length());
                } else if (lines[i].startsWith("@@file ")) {
                    file = lines[i].substring("@@file ".length());
                }
                i++;
            }
            StringBuilder body = new StringBuilder();
            if (i < lines.length && "@@body".equals(lines[i])) {
                i++;
                boolean first = true;
                while (i < lines.length && !"@@end".equals(lines[i])) {
                    if (!first) {
                        body.append('\n');
                    }
                    first = false;
                    body.append(lines[i]);
                    i++;
                }
            }
            if (i < lines.length && "@@end".equals(lines[i])) {
                i++;
            }
            if (!file.trim().isEmpty()) {
                rows.add(new String[] {name, file, body.toString()});
            }
        }
        return rows.toArray(new String[rows.size()][]);
    }
}
