package com.cloud.hub.web.learning.service;

import java.io.BufferedReader;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import javax.annotation.PostConstruct;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import com.cloud.hub.storage.DataPathResolver;
import com.cloud.hub.web.learning.service.poetry.PoetryLibraryProvider;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;

/**
 * 开放学习库统一门面服务（本地 datasets 检索）。
 * <p>
 * 负责汉字笔顺与英汉词典查询，并将古诗词、英语图卡/词表与教材目录分别委托给
 * {@link PoetryLibraryProvider}、{@link EnglishLibraryProvider} 与 {@link TextbookLibraryProvider}。
 *
 * @author cloud
 */
@Service
public class LibraryService {

    /** 开放学习数据集根目录 */
    private final Path root;
    /** JSON 解析器 */
    private final ObjectMapper mapper;
    /** 古诗词检索与精选浏览提供者 */
    private final PoetryLibraryProvider poetryProvider;
    /** 英语图卡与常用词提供者 */
    private final EnglishLibraryProvider englishProvider;
    /** 教材目录树提供者 */
    private final TextbookLibraryProvider textbookProvider;
    /** 汉字列表缓存（由文件名十六进制码点还原，避免启动时读全部 JSON） */
    private volatile List<String> characterCache;

    /**
     * 构造开放学习库统一服务。
     *
     * @param dir         数据集目录配置
     * @param resourceDir 多媒体资源目录配置
     * @param mapper      JSON 解析器
     * @param paths       统一数据路径解析器
     */
    public LibraryService(@Value("${family-learning.dataset-dir}") String dir,
                          @Value("${family-learning.resource-dir}") String resourceDir,
                          ObjectMapper mapper,
                          DataPathResolver paths) {
        this.root = paths.resolve(dir);
        Path resolvedResourceRoot = paths.resolve(resourceDir);
        this.mapper = mapper;
        this.poetryProvider = new PoetryLibraryProvider(this.root, mapper);
        this.englishProvider = new EnglishLibraryProvider(this.root, resolvedResourceRoot, mapper);
        this.textbookProvider = new TextbookLibraryProvider(this.root, mapper);
    }

    /**
     * 确保基础数据集目录存在，避免首次查询报错。
     *
     * @throws IOException 创建目录失败时抛出
     */
    @PostConstruct
    public void init() throws IOException {
        Files.createDirectories(root.resolve("characters"));
        Files.createDirectories(root.resolve("dictionary"));
        Files.createDirectories(englishProvider.englishKidsRoot());
    }

    /**
     * 查询各子资源包就绪状态，供前端提示缺包。
     *
     * @return 资源包就绪状态字典
     * @throws IOException 读取目录状态失败时抛出
     */
    public Map<String, Object> status() throws IOException {
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("characters", countFiles(root.resolve("characters"), ".json") > 0);
        result.put("dictionary", countFiles(root.resolve("dictionary"), ".jsonl") > 0);
        result.put("poetry", Files.isRegularFile(root.resolve("poetry.jsonl")));
        result.put("poetryIndex", Files.isDirectory(root.resolve("poetry-idx")));
        result.put("textbooks", Files.isRegularFile(root.resolve("textbooks.json")));
        result.put("english", englishProvider.hasKidsMedia());
        result.put("englishCards", englishProvider.loadKidsCards().size());
        List<Map<String, Object>> vocab = englishProvider.loadVocab();
        result.put("vocab", !vocab.isEmpty());
        result.put("vocabCount", vocab.size());
        return result;
    }

    /**
     * 儿童英语图卡（兼容旧调用，返回首屏列表）。
     *
     * @param query 查询关键词
     * @return 首屏图卡列表
     * @throws IOException 读取失败时抛出
     */
    public List<Map<String, Object>> englishKids(String query) throws IOException {
        Map<String, Object> page = englishKidsPage(query, "", 1, LibraryQuerySupport.LIMIT);
        @SuppressWarnings("unchecked")
        List<Map<String, Object>> items = (List<Map<String, Object>>) page.get("items");
        return items == null ? Collections.emptyList() : items;
    }

    /**
     * 儿童英语图卡分页查询（分类标签 + 翻页）。
     *
     * @param query 查询词
     * @param tag   分类标签
     * @param page  页码
     * @param size  每页条数
     * @return 标准分页结果字典
     * @throws IOException 读取失败时抛出
     */
    public Map<String, Object> englishKidsPage(String query, String tag, int page, int size) throws IOException {
        return englishProvider.englishKidsPage(query, tag, page, size);
    }

    /**
     * 常用英语词汇分页查询（多标签 + 翻页）。
     *
     * @param query 查询词
     * @param tag   分类标签
     * @param page  页码
     * @param size  每页条数
     * @return 标准分页结果字典
     * @throws IOException 读取失败时抛出
     */
    public Map<String, Object> englishVocabPage(String query, String tag, int page, int size) throws IOException {
        return englishProvider.englishVocabPage(query, tag, page, size);
    }

    /**
     * 教材目录树浏览或关键词搜索。
     *
     * @param prefix 路径前缀
     * @param query  搜索词
     * @return 浏览/搜索响应字典
     * @throws IOException 读取或拉取目录失败时抛出
     */
    public Map<String, Object> textbooksTree(String prefix, String query) throws IOException {
        return textbookProvider.textbooksTree(prefix, query);
    }

    /**
     * 按单字读取汉字笔顺详情（含笔画轨迹）。
     *
     * @param value 单个汉字字符串
     * @return 汉字详情 JSON 节点
     * @throws IOException 读取字库文件失败时抛出
     */
    public JsonNode character(String value) throws IOException {
        if (value == null || value.codePointCount(0, value.length()) != 1) {
            throw new IllegalArgumentException("请输入一个汉字");
        }
        Path file = root.resolve("characters").resolve(Integer.toHexString(value.codePointAt(0)) + ".json");
        if (!Files.isRegularFile(file)) {
            throw new IllegalArgumentException("字库中没有这个汉字");
        }
        return mapper.readTree(file.toFile());
    }

    /**
     * 汉字浏览/搜索分页（tag=common 为常用字，空 tag 为全部字库）。
     *
     * @param query 查询单字
     * @param tag   标签过滤
     * @param page  页码
     * @param size  每页条数
     * @return 标准分页结果字典
     * @throws IOException 读取字库失败时抛出
     */
    public Map<String, Object> characterPage(String query, String tag, int page, int size) throws IOException {
        String key = LibraryQuerySupport.clean(query);
        String tagKey = LibraryQuerySupport.clean(tag);
        List<Map<String, Object>> tags = characterTags();
        List<Map<String, Object>> items = new ArrayList<>();
        if (!key.isEmpty()) {
            if (key.codePointCount(0, key.length()) != 1) {
                throw new IllegalArgumentException("请输入一个汉字");
            }
            try {
                JsonNode node = character(key);
                Map<String, Object> row = lightCharacter(node);
                if (tagKey.isEmpty() || characterMatchesTag(String.valueOf(row.get("character")), tagKey)) {
                    items.add(row);
                }
            } catch (IllegalArgumentException ignored) {
                // 字库未收录该汉字时返回空列表
            }
            return LibraryQuerySupport.pageNodes(items, tags, page, size);
        }
        if ("common".equals(tagKey)) {
            Set<String> all = new HashSet<>(loadCharacters());
            for (String ch : commonCharacters()) {
                if (!all.contains(ch)) {
                    continue;
                }
                Map<String, Object> row = new LinkedHashMap<>();
                row.put("character", ch);
                items.add(row);
            }
        } else {
            for (String ch : loadCharacters()) {
                Map<String, Object> row = new LinkedHashMap<>();
                row.put("character", ch);
                items.add(row);
            }
        }
        return LibraryQuerySupport.pageNodes(items, tags, page, size);
    }

    /**
     * 英汉词典分页（空 tag=跨字母采样浏览，tag=a..z 按字母，有 query 时检索两字母分片）。
     *
     * @param query 查询词
     * @param tag   首字母标签
     * @param page  页码
     * @param size  每页条数
     * @return 标准分页结果字典
     * @throws IOException 读取词典分片失败时抛出
     */
    public Map<String, Object> dictionaryPage(String query, String tag, int page, int size) throws IOException {
        String word = LibraryQuerySupport.clean(query).toLowerCase(Locale.ROOT);
        String letter = LibraryQuerySupport.clean(tag).toLowerCase(Locale.ROOT);
        List<Map<String, Object>> tags = dictionaryLetterTags();
        if (!word.isEmpty()) {
            String shard = word.substring(0, Math.min(2, word.length())).replaceAll("[^a-z]", "_");
            List<JsonNode> hits = LibraryQuerySupport.searchJsonl(
                    root.resolve("dictionary").resolve(shard + ".jsonl"), mapper, word, "word");
            if (!letter.isEmpty()) {
                char expect = letter.charAt(0);
                hits = hits.stream()
                        .filter(n -> {
                            String w = n.path("word").asText("");
                            return !w.isEmpty() && Character.toLowerCase(w.charAt(0)) == expect;
                        })
                        .collect(Collectors.toList());
            }
            return LibraryQuerySupport.pageNodes(toDictRows(hits), tags, page, size);
        }
        List<JsonNode> rows;
        if (letter.isEmpty()) {
            rows = readDictionaryShards("", 360);
        } else {
            if (letter.length() > 1) {
                letter = letter.substring(0, 1);
            }
            rows = readDictionaryShards(letter, 240);
        }
        return LibraryQuerySupport.pageNodes(toDictRows(rows), tags, page, size);
    }

    /**
     * 兼容旧调用：按词查询词典首屏列表。
     *
     * @param query 查询词
     * @return 词条 JSON 节点列表
     * @throws IOException 读取失败时抛出
     */
    public List<JsonNode> dictionary(String query) throws IOException {
        Map<String, Object> page = dictionaryPage(query, "", 1, LibraryQuerySupport.LIMIT);
        return castItems(page);
    }

    /**
     * 古诗词分页检索（支持关键词、朝代与作者标签组合）。
     *
     * @param query   关键词
     * @param dynasty 朝代
     * @param tag     作者标签
     * @param page    页码
     * @param size    每页条数
     * @return 标准分页结果字典
     * @throws IOException 读取失败时抛出
     */
    public Map<String, Object> poetryPage(String query, String dynasty, String tag, int page, int size)
            throws IOException {
        return poetryProvider.poetryPage(query, dynasty, tag, page, size);
    }

    /**
     * 兼容旧调用：按关键词查古诗词。
     *
     * @param query 关键词
     * @return 命中的诗词节点列表
     * @throws IOException 读取失败时抛出
     */
    public List<JsonNode> poetry(String query) throws IOException {
        return poetryProvider.poetry(query);
    }

    /**
     * 按关键词查询教材目录列表。
     *
     * @param query 关键词
     * @return 匹配的教材节点列表
     * @throws IOException 读取或拉取目录失败时抛出
     */
    public List<JsonNode> textbooks(String query) throws IOException {
        return textbookProvider.textbooks(query);
    }

    private List<String> loadCharacters() throws IOException {
        List<String> cached = characterCache;
        if (cached != null) {
            return cached;
        }
        synchronized (this) {
            if (characterCache != null) {
                return characterCache;
            }
            Path dir = root.resolve("characters");
            if (!Files.isDirectory(dir)) {
                characterCache = Collections.emptyList();
                return characterCache;
            }
            List<String> list = new ArrayList<>();
            try (Stream<Path> paths = Files.list(dir)) {
                paths.filter(Files::isRegularFile)
                        .map(path -> path.getFileName().toString())
                        .filter(name -> name.endsWith(".json"))
                        .sorted()
                        .forEach(name -> {
                            try {
                                int cp = Integer.parseInt(name.substring(0, name.length() - 5), 16);
                                list.add(new String(Character.toChars(cp)));
                            } catch (Exception ignored) {
                                // 跳过非十六进制命名的异常文件
                            }
                        });
            }
            characterCache = list;
            return characterCache;
        }
    }

    private Map<String, Object> lightCharacter(JsonNode node) {
        Map<String, Object> row = new LinkedHashMap<>();
        row.put("character", node.path("character").asText());
        if (node.path("pinyin").isArray()) {
            List<String> py = new ArrayList<>();
            node.path("pinyin").forEach(p -> py.add(p.asText()));
            row.put("pinyin", py);
        } else if (node.has("pinyin")) {
            row.put("pinyin", node.path("pinyin").asText());
        }
        return row;
    }

    private List<Map<String, Object>> toDictRows(List<JsonNode> nodes) {
        List<Map<String, Object>> rows = new ArrayList<>();
        for (JsonNode node : nodes) {
            Map<String, Object> row = new LinkedHashMap<>();
            row.put("word", node.path("word").asText());
            row.put("phonetic", node.path("phonetic").asText(""));
            row.put("translation", node.path("translation").asText(node.path("definition").asText("")));
            rows.add(row);
        }
        return rows;
    }

    private List<Map<String, Object>> dictionaryLetterTags() throws IOException {
        Path dir = root.resolve("dictionary");
        Set<String> letters = new TreeSet<>();
        if (Files.isDirectory(dir)) {
            try (Stream<Path> paths = Files.list(dir)) {
                paths.filter(Files::isRegularFile)
                        .map(path -> path.getFileName().toString())
                        .filter(name -> name.endsWith(".jsonl") && !name.isEmpty())
                        .forEach(name -> {
                            char c = Character.toLowerCase(name.charAt(0));
                            if (c >= 'a' && c <= 'z') {
                                letters.add(String.valueOf(c));
                            }
                        });
            }
        }
        List<Map<String, Object>> tags = new ArrayList<>();
        for (String letter : letters) {
            Map<String, Object> row = new LinkedHashMap<>();
            row.put("id", letter);
            row.put("name", letter.toUpperCase(Locale.ROOT));
            tags.add(row);
        }
        return tags;
    }

    private List<JsonNode> readDictionaryShards(String letter, int cap) throws IOException {
        Path dir = root.resolve("dictionary");
        if (!Files.isDirectory(dir)) {
            return Collections.emptyList();
        }
        List<Path> shards = new ArrayList<>();
        try (Stream<Path> paths = Files.list(dir)) {
            paths.filter(Files::isRegularFile)
                    .filter(path -> {
                        String name = path.getFileName().toString().toLowerCase(Locale.ROOT);
                        if (!name.endsWith(".jsonl") || name.isEmpty()) {
                            return false;
                        }
                        return letter.isEmpty() || name.startsWith(letter);
                    })
                    .sorted()
                    .forEach(shards::add);
        }
        List<JsonNode> rows = new ArrayList<>();
        for (Path shard : shards) {
            try (BufferedReader reader = Files.newBufferedReader(shard, StandardCharsets.UTF_8)) {
                String line;
                while ((line = reader.readLine()) != null) {
                    line = line.trim();
                    if (line.isEmpty()) {
                        continue;
                    }
                    try {
                        rows.add(mapper.readTree(line));
                    } catch (Exception ignored) {
                        continue;
                    }
                    if (rows.size() >= cap) {
                        return rows;
                    }
                }
            }
        }
        return rows;
    }

    private List<Map<String, Object>> characterTags() {
        List<Map<String, Object>> tags = new ArrayList<>();
        Map<String, Object> common = new LinkedHashMap<>();
        common.put("id", "common");
        common.put("name", "常用");
        common.put("count", commonCharacters().size());
        tags.add(common);
        return tags;
    }

    private boolean characterMatchesTag(String ch, String tag) {
        return !"common".equals(tag) || commonCharacters().contains(ch);
    }

    private List<String> commonCharacters() {
        String text = "一二三四五六七八九十百千万天地人你我他上下左右大小多少男女老少父母子女"
                + "同学老师学校学习读写听说看想走来去出入开关早晚春秋夏冬风雨花草树木山水"
                + "日月星云金木水火土手足口耳目心力气声音语言文字诗歌故事图画"
                + "红黄蓝绿黑白长短高低快慢好坏新旧对错真假"
                + "吃喝玩乐坐立睡醒笑哭买卖远近前后东西南北中";
        List<String> list = new ArrayList<>();
        text.codePoints().forEach(cp -> list.add(new String(Character.toChars(cp))));
        return list;
    }

    @SuppressWarnings("unchecked")
    private List<JsonNode> castItems(Map<String, Object> page) {
        Object items = page.get("items");
        if (!(items instanceof List)) {
            return Collections.emptyList();
        }
        List<Map<String, Object>> rows = (List<Map<String, Object>>) items;
        List<JsonNode> nodes = new ArrayList<>();
        for (Map<String, Object> row : rows) {
            nodes.add(mapper.valueToTree(row));
        }
        return nodes;
    }

    private long countFiles(Path dir, String suffix) throws IOException {
        if (!Files.isDirectory(dir)) {
            return 0;
        }
        try (Stream<Path> paths = Files.list(dir)) {
            return paths.filter(Files::isRegularFile)
                    .filter(path -> path.getFileName().toString().endsWith(suffix))
                    .count();
        }
    }
}
