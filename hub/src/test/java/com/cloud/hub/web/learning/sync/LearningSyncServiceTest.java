package com.cloud.hub.web.learning.sync;

import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.Statement;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.Arrays;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.junit.After;
import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

import com.cloud.hub.storage.DataPathResolver;
import com.fasterxml.jackson.databind.ObjectMapper;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

/**
 * 新版 K-9 学习中心云同步服务与仓储单元测试。
 * <p>
 * 覆盖双端进度智能合并、错题已掌握删除、家长自定义听写题单同步/替换，
 * 以及历史旧表缺少 {@code decks_json} 列时的自动无损迁移。
 *
 * @author cloud
 */
public class LearningSyncServiceTest {

    /** 测试临时根目录规则 */
    @Rule
    public TemporaryFolder tempFolder = new TemporaryFolder();

    /** 统计日期格式 */
    private static final DateTimeFormatter DATE_FMT = DateTimeFormatter.ofPattern("yyyy-MM-dd");
    /** 默认上海时区 */
    private static final ZoneId ZONE = ZoneId.of("Asia/Shanghai");

    /** 被测仓储 */
    private LearningSyncRepository repo;
    /** 被测服务 */
    private LearningSyncService service;

    @Before
    public void setUp() throws Exception {
        DataPathResolver resolver = new DataPathResolver(tempFolder.getRoot().getAbsolutePath());
        repo = new LearningSyncRepository(resolver);
        repo.init();
        service = new LearningSyncService(repo, new ObjectMapper());
    }

    @After
    public void tearDown() {
        if (repo != null) {
            repo.close();
        }
    }

    /**
     * 验证两台设备先后上报练习记录、每日打卡与错题本时，云端按较大值与去重并集无损合并。
     */
    @Test
    @SuppressWarnings("unchecked")
    public void testSmartMergeAcrossDevices() throws Exception {
        String today = LocalDate.now(ZONE).format(DATE_FMT);
        String yesterday = LocalDate.now(ZONE).minusDays(1).format(DATE_FMT);

        Map<String, Object> phone = new LinkedHashMap<>();
        phone.put("done", mapOf("kids:story-rhyme", 3, "primary:math", 2));
        phone.put("daily", mapOf(today, 5));
        phone.put("wrongs", Collections.singletonList(wrongItem("primary", "math", "3+4=?", "7")));

        service.mergeAndSave(1001L, phone);

        Map<String, Object> pc = new LinkedHashMap<>();
        pc.put("done", mapOf("kids:story-rhyme", 1, "primary:math", 6, "junior:stem", 4));
        pc.put("daily", mapOf(today, 2, yesterday, 3));
        pc.put("wrongs", Arrays.asList(
                wrongItem("primary", "math", "3+4=?", "7"),
                wrongItem("junior", "stem", "水的化学式？", "H2O")));

        Map<String, Object> merged = service.mergeAndSave(1001L, pc);
        Map<String, Integer> done = (Map<String, Integer>) merged.get("done");
        List<Map<String, String>> wrongs = (List<Map<String, String>>) merged.get("wrongs");
        Map<String, Object> summary = (Map<String, Object>) merged.get("summary");

        assertEquals(Integer.valueOf(3), done.get("kids:story-rhyme"));
        assertEquals(Integer.valueOf(6), done.get("primary:math"));
        assertEquals(Integer.valueOf(4), done.get("junior:stem"));
        assertEquals(2, wrongs.size());
        assertEquals(13, summary.get("totalDone"));
        assertEquals(5, summary.get("todayCount"));
        assertEquals(8, summary.get("weekCount"));
        assertEquals(2, summary.get("activeDays7d"));
        assertEquals(2, summary.get("wrongCount"));
        assertEquals(0, summary.get("deckCount"));
    }

    /**
     * 验证前端标记错题已掌握并传入 replaceWrongs=true 时，云端不会被旧错题复活覆盖。
     */
    @Test
    @SuppressWarnings("unchecked")
    public void testReplaceWrongsOnMasteredDelete() throws Exception {
        Map<String, Object> init = new LinkedHashMap<>();
        init.put("wrongs", Arrays.asList(
                wrongItem("primary", "cn", "哪句拟人？", "春风抚摸脸颊"),
                wrongItem("primary", "en", "apple 复数？", "apples")));
        service.mergeAndSave(1002L, init);

        Map<String, Object> afterDelete = new LinkedHashMap<>();
        afterDelete.put("wrongs", Collections.singletonList(wrongItem("primary", "en", "apple 复数？", "apples")));
        afterDelete.put("replaceWrongs", true);

        Map<String, Object> result = service.mergeAndSave(1002L, afterDelete);
        List<Map<String, String>> wrongs = (List<Map<String, String>>) result.get("wrongs");
        assertEquals(1, wrongs.size());
        assertEquals("apple 复数？", wrongs.get(0).get("q"));
    }

    /**
     * 验证家长自定义听写题单的双端时间戳合并、空项清洗、摘要计数与删除覆盖同步。
     */
    @Test
    @SuppressWarnings("unchecked")
    public void testCustomDecksSyncAndReplace() throws Exception {
        Map<String, Object> deckA = deck("d_cn_1", "一年级生字", "zh-CN", 1000L,
                Arrays.asList(item("春天", "万物复苏的季节"), item("阳光", "太阳照出的光芒")));
        Map<String, Object> deckB = deck("d_en_1", "Unit1 单词", "en-US", 1000L,
                Collections.singletonList(item("apple", "苹果")));

        Map<String, Object> first = new LinkedHashMap<>();
        first.put("decks", Arrays.asList(deckA, deckB));
        service.mergeAndSave(1003L, first);

        // 另一台设备更新了 d_cn_1（updatedAt 更新）并新增了 d_cn_2，同时尝试传入一个非法空词条
        Map<String, Object> deckANewer = deck("d_cn_1", "一年级生字(已修订)", "zh-CN", 2000L,
                Arrays.asList(item("春天", "季节"), item("", "应被过滤")));
        Map<String, Object> deckC = deck("d_cn_2", "易错多音字", "zh-CN", 1500L,
                Collections.singletonList(item("银行", "háng")));

        Map<String, Object> second = new LinkedHashMap<>();
        second.put("decks", Arrays.asList(deckANewer, deckC));
        Map<String, Object> merged = service.mergeAndSave(1003L, second);

        List<Map<String, Object>> decks = (List<Map<String, Object>>) merged.get("decks");
        Map<String, Object> summary = (Map<String, Object>) merged.get("summary");
        assertEquals(3, decks.size());
        assertEquals(3, summary.get("deckCount"));

        Map<String, Object> foundA = decks.stream()
                .filter(d -> "d_cn_1".equals(d.get("id")))
                .findFirst()
                .orElse(null);
        assertNotNull(foundA);
        assertEquals("一年级生字(已修订)", foundA.get("title"));
        assertEquals(1, ((List<?>) foundA.get("items")).size());

        // 删除后开启 replaceDecks=true，确保已删除题单不再残留
        Map<String, Object> replace = new LinkedHashMap<>();
        replace.put("decks", Collections.singletonList(deckC));
        replace.put("replaceDecks", true);
        Map<String, Object> replaced = service.mergeAndSave(1003L, replace);
        List<Map<String, Object>> left = (List<Map<String, Object>>) replaced.get("decks");
        assertEquals(1, left.size());
        assertEquals("d_cn_2", left.get(0).get("id"));
        assertEquals(1, ((Map<String, Object>) replaced.get("summary")).get("deckCount"));
    }

    /**
     * 验证历史库仅含 5 列（无 decks_json）时，仓库初始化会自动补列且旧数据完整保留。
     */
    @Test
    @SuppressWarnings("unchecked")
    public void testLegacySchemaAutoMigratesDecksColumn() throws Exception {
        Path legacyRoot = tempFolder.newFolder("legacy-learning-db").toPath();
        Path dbFile = legacyRoot.resolve("data/learning/progress_v2.sqlite");
        Files.createDirectories(dbFile.getParent());

        try (Connection conn = DriverManager.getConnection("jdbc:sqlite:" + dbFile.toAbsolutePath());
             Statement stmt = conn.createStatement()) {
            stmt.execute("CREATE TABLE learning_progress_v2 ("
                    + "user_id INTEGER PRIMARY KEY, "
                    + "done_json TEXT NOT NULL, "
                    + "wrongs_json TEXT NOT NULL, "
                    + "daily_json TEXT NOT NULL, "
                    + "updated_at INTEGER NOT NULL)");
            stmt.execute("INSERT INTO learning_progress_v2 VALUES (2001, '{\"kids:abc\":2}', '[]', '{}', 12345)");
        }

        LearningSyncRepository legacyRepo = new LearningSyncRepository(new DataPathResolver(legacyRoot.toString()));
        try {
            legacyRepo.init();
            LearningSyncService legacySvc = new LearningSyncService(legacyRepo, new ObjectMapper());
            Map<String, Object> loaded = legacySvc.getProgress(2001L);
            Map<String, Integer> done = (Map<String, Integer>) loaded.get("done");
            List<?> decks = (List<?>) loaded.get("decks");
            Map<String, Object> stickers = (Map<String, Object>) loaded.get("stickers");
            assertEquals(Integer.valueOf(2), done.get("kids:abc"));
            assertTrue(decks.isEmpty());
            assertEquals("castle", stickers.get("scene"));
        } finally {
            legacyRepo.close();
        }
    }

    /**
     * 验证宝宝星星贴纸墙双端收藏并集、摆放覆盖与摘要统计。
     */
    @Test
    @SuppressWarnings("unchecked")
    public void testStickerWallSync() throws Exception {
        Map<String, Object> p1 = new LinkedHashMap<>();
        Map<String, Object> s1 = new LinkedHashMap<>();
        s1.put("scene", "garden");
        s1.put("owned", Arrays.asList("unicorn", "crown"));
        Map<String, Object> pos = new LinkedHashMap<>();
        pos.put("id", "unicorn");
        pos.put("x", 35);
        pos.put("y", 42);
        s1.put("placed", Collections.singletonList(pos));
        p1.put("stickers", s1);
        service.mergeAndSave(1004L, p1);

        Map<String, Object> p2 = new LinkedHashMap<>();
        Map<String, Object> s2 = new LinkedHashMap<>();
        s2.put("scene", "ocean");
        s2.put("owned", Collections.singletonList("rainbow"));
        s2.put("placed", Collections.emptyList());
        p2.put("stickers", s2);
        p2.put("replaceStickers", true);
        Map<String, Object> res = service.mergeAndSave(1004L, p2);

        Map<String, Object> merged = (Map<String, Object>) res.get("stickers");
        List<String> owned = (List<String>) merged.get("owned");
        assertEquals(3, owned.size());
        assertEquals("ocean", merged.get("scene"));
        assertEquals(3, ((Map<String, Object>) res.get("summary")).get("stickerCount"));

        // 模拟全新设备（默认 castle 且未贴纸）首次拉取同步：不得覆盖云端已保存的 ocean 场景
        Map<String, Object> freshDevice = new LinkedHashMap<>();
        Map<String, Object> sFresh = new LinkedHashMap<>();
        sFresh.put("scene", "castle");
        sFresh.put("owned", Collections.emptyList());
        sFresh.put("placed", Collections.emptyList());
        freshDevice.put("stickers", sFresh);
        Map<String, Object> restored = service.mergeAndSave(1004L, freshDevice);
        assertEquals("ocean", ((Map<String, Object>) restored.get("stickers")).get("scene"));
    }

    /** 构造整数映射辅助方法。 */
    private Map<String, Integer> mapOf(Object... kv) {
        Map<String, Integer> map = new LinkedHashMap<>();
        for (int i = 0; i < kv.length; i += 2) {
            map.put((String) kv[i], (Integer) kv[i + 1]);
        }
        return map;
    }

    /** 构造错题条目辅助方法。 */
    private Map<String, String> wrongItem(String stage, String subject, String q, String ans) {
        Map<String, String> row = new LinkedHashMap<>();
        row.put("stage", stage);
        row.put("subject", subject);
        row.put("q", q);
        row.put("ans", ans);
        return row;
    }

    /** 构造家长自定义题单辅助方法。 */
    private Map<String, Object> deck(String id, String title, String lang, long updatedAt,
                                     List<Map<String, String>> items) {
        Map<String, Object> row = new LinkedHashMap<>();
        row.put("id", id);
        row.put("title", title);
        row.put("lang", lang);
        row.put("updatedAt", updatedAt);
        row.put("items", items);
        return row;
    }

    /** 构造单条听写词条辅助方法。 */
    private Map<String, String> item(String q, String a) {
        Map<String, String> row = new LinkedHashMap<>();
        row.put("q", q);
        row.put("a", a);
        return row;
    }
}
