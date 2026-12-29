package com.cloud.hub.web.learning.sync;

import java.time.LocalDate;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 学习云同步跨端合并与家长概况统计策略类。
 * <p>
 * 负责练习次数取大值、最近 90 天打卡裁剪、错题并集去重、家长题单按时间戳合并，
 * 以及实时汇总今日/近 7 天学习概况供首页与大厅复用。
 *
 * @author cloud
 */
final class SyncDataMerger {

    /** 统计日期使用的默认时区 */
    private static final ZoneId DEFAULT_ZONE = ZoneId.of("Asia/Shanghai");
    /** 日期键格式（yyyy-MM-dd） */
    private static final DateTimeFormatter DATE_FMT = DateTimeFormatter.ofPattern("yyyy-MM-dd");
    /** 每日统计保留最近天数上限 */
    private static final int MAX_DAILY_DAYS = 90;

    private SyncDataMerger() {
    }

    /**
     * 合并两个计数映射（同键取较大值并限制总键数）。
     *
     * @param base     云端原有计数
     * @param incoming 客户端新上报计数
     * @param maxKeys  最大键数上限
     * @return 合并后的计数映射
     */
    static Map<String, Integer> mergeMax(Map<String, Integer> base, Map<String, Integer> incoming, int maxKeys) {
        Map<String, Integer> merged = new LinkedHashMap<>(base);
        for (Map.Entry<String, Integer> entry : incoming.entrySet()) {
            if (!merged.containsKey(entry.getKey()) && merged.size() >= maxKeys) {
                break;
            }
            merged.put(entry.getKey(), Math.max(merged.getOrDefault(entry.getKey(), 0), entry.getValue()));
        }
        return merged;
    }

    /**
     * 合并双端每日打卡记录并仅保留最近 90 天数据。
     *
     * @param cloudDaily  云端每日打卡
     * @param clientDaily 客户端每日打卡
     * @return 裁剪合并后的每日打卡映射
     */
    static Map<String, Integer> mergeRecentDaily(Map<String, Integer> cloudDaily, Map<String, Integer> clientDaily) {
        Map<String, Integer> combined = mergeMax(cloudDaily, clientDaily, MAX_DAILY_DAYS * 2);
        String minDate = LocalDate.now(DEFAULT_ZONE).minusDays(MAX_DAILY_DAYS).format(DATE_FMT);
        Map<String, Integer> kept = new LinkedHashMap<>();
        for (Map.Entry<String, Integer> entry : combined.entrySet()) {
            if (entry.getKey().compareTo(minDate) >= 0 && entry.getValue() > 0) {
                kept.put(entry.getKey(), entry.getValue());
            }
        }
        return kept;
    }

    /**
     * 按「题干+答案」合并双端错题本，最新上报项优先保留，最多 60 条。
     *
     * @param first  优先保留列表（客户端）
     * @param second 次优先列表（云端）
     * @return 去重并集后的错题列表
     */
    static List<Map<String, String>> mergeWrongs(List<Map<String, String>> first, List<Map<String, String>> second) {
        List<Map<String, String>> out = new ArrayList<>();
        Set<String> seen = new HashSet<>();
        appendUniqueWrongs(first, seen, out);
        appendUniqueWrongs(second, seen, out);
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
                if (old == null && byId.size() >= SyncDataCleaner.MAX_DECKS) {
                    continue;
                }
                byId.put(id, deck);
            }
        }
        return new ArrayList<>(byId.values());
    }

    /**
     * 计算今日练习、近 7 天活跃天数、总练习次数、错题数与自定义题单数摘要。
     *
     * @param done   各模块累计完成次数
     * @param wrongs 待复习错题列表
     * @param daily  每日打卡次数
     * @param decks  家长自定义题单列表
     * @return 家长概况摘要字典
     */
    static Map<String, Object> buildSummary(Map<String, Integer> done, List<Map<String, String>> wrongs,
                                            Map<String, Integer> daily, List<Map<String, Object>> decks) {
        int totalDone = 0;
        for (Integer count : done.values()) {
            totalDone += Math.max(0, count == null ? 0 : count);
        }
        LocalDate today = LocalDate.now(DEFAULT_ZONE);
        int todayCount = Math.max(0, daily.getOrDefault(today.format(DATE_FMT), 0));
        int weekCount = 0;
        int activeDays7d = 0;
        for (int i = 0; i < 7; i++) {
            int dayVal = Math.max(0, daily.getOrDefault(today.minusDays(i).format(DATE_FMT), 0));
            weekCount += dayVal;
            if (dayVal > 0) {
                activeDays7d++;
            }
        }

        Map<String, Object> summary = new LinkedHashMap<>();
        summary.put("totalDone", totalDone);
        summary.put("todayCount", todayCount);
        summary.put("weekCount", weekCount);
        summary.put("activeDays7d", activeDays7d);
        summary.put("wrongCount", wrongs.size());
        summary.put("deckCount", decks.size());
        return summary;
    }

    /**
     * 将去重后的错题条目依次追加至结果列表。
     */
    private static void appendUniqueWrongs(List<Map<String, String>> source,
                                           Set<String> seen, List<Map<String, String>> out) {
        for (Map<String, String> item : source) {
            if (out.size() >= SyncDataCleaner.MAX_WRONGS) {
                return;
            }
            String sig = item.getOrDefault("q", "") + "||" + item.getOrDefault("ans", "");
            if (seen.add(sig)) {
                out.add(item);
            }
        }
    }
}
