package com.cloud.hub.web.learning.sync;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 学习云同步扩展数据（家长自定义听写题单与宝宝星星贴纸墙）清洗与合并器。
 * <p>
 * 将 {@code decks} 与 {@code stickers} 的边界清洗、双端合并逻辑从主清洗器/合并器中拆出，
 * 保持核心类与扩展类各自职责单一、方法短小易维护。
 *
 * @author cloud
 */
final class SyncExtrasCodec {

    /** 单用户最多保存的家长自定义题单套数 */
    static final int MAX_DECKS = 30;
    /** 单套自定义题单最多包含的词条/题目数 */
    static final int MAX_DECK_ITEMS = 80;
    /** 贴纸墙最多收藏与摆放贴纸枚数上限 */
    static final int MAX_STICKERS = 48;

    private SyncExtrasCodec() {
    }

    /**
     * 清洗家长自定义听写题单列表，防御超大载荷与非法字段。
     *
     * @param raw 原始题单对象
     * @return 清洗后的题单列表
     */
    @SuppressWarnings("unchecked")
    static List<Map<String, Object>> cleanDecks(Object raw) {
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
            String id = SyncDataCleaner.safeText(src.get("id"), 48);
            String title = SyncDataCleaner.safeText(src.get("title"), 48);
            List<Map<String, String>> items = cleanDeckItems(src.get("items"));
            if (id.isEmpty() || title.isEmpty() || items.isEmpty() || !seenIds.add(id)) {
                continue;
            }
            Map<String, Object> deck = new LinkedHashMap<>();
            deck.put("id", id);
            deck.put("title", title);
            deck.put("lang", "en-US".equals(SyncDataCleaner.safeText(src.get("lang"), 12)) ? "en-US" : "zh-CN");
            deck.put("updatedAt", Math.max(0L, SyncDataCleaner.safeLong(src.get("updatedAt"))));
            deck.put("items", items);
            out.add(deck);
        }
        return out;
    }

    /**
     * 按题单 ID 合并双端家长自定义题单，同 ID 保留较新 updatedAt 版本。
     *
     * @param clientDecks 客户端题单列表
     * @param cloudDecks  云端题单列表
     * @return 合并后的题单列表
     */
    static List<Map<String, Object>> mergeDecks(List<Map<String, Object>> clientDecks,
                                                List<Map<String, Object>> cloudDecks) {
        Map<String, Map<String, Object>> byId = new LinkedHashMap<>();
        for (Map<String, Object> deck : cloudDecks) {
            byId.put(String.valueOf(deck.get("id")), deck);
        }
        for (Map<String, Object> deck : clientDecks) {
            String id = String.valueOf(deck.get("id"));
            Map<String, Object> old = byId.get(id);
            long newTs = SyncDataCleaner.safeLong(deck.get("updatedAt"));
            long oldTs = old == null ? -1L : SyncDataCleaner.safeLong(old.get("updatedAt"));
            if (old == null || newTs >= oldTs) {
                if (old == null && byId.size() >= MAX_DECKS) {
                    continue;
                }
                byId.put(id, deck);
            }
        }
        return new ArrayList<>(byId.values());
    }

    /**
     * 清洗宝宝星星贴纸墙数据（含场景、已解锁贴纸 ID 与墙面摆放坐标）。
     *
     * @param raw 原始贴纸墙对象
     * @return 清洗后的贴纸墙字典
     */
    @SuppressWarnings("unchecked")
    static Map<String, Object> cleanStickers(Object raw) {
        String scene = "castle";
        List<String> owned = new ArrayList<>();
        List<Map<String, Object>> placed = new ArrayList<>();
        if (raw instanceof Map) {
            Map<Object, Object> src = (Map<Object, Object>) raw;
            String rawScene = SyncDataCleaner.safeText(src.get("scene"), 16);
            if ("garden".equals(rawScene) || "ocean".equals(rawScene)) {
                scene = rawScene;
            }
            collectOwnedStickers(src.get("owned"), owned);
            collectPlacedStickers(src.get("placed"), placed);
        }
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("scene", scene);
        out.put("owned", owned);
        out.put("placed", placed);
        return out;
    }

    /**
     * 合并双端宝宝星星贴纸墙：已获得贴纸取无损并集，墙面场景与摆放防止新设备空白默认值误覆盖云端。
     *
     * @param clientStickers 客户端贴纸墙
     * @param cloudStickers  云端贴纸墙
     * @param preferClient   是否以客户端墙面摆放为准（抽贴纸/贴墙/切场景时置 true）
     * @return 合并后的贴纸墙字典
     */
    @SuppressWarnings("unchecked")
    static Map<String, Object> mergeStickers(Map<String, Object> clientStickers,
                                             Map<String, Object> cloudStickers, boolean preferClient) {
        List<String> mergedOwned = new ArrayList<>();
        Set<String> seen = new HashSet<>();
        for (Map<String, Object> src : new Map[]{clientStickers, cloudStickers}) {
            if (src != null && src.get("owned") instanceof List) {
                for (Object idObj : (List<Object>) src.get("owned")) {
                    String id = String.valueOf(idObj);
                    if (seen.add(id) && mergedOwned.size() < MAX_STICKERS) {
                        mergedOwned.add(id);
                    }
                }
            }
        }
        List<?> clientPlaced = listField(clientStickers, "placed");
        List<?> cloudPlaced = listField(cloudStickers, "placed");
        Object cloudScene = cloudStickers != null ? cloudStickers.get("scene") : "castle";
        boolean cloudHasLayout = !cloudPlaced.isEmpty() || (cloudScene != null && !"castle".equals(cloudScene));
        boolean useClient = preferClient || !clientPlaced.isEmpty() || !cloudHasLayout;

        Map<String, Object> merged = new LinkedHashMap<>();
        Object chosenScene = useClient
                ? (clientStickers != null ? clientStickers.get("scene") : "castle")
                : cloudScene;
        merged.put("scene", chosenScene == null ? "castle" : chosenScene);
        merged.put("owned", mergedOwned);
        merged.put("placed", useClient ? clientPlaced : cloudPlaced);
        return merged;
    }

    /** 清洗单套题单内的词条列表（每条含 q 正面与 a 释义/提示）。 */
    @SuppressWarnings("unchecked")
    private static List<Map<String, String>> cleanDeckItems(Object raw) {
        List<Map<String, String>> items = new ArrayList<>();
        if (!(raw instanceof List)) {
            return items;
        }
        for (Object elem : (List<Object>) raw) {
            if (items.size() >= MAX_DECK_ITEMS || !(elem instanceof Map)) {
                continue;
            }
            Map<Object, Object> src = (Map<Object, Object>) elem;
            String q = SyncDataCleaner.safeText(src.get("q"), 120);
            if (q.isEmpty()) {
                continue;
            }
            Map<String, String> row = new LinkedHashMap<>();
            row.put("q", q);
            row.put("a", SyncDataCleaner.safeText(src.get("a"), 160));
            items.add(row);
        }
        return items;
    }

    /** 收集去重后的已解锁贴纸 ID 列表。 */
    @SuppressWarnings("unchecked")
    private static void collectOwnedStickers(Object rawOwned, List<String> out) {
        if (!(rawOwned instanceof List)) {
            return;
        }
        Set<String> seen = new HashSet<>();
        for (Object idObj : (List<Object>) rawOwned) {
            String id = SyncDataCleaner.safeText(idObj, 24);
            if (!id.isEmpty() && seen.add(id) && out.size() < MAX_STICKERS) {
                out.add(id);
            }
        }
    }

    /** 收集并裁剪墙面摆放坐标（x: 4..96, y: 6..94）。 */
    @SuppressWarnings("unchecked")
    private static void collectPlacedStickers(Object rawPlaced, List<Map<String, Object>> out) {
        if (!(rawPlaced instanceof List)) {
            return;
        }
        for (Object elem : (List<Object>) rawPlaced) {
            if (out.size() >= MAX_STICKERS || !(elem instanceof Map)) {
                continue;
            }
            Map<Object, Object> p = (Map<Object, Object>) elem;
            String id = SyncDataCleaner.safeText(p.get("id"), 24);
            if (id.isEmpty()) {
                continue;
            }
            Map<String, Object> item = new LinkedHashMap<>();
            item.put("id", id);
            item.put("x", Math.max(4, Math.min(96, SyncDataCleaner.safeNonNegInt(p.get("x")))));
            item.put("y", Math.max(6, Math.min(94, SyncDataCleaner.safeNonNegInt(p.get("y")))));
            out.add(item);
        }
    }

    /** 安全读取字典中的列表字段。 */
    private static List<?> listField(Map<String, Object> map, String key) {
        return (map != null && map.get(key) instanceof List) ? (List<?>) map.get(key) : new ArrayList<>();
    }
}
