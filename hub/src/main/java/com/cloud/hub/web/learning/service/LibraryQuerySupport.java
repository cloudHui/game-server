package com.cloud.hub.web.learning.service;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.stream.Stream;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;

/**
 * 开放学习库通用检索、参数清洗与分页响应辅助工具。
 * <p>
 * 供汉字、词典、古诗词、英语词卡与教材目录子模块复用，保持统一翻页契约与检索上限。
 *
 * @author cloud
 */
public final class LibraryQuerySupport {

    /** 单次检索最大返回条数上限 */
    public static final int LIMIT = 50;
    /** 查询关键词最大允许字符长度，防止恶意超长输入拖慢正则或全文扫描 */
    private static final int MAX_QUERY_LENGTH = 80;

    private LibraryQuerySupport() {
    }

    /**
     * 去除查询词首尾空白并截断至最大长度上限。
     *
     * @param value 原始查询字符串
     * @return 清洗后的安全查询文本（永不为 null）
     */
    public static String clean(String value) {
        if (value == null) {
            return "";
        }
        String text = value.trim();
        return text.substring(0, Math.min(text.length(), MAX_QUERY_LENGTH));
    }

    /**
     * 构建统一翻页响应结构（items / total / page / size / pageCount / tags）。
     *
     * @param filtered 过滤后的全量候选条目
     * @param tags     分类标签列表
     * @param page     请求页码（<=0 时回退为 1）
     * @param size     每页条数（<=0 时默认 24，上限 60）
     * @return 标准分页结果字典
     */
    public static Map<String, Object> pageNodes(List<Map<String, Object>> filtered,
                                                List<Map<String, Object>> tags,
                                                int page,
                                                int size) {
        int pageSize = Math.max(1, Math.min(size <= 0 ? 24 : size, 60));
        int total = filtered.size();
        int pageCount = Math.max(1, (int) Math.ceil(total / (double) pageSize));
        int pageNo = Math.max(1, Math.min(page <= 0 ? 1 : page, pageCount));
        int from = (pageNo - 1) * pageSize;
        int to = Math.min(total, from + pageSize);
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("items", from >= total ? Collections.emptyList() : filtered.subList(from, to));
        result.put("total", total);
        result.put("page", pageNo);
        result.put("size", pageSize);
        result.put("pageCount", pageCount);
        result.put("tags", tags == null ? Collections.emptyList() : tags);
        return result;
    }

    /**
     * 按精确 -> 部分 -> 模糊的优先级合并三组检索结果，总数截断在 {@link #LIMIT} 以内。
     *
     * @param exact   精确命中列表
     * @param partial 字段包含命中列表
     * @param fuzzy   全文模糊命中列表
     * @param <T>     结果元素类型
     * @return 合并后的有序结果列表
     */
    public static <T> List<T> merge(List<T> exact, List<T> partial, List<T> fuzzy) {
        List<T> result = new ArrayList<>(exact);
        for (T item : partial) {
            if (result.size() < LIMIT) {
                result.add(item);
            }
        }
        for (T item : fuzzy) {
            if (result.size() < LIMIT) {
                result.add(item);
            }
        }
        return result;
    }

    /**
     * 通用 JSONL 文件检索：精确字段匹配优先，其次字段包含，再次全文包含。
     *
     * @param file       目标 JSONL 数据文件
     * @param mapper     JSON 解析器
     * @param query      已清洗的查询关键词
     * @param exactField 优先做精确匹配的字段名（可为 null）
     * @return 按相关度排序的命中 JSON 节点列表
     * @throws IOException 文件读取失败时抛出
     */
    public static List<JsonNode> searchJsonl(Path file,
                                             ObjectMapper mapper,
                                             String query,
                                             String exactField) throws IOException {
        if (!Files.isRegularFile(file)) {
            return Collections.emptyList();
        }
        List<JsonNode> exact = new ArrayList<>();
        List<JsonNode> partial = new ArrayList<>();
        List<JsonNode> fuzzy = new ArrayList<>();
        String key = query.toLowerCase(Locale.ROOT);
        try (Stream<String> lines = Files.lines(file, StandardCharsets.UTF_8)) {
            Iterator<String> iterator = lines.iterator();
            while (iterator.hasNext()) {
                JsonNode item;
                try {
                    item = mapper.readTree(iterator.next());
                } catch (Exception ignored) {
                    continue;
                }
                String text = item.toString().toLowerCase(Locale.ROOT);
                if (!text.contains(key)) {
                    continue;
                }
                String field = exactField == null ? "" : item.path(exactField).asText();
                if (exactField != null && field.equalsIgnoreCase(query)) {
                    if (exact.size() < LIMIT) {
                        exact.add(item);
                    }
                } else if (exactField != null && field.toLowerCase(Locale.ROOT).contains(key)) {
                    if (partial.size() < LIMIT) {
                        partial.add(item);
                    }
                } else if (fuzzy.size() < LIMIT) {
                    fuzzy.add(item);
                }
                if (exact.size() >= LIMIT) {
                    break;
                }
            }
        }
        return merge(exact, partial, fuzzy);
    }
}
