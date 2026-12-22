package com.gamer.data.file.config;

import java.io.IOException;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.logging.Level;
import java.util.logging.Logger;

/**
 * 同步页配置。与下载日志的连接选择相互独立，写在 SyncConfig.txt。
 */
public final class SyncConfig {

    private static final Logger LOGGER = Logger.getLogger(SyncConfig.class.getName());

    /** 源连接。 */
    public static String[][] SOURCES;

    /** 目标连接。 */
    public static String[][] TARGETS;

    /** 服务。 */
    public static String[][] SERVICES;

    /** 当前勾选键。包含连接选择、服务名以及带内容指纹的文件键。 */
    public static final Set<String> SELECTED = new LinkedHashSet<String>();

    static {
        load();
    }

    private SyncConfig() {}

    /**
     * 从 SyncConfig.txt 装入。
     */
    public static void load() {
        String text;
        try {
            text = ConfigFiles.require("SyncConfig.txt");
        } catch (IOException e) {
            throw new IllegalStateException(e.getMessage());
        }
        Map<String, List<String>> sections = ConfigFiles.sections(text);
        SOURCES = table(sections, "sources", 6);
        TARGETS = table(sections, "targets", 6);
        SERVICES = table(sections, "services", 6);
        SELECTED.clear();
        List<String> lines = ConfigFiles.lines(sections, "selected");
        for (int i = 0; i < lines.size(); i++) {
            SELECTED.add(lines.get(i));
        }
    }

    /**
     * 写回 SyncConfig.txt。
     */
    public static void save() {
        StringBuilder sb = new StringBuilder();
        sb.append("# 同步页。改完在 WindowsTools 点「重载配置」。\n");
        sb.append("# 连接列：名称、地址、端口、用户、密码、密钥。密钥在用户目录 .ssh 下时只记文件名。\n");
        sb.append("# 服务列：名称、源目录、目标目录、启动命令、停止命令、发布命令。用制表符分隔。\n");
        ConfigFiles.appendTable(sb, "sources", SOURCES);
        ConfigFiles.appendTable(sb, "targets", TARGETS);
        ConfigFiles.appendTable(sb, "services", SERVICES);
        sb.append("[selected]\n");
        for (String value : SELECTED) {
            sb.append(value).append('\n');
        }
        try {
            ConfigFiles.write(ConfigFiles.file("SyncConfig.txt"), sb.toString());
        } catch (IOException e) {
            LOGGER.log(Level.WARNING, "写入 SyncConfig.txt 失败", e);
        }
    }

    /**
     * @param row 连接行
     * @return 本次操作的连接快照
     */
    public static SshConfig.Conn connection(String[] row) {
        int port = Integer.parseInt(row[2]);
        if (row[1].trim().isEmpty() || row[1].startsWith("-") || row[3].trim().isEmpty()
            || port < 1 || port > 65535 || !row[1].matches("[A-Za-z0-9.:-]+")
            || row[3].startsWith("-") || !row[3].matches("[A-Za-z0-9_.-]+")) {
            throw new IllegalArgumentException("连接地址、用户或端口无效");
        }
        return new SshConfig.Conn(row[1], port, row[3], row[4], row[5]);
    }

    /**
     * @param sections 分段
     * @param name 段名
     * @param columns 列数
     * @return 表格，没有这段则为空
     */
    private static String[][] table(Map<String, List<String>> sections, String name, int columns) {
        return ConfigFiles.table(ConfigFiles.lines(sections, name), columns);
    }
}
