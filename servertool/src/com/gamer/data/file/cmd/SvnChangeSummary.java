package com.gamer.data.file.cmd;

import java.io.BufferedReader;
import java.io.File;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.TreeSet;

import com.gamer.data.read.GdData;
import com.gamer.data.read.GdFileReader;
import com.gamer.data.read.GdIdRowDiff;

/**
 * Document / Bin 上 {@code svn update} 后的变更摘要。
 * <p>
 * Document：md/txt 打全文 diff，gd 打列/行差。Bin：proto、xml 打全文 diff。
 * 只认「状态字母 + 空白 + 路径」的条目行，忽略 {@code Updating} / {@code Updated} 等横幅。
 */
final class SvnChangeSummary {

    /** 不是 Document / Bin 的 svn update。 */
    private static final int ROOT_NONE = 0;
    /** Document 根。 */
    private static final int ROOT_DOC = 1;
    /** Bin 根。 */
    private static final int ROOT_BIN = 2;

    /** 不摘要。 */
    private static final int SECTION_NONE = 0;
    /** 第一段：文档，或 Proto。 */
    private static final int SECTION_FIRST = 1;
    /** 第二段：GD，或 Xml。 */
    private static final int SECTION_SECOND = 2;

    /** Windows 丢弃子进程 stdin/stderr，避免管道堵死。 */
    private static final File NUL = new File("NUL");

    private SvnChangeSummary() {}

    /**
     * 从任务输出生成已带小节标题的日志行。目录不是 Document 或 Bin 时返回 empty。
     *
     * @param task
     *            已结束的命令任务
     * @return 可直接追加到任务日志的行；无变更时 empty
     */
    static List<String> toLogLines(CmdTask task) {
        int root = root(task);
        if (root == ROOT_NONE) {
            return Collections.emptyList();
        }
        List<String> first = new ArrayList<>();
        List<String> second = new ArrayList<>();
        Set<String> handled = new HashSet<>();
        String[] outputLines = task.getOutput().split("\\r?\\n");
        for (String outputLine : outputLines) {
            Item item = parseItem(outputLine);
            if (item == null || !handled.add(item.action + item.path)) {
                continue;
            }
            int section = section(root, item.path);
            if (section == SECTION_NONE) {
                continue;
            }
            List<String> target = section == SECTION_FIRST ? first : second;
            try {
                target.addAll(build(root, item.action, task.workDir, item.path));
            } catch (Exception e) {
                String reason = e.getMessage() == null ? e.getClass().getSimpleName() : e.getMessage();
                target.add(item.path + "：摘要生成失败: " + reason);
            }
        }
        if (root == ROOT_DOC) {
            return mergeSections(first, second, "【文档变更】", "【GD变更】");
        }
        return mergeSections(first, second, "【Proto变更】", "【Xml变更】");
    }

    /**
     * Document 或 Bin 根上的 {@code svn update}。命令字面量与快捷按钮一致。
     */
    private static int root(CmdTask task) {
        if (task == null || task.workDirPath == null || !CmdPanel.SVN_UPDATE.equals(task.command)) {
            return ROOT_NONE;
        }
        String dir = task.workDirPath.toLowerCase(Locale.ROOT);
        if (dir.equals(abs(CmdPanel.DOCUMENT))) {
            return ROOT_DOC;
        }
        if (dir.equals(abs(CmdPanel.BIN))) {
            return ROOT_BIN;
        }
        return ROOT_NONE;
    }

    private static String abs(String path) {
        return new File(path).getAbsolutePath().trim().toLowerCase(Locale.ROOT);
    }

    /**
     * svn update 条目行：首列 U/A/D，其后必须空白，从而排除 Updating/Updated。
     *
     * @param raw
     *            原始输出行
     * @return 非条目行返回 null
     */
    private static Item parseItem(String raw) {
        if (raw == null) {
            return null;
        }
        String text = raw.trim();
        if (text.length() < 3) {
            return null;
        }
        char action = text.charAt(0);
        if ("UAD".indexOf(action) < 0 || !Character.isWhitespace(text.charAt(1))) {
            return null;
        }
        String path = text.substring(1).trim();
        if (path.isEmpty()) {
            return null;
        }
        return new Item(action, path);
    }

    private static int section(int root, String path) {
        String lower = path.toLowerCase(Locale.ROOT);
        if (root == ROOT_DOC) {
            if (lower.endsWith(".md") || lower.endsWith(".txt")) {
                return SECTION_FIRST;
            }
            if (lower.endsWith(".gd")) {
                return SECTION_SECOND;
            }
            return SECTION_NONE;
        }
        if (lower.endsWith(".proto")) {
            return SECTION_FIRST;
        }
        if (lower.endsWith(".xml")) {
            return SECTION_SECOND;
        }
        return SECTION_NONE;
    }

    private static List<String> build(int root, char action, File workDir, String path) throws Exception {
        if (root == ROOT_DOC && path.toLowerCase(Locale.ROOT).endsWith(".gd")) {
            return gd(action, workDir, path);
        }
        return text(action, workDir, path);
    }

    private static List<String> mergeSections(List<String> first, List<String> second, String firstTitle,
        String secondTitle) {
        if (first.isEmpty() && second.isEmpty()) {
            return Collections.emptyList();
        }
        List<String> out = new ArrayList<>(first.size() + second.size() + 2);
        appendSection(out, firstTitle, first);
        appendSection(out, secondTitle, second);
        return out;
    }

    private static void appendSection(List<String> out, String title, List<String> lines) {
        if (lines.isEmpty()) {
            return;
        }
        out.add(title);
        out.addAll(lines);
    }

    private static List<String> text(char action, File workDir, String path) throws Exception {
        List<String> out = new ArrayList<>();
        File local = new File(workDir, path);
        if (action == 'A') {
            out.add("新增 " + path + "：");
            prefix(out, "+", Files.readAllLines(local.toPath(), StandardCharsets.UTF_8));
        } else if (action == 'D') {
            out.add("删除 " + path + "：");
            prefix(out, "-", svnLines(workDir, "cat", "-r", "PREV", path));
        } else {
            out.add("修改 " + path + "：");
            List<String> diff = svnLines(workDir, "diff", "-r", "PREV", path);
            if (diff.isEmpty()) {
                out.add("  （无差异）");
            } else {
                for (String line : diff) {
                    out.add("  " + line);
                }
            }
        }
        return out;
    }

    private static List<String> gd(char action, File workDir, String path) throws Exception {
        if (action == 'A') {
            return Collections.singletonList("新增 " + path);
        }
        if (action == 'D') {
            return Collections.singletonList("删除 " + path);
        }
        File prev = File.createTempFile("gd-prev-", ".gd");
        try {
            catPrev(workDir, path, prev);
            GdData oldData = GdFileReader.readGdFile(prev);
            GdData newData = GdFileReader.readGdFile(new File(workDir, path));
            if (oldData.header == null || newData.header == null || oldData.header.columnNames == null
                || newData.header.columnNames == null) {
                return Collections.singletonList(path + "：无法读表头");
            }
            Set<String> added = new TreeSet<>(newData.header.columnNames);
            for (String name : oldData.header.columnNames) {
                added.remove(name);
            }
            Set<String> deleted = new TreeSet<>(oldData.header.columnNames);
            for (String name : newData.header.columnNames) {
                deleted.remove(name);
            }
            return GdIdRowDiff.toLogLines(path, added, deleted, GdIdRowDiff.compare(oldData, newData));
        } finally {
            prev.delete();
        }
    }

    private static void prefix(List<String> out, String mark, List<String> lines) {
        if (lines.isEmpty()) {
            out.add("  " + mark + "（空文件）");
            return;
        }
        for (String line : lines) {
            out.add("  " + mark + line);
        }
    }

    /**
     * svn cat PREV 写临时文件。stderr 丢到 NUL，避免与二进制 stdout 混流。
     */
    private static void catPrev(File workDir, String path, File out) throws Exception {
        Process process = svn(workDir, false, "cat", "-r", "PREV", path);
        InputStream in = process.getInputStream();
        try {
            Files.copy(in, out.toPath(), StandardCopyOption.REPLACE_EXISTING);
            if (process.waitFor() != 0) {
                throw new IllegalStateException("svn cat PREV failed: " + path);
            }
        } finally {
            in.close();
            process.destroy();
        }
    }

    private static List<String> svnLines(File workDir, String... args) throws Exception {
        Process process = svn(workDir, true, args);
        BufferedReader reader = new BufferedReader(
            new InputStreamReader(process.getInputStream(), StandardCharsets.UTF_8));
        try {
            List<String> lines = new ArrayList<>();
            String line;
            while ((line = reader.readLine()) != null) {
                lines.add(line);
            }
            if (process.waitFor() != 0) {
                throw new IllegalStateException("svn failed: " + joinArgs(args));
            }
            return lines;
        } finally {
            reader.close();
            process.destroy();
        }
    }

    /**
     * @param mergeError
     *            true 则 stderr 并入 stdout（文本 diff/cat）；false 则 stderr 丢 NUL（二进制 cat）
     */
    private static Process svn(File workDir, boolean mergeError, String... args) throws Exception {
        List<String> cmd = new ArrayList<>(args.length + 1);
        cmd.add("svn");
        Collections.addAll(cmd, args);
        ProcessBuilder builder = new ProcessBuilder(cmd);
        builder.directory(workDir);
        builder.redirectInput(ProcessBuilder.Redirect.from(NUL));
        if (mergeError) {
            builder.redirectErrorStream(true);
        } else {
            builder.redirectError(ProcessBuilder.Redirect.to(NUL));
        }
        return builder.start();
    }

    private static String joinArgs(String[] args) {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < args.length; i++) {
            if (i > 0) {
                sb.append(' ');
            }
            sb.append(args[i]);
        }
        return sb.toString();
    }

    /** svn update 单条文件动作。 */
    private static final class Item {
        /** U 更新 / A 新增 / D 删除 */
        final char action;
        /** 相对工作目录的路径 */
        final String path;

        Item(char action, String path) {
            this.action = action;
            this.path = path;
        }
    }
}
