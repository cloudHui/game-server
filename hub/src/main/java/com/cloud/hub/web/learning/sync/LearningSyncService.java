package com.cloud.hub.web.learning.sync;

import java.time.LocalDate;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import org.springframework.stereotype.Service;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;

/**
 * 新版 K-9 学习中心跨端同步与家长概况统计服务。
 * <p>
 * 负责将移动端/电脑端的本地练习次数、每日打卡与错题本做无损智能合并，
 * 并实时产出今日练习、近 7 天活跃天数、总练习次数与待巩固错题数等家长视图摘要。
 *
 * @author cloud
 */
@Service
public class LearningSyncService {

    /** 统计日期使用的默认时区 */
    private static final ZoneId DEFAULT_ZONE = ZoneId.of("Asia/Shanghai");
    /** 日期键格式（yyyy-MM-dd） */
    private static final DateTimeFormatter DATE_FMT = DateTimeFormatter.ofPattern("yyyy-MM-dd");
    /** 错题本最多保留条数（与前端一致） */
    private static final int MAX_WRONGS = 60;
    /** 练习模块键最大数量上限，防止异常膨胀 */
    private static final int MAX_DONE_KEYS = 300;
    /** 每日统计保留最近天数上限 */
    private static final int MAX_DAILY_DAYS = 90;

    /** 学习进度仓储 */
    private final LearningSyncRepository repo;
    /** 共用 JSON 序列化器 */
    private final ObjectMapper mapper;

    /**
     * 构造学习同步服务。
     *
     * @param repo   学习进度仓储
     * @param mapper JSON 序列化器
     */
    public LearningSyncService(LearningSyncRepository repo, ObjectMapper mapper) {
        this.repo = repo;
        this.mapper = mapper;
    }

    /**
     * 读取指定用户的云端学习进度与家长统计摘要。
     *
     * @param userId Hub 账号用户 ID
     * @return 包含 done、wrongs、daily、updatedAt 与 summary 的视图字典
     * @throws Exception 读取或反序列化失败时抛出
     */
    public Map<String, Object> getProgress(long userId) throws Exception {
        LearningSyncRepository.ProgressRecord rec = repo.find(userId);
        if (rec == null) {
            return buildView(new LinkedHashMap<>(), new ArrayList<>(), new LinkedHashMap<>(), 0L);
        }
        return buildView(parseIntMap(rec.doneJson), parseWrongs(rec.wrongsJson), parseIntMap(rec.dailyJson), rec.updatedAt);
    }

    /**
     * 将客户端上报的本地快照与云端快照智能合并后落库并返回最新全量视图。
     *
     * @param userId  Hub 账号用户 ID
     * @param payload 客户端上报字典（done / wrongs / daily / replaceWrongs）
     * @return 合并落库后的全量进度与家长摘要视图
     * @throws Exception 落库失败时抛出
     */
    public Map<String, Object> mergeAndSave(long userId, Map<String, Object> payload) throws Exception {
        LearningSyncRepository.ProgressRecord existing = repo.find(userId);
        Map<String, Integer> cloudDone = existing == null ? new LinkedHashMap<>() : parseIntMap(existing.doneJson);
        List<Map<String, String>> cloudWrongs = existing == null ? new ArrayList<>() : parseWrongs(existing.wrongsJson);
        Map<String, Integer> cloudDaily = existing == null ? new LinkedHashMap<>() : parseIntMap(existing.dailyJson);

        Map<String, Object> safePayload = payload == null ? Collections.emptyMap() : payload;
        Map<String, Integer> clientDone = sanitizeIntMap(safePayload.get("done"), MAX_DONE_KEYS);
        Map<String, Integer> clientDaily = sanitizeDailyMap(safePayload.get("daily"));
        List<Map<String, String>> clientWrongs = sanitizeWrongs(safePayload.get("wrongs"));
        boolean replaceWrongs = Boolean.TRUE.equals(safePayload.get("replaceWrongs"));

        // 练习次数与每日打卡均按同键取较大值，保证离线多端练习互不覆盖
        Map<String, Integer> mergedDone = mergeMaxMap(cloudDone, clientDone, MAX_DONE_KEYS);
        Map<String, Integer> mergedDaily = pruneRecentDaily(mergeMaxMap(cloudDaily, clientDaily, MAX_DAILY_DAYS * 2));
        // 用户明确在界面点击「已掌握」移除错题时采用客户端最新错题集，否则执行双端去重并集
        List<Map<String, String>> mergedWrongs = replaceWrongs
                ? clientWrongs
                : mergeWrongs(clientWrongs, cloudWrongs);

        long now = System.currentTimeMillis();
        repo.upsert(new LearningSyncRepository.ProgressRecord(
                userId,
                mapper.writeValueAsString(mergedDone),
                mapper.writeValueAsString(mergedWrongs),
                mapper.writeValueAsString(mergedDaily),
                now));
        return buildView(mergedDone, mergedWrongs, mergedDaily, now);
    }

    /**
     * 构造前端与大厅共用的返回视图及近 7 天家长概况。
     */
    private Map<String, Object> buildView(Map<String, Integer> done, List<Map<String, String>> wrongs,
                                          Map<String, Integer> daily, long updatedAt) {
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

        Map<String, Object> view = new LinkedHashMap<>();
        view.put("done", done);
        view.put("wrongs", wrongs);
        view.put("daily", daily);
        view.put("updatedAt", updatedAt);
        view.put("summary", summary);
        return view;
    }

    /**
     * 合并两个计数 Map（同键取较大值并限制最大键数）。
     */
    private Map<String, Integer> mergeMaxMap(Map<String, Integer> base, Map<String, Integer> incoming, int maxKeys) {
        Map<String, Integer> merged = new LinkedHashMap<>(base);
        for (Map.Entry<String, Integer> entry : incoming.entrySet()) {
            if (!merged.containsKey(entry.getKey()) && merged.size() >= maxKeys) {
                break;
            }
            int oldVal = merged.getOrDefault(entry.getKey(), 0);
            merged.put(entry.getKey(), Math.max(oldVal, entry.getValue()));
        }
        return merged;
    }

    /**
     * 仅保留最近 90 天内的每日打卡记录，避免 JSON 无限增长。
     */
    private Map<String, Integer> pruneRecentDaily(Map<String, Integer> daily) {
        String minDate = LocalDate.now(DEFAULT_ZONE).minusDays(MAX_DAILY_DAYS).format(DATE_FMT);
        Map<String, Integer> kept = new LinkedHashMap<>();
        for (Map.Entry<String, Integer> entry : daily.entrySet()) {
            if (entry.getKey().compareTo(minDate) >= 0 && entry.getValue() > 0) {
                kept.put(entry.getKey(), entry.getValue());
            }
        }
        return kept;
    }

    /**
     * 将客户端与云端错题列表按「题干+答案」去重并集，最多保留 60 条（客户端新错题排前）。
     */
    private List<Map<String, String>> mergeWrongs(List<Map<String, String>> first, List<Map<String, String>> second) {
        List<Map<String, String>> out = new ArrayList<>();
        Set<String> seen = new HashSet<>();
        appendUniqueWrongs(first, seen, out);
        appendUniqueWrongs(second, seen, out);
        return out;
    }

    /**
     * 将去重后的错题条目依次追加至结果列表。
     */
    private void appendUniqueWrongs(List<Map<String, String>> source, Set<String> seen, List<Map<String, String>> out) {
        for (Map<String, String> item : source) {
            if (out.size() >= MAX_WRONGS) {
                return;
            }
            String sig = item.getOrDefault("q", "") + "||" + item.getOrDefault("ans", "");
            if (seen.add(sig)) {
                out.add(item);
            }
        }
    }

    /**
     * 清洗客户端传入的普通计数 Map，过滤非法键名与负数。
     */
    @SuppressWarnings("unchecked")
    private Map<String, Integer> sanitizeIntMap(Object raw, int maxKeys) {
        Map<String, Integer> out = new LinkedHashMap<>();
        if (!(raw instanceof Map)) {
            return out;
        }
        for (Map.Entry<Object, Object> entry : ((Map<Object, Object>) raw).entrySet()) {
            if (out.size() >= maxKeys) {
                break;
            }
            String key = safeText(entry.getKey(), 64);
            int val = safeNonNegativeInt(entry.getValue());
            if (!key.isEmpty() && val > 0) {
                out.put(key, val);
            }
        }
        return out;
    }

    /**
     * 清洗客户端传入的每日打卡 Map（仅接受 yyyy-MM-dd 日期键）。
     */
    @SuppressWarnings("unchecked")
    private Map<String, Integer> sanitizeDailyMap(Object raw) {
        Map<String, Integer> out = new LinkedHashMap<>();
        if (!(raw instanceof Map)) {
            return out;
        }
        for (Map.Entry<Object, Object> entry : ((Map<Object, Object>) raw).entrySet()) {
            String key = safeText(entry.getKey(), 16);
            int val = safeNonNegativeInt(entry.getValue());
            if (key.matches("\\d{4}-\\d{2}-\\d{2}") && val > 0) {
                out.put(key, val);
            }
        }
        return out;
    }

    /**
     * 清洗客户端传入的错题列表并限制单字段长度。
     */
    @SuppressWarnings("unchecked")
    private List<Map<String, String>> sanitizeWrongs(Object raw) {
        List<Map<String, String>> out = new ArrayList<>();
        if (!(raw instanceof List)) {
            return out;
        }
        Set<String> seen = new HashSet<>();
        for (Object elem : (List<Object>) raw) {
            if (out.size() >= MAX_WRONGS) {
                break;
            }
            if (!(elem instanceof Map)) {
                continue;
            }
            Map<Object, Object> src = (Map<Object, Object>) elem;
            String q = safeText(src.get("q"), 180);
            String ans = safeText(src.get("ans"), 120);
            if (q.isEmpty() || !seen.add(q + "||" + ans)) {
                continue;
            }
            Map<String, String> clean = new LinkedHashMap<>();
            clean.put("stage", safeText(src.get("stage"), 24));
            clean.put("subject", safeText(src.get("subject"), 48));
            clean.put("q", q);
            clean.put("ans", ans);
            out.add(clean);
        }
        return out;
    }

    /**
     * 反序列化存储的计数 JSON，异常时返回空 Map 兜底。
     */
    private Map<String, Integer> parseIntMap(String json) {
        if (json == null || json.isEmpty()) {
            return new LinkedHashMap<>();
        }
        try {
            return mapper.readValue(json, new TypeReference<LinkedHashMap<String, Integer>>() { });
        } catch (Exception ignored) {
            return new LinkedHashMap<>();
        }
    }

    /**
     * 反序列化存储的错题本 JSON，异常时返回空列表兜底。
     */
    private List<Map<String, String>> parseWrongs(String json) {
        if (json == null || json.isEmpty()) {
            return new ArrayList<>();
        }
        try {
            return mapper.readValue(json, new TypeReference<List<Map<String, String>>>() { });
        } catch (Exception ignored) {
            return new ArrayList<>();
        }
    }

    /**
     * 安全截取非空字符串并限制最大长度。
     */
    private String safeText(Object raw, int maxLen) {
        if (raw == null) {
            return "";
        }
        String text = String.valueOf(raw).trim();
        return text.length() > maxLen ? text.substring(0, maxLen) : text;
    }

    /**
     * 安全解析非负整数（异常值返回 0）。
     */
    private int safeNonNegativeInt(Object raw) {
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
}
