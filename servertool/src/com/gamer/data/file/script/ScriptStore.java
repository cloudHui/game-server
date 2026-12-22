package com.gamer.data.file.script;

import java.io.IOException;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

import com.gamer.data.file.config.ScriptConfig;

/** 脚本库保存在 ScriptConfig.txt。 */
final class ScriptStore {

    /** Windows 文件名中不允许出现的字符。 */
    private static final String INVALID_CHARS = "\\/:*?\"<>|";
    /** 原文件名到已保存条目。 */
    private Map<String, Entry> scripts = new LinkedHashMap<String, Entry>();

    /** 从 ScriptConfig 装入。 */
    ScriptStore() {
        reload(ScriptConfig.SCRIPTS);
    }

    /**
     * 用当前配置替换内存条目。
     *
     * @param rows 中文名、原文件名、正文
     */
    void reload(String[][] rows) {
        scripts = new LinkedHashMap<String, Entry>();
        if (rows == null) {
            return;
        }
        for (int i = 0; i < rows.length; i++) {
            String[] row = rows[i];
            scripts.put(row[1], new Entry(row[0], row[1], row[2]));
        }
    }

    /** 返回按中文名排序的列表快照，查看列表不写文件或创建目录。 */
    List<Entry> entries() {
        List<Entry> result = new ArrayList<>(scripts.values());
        result.sort(Comparator.comparing(entry -> entry.name));
        return result;
    }

    /** 读取上次保存的正文，切换脚本不保留未保存的编辑。 */
    String read(Entry entry) throws IOException {
        return requireEntry(entry).body;
    }

    /** 新建时同时保存三个字符串，中文名和原文件名各自查重。 */
    Entry create(String name, String fileName, String body) throws IOException {
        validateFileName(fileName);
        String cleanName = validateName(name);
        checkUnique(cleanName, fileName, null);
        return put(new Entry(cleanName, fileName, body));
    }

    /** 保存当前正文到配置源码，不改变中文名和原文件名。 */
    void save(Entry entry, String body) throws IOException {
        Entry saved = requireEntry(entry);
        put(new Entry(saved.name, saved.fileName, body));
    }

    /** 只修改中文名，保留已经保存的正文和创建时确定的文件名。 */
    Entry rename(Entry entry, String name) throws IOException {
        Entry saved = requireEntry(entry);
        String cleanName = validateName(name);
        checkUnique(cleanName, saved.fileName, saved.fileName);
        return put(new Entry(cleanName, saved.fileName, saved.body));
    }

    /** 只从源码脚本库删除条目，保留已导出的文件。 */
    void delete(Entry entry) throws IOException {
        Entry saved = requireEntry(entry);
        Map<String, Entry> changed = new LinkedHashMap<>(scripts);
        changed.remove(saved.fileName);
        persist(changed);
    }

    /** 更新单个条目，保存正文和改名均保留它在源码中的位置。 */
    private Entry put(Entry entry) throws IOException {
        Entry saved = scripts.get(entry.fileName);
        // 内容没有变化时不重写源码，也不重复弹出打包提示或重置倒计时。
        if (saved != null && saved.name.equals(entry.name) && saved.body.equals(entry.body)) {
            return saved;
        }
        Map<String, Entry> changed = new LinkedHashMap<>(scripts);
        changed.put(entry.fileName, entry);
        persist(changed);
        return entry;
    }

    /** 写回 ScriptConfig.txt 成功后才更新当前脚本库。 */
    private void persist(Map<String, Entry> changed) throws IOException {
        String[][] rows = new String[changed.size()][];
        int index = 0;
        for (Entry entry : changed.values()) {
            rows[index] = new String[] {entry.name, entry.fileName, entry.body};
            index++;
        }
        ScriptConfig.replace(rows);
        scripts = changed;
    }

    /** 按固定文件名寻找当前条目，避免旧列表对象覆盖改名后的数据。 */
    private Entry requireEntry(Entry entry) throws IOException {
        Entry saved = entry == null ? null : scripts.get(entry.fileName);
        if (saved == null) {
            throw new IOException("脚本已不存在，无法完成操作。");
        }
        return saved;
    }

    /** 中文名去掉首尾空白后保存，空名称直接提示。 */
    private static String validateName(String name) {
        if (name == null || name.trim().isEmpty()) {
            throw new IllegalArgumentException("请填写中文名。");
        }
        return name.trim();
    }

    /** 在创建时校验完整 Windows 文件名、后缀及系统保留名。 */
    private static void validateFileName(String name) {
        if (name == null || name.trim().isEmpty()) {
            throw new IllegalArgumentException("请填写带后缀的原本文件名，例如 auth.sh。");
        }
        for (int i = 0; i < name.length(); i++) {
            if (name.charAt(i) < 32 || INVALID_CHARS.indexOf(name.charAt(i)) >= 0) {
                throw new IllegalArgumentException("文件名不能包含 \\ / : * ? \" < > | 或控制字符。");
            }
        }
        // 文件名创建后固定，入口同时检查文件后缀与 Windows 保留名称。
        int dot = name.lastIndexOf('.');
        if (dot <= 0 || dot == name.length() - 1 || name.endsWith(" ")) {
            throw new IllegalArgumentException("文件名必须带后缀，且不能以空格或点结尾。");
        }
        String stem = name.substring(0, name.indexOf('.')).trim().toUpperCase(Locale.ROOT);
        if (stem.matches("CON|PRN|AUX|NUL|COM[1-9¹²³]|LPT[1-9¹²³]")) {
            throw new IllegalArgumentException("该文件名由系统保留，请换一个文件名。");
        }
    }

    /** 中文名精确查重，原文件名忽略大小写，改名时跳过自身。 */
    private void checkUnique(String name, String fileName, String excluding) {
        for (Entry entry : scripts.values()) {
            if (entry.fileName.equals(excluding)) {
                continue;
            }
            if (name.equals(entry.name)) {
                throw new IllegalArgumentException("中文名已存在：" + name);
            }
            if (fileName.equalsIgnoreCase(entry.fileName)) {
                throw new IllegalArgumentException("原本文件名已存在：" + fileName);
            }
        }
    }

    /** 一条已保存的脚本，三个字段均为普通字符串。 */
    static final class Entry {
        /** 列表显示的中文名。 */
        final String name;
        /** 创建后不再修改的原文件名。 */
        final String fileName;
        /** 已保存的完整正文。 */
        final String body;

        /** 将中文名、原文件名和正文保存为独立字段。 */
        Entry(String name, String fileName, String body) {
            this.name = name;
            this.fileName = fileName;
            this.body = body;
        }

        /** @return 列表只显示中文名 */
        @Override
        public String toString() {
            return name;
        }
    }
}
