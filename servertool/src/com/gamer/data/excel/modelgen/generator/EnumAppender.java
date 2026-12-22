package com.gamer.data.excel.modelgen.generator;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import com.gamer.data.excel.modelgen.ModelGenContext;
import com.gamer.data.excel.modelgen.domain.ConstType;

/**
 * 把勾选的枚举行按编号插进已有文件。同名或同编号跳过，已有项不重排。
 */
public final class EnumAppender {

    private static final Pattern CONST = Pattern.compile("^\\s*([A-Za-z_][A-Za-z0-9_]*)\\s*\\(\\s*(-?\\d+)\\s*,");

    private static final Pattern IDENT = Pattern.compile("[A-Za-z_][A-Za-z0-9_]*");

    private EnumAppender() {}

    /**
     * @param serverPath
     *            Server 工程根
     * @param target
     *            输出枚举
     * @param picked
     *            勾选行
     * @param ctx
     *            日志
     * @throws IOException
     *             读写失败
     */
    public static void insert(String serverPath, EnumTarget target, List<ConstType> picked, ModelGenContext ctx)
        throws IOException {
        File file = target.javaFile(serverPath);
        String source = file.isFile() ? new String(Files.readAllBytes(file.toPath()), StandardCharsets.UTF_8) : null;
        String nl = source != null && source.contains("\r\n") ? "\r\n" : "\n";
        String[] lines = source == null ? new String[0] : source.split("\n", -1);
        List<Hit> hits = scan(lines);
        List<ConstType> fresh = selectable(hits, picked, ctx);
        if (fresh.isEmpty()) {
            ctx.logMessage(target.className + " 没有新枚举");
            return;
        }
        Collections.sort(fresh, (left, right) -> Integer.compare(left.getId(), right.getId()));
        String text = source == null ? Generator.generateEnumCode(target.className, fresh, target.packagePath)
            : merge(lines, hits, fresh, nl);
        text = singleTrailingBreak(text, nl);
        File parent = file.getParentFile();
        if (parent != null && !parent.isDirectory()) {
            Files.createDirectories(parent.toPath());
        }
        write(file, text);
        ctx.logMessage("已插入 " + fresh.size() + " 项到 " + target.className);
    }

    private static List<ConstType> selectable(List<Hit> hits, List<ConstType> picked, ModelGenContext ctx) {
        Set<String> names = new HashSet<String>();
        Set<Integer> ids = new HashSet<Integer>();
        for (int i = 0; i < hits.size(); i++) {
            names.add(hits.get(i).name);
            ids.add(Integer.valueOf(hits.get(i).id));
        }
        List<ConstType> fresh = new ArrayList<ConstType>();
        int skipped = 0;
        for (int i = 0; i < picked.size(); i++) {
            ConstType row = picked.get(i);
            if (!IDENT.matcher(row.getName()).matches()) {
                ctx.logMessage("跳过非法枚举名: " + row.getName());
                continue;
            }
            Integer code = Integer.valueOf(row.getId());
            if (names.contains(row.getName()) || ids.contains(code)) {
                skipped++;
                continue;
            }
            names.add(row.getName());
            ids.add(code);
            fresh.add(row);
        }
        if (skipped > 0) {
            ctx.logMessage("已有同名或同编号，跳过 " + skipped + " 项");
        }
        return fresh;
    }

    /** 新常量插到比它大的最小编号前面。已有项不重排。 */
    private static String merge(String[] lines, List<Hit> hits, List<ConstType> fresh, String nl) {
        if (hits.isEmpty()) {
            throw new IllegalStateException("找不到枚举项");
        }
        List<List<ConstType>> before = new ArrayList<List<ConstType>>();
        for (int i = 0; i < hits.size(); i++) {
            before.add(new ArrayList<ConstType>());
        }
        List<ConstType> tail = new ArrayList<ConstType>();
        for (int i = 0; i < fresh.size(); i++) {
            int slot = slotOf(hits, fresh.get(i).getId());
            if (slot < 0) {
                tail.add(fresh.get(i));
            } else {
                before.get(slot).add(fresh.get(i));
            }
        }
        int last = hits.get(hits.size() - 1).line;
        if (!tail.isEmpty()) {
            closeWithComma(lines, last);
        }
        StringBuilder out = new StringBuilder();
        int cursor = 0;
        for (int i = 0; i < hits.size(); i++) {
            int block = commentStart(lines, hits, i);
            appendSlice(out, lines, cursor, block, nl);
            emitAll(out, before.get(i), false, nl);
            appendSlice(out, lines, block, hits.get(i).line + 1, nl);
            cursor = hits.get(i).line + 1;
        }
        emitAll(out, tail, !hasLoneSemi(lines, last + 1), nl);
        appendSlice(out, lines, cursor, lines.length, nl);
        return out.toString();
    }

    private static int slotOf(List<Hit> hits, int id) {
        int best = -1;
        for (int i = 0; i < hits.size(); i++) {
            if (hits.get(i).id > id && (best < 0 || hits.get(i).id < hits.get(best).id)) {
                best = i;
            }
        }
        return best;
    }

    private static List<Hit> scan(String[] lines) {
        List<Hit> hits = new ArrayList<Hit>();
        for (int i = 0; i < lines.length; i++) {
            Matcher matcher = CONST.matcher(plain(lines[i]));
            if (matcher.find()) {
                hits.add(new Hit(i, matcher.group(1), Integer.parseInt(matcher.group(2))));
            }
        }
        return hits;
    }

    private static int commentStart(String[] lines, List<Hit> hits, int index) {
        int from = index == 0 ? 0 : hits.get(index - 1).line + 1;
        int start = hits.get(index).line;
        while (start > from && comment(lines[start - 1])) {
            start--;
        }
        return start;
    }

    private static void emitAll(StringBuilder out, List<ConstType> items, boolean closeTail, String nl) {
        for (int i = 0; i < items.size(); i++) {
            String piece = CodeRenderer.enumConstant(items.get(i), closeTail && i == items.size() - 1);
            emit(out, piece.replace("\n", nl), nl);
        }
    }

    /** 文件末尾只留一个换行，避免每次插入再多出空行。 */
    private static String singleTrailingBreak(String text, String nl) {
        int end = text.length();
        while (end >= nl.length() && text.regionMatches(end - nl.length(), nl, 0, nl.length())) {
            end -= nl.length();
        }
        return text.substring(0, end) + nl;
    }

    private static void write(File file, String text) throws IOException {
        Path dest = file.toPath();
        Path tmp = dest.resolveSibling(file.getName() + ".tmp");
        Files.write(tmp, text.getBytes(StandardCharsets.UTF_8));
        try {
            Files.move(tmp, dest, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
        } catch (IOException ex) {
            Files.move(tmp, dest, StandardCopyOption.REPLACE_EXISTING);
        }
    }

    private static void closeWithComma(String[] lines, int last) {
        String raw = plain(lines[last]);
        int end = raw.length();
        while (end > 0 && Character.isWhitespace(raw.charAt(end - 1))) {
            end--;
        }
        if (end > 0 && raw.charAt(end - 1) == ';') {
            lines[last] = raw.substring(0, end - 1) + "," + raw.substring(end);
        }
    }

    private static void appendSlice(StringBuilder out, String[] lines, int from, int to, String nl) {
        if (from >= to) {
            return;
        }
        StringBuilder chunk = new StringBuilder();
        for (int i = from; i < to; i++) {
            chunk.append(plain(lines[i])).append(nl);
        }
        emit(out, chunk.toString(), nl);
    }

    private static void emit(StringBuilder out, String chunk, String nl) {
        if (chunk == null || chunk.isEmpty()) {
            return;
        }
        if (out.length() > 0 && (out.length() < nl.length() || !out.substring(out.length() - nl.length()).equals(nl))) {
            out.append(nl);
        }
        out.append(chunk);
    }

    private static boolean hasLoneSemi(String[] lines, int from) {
        for (int i = from; i < lines.length; i++) {
            String line = plain(lines[i]).trim();
            if (";".equals(line)) {
                return true;
            }
            if (line.contains("private final int code")) {
                return false;
            }
        }
        return false;
    }

    private static boolean comment(String line) {
        String text = plain(line).trim();
        return text.startsWith("//") || text.startsWith("/*") || text.startsWith("*");
    }

    private static String plain(String line) {
        return line.endsWith("\r") ? line.substring(0, line.length() - 1) : line;
    }

    private static final class Hit {
        private final int line;
        private final String name;
        private final int id;

        private Hit(int line, String name, int id) {
            this.line = line;
            this.name = name;
            this.id = id;
        }
    }
}
