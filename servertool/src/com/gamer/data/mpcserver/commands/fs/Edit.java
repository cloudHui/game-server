package com.gamer.data.mpcserver.commands.fs;

import java.io.BufferedReader;
import java.io.BufferedWriter;
import java.io.File;
import java.io.InputStreamReader;
import java.io.OutputStreamWriter;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Iterator;
import java.util.List;

import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.JsonNode;
import com.gamer.data.mpcserver.core.CommandContext;
import com.gamer.data.mpcserver.commands.CommandHandler;
import com.gamer.data.mpcserver.core.CommandResult;
import com.gamer.data.mpcserver.core.FileSandbox;
import com.gamer.data.mpcserver.core.McpServiceLog;
import com.gamer.data.mpcserver.core.McpUtils;
import com.gamer.data.mpcserver.core.Process;

/**
 * 严格行级编辑：所有操作校验通过后才写入，非法参数绝不退化为整文件替换。
 *
 * <p>
 * 推荐 edits 格式：
 * </p>
 * 
 * <pre>
 * [
 *   {"startLine": 1, "endLine": 1, "content": "new line 1\nnew line 2"},
 *   {"startLine": 10, "content": "only one line replace"}
 * ]
 * </pre>
 */
@Process(value = "edit_file", description = "严格行级编辑。edits 为 JSON 数组，每项包含 startLine、可选 endLine、文本 content；行号从1开始。非法参数不写文件，整文件覆盖请显式使用 write_file。", readOnly = false, required = {"path", "edits"},
    optional = {"dryRun"})
public class Edit implements CommandHandler {
    @Override
    public CommandResult handle(CommandContext ctx, JsonNode params) throws Exception {
        String path = McpUtils.text(params, "path");
        String edits = McpUtils.text(params, "edits");
        if (edits == null || edits.trim().isEmpty()) {
            throw new IllegalArgumentException("edits 必须是非空 JSON 编辑数组");
        }

        String dryRunStr = McpUtils.text(params, "dryRun");
        if (dryRunStr != null && !"true".equalsIgnoreCase(dryRunStr) && !"false".equalsIgnoreCase(dryRunStr)
            && !"1".equals(dryRunStr) && !"0".equals(dryRunStr)) {
            throw new IllegalArgumentException("dryRun 仅支持 true、false、1、0");
        }
        boolean dryRun = "true".equalsIgnoreCase(dryRunStr) || "1".equals(dryRunStr);

        FileSandbox sbx = ctx.fileSandbox();
        if (sbx == null) {
            throw new IllegalStateException("FileSandbox未初始化");
        }

        File f = sbx.requireAllowedPath(path);
        List<String> lines = readAllLinesIfExists(f);

        // 严格解析并校验整个批次；任一步失败均在打开写入流之前退出。
        JsonNode root = ctx.mapper().reader().with(DeserializationFeature.FAIL_ON_TRAILING_TOKENS).readTree(edits);
        List<EditOp> ops = parseEditOps(root);
        applyOps(lines, ops);

        if (dryRun) {
            String dry = "dryRun=true；编辑完成但未写入文件。target=" + f.getPath() + ", newLineCount=" + lines.size();
            McpServiceLog.cmdAndResult(ctx.log(), McpServiceLog.SERVICE_FS, "editFile path=" + path + " dryRun=true",
                dry);
            return CommandResult.of(dry);
        }

        BufferedWriter bw = null;
        try {
            bw = new BufferedWriter(
                new OutputStreamWriter(Files.newOutputStream(f.toPath(), java.nio.file.StandardOpenOption.CREATE,
                    java.nio.file.StandardOpenOption.TRUNCATE_EXISTING), StandardCharsets.UTF_8));
            for (int i = 0; i < lines.size(); i++) {
                if (i > 0) {
                    bw.write("\n");
                }
                bw.write(lines.get(i));
            }
            bw.flush();
        } finally {
            McpUtils.tryClose(bw);
        }

        String ok = "Successfully edited file: " + f.getPath() + ", newLineCount=" + lines.size();
        McpServiceLog.cmdAndResult(ctx.log(), McpServiceLog.SERVICE_FS, "editFile path=" + path + " dryRun=false", ok);
        return CommandResult.of(ok);
    }

    private List<String> readAllLinesIfExists(File f) throws Exception {
        List<String> out = new ArrayList<>();
        if (f == null || !f.exists()) {
            throw new IllegalArgumentException("edit_file 仅编辑已有文件；新建请使用 write_file");
        }
        if (!f.isFile()) {
            throw new IllegalArgumentException("目标不是文件: " + f.getPath());
        }

        BufferedReader br = null;
        try {
            br = new BufferedReader(new InputStreamReader(Files.newInputStream(f.toPath()), StandardCharsets.UTF_8));
            String line;
            while ((line = br.readLine()) != null) {
                out.add(line);
            }
        } finally {
            McpUtils.tryClose(br);
        }
        return out;
    }

    private List<String> splitLines(String text) {
        String s = text == null ? "" : text;
        // -1 保留末尾空行（如需要）
        String[] arr = s.split("\\r?\\n", -1);
        return new ArrayList<>(Arrays.asList(arr));
    }

    /**
     * 校验每个编辑项，拒绝未知字段、非整数行号和缺失文本，避免误用其他编辑工具格式。
     */
    private List<EditOp> parseEditOps(JsonNode root) {
        if (root == null || !root.isArray() || root.size() == 0) {
            throw new IllegalArgumentException("edits 必须是非空数组，格式：[{startLine:1,endLine:1,content:文本}]");
        }
        List<EditOp> out = new ArrayList<>();
        for (int i = 0; i < root.size(); i++) {
            JsonNode it = root.get(i);
            if (it == null || !it.isObject()) {
                throw new IllegalArgumentException("编辑项必须是对象，索引：" + i);
            }
            Iterator<String> fields = it.fieldNames();
            while (fields.hasNext()) {
                String field = fields.next();
                if (!"startLine".equals(field) && !"endLine".equals(field)
                    && !"content".equals(field) && !"newContent".equals(field)) {
                    throw new IllegalArgumentException("不支持的编辑字段：" + field);
                }
            }
            EditOp op = new EditOp();
            op.startLine = requireLine(it.get("startLine"), "startLine");
            op.endLine = it.has("endLine") ? requireLine(it.get("endLine"), "endLine") : op.startLine;
            if (it.has("content") && it.has("newContent")) {
                throw new IllegalArgumentException("content 与 newContent 不能同时提供");
            }
            JsonNode content = it.has("content") ? it.get("content") : it.get("newContent");
            if (content == null || !content.isTextual()) {
                throw new IllegalArgumentException("必须显式提供字符串 content；空字符串需明确填写");
            }
            op.contentLines = splitLines(content.textValue());
            out.add(op);
        }
        return out;
    }

    /** 行号必须是正整数，禁止字符串、浮点数及溢出值自动转换。 */
    private int requireLine(JsonNode value, String field) {
        if (value == null || !value.isIntegralNumber() || !value.canConvertToInt() || value.intValue() < 1) {
            throw new IllegalArgumentException(field + " 必须是从1开始的整数");
        }
        return value.intValue();
    }

    /** 先按原文件校验全部范围，再倒序编辑；拒绝越界、反向及重叠操作。 */
    private void applyOps(List<String> lines, List<EditOp> ops) {
        ops.sort((o1, o2) -> Integer.compare(o2.startLine, o1.startLine));
        int previousStart = Integer.MAX_VALUE;
        for (EditOp op : ops) {
            // 允许 start=end=原行数+1 在文件末尾追加，其余范围必须位于原文件中。
            boolean append = op.startLine == lines.size() + 1 && op.endLine == op.startLine;
            if (op.endLine < op.startLine || (!append && op.endLine > lines.size())) {
                throw new IllegalArgumentException("编辑范围无效：" + op.startLine + "-" + op.endLine
                    + "，文件行数：" + lines.size());
            }
            if (op.endLine >= previousStart) {
                throw new IllegalArgumentException("编辑范围重叠：" + op.startLine + "-" + op.endLine);
            }
            previousStart = op.startLine;
        }
        for (EditOp op : ops) {
            int startIdx = op.startLine - 1;
            int endExclusive = Math.min(op.endLine, lines.size());
            if (startIdx < endExclusive) {
                lines.subList(startIdx, endExclusive).clear();
            }
            lines.addAll(startIdx, op.contentLines);
        }
    }

    private static class EditOp {
        int startLine;
        Integer endLine;
        List<String> contentLines;
    }
}