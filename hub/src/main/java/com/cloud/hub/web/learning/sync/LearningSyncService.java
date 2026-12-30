package com.cloud.hub.web.learning.sync;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.springframework.stereotype.Service;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;

/**
 * 新版 K-9 学习中心跨端同步主服务。
 * <p>
 * 仅负责主流程编排：读取云端快照、调度 {@link SyncDataCleaner} 清洗数据、
 * 调度 {@link SyncDataMerger} 执行无损合并与概况统计，并写回 SQLite 仓储。
 *
 * @author cloud
 */
@Service
public class LearningSyncService {

    /** 整数计数映射反序列化类型 */
    private static final TypeReference<LinkedHashMap<String, Integer>> INT_MAP_TYPE =
            new TypeReference<LinkedHashMap<String, Integer>>() { };
    /** 错题列表反序列化类型 */
    private static final TypeReference<List<Map<String, String>>> WRONGS_TYPE =
            new TypeReference<List<Map<String, String>>>() { };
    /** 自定义题单列表反序列化类型 */
    private static final TypeReference<List<Map<String, Object>>> DECKS_TYPE =
            new TypeReference<List<Map<String, Object>>>() { };
    /** 宝宝贴纸墙对象反序列化类型 */
    private static final TypeReference<LinkedHashMap<String, Object>> STICKERS_TYPE =
            new TypeReference<LinkedHashMap<String, Object>>() { };

    /** 学习进度 SQLite 仓储 */
    private final LearningSyncRepository repo;
    /** 共用 JSON 序列化器 */
    private final ObjectMapper mapper;
    /** 客户端载荷清洗与 JSON 解析器 */
    private final SyncDataCleaner cleaner;

    /**
     * 构造学习同步服务。
     *
     * @param repo   学习进度仓储
     * @param mapper JSON 序列化器
     */
    public LearningSyncService(LearningSyncRepository repo, ObjectMapper mapper) {
        this.repo = repo;
        this.mapper = mapper;
        this.cleaner = new SyncDataCleaner(mapper);
    }

    /**
     * 读取指定用户的云端学习进度、自定义题单与家长统计摘要。
     *
     * @param userId Hub 账号用户 ID
     * @return 包含 done、wrongs、daily、decks、updatedAt 与 summary 的视图字典
     * @throws Exception 读取失败时抛出
     */
    public Map<String, Object> getProgress(long userId) throws Exception {
        LearningSyncRepository.ProgressRecord rec = repo.find(userId);
        if (rec == null) {
            return buildView(new LinkedHashMap<>(), new ArrayList<>(), new LinkedHashMap<>(),
                    new ArrayList<>(), SyncExtrasCodec.cleanStickers(null), 0L);
        }
        return buildView(
                cleaner.readJson(rec.doneJson, INT_MAP_TYPE, new LinkedHashMap<>()),
                cleaner.readJson(rec.wrongsJson, WRONGS_TYPE, new ArrayList<>()),
                cleaner.readJson(rec.dailyJson, INT_MAP_TYPE, new LinkedHashMap<>()),
                cleaner.readJson(rec.decksJson, DECKS_TYPE, new ArrayList<>()),
                SyncExtrasCodec.cleanStickers(cleaner.readJson(rec.stickersJson, STICKERS_TYPE, new LinkedHashMap<>())),
                rec.updatedAt);
    }

    /**
     * 将客户端上报的本地快照与云端快照智能合并后落库并返回最新全量视图。
     *
     * @param userId  Hub 账号用户 ID
     * @param payload 客户端上报字典（done / wrongs / daily / decks / stickers / replace*）
     * @return 合并落库后的全量进度与家长摘要视图
     * @throws Exception 落库失败时抛出
     */
    public Map<String, Object> mergeAndSave(long userId, Map<String, Object> payload) throws Exception {
        LearningSyncRepository.ProgressRecord existing = repo.find(userId);
        Map<String, Integer> cloudDone = existing == null
                ? new LinkedHashMap<>() : cleaner.readJson(existing.doneJson, INT_MAP_TYPE, new LinkedHashMap<>());
        List<Map<String, String>> cloudWrongs = existing == null
                ? new ArrayList<>() : cleaner.readJson(existing.wrongsJson, WRONGS_TYPE, new ArrayList<>());
        Map<String, Integer> cloudDaily = existing == null
                ? new LinkedHashMap<>() : cleaner.readJson(existing.dailyJson, INT_MAP_TYPE, new LinkedHashMap<>());
        List<Map<String, Object>> cloudDecks = existing == null
                ? new ArrayList<>() : cleaner.readJson(existing.decksJson, DECKS_TYPE, new ArrayList<>());
        Map<String, Object> cloudStickers = existing == null
                ? SyncExtrasCodec.cleanStickers(null)
                : SyncExtrasCodec.cleanStickers(cleaner.readJson(existing.stickersJson, STICKERS_TYPE, new LinkedHashMap<>()));

        Map<String, Object> safePayload = payload == null ? Collections.emptyMap() : payload;
        Map<String, Integer> clientDone = cleaner.cleanIntMap(safePayload.get("done"), SyncDataCleaner.MAX_DONE_KEYS);
        Map<String, Integer> clientDaily = cleaner.cleanDaily(safePayload.get("daily"));
        List<Map<String, String>> clientWrongs = cleaner.cleanWrongs(safePayload.get("wrongs"));
        List<Map<String, Object>> clientDecks = SyncExtrasCodec.cleanDecks(safePayload.get("decks"));
        Map<String, Object> clientStickers = SyncExtrasCodec.cleanStickers(safePayload.get("stickers"));

        Map<String, Integer> mergedDone = SyncDataMerger.mergeMax(cloudDone, clientDone, SyncDataCleaner.MAX_DONE_KEYS);
        Map<String, Integer> mergedDaily = SyncDataMerger.mergeRecentDaily(cloudDaily, clientDaily);
        List<Map<String, String>> mergedWrongs = Boolean.TRUE.equals(safePayload.get("replaceWrongs"))
                ? clientWrongs : SyncDataMerger.mergeWrongs(clientWrongs, cloudWrongs);
        List<Map<String, Object>> mergedDecks = Boolean.TRUE.equals(safePayload.get("replaceDecks"))
                ? clientDecks : SyncExtrasCodec.mergeDecks(clientDecks, cloudDecks);
        Map<String, Object> mergedStickers = SyncExtrasCodec.mergeStickers(
                clientStickers, cloudStickers, Boolean.TRUE.equals(safePayload.get("replaceStickers")));

        long now = System.currentTimeMillis();
        repo.upsert(new LearningSyncRepository.ProgressRecord(
                userId,
                mapper.writeValueAsString(mergedDone),
                mapper.writeValueAsString(mergedWrongs),
                mapper.writeValueAsString(mergedDaily),
                mapper.writeValueAsString(mergedDecks),
                mapper.writeValueAsString(mergedStickers),
                now));
        return buildView(mergedDone, mergedWrongs, mergedDaily, mergedDecks, mergedStickers, now);
    }

    /**
     * 组装前端与大厅共用的响应视图结构。
     */
    private Map<String, Object> buildView(Map<String, Integer> done, List<Map<String, String>> wrongs,
                                          Map<String, Integer> daily, List<Map<String, Object>> decks,
                                          Map<String, Object> stickers, long updatedAt) {
        Map<String, Object> view = new LinkedHashMap<>();
        view.put("done", done);
        view.put("wrongs", wrongs);
        view.put("daily", daily);
        view.put("decks", decks);
        view.put("stickers", stickers);
        view.put("updatedAt", updatedAt);
        view.put("summary", SyncDataMerger.buildSummary(done, wrongs, daily, decks, stickers));
        return view;
    }
}
