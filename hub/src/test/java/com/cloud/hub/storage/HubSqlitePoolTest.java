package com.cloud.hub.storage;

import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.ResultSet;
import java.sql.Statement;

import org.junit.Test;

import com.cloud.hub.lobby.db.CustomRoomRepository;

import model.tablemodel.TableModel;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;

/**
 * {@link HubSqlitePool} 统一 SQLite 连接池复用、幂等建表与仓储协作单元测试。
 *
 * @author cloud
 */
public class HubSqlitePoolTest {

    /**
     * 验证等价路径在进程内复用同一个共享连接池、自动初始化四张核心业务表并支持自定义房仓储读写。
     */
    @Test
    public void openSharesSinglePoolPerCanonicalPathAndInitializesSchema() throws Exception {
        Path dir = Files.createTempDirectory("hub-sqlite-pool");
        Path db = dir.resolve("lobby.db");
        HubSqlitePool first = HubSqlitePool.open(db.toString());
        HubSqlitePool second = HubSqlitePool.open(dir.resolve(".").resolve("lobby.db").toString());
        try {
            assertSame(first, second);
            try (Connection conn = first.getConnection();
                 Statement st = conn.createStatement();
                 ResultSet rs = st.executeQuery(
                         "SELECT COUNT(*) FROM sqlite_master WHERE type='table' AND name IN ('user','invite','custom_room','score_record')")) {
                assertTrue(rs.next());
                assertEquals(4, rs.getInt(1));
            }
            CustomRoomRepository repo = new CustomRoomRepository(first);
            TableModel model = new TableModel();
            model.setId(10001);
            model.setType(1);
            assertTrue(repo.save(model, "tester"));
            assertEquals(1, repo.listEnabled().size());
            assertEquals(1, repo.disableAll());
            assertEquals(0, repo.listEnabled().size());
        } finally {
            first.close();
        }
    }

    /**
     * 验证独立业务库通过 openStandalone 打开时复用连接池且不会写入大厅/账号核心表。
     */
    @Test
    public void openStandaloneReusesPoolWithoutCreatingCoreTables() throws Exception {
        Path dir = Files.createTempDirectory("hub-sqlite-standalone");
        Path db = dir.resolve("photos.sqlite");
        HubSqlitePool first = HubSqlitePool.openStandalone(db.toString());
        HubSqlitePool second = HubSqlitePool.openStandalone(dir.resolve(".").resolve("photos.sqlite").toString());
        try {
            assertSame(first, second);
            try (Connection conn = first.getConnection();
                 Statement st = conn.createStatement();
                 ResultSet rs = st.executeQuery(
                         "SELECT COUNT(*) FROM sqlite_master WHERE type='table' AND name IN ('user','invite','custom_room','score_record')")) {
                assertTrue(rs.next());
                assertEquals(0, rs.getInt(1));
            }
        } finally {
            first.close();
        }
    }
}
