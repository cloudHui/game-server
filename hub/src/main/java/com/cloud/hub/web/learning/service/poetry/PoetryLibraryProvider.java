package com.cloud.hub.web.learning.service.poetry;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.RandomAccessFile;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

import com.cloud.hub.web.learning.service.LibraryQuerySupport;
import com.cloud.hub.web.learning.service.LibraryService;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;

/**
 * 古诗词检索与精选浏览子域提供者。
 * <p>
 * 负责海量诗词分片索引查询、兼容旧单文件索引读取、RandomAccessFile 按偏移加载及精选诗库缓存，
 * 无查询词且索引就绪时自动委托给 {@link PoetryCatalogReader}。
 *
 * @author cloud
 */
public class PoetryLibraryProvider {

    /** 数据集根目录（含 poetry.jsonl / poetry-idx / poetry-featured.jsonl） */
    private final Path root;
    /** JSON 解析器 */
    private final ObjectMapper mapper;
    /** 全量诗词 TSV 目录分页阅读器 */
    private final PoetryCatalogReader poetryCatalog;
    /** 精选诗词内存缓存，避免默认浏览时扫描 30 万首全库 */
    private volatile List<JsonNode> featuredPoetryCache;

    /**
     * 构造古诗词检索子域提供者。
     *
     * @param root   开放学习数据集根目录
     * @param mapper JSON 解析器
     */
    public PoetryLibraryProvider(Path root, ObjectMapper mapper) {
        this.root = root;
        this.mapper = mapper;
        this.poetryCatalog = new PoetryCatalogReader(root, mapper);
    }

    /**
     * 古诗词分页检索（支持关键词、朝代、作者标签组合过滤）。
     *
     * @param query   关键词（可为空）
     * @param dynasty 朝代过滤（可为空）
     * @param tag     作者过滤标签（可为空）
     * @param page    页码
     * @param size    每页条数
     * @return 含 items/total/tags/dynasties 的标准分页字典
     * @throws IOException 读取数据文件失败时抛出
     */
    public Map<String, Object> poetryPage(String query, String dynasty, String tag, int page, int size)
            throws IOException {
        String key = LibraryQuerySupport.clean(query);
        String era = LibraryQuerySupport.clean(dynasty);
        String author = LibraryQuerySupport.clean(tag);
        if (key.isEmpty() && poetryCatalog.isReady()) {
            return poetryCatalog.page(era, author, page, size);
        }
        List<JsonNode> source = key.isEmpty() ? loadFeaturedPoetry() : poetry(key);
        List<Map<String, Object>> rows = new ArrayList<>();
        for (JsonNode node : source) {
            if (!era.isEmpty() && !era.equals(node.path("dynasty").asText(""))) {
                continue;
            }
            if (!author.isEmpty() && !node.path("author").asText("").contains(author)) {
                continue;
            }
            rows.add(lightPoetry(node));
        }
        Map<String, Object> result = LibraryQuerySupport.pageNodes(rows, poetryAuthorTags(source), page, size);
        result.put("dynasties", poetryDynastyTags(source));
        return result;
    }

    /**
     * 按关键词检索古诗词原文节点（优先分片索引，其次旧单文件索引，最后回退全文扫描）。
     *
     * @param query 检索关键词
     * @return 命中的古诗词 JSON 节点列表
     * @throws IOException 读取索引或数据文件失败时抛出
     */
    public List<JsonNode> poetry(String query) throws IOException {
        String key = LibraryQuerySupport.clean(query);
        if (key.isEmpty()) {
            return Collections.emptyList();
        }
        Path data = root.resolve("poetry.jsonl");
        Path indexDir = root.resolve("poetry-idx");
        if (Files.isDirectory(indexDir) && Files.isRegularFile(data)) {
            return searchPoetryShards(indexDir, data, key);
        }
        Path legacy = root.resolve("poetry.idx");
        if (Files.isRegularFile(legacy) && Files.isRegularFile(data)) {
            return readPoetryHits(legacy, data, key);
        }
        return LibraryQuerySupport.searchJsonl(data, mapper, key, "title");
    }

    private List<JsonNode> searchPoetryShards(Path indexDir, Path data, String query) throws IOException {
        // 仅扫查询首字对应的标题分片与作者分片，避免读整库索引
        String shard = Integer.toHexString(query.codePointAt(0));
        List<long[]> exact = new ArrayList<>();
        List<long[]> partial = new ArrayList<>();
        List<long[]> fuzzy = new ArrayList<>();
        collectPoetryHits(indexDir.resolve("t").resolve(shard + ".tsv"), query, exact, partial, fuzzy);
        collectPoetryHits(indexDir.resolve("a").resolve(shard + ".tsv"), query, exact, partial, fuzzy);
        return loadPoetry(data, LibraryQuerySupport.merge(exact, partial, fuzzy));
    }

    private List<JsonNode> readPoetryHits(Path index, Path data, String query) throws IOException {
        List<long[]> exact = new ArrayList<>();
        List<long[]> partial = new ArrayList<>();
        List<long[]> fuzzy = new ArrayList<>();
        collectPoetryHits(index, query, exact, partial, fuzzy);
        return loadPoetry(data, LibraryQuerySupport.merge(exact, partial, fuzzy));
    }

    private void collectPoetryHits(Path index, String query,
                                   List<long[]> exact, List<long[]> partial, List<long[]> fuzzy) throws IOException {
        if (!Files.isRegularFile(index)) {
            return;
        }
        String key = query.toLowerCase(Locale.ROOT);
        try (BufferedReader reader = Files.newBufferedReader(index, StandardCharsets.UTF_8)) {
            String line;
            while ((line = reader.readLine()) != null) {
                String[] parts = line.split("\t", 5);
                if (parts.length < 4) {
                    continue;
                }
                String title = parts[2];
                String author = parts[3];
                String snippet = parts.length > 4 ? parts[4] : "";
                String hay = (title + " " + author + " " + snippet).toLowerCase(Locale.ROOT);
                if (!hay.contains(key)) {
                    continue;
                }
                long[] hit = new long[]{Long.parseLong(parts[0]), Integer.parseInt(parts[1])};
                if (title.equalsIgnoreCase(query)) {
                    if (exact.size() < LibraryQuerySupport.LIMIT) {
                        exact.add(hit);
                    }
                } else if (title.toLowerCase(Locale.ROOT).contains(key)
                        || author.toLowerCase(Locale.ROOT).contains(key)) {
                    if (partial.size() < LibraryQuerySupport.LIMIT) {
                        partial.add(hit);
                    }
                } else if (fuzzy.size() < LibraryQuerySupport.LIMIT) {
                    fuzzy.add(hit);
                }
                if (exact.size() >= LibraryQuerySupport.LIMIT) {
                    return;
                }
            }
        }
    }

    private List<JsonNode> loadPoetry(Path data, List<long[]> hits) throws IOException {
        List<JsonNode> result = new ArrayList<>(hits.size());
        try (RandomAccessFile raf = new RandomAccessFile(data.toFile(), "r")) {
            for (long[] hit : hits) {
                byte[] bytes = new byte[(int) hit[1]];
                raf.seek(hit[0]);
                raf.readFully(bytes);
                result.add(mapper.readTree(new String(bytes, StandardCharsets.UTF_8)));
            }
        }
        return result;
    }

    private List<JsonNode> loadFeaturedPoetry() throws IOException {
        List<JsonNode> cached = featuredPoetryCache;
        if (cached != null) {
            return cached;
        }
        synchronized (this) {
            if (featuredPoetryCache != null) {
                return featuredPoetryCache;
            }
            List<JsonNode> list = new ArrayList<>();
            Path local = root.resolve("poetry-featured.jsonl");
            if (Files.isRegularFile(local)) {
                try (BufferedReader reader = Files.newBufferedReader(local, StandardCharsets.UTF_8)) {
                    readJsonlNodes(reader, list);
                }
            }
            // 本地未部署精选集时回退读取打包内置资源，保证开箱即可浏览
            if (list.isEmpty()) {
                try (InputStream in = LibraryService.class.getResourceAsStream("/library/poetry-featured.jsonl")) {
                    if (in != null) {
                        try (BufferedReader reader = new BufferedReader(
                                new InputStreamReader(in, StandardCharsets.UTF_8))) {
                            readJsonlNodes(reader, list);
                        }
                    }
                }
            }
            featuredPoetryCache = list;
            return featuredPoetryCache;
        }
    }

    private void readJsonlNodes(BufferedReader reader, List<JsonNode> target) throws IOException {
        String line;
        while ((line = reader.readLine()) != null) {
            line = line.trim();
            if (line.isEmpty()) {
                continue;
            }
            try {
                target.add(mapper.readTree(line));
            } catch (Exception ignored) {
                // 跳过单行损坏数据，避免整批精选诗词加载失败
            }
        }
    }

    private List<Map<String, Object>> poetryAuthorTags(List<JsonNode> source) {
        Map<String, Integer> counts = new LinkedHashMap<>();
        for (JsonNode node : source) {
            String author = node.path("author").asText("").trim();
            if (!author.isEmpty()) {
                counts.merge(author, 1, Integer::sum);
            }
        }
        List<Map<String, Object>> tags = new ArrayList<>();
        counts.entrySet().stream()
                .sorted((a, b) -> Integer.compare(b.getValue(), a.getValue()))
                .limit(12)
                .forEach(e -> {
                    Map<String, Object> row = new LinkedHashMap<>();
                    row.put("id", e.getKey());
                    row.put("name", e.getKey());
                    row.put("count", e.getValue());
                    tags.add(row);
                });
        return tags;
    }

    private List<Map<String, Object>> poetryDynastyTags(List<JsonNode> source) {
        Map<String, Integer> counts = new LinkedHashMap<>();
        for (JsonNode node : source) {
            String dynasty = node.path("dynasty").asText("").trim();
            if (!dynasty.isEmpty()) {
                counts.merge(dynasty, 1, Integer::sum);
            }
        }
        List<Map<String, Object>> tags = new ArrayList<>();
        counts.forEach((name, count) -> {
            Map<String, Object> row = new LinkedHashMap<>();
            row.put("id", name);
            row.put("name", name);
            row.put("count", count);
            tags.add(row);
        });
        return tags;
    }

    private Map<String, Object> lightPoetry(JsonNode node) {
        Map<String, Object> row = new LinkedHashMap<>();
        row.put("title", node.path("title").asText());
        row.put("author", node.path("author").asText(""));
        row.put("dynasty", node.path("dynasty").asText(""));
        List<String> paragraphs = new ArrayList<>();
        if (node.path("paragraphs").isArray()) {
            node.path("paragraphs").forEach(p -> paragraphs.add(p.asText()));
        }
        row.put("paragraphs", paragraphs);
        return row;
    }
}
