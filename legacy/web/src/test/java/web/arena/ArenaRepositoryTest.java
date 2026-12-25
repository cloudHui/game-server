package web.arena;

import java.io.File;
import java.lang.reflect.Field;
import java.nio.file.Files;
import java.util.Map;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;

import web.account.AccountDatabase;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

/**
 * 分布式版 {@link ArenaRepository} v2 全领域流转单元测试（含神装/渡劫/灵田/虚空秘境）。
 *
 * @author cloud
 */
public class ArenaRepositoryTest {

    private File dir;
    private ArenaRepository repository;

    @Before
    public void setUp() throws Exception {
        dir = Files.createTempDirectory("arena-db").toFile();
        AccountDatabase db = new AccountDatabase();
        Field f = AccountDatabase.class.getDeclaredField("dbPath");
        f.setAccessible(true);
        f.set(db, new File(dir, "lobby.db").getPath());
        db.init();
        repository = new ArenaRepository(db);
        repository.init();
    }

    @After
    public void tearDown() {
        delete(dir);
    }

    @Test
    public void playerProgressAndNewDomainsPersistInSharedSqlite() throws Exception {
        long uid = 7L;
        long now = System.currentTimeMillis();

        Map<String, Object> initial = repository.state(uid);
        assertEquals(5000L, initial.get("liquid"));
        assertEquals(1L, initial.get("beastLevel"));

        Map<String, Object> ranked = repository.action(uid, "rank", "jianhuang", 1, now);
        assertEquals(4800L, ranked.get("liquid"));

        Map<String, Object> dungeon = repository.action(uid, "dungeon", "", 1, now);
        assertEquals(1L, dungeon.get("dungeonCleared"));
        assertEquals(4L, dungeon.get("dungeonAttempts"));

        Map<String, Object> pillBuy = repository.action(uid, "buy_pill", "", 1, now);
        assertEquals(1L, pillBuy.get("pillsTier4"));

        Map<String, Object> planted = repository.action(uid, "plant", "herb", 1, now);
        assertNotNull(planted.get("fields"));
        Map<String, Object> harvested = repository.action(uid, "harvest", "", 1, now + 150_000L);
        assertNotNull(harvested.get("items"));

        Map<String, Object> voidRun = repository.action(uid, "void_climb", "", 1, now);
        assertEquals(1, ((Number) voidRun.get("voidCleared")).intValue());
        assertNotNull(voidRun.get("heroes"));
        assertTrue(((Number) voidRun.get("pillsTotal")).intValue() >= 1);
    }

    private void delete(File f) {
        if (f == null || !f.exists()) {
            return;
        }
        File[] children = f.listFiles();
        if (children != null) {
            for (File x : children) {
                delete(x);
            }
        }
        f.delete();
    }
}
