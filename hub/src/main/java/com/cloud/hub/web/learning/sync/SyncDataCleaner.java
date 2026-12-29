package com.cloud.hub.web.learning.sync;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;

/**
 * 学习云同步数据清洗与 JSON 反序列化辅助类。
 * <p>
 * 负责将客户端上报的原始载荷裁剪、去重并转为安全结构，同时统一封装 JSON 解析兜底逻辑，
 * 避免在业务服务中堆砌重复的类型转换与边界防御代码。
 *
 * @author cloud
 */
final class SyncDataCleaner {

    /** 错题本最多保留条数 */
    static final int MAX_WRONGS = 60;
    /** 练习模块键最大数量上限 */
    static final int MAX_DONE_KEYS = 300;
    /** 单用户最多保存的家长自定义题单套数 */
    static final int MAX_DECKS = 30;
    /** 单套自定义题单最多包含的词条/题目数 */
    static final int MAX_DECK_ITEMS = 80;

    /** 共用 JSON 序列化器 */
    private final ObjectMapper mapper;

    /**
     * 构造数据清洗器。
     *
     * @param mapper JSON 序列化器
     */
    SyncDataCleaner(ObjectMapper mapper) {
        this.mapper = mapper;
    }

    /**
     * 通用安全反序列化：空串或格式损坏时返回指定兜底对象，避免重复编写 try-catch。
     *
     * @param json     原始 JSON 文本
     * @param typeRef  目标泛型类型描述
     * @param fallback 失败时的兜底值
     * @param <T>      返回类型
     * @return 反序列化结果或兜底值
     */
    <T> T readJson(String json, TypeReference<T> typeRef, T fallback) {
        if (json == null || json.isEmpty()) {
            return fallback;
        }
        try {
            T parsed = mapper.readValue(json, typeRef);
            return parsed == null ? fallback : parsed;
        } catch (Exception ignored) {
            return fallback;
        }
    }

    /**
     * 清洗客户端传入的模块计数映射（过滤非法键与非正数）。
     *
     * @param raw     原始对象
     * @param maxKeys 最大键数上限
     * @return 清洗后的有序整数映射
     */
    @SuppressWarnings("unchecked")
    Map<String, Integer> cleanIntMap(Object raw, int maxKeys) {
        Map<String, Integer> out = new LinkedHashMap<>();
        if (!(raw instanceof Map)) {
            return out;
        }
        for (Map.Entry<Object, Object> entry : ((Map<Object, Object>) raw).entrySet()) {
            if (out.size() >= maxKeys) {
                break;
            }
            String key = safeText(entry.getKey(), 64);
            int val = safeNonNegInt(entry.getValue());
            if (!key.isEmpty() && val > 0) {
                out.put(key, val);
            }
        }
        return out;
    }

    /**
     * 清洗每日打卡映射（仅接受 yyyy-MM-dd 日期键）。
     *
     * @param raw 原始对象
     * @return 清洗后的每日次数映射
     */
    @SuppressWarnings("unchecked")
    Map<String, Integer> cleanDaily(Object raw) {
        Map<String, Integer> out = new LinkedHashMap<>();
        if (!(raw instanceof Map)) {
            return out;
        }
        for (Map.Entry<Object, Object> entry : ((Map<Object, Object>) raw).entrySet()) {
            String key = safeText(entry.getKey(), 16);
            int val = safeNonNegInt(entry.getValue());
            if (key.matches("\\d{4}-\\d{2}-\\d{2}") && val > 0) {
                out.put(key, val);
            }
        }
        return out;
    }

    /**
     * 清洗错题本列表并按「题干+答案」去重截断。
     *
     * @param raw 原始对象
     * @return 清洗后的错题列表
     */
    @SuppressWarnings("unchecked")
    List<Map<String, String>> cleanWrongs(Object raw) {
        List<Map<String, String>> out = new ArrayList<>();
        if (!(raw instanceof List)) {
            return out;
        }
        Set<String> seen = new HashSet<>();
        for (Object elem : (List<Object>) raw) {
            if (out.size() >= MAX_WRONGS || !(elem instanceof Map)) {
                continue;
            }
            Map<Object, Object> src = (Map<Object, Object>) elem;
            String q = safeText(src.get("q"), 180);
            String ans = safeText(src.get("ans"), 120);
            if (q.isEmpty() || !seen.add(q + "||" + ans)) {
                continue;
            }
            Map<String, String> row = new LinkedHashMap<>();
            row.put("stage", safeText(src.get("stage"), 24));
            row.put("subject", safeText(src.get("subject"), 48));
            row.put("q", q);
            row.put("ans", ans);
            out.add(row);
        }
        return out;
    }

    /**
     * 清洗家长自定义听写题单列表，防御超大载荷与非法字段。
     *
     * @param raw 原始对象
     * @return 清洗后的题单列表
     */
    @SuppressWarnings("unchecked")
    List<Map<String, Object>> cleanDecks(Object raw) {
        List<Map<String, Object>> out = new ArrayList<>();
        if (!(raw instanceof List)) {
            return out;
        }
        Set<String> seenIds = new HashSet<>();
        for (Object elem : (List<Object>) raw) {
            if (out.size() >= MAX_DECKS || !(elem instanceof Map)) {
                continue;
            }
            Map<Object, Object> src = (Map<Object, Object>) elem;
            String id = safeText(src.get("id"), 48);
            String title = safeText(src.get("title"), 48);
            List<Map<String, String>> items = cleanDeckItems(src.get("items"));
            if (id.isEmpty() || title.isEmpty() || items.isEmpty() || !seenIds.add(id)) {
                continue;
            }
            Map<String, Object> deck = new LinkedHashMap<>();
            deck.put("id", id);
            deck.put("title", title);
            deck.put("lang", "en-US".equals(safeText(src.get("lang"), 12)) ? "en-US" : "zh-CN");
            deck.put("updatedAt", Math.max(0L, safeLong(src.get("updatedAt"))));
            deck.put("items", items);
            out.add(deck);
        }
        return out;
    }

    /**
     * 清洗单套题单内的词条列表（每条含 q 正面/朗读项与 a 释义/提示）。
     *
     * @param raw 原始词条列表
     * @return 清洗后的词条列表
     */
    @SuppressWarnings("unchecked")
    private List<Map<String, String>> cleanDeckItems(Object raw) {
        List<Map<String, String>> items = new ArrayList<>();
        if (!(raw instanceof List)) {
            return items;
        }
        for (Object elem : (List<Object>) raw) {
            if (items.size() >= MAX_DECK_ITEMS || !(elem instanceof Map)) {
                continue;
            }
            Map<Object, Object> src = (Map<Object, Object>) elem;
            String q = safeText(src.get("q"), 120);
            if (q.isEmpty()) {
                continue;
            }
            Map<String, String> row = new LinkedHashMap<>();
            row.put("q", q);
            row.put("a", safeText(src.get("a"), 160));
            items.add(row);
        }
        return items;
    }

    /** 安全截取非空字符串并限制最大长度。 */
    static String safeText(Object raw, int maxLen) {
        if (raw == null) {
            return "";
        }
        String text = String.valueOf(raw).trim();
        return text.length() > maxLen ? text.substring(0, maxLen) : text;
    }

    /** 安全解析非负整数。 */
    static int safeNonNegInt(Object raw) {
        if (raw instanceof Number) {
            return Math.max(0, ((Number) raw).intValue());
        }
        if (raw == null) {
            return 0;
        }
        try {
            return Math.max(0, Integer.parseInt(String.valueOf(raw).trim()));
        } catch (NumberFormatException ignored) {
            return 0;
        }
    }

    /** 安全解析长整型时间戳。 */
    static long safeLong(Object raw) {
        if (raw instanceof Number) {
            return ((Number) raw).longValue();
        }
        if (raw == null) {
            return 0L;
        }
        try {
            return Long.parseLong(String.valueOf(raw).trim());
        } catch (NumberFormatException ignored) {
            return 0L;
        }
    }
}
