package com.gamer.data.file.config;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import com.gamer.data.file.utils.SysFiles;

/**
 * WindowsTools 与 MCP 共用的配置目录。
 * 固定在用户 Desktop/work/tool/config，与从 jar 还是 IDE 启动无关。
 * 文本为 UTF-8。[section] 分段，# 开头是注释，[value] 里是 key=value，表格列用制表符分隔。
 */
public final class ConfigFiles {

    private ConfigFiles() {}

    /**
     * 首次把内置默认写成 txt，便于直接改文件。
     *
     * @param args 未使用
     */
    public static void main(String[] args) {
        PathConfig.load();
        DbConfig.load();
        SshConfig.load();
        SyncConfig.load();
        ScriptConfig.load();
        RedisConfig.load();
        HolidayConfig.load();
        com.gamer.data.file.client.download.ClientDownloader.load();
        System.out.println(dir().getAbsolutePath());
    }

    /**
     * @return 配置目录，不存在时创建
     */
    public static File dir() {
        File dir = SysFiles.home("Desktop/work/tool/config");
        if (!dir.isDirectory()) {
            dir.mkdirs();
        }
        return dir;
    }

    /**
     * @param name 文件名，如 PathConfig.txt
     * @return 配置目录下的文件
     */
    public static File file(String name) {
        return new File(dir(), name);
    }

    /**
     * 读取配置。文件不存在时抛出，不再从代码里补一份。
     *
     * @param name 文件名
     * @return UTF-8 文本
     * @throws IOException 没有文件或读失败
     */
    public static String require(String name) throws IOException {
        File file = file(name);
        String text = read(file);
        if (text == null) {
            throw new IOException("缺少配置文件: " + file.getAbsolutePath());
        }
        return text;
    }

    /**
     * 读取整个文件。文件不存在时返回 null。
     *
     * @param file 目标文件
     * @return UTF-8 文本
     * @throws IOException 读失败
     */
    public static String read(File file) throws IOException {
        if (file == null || !file.isFile()) {
            return null;
        }
        InputStream in = null;
        try {
            in = new FileInputStream(file);
            ByteArrayOutputStream buf = new ByteArrayOutputStream();
            byte[] chunk = new byte[4096];
            int n = in.read(chunk);
            while (n >= 0) {
                if (n > 0) {
                    buf.write(chunk, 0, n);
                }
                n = in.read(chunk);
            }
            return new String(buf.toByteArray(), StandardCharsets.UTF_8);
        } finally {
            if (in != null) {
                in.close();
            }
        }
    }

    /**
     * 覆盖写入。
     *
     * @param file 目标文件
     * @param text UTF-8 文本
     * @throws IOException 写失败
     */
    public static void write(File file, String text) throws IOException {
        File parent = file.getParentFile();
        if (parent != null && !parent.isDirectory()) {
            parent.mkdirs();
        }
        OutputStream out = null;
        try {
            out = new FileOutputStream(file);
            out.write(text.getBytes(StandardCharsets.UTF_8));
        } finally {
            if (out != null) {
                out.close();
            }
        }
    }

    /**
     * 按 [section] 拆行。空行和 # 注释丢掉。
     *
     * @param text 文件全文
     * @return 段名到行，按出现顺序
     */
    public static Map<String, List<String>> sections(String text) {
        Map<String, List<String>> map = new LinkedHashMap<String, List<String>>();
        String current = "";
        map.put(current, new ArrayList<String>());
        if (text == null) {
            return map;
        }
        String[] lines = text.split("\r?\n", -1);
        for (int i = 0; i < lines.length; i++) {
            String line = lines[i];
            if (line.startsWith("[") && line.endsWith("]") && line.length() > 2) {
                current = line.substring(1, line.length() - 1).trim();
                if (!map.containsKey(current)) {
                    map.put(current, new ArrayList<String>());
                }
                continue;
            }
            if (line.trim().isEmpty() || line.startsWith("#")) {
                continue;
            }
            map.get(current).add(line);
        }
        return map;
    }

    /**
     * @param sections 分段
     * @param name 段名
     * @return 该段是否出现过
     */
    public static boolean has(Map<String, List<String>> sections, String name) {
        return sections.containsKey(name);
    }

    /**
     * @param sections 分段
     * @param name 段名
     * @return 段内行，没有则空列表
     */
    public static List<String> lines(Map<String, List<String>> sections, String name) {
        List<String> lines = sections.get(name);
        return lines == null ? new ArrayList<String>() : lines;
    }

    /**
     * 从 [value] 取 key=value，只按第一个等号切开。
     *
     * @param sections 分段
     * @param key 键
     * @param fallback 没有时的值
     * @return 值
     */
    public static String value(Map<String, List<String>> sections, String key, String fallback) {
        List<String> lines = sections.get("value");
        if (lines == null) {
            return fallback;
        }
        String prefix = key + "=";
        for (int i = 0; i < lines.size(); i++) {
            String line = lines.get(i);
            if (line.startsWith(prefix)) {
                return line.substring(prefix.length());
            }
        }
        return fallback;
    }

    /**
     * @param sections 分段
     * @param key 键
     * @param fallback 没有或不是整数时的值
     * @return 整数
     */
    public static int intValue(Map<String, List<String>> sections, String key, int fallback) {
        String text = value(sections, key, null);
        if (text == null || text.trim().isEmpty()) {
            return fallback;
        }
        try {
            return Integer.parseInt(text.trim());
        } catch (NumberFormatException e) {
            return fallback;
        }
    }

    /**
     * 制表符拆列，不足补空串。
     *
     * @param line 一行
     * @param count 列数
     * @return 列
     */
    public static String[] columns(String line, int count) {
        String[] parts = line.split("\t", -1);
        String[] row = new String[count];
        for (int i = 0; i < count; i++) {
            row[i] = i < parts.length && parts[i] != null ? parts[i] : "";
        }
        return row;
    }

    /**
     * @param lines 段内行
     * @param count 列数
     * @return 表格
     */
    public static String[][] table(List<String> lines, int count) {
        String[][] rows = new String[lines.size()][];
        for (int i = 0; i < lines.size(); i++) {
            rows[i] = columns(lines.get(i), count);
        }
        return rows;
    }

    /**
     * 单元格里的制表符和换行换成空格，避免把一行拆坏。
     *
     * @param row 列
     * @return 一行
     */
    public static String joinColumns(String[] row) {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < row.length; i++) {
            if (i > 0) {
                sb.append('\t');
            }
            String cell = row[i] == null ? "" : row[i];
            cell = cell.replace('\t', ' ').replace('\r', ' ').replace('\n', ' ');
            sb.append(cell);
        }
        return sb.toString();
    }

    /**
     * @param sb 缓冲
     * @param key 键
     * @param value 值
     */
    public static void appendValue(StringBuilder sb, String key, String value) {
        sb.append(key).append('=').append(value == null ? "" : value).append('\n');
    }

    /**
     * @param sb 缓冲
     * @param name 段名
     * @param lines 行
     */
    public static void appendLines(StringBuilder sb, String name, List<String> lines) {
        sb.append('[').append(name).append("]\n");
        for (int i = 0; i < lines.size(); i++) {
            sb.append(lines.get(i)).append('\n');
        }
    }

    /**
     * @param sb 缓冲
     * @param name 段名
     * @param rows 表格
     */
    public static void appendTable(StringBuilder sb, String name, String[][] rows) {
        sb.append('[').append(name).append("]\n");
        if (rows == null) {
            return;
        }
        for (int i = 0; i < rows.length; i++) {
            sb.append(joinColumns(rows[i])).append('\n');
        }
    }
}
