package com.gamer.data.file.config;

import java.io.IOException;
import java.util.List;
import java.util.Map;
import java.util.logging.Level;
import java.util.logging.Logger;

/**
 * 本机 Redis 连接（WindowsTools 与 MCP 共用）。取值在 RedisConfig.txt。
 */
public final class RedisConfig {

    private static final Logger LOGGER = Logger.getLogger(RedisConfig.class.getName());

    /** Redis 主机。 */
    public static String HOST = "127.0.0.1";

    /** Redis 端口。 */
    public static int PORT = 6379;

    /** Redis 用户名；ACL 未启用时为空。 */
    public static String USER = "";

    /** Redis 密码。 */
    public static String PASSWORD = "";

    static {
        load();
    }

    private RedisConfig() {
    }

    /**
     * 从 RedisConfig.txt 装入。
     */
    public static void load() {
        String text;
        try {
            text = ConfigFiles.require("RedisConfig.txt");
        } catch (IOException e) {
            throw new IllegalStateException(e.getMessage());
        }
        Map<String, List<String>> sections = ConfigFiles.sections(text);
        HOST = ConfigFiles.value(sections, "HOST", "127.0.0.1");
        PORT = ConfigFiles.intValue(sections, "PORT", 6379);
        USER = ConfigFiles.value(sections, "USER", "");
        PASSWORD = ConfigFiles.value(sections, "PASSWORD", "");
    }

    /**
     * 写回 RedisConfig.txt。
     */
    public static void save() {
        StringBuilder sb = new StringBuilder();
        sb.append("# Redis。改完后 WindowsTools 点「重载配置」，MCP 需重启。\n");
        sb.append("[value]\n");
        ConfigFiles.appendValue(sb, "HOST", HOST);
        ConfigFiles.appendValue(sb, "PORT", String.valueOf(PORT));
        ConfigFiles.appendValue(sb, "USER", USER);
        ConfigFiles.appendValue(sb, "PASSWORD", PASSWORD);
        try {
            ConfigFiles.write(ConfigFiles.file("RedisConfig.txt"), sb.toString());
        } catch (IOException e) {
            LOGGER.log(Level.WARNING, "写入 RedisConfig.txt 失败", e);
        }
    }
}
