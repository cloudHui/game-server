package com.cloud.hub.storage;

import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.ResultSet;
import java.sql.Statement;

import org.junit.Test;

import com.cloud.hub.lobby.db.SqliteDatabase;

import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;

/**
 * {@link HubSqlitePool} 统一 SQLite 连接池复用与幂等建表单元测试。
 *
 * @author cloud
 */
public class HubSqlitePoolTest {

    /**
     * 验证等价路径在进程内复用同一个共享连接池并自动初始化核心业务表。
     */
    @Test
    public void openSharesSinglePoolPerCanonicalPathAndInitializesSchema() throws Exception {
        Path dir = Files.createTempDirectory("hub-sqlite-pool");
        Path db = dir.resolve("lobby.db");
        HubSqlitePool first = HubSqlitePool.open(db.toString());
        HubSqlitePool second = HubSqlitePool.open(dir.resolve(".").resolve("lobby.db").toString());
        try {
            assertSame(first, second);
            SqliteDatabase.initialize(db.toString());
            try (Connection conn = SqliteDatabase.getInstance().getConnection();
                 Statement st = conn.createStatement();
                 ResultSet rs = st.executeQuery(
                         "SELECT COUNT(*) FROM sqlite_master WHERE type='table' AND name IN ('user','invite','custom_room','score_record')")) {
                assertTrue(rs.next());
                assertTrue(rs.getInt(1) == 4);
            }
        } finally {
            first.close();
        }
    }
}
