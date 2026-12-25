package com.cloud.hub.web.learning.service;

import java.io.IOException;
import java.io.InputStream;
import java.io.UnsupportedEncodingException;
import java.net.HttpURLConnection;
import java.net.URL;
import java.net.URLEncoder;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;

/**
 * 教材目录树检索与远程索引缓存刷新提供者。
 * <p>
 * 负责 {@code textbooks.json} 的按前缀分层浏览、关键词过滤以及本地缺失时从公开教材仓库拉取目录。
 *
 * @author cloud
 */
final class TextbookLibraryProvider {

    /** 公开教材目录 Git Tree API 地址 */
    private static final String TREE_API =
            "https://api.github.com/repos/TapXWorld/ChinaTextbook/git/trees/master?recursive=1";

    /** 开放学习数据集根目录 */
    private final Path datasetRoot;
    /** JSON 解析器 */
    private final ObjectMapper mapper;

    /**
     * 构造教材目录提供者。
     *
     * @param datasetRoot 数据集根目录
     * @param mapper      JSON 解析器
     */
    TextbookLibraryProvider(Path datasetRoot, ObjectMapper mapper) {
        this.datasetRoot = datasetRoot;
        this.mapper = mapper;
    }

    /**
     * 按路径前缀浏览教材目录树；传入 query 时切换为搜索模式。
     *
     * @param prefix 目录前缀路径
     * @param query  搜索关键词（可为空）
     * @return 目录树或搜索结果字典
     * @throws IOException 读取或拉取目录索引失败时抛出
     */
    Map<String, Object> textbooksTree(String prefix, String query) throws IOException {
        Map<String, Object> result = new LinkedHashMap<>();
        String q = LibraryQuerySupport.clean(query);
        if (!q.isEmpty()) {
            result.put("mode", "search");
            result.put("items", textbooks(q));
            return result;
        }
        Path cache = ensureCache();
        String base = normalizePrefix(prefix);
        Set<String> folders = new TreeSet<>();
        List<JsonNode> books = new ArrayList<>();
        for (JsonNode item : mapper.readTree(cache.toFile())) {
            String path = item.path("path").asText();
            if (!base.isEmpty() && !path.startsWith(base)) {
                continue;
            }
            String rest = base.isEmpty() ? path : path.substring(base.length());
            int slash = rest.indexOf('/');
            if (slash >= 0) {
                folders.add(rest.substring(0, slash));
            } else if (!rest.isEmpty()) {
                books.add(item);
                if (books.size() >= LibraryQuerySupport.LIMIT) {
                    break;
                }
            }
        }
        result.put("mode", "browse");
        result.put("prefix", base.isEmpty() ? "" : base.substring(0, base.length() - 1));
        result.put("folders", new ArrayList<>(folders));
        result.put("books", books);
        return result;
    }

    /**
     * 按路径关键词搜索教材列表（仅返回路径与外链地址）。
     *
     * @param query 关键词
     * @return 匹配的教材条目列表
     * @throws IOException 读取或拉取目录索引失败时抛出
     */
    List<JsonNode> textbooks(String query) throws IOException {
        Path cache = ensureCache();
        String key = LibraryQuerySupport.clean(query).toLowerCase(Locale.ROOT);
        List<JsonNode> result = new ArrayList<>();
        for (JsonNode item : mapper.readTree(cache.toFile())) {
            if (key.isEmpty() || item.path("path").asText().toLowerCase(Locale.ROOT).contains(key)) {
                result.add(item);
                if (result.size() >= LibraryQuerySupport.LIMIT) {
                    break;
                }
            }
        }
        return result;
    }

    private Path ensureCache() throws IOException {
        Path cache = datasetRoot.resolve("textbooks.json");
        if (!Files.isRegularFile(cache)) {
            refreshTextbooks(cache);
        }
        return cache;
    }

    private void refreshTextbooks(Path cache) throws IOException {
        HttpURLConnection connection = (HttpURLConnection) new URL(TREE_API).openConnection();
        connection.setConnectTimeout(8000);
        connection.setReadTimeout(30000);
        connection.setRequestProperty("Accept", "application/vnd.github+json");
        connection.setRequestProperty("User-Agent", "family-learning");
        if (connection.getResponseCode() != 200) {
            connection.disconnect();
            throw new IOException("教材目录暂时无法连接");
        }
        ArrayNode output = mapper.createArrayNode();
        try (InputStream input = connection.getInputStream()) {
            for (JsonNode item : mapper.readTree(input).path("tree")) {
                String path = item.path("path").asText();
                if (!"blob".equals(item.path("type").asText()) || !path.matches("(?i).*\\.pdf(?:\\.\\d+)?$")) {
                    continue;
                }
                ObjectNode row = output.addObject();
                row.put("path", path);
                row.put("size", item.path("size").asLong());
                row.put("url", "https://github.com/TapXWorld/ChinaTextbook/blob/master/" + encodePath(path));
            }
        } finally {
            connection.disconnect();
        }
        Path temp = cache.resolveSibling(cache.getFileName() + ".tmp");
        mapper.writeValue(temp.toFile(), output);
        Files.move(temp, cache, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
    }

    private String encodePath(String path) throws UnsupportedEncodingException {
        String[] parts = path.split("/", -1);
        StringBuilder result = new StringBuilder();
        for (String part : parts) {
            if (result.length() > 0) {
                result.append('/');
            }
            result.append(URLEncoder.encode(part, "UTF-8").replace("+", "%20"));
        }
        return result.toString();
    }

    private String normalizePrefix(String prefix) {
        String value = prefix == null ? "" : prefix.trim().replace('\\', '/');
        while (value.startsWith("/")) {
            value = value.substring(1);
        }
        if (value.isEmpty()) {
            return "";
        }
        return value.endsWith("/") ? value : value + "/";
    }
}
