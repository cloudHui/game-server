package com.gamer.data.mpcserver.core;

import com.fasterxml.jackson.databind.JsonNode;
import com.gamer.data.util.IoUtils;

/**
 * mcpserver 内部通用小工具集合（保持轻量、无外部依赖）。
 *
 * <p>目的：收敛 commands/ 与入口中的重复代码（参数读取、字符串单行化、静默关闭资源等）。
 * 这些方法的实现刻意保持“宽容”：例如数字解析失败返回 null，而不是抛异常，便于调用侧决定默认值。</p>
 */
public final class McpUtils {
    private McpUtils() {
    }

    /**
     * 从 params 中读取一个文本字段。
     *
     * @param params 参数对象（可为 null）
     * @param key 字段名
     * @return 字符串值；不存在/为 null 时返回 null
     */
    public static String text(JsonNode params, String key) {
        if (params == null) {
            return null;
        }
        JsonNode n = params.get(key);
        if (n == null || n.isNull()) {
            return null;
        }
        return n.asText();
    }

    /** 按顺序读取第一个非空文本参数。 */
    public static String text(JsonNode params, String... keys) {
        for (String key : keys) {
            String value = text(params, key);
            if (value != null && !value.trim().isEmpty()) {
                return value;
            }
        }
        return null;
    }

    /** 读取必填文本参数。 */
    public static String requiredText(JsonNode params, String errorMessage, String... keys) {
        String value = text(params, keys);
        if (value == null) {
            throw new IllegalArgumentException(errorMessage);
        }
        return value.trim();
    }

    /** 读取布尔参数，缺失时返回默认值。 */
    public static boolean bool(JsonNode params, String key, boolean defaultValue) {
        String value = text(params, key);
        return value == null ? defaultValue : Boolean.parseBoolean(value);
    }

    /**
     * 从 params 中读取一个整数字段。
     *
     * <p>兼容两种形态：</p>
     * <ul>
     *   <li>JSON number：直接取 asInt()</li>
     *   <li>JSON string：trim 后尝试 parseInt</li>
     * </ul>
     *
     * @param params 参数对象（可为 null）
     * @param key 字段名
     * @return Integer；不存在/空/解析失败时返回 null
     */
    public static Integer intVal(JsonNode params, String key) {
        if (params == null) {
            return null;
        }
        JsonNode n = params.get(key);
        if (n == null || n.isNull()) {
            return null;
        }
        if (n.isInt()) {
            return n.asInt();
        }
        String s = n.asText();
        if (s == null || s.trim().isEmpty()) {
            return null;
        }
        try {
            return Integer.parseInt(s.trim());
        } catch (Exception e) {
            return null;
        }
    }

    /**
     * 读取整数，若为空则返回默认值。
     */
    public static int intOrDefault(JsonNode params, String key, int def) {
        Integer v = intVal(params, key);
        return v == null ? def : v;
    }

    /**
     * 将字符串压成单行（把 CR/LF 变成空格）。
     *
     * <p>用于日志/TSV 输出，避免换行破坏“一行一个记录”的格式。</p>
     */
    public static String oneLine(String s) {
        if (s == null) {
            return null;
        }
        return s.replace("\r", " ").replace("\n", " ");
    }

    /**
     * null → 空串。
     */
    public static String nvl(String s) {
        return s == null ? "" : s;
    }

    /** @param resource 需要安静释放的资源，可为空 */
    public static void tryClose(AutoCloseable resource) {
        IoUtils.closeQuietly(resource);
    }

    /**
     * 正数参数统一回退默认值并限制上限。
     *
     * @param val 请求值，可为空
     * @param def 空值或非正数使用的默认值
     * @param max 最大允许值
     * @return 生效值
     */
    public static int normalizePositiveInt(Integer val, int def, int max) {
        int v = val == null ? def : val;
        if (v <= 0) {
            v = def;
        }
        if (v > max) {
            v = max;
        }
        return v;
    }
}

