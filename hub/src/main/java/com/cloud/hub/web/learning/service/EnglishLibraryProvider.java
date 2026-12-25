package com.cloud.hub.web.learning.service;

import java.io.BufferedReader;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.TreeMap;
import java.util.stream.Stream;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;

/**
 * 英语学习资源子域提供者（儿童英语图卡 + 常用英语词汇表）。
 * <p>
 * 负责扫描本地图卡图片/音频资源、加载 5000 常用词缓存以及多标签筛选与聚合统计。
 *
 * @author cloud
 */
final class EnglishLibraryProvider {

    /** 开放学习数据集根目录（含 english-vocab/words.jsonl） */
    private final Path datasetRoot;
    /** 静态多媒体资源根目录（含 english/kids 图卡与音频） */
    private final Path resourceRoot;
    /** JSON 解析器 */
    private final ObjectMapper mapper;
    /** 常用英语词汇内存缓存，惰性加载一次 */
    private volatile List<Map<String, Object>> vocabCache;

    /**
     * 构造英语学习资源提供者。
     *
     * @param datasetRoot  数据集根目录
     * @param resourceRoot 静态资源根目录
     * @param mapper       JSON 解析器
     */
    EnglishLibraryProvider(Path datasetRoot, Path resourceRoot, ObjectMapper mapper) {
        this.datasetRoot = datasetRoot;
        this.resourceRoot = resourceRoot;
        this.mapper = mapper;
    }

    /**
     * 解析儿童英语图卡根目录（优先 {@code english/kids}，兼容历史目录 {@code english/english-kids}）。
     *
     * @return 儿童英语图卡目录路径
     */
    Path englishKidsRoot() {
        Path nested = resourceRoot.resolve("english").resolve("kids");
        if (Files.isDirectory(nested)) {
            return nested;
        }
        Path legacy = resourceRoot.resolve("english").resolve("english-kids");
        if (Files.isDirectory(legacy)) {
            return legacy;
        }
        return nested;
    }

    /**
     * 判断儿童英语图卡多媒体资源是否已部署。
     *
     * @return true 表示存在图卡图片或音频目录
     */
    boolean hasKidsMedia() {
        Path kids = englishKidsRoot();
        return Files.isDirectory(kids.resolve("img")) || Files.isDirectory(kids.resolve("audio"));
    }

    /**
     * 儿童英语图卡分页查询（支持关键词与分类标签）。
     *
     * @param query 查询词
     * @param tag   分类标签
     * @param page  页码
     * @param size  每页条数
     * @return 标准分页结果字典
     * @throws IOException 读取资源目录或 cards.json 失败时抛出
     */
    Map<String, Object> englishKidsPage(String query, String tag, int page, int size) throws IOException {
        List<Map<String, Object>> all = loadKidsCards();
        return LibraryQuerySupport.pageNodes(filterTagged(all, query, tag), tagCounts(all), page, size);
    }

    /**
     * 常用英语词汇分页查询（支持中英文关键词与多标签）。
     *
     * @param query 查询词
     * @param tag   词汇标签
     * @param page  页码
     * @param size  每页条数
     * @return 标准分页结果字典
     * @throws IOException 读取词库文件失败时抛出
     */
    Map<String, Object> englishVocabPage(String query, String tag, int page, int size) throws IOException {
        List<Map<String, Object>> all = loadVocab();
        return LibraryQuerySupport.pageNodes(filterTagged(all, query, tag), tagCounts(all), page, size);
    }

    /**
     * 扫描并返回所有有效儿童英语图卡条目。
     *
     * @return 图卡列表
     * @throws IOException 读取目录或配置文件失败时抛出
     */
    List<Map<String, Object>> loadKidsCards() throws IOException {
        Path kids = englishKidsRoot();
        Path images = kids.resolve("img");
        Path audios = kids.resolve("audio");
        Map<String, List<String>> tagMap = new HashMap<>();
        Map<String, String> stemMap = new HashMap<>();
        Path cardsFile = kids.resolve("cards.json");
        if (Files.isRegularFile(cardsFile)) {
            JsonNode rootNode = mapper.readTree(cardsFile.toFile());
            for (JsonNode node : rootNode.path("cards")) {
                String word = node.path("word").asText("");
                if (word.isEmpty()) {
                    continue;
                }
                String stem = node.path("stem").asText(word);
                stemMap.put(word.toLowerCase(Locale.ROOT), stem);
                List<String> tags = new ArrayList<>();
                for (JsonNode t : node.path("tags")) {
                    tags.add(t.asText());
                }
                tagMap.put(word.toLowerCase(Locale.ROOT), tags);
            }
        }
        Map<String, Map<String, Object>> cards = new TreeMap<>();
        scanMediaDir(images, "imagePath", cards);
        scanMediaDir(audios, "audioPath", cards);

        List<Map<String, Object>> result = new ArrayList<>();
        for (Map<String, Object> card : cards.values()) {
            if (card.get("imagePath") == null && card.get("audioPath") == null) {
                continue;
            }
            String word = String.valueOf(card.get("word"));
            List<String> tags = tagMap.getOrDefault(word.toLowerCase(Locale.ROOT), Collections.singletonList("其他"));
            card.put("tags", tags);
            String preferred = stemMap.get(word.toLowerCase(Locale.ROOT));
            if (preferred != null && Files.isRegularFile(images.resolve(preferred + ".jpg"))) {
                card.put("imagePath", relativizeResource(images.resolve(preferred + ".jpg")));
            }
            result.add(card);
        }
        return result;
    }

    /**
     * 惰性加载常用英语词汇缓存。
     *
     * @return 常用词列表
     * @throws IOException 读取 words.jsonl 失败时抛出
     */
    List<Map<String, Object>> loadVocab() throws IOException {
        List<Map<String, Object>> cached = vocabCache;
        if (cached != null) {
            return cached;
        }
        synchronized (this) {
            if (vocabCache != null) {
                return vocabCache;
            }
            Path file = datasetRoot.resolve("english-vocab").resolve("words.jsonl");
            if (!Files.isRegularFile(file)) {
                vocabCache = Collections.emptyList();
                return vocabCache;
            }
            List<Map<String, Object>> list = new ArrayList<>();
            try (BufferedReader reader = Files.newBufferedReader(file, StandardCharsets.UTF_8)) {
                String line;
                while ((line = reader.readLine()) != null) {
                    line = line.trim();
                    if (line.isEmpty()) {
                        continue;
                    }
                    JsonNode node = mapper.readTree(line);
                    Map<String, Object> item = new LinkedHashMap<>();
                    item.put("word", node.path("word").asText());
                    item.put("phonetic", node.path("phonetic").asText(""));
                    item.put("translation", node.path("translation").asText(""));
                    List<String> tags = new ArrayList<>();
                    for (JsonNode t : node.path("tags")) {
                        tags.add(t.asText());
                    }
                    item.put("tags", tags);
                    String audio = node.path("audioPath").asText("");
                    item.put("audioPath", audio.isEmpty() ? null : audio);
                    list.add(item);
                }
            }
            vocabCache = list;
            return vocabCache;
        }
    }

    private void scanMediaDir(Path dir, String fieldName, Map<String, Map<String, Object>> cards) throws IOException {
        if (!Files.isDirectory(dir)) {
            return;
        }
        try (Stream<Path> paths = Files.list(dir)) {
            paths.filter(Files::isRegularFile).forEach(path -> {
                String fileStem = stem(path.getFileName().toString());
                if (fileStem.isEmpty() || isUiAsset(fileStem)) {
                    return;
                }
                // 历史资源包中 fish1 与 fish 为同一词条的不同文件名，在此归一化合并
                String word = "fish1".equalsIgnoreCase(fileStem) ? "fish" : fileStem;
                Map<String, Object> card = cards.computeIfAbsent(word.toLowerCase(Locale.ROOT),
                        key -> emptyCard(word));
                card.put(fieldName, relativizeResource(path));
            });
        }
    }

    private List<Map<String, Object>> filterTagged(List<Map<String, Object>> source, String query, String tag) {
        String key = LibraryQuerySupport.clean(query).toLowerCase(Locale.ROOT);
        String tagKey = LibraryQuerySupport.clean(tag);
        List<Map<String, Object>> filtered = new ArrayList<>();
        for (Map<String, Object> item : source) {
            String word = String.valueOf(item.getOrDefault("word", ""));
            if (!tagKey.isEmpty()) {
                @SuppressWarnings("unchecked")
                List<String> tags = (List<String>) item.getOrDefault("tags", Collections.emptyList());
                if (tags.stream().noneMatch(tagKey::equals)) {
                    continue;
                }
            }
            if (!key.isEmpty()) {
                String hay = word.toLowerCase(Locale.ROOT);
                String translation = String.valueOf(item.getOrDefault("translation", "")).toLowerCase(Locale.ROOT);
                if (!hay.contains(key) && !translation.contains(key)) {
                    continue;
                }
            }
            filtered.add(item);
        }
        return filtered;
    }

    private List<Map<String, Object>> tagCounts(List<Map<String, Object>> source) {
        Map<String, Integer> counts = new TreeMap<>();
        for (Map<String, Object> item : source) {
            @SuppressWarnings("unchecked")
            List<String> tags = (List<String>) item.getOrDefault("tags", Collections.emptyList());
            for (String tag : tags) {
                // 过滤“字母*”类细碎标签，字母检索由前端搜索框覆盖，避免标签栏过长
                if (tag.startsWith("字母")) {
                    continue;
                }
                counts.merge(tag, 1, Integer::sum);
            }
        }
        List<Map<String, Object>> tags = new ArrayList<>();
        counts.entrySet().stream()
                .sorted((a, b) -> {
                    int byCount = Integer.compare(b.getValue(), a.getValue());
                    return byCount != 0 ? byCount : a.getKey().compareTo(b.getKey());
                })
                .forEach(e -> {
                    Map<String, Object> row = new LinkedHashMap<>();
                    row.put("id", e.getKey());
                    row.put("name", e.getKey());
                    row.put("count", e.getValue());
                    tags.add(row);
                });
        return tags;
    }

    private Map<String, Object> emptyCard(String word) {
        Map<String, Object> card = new LinkedHashMap<>();
        card.put("word", word);
        card.put("imagePath", null);
        card.put("audioPath", null);
        card.put("tags", Collections.emptyList());
        return card;
    }

    private String relativizeResource(Path path) {
        return resourceRoot.relativize(path.toAbsolutePath().normalize()).toString().replace('\\', '/');
    }

    private String stem(String name) {
        int dot = name.lastIndexOf('.');
        return dot <= 0 ? name : name.substring(0, dot);
    }

    private boolean isUiAsset(String stem) {
        String value = stem.toLowerCase(Locale.ROOT);
        return "star".equals(value) || "repeat".equals(value) || "success".equals(value)
                || "error".equals(value) || "screenshot".equals(value) || "educational".equals(value);
    }
}
