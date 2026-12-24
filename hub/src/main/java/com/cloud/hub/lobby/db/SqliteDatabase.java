package com.cloud.hub.lobby.db;

import java.sql.Connection;
import java.sql.SQLException;

import com.cloud.hub.storage.HubSqlitePool;

/**
 * Lobby 大厅 SQLite 数据库访问门面。
 * <p>
 * 底层直接复用 {@link HubSqlitePool} 共享连接池与核心表结构初始化，
 * 避免每次查询重建 {@code DriverManager} 连接和重复执行 {@code PRAGMA WAL}。
 *
 * @author cloud
 */
public class SqliteDatabase {

    /** 进程内单例门面实例 */
    private static SqliteDatabase instance;

    /** 托管的共享 SQLite 连接池 */
    private final HubSqlitePool pool;

    /**
     * 构造绑定指定路径共享连接池的大厅数据库门面。
     *
     * @param path 数据库文件绝对或相对路径
     */
    SqliteDatabase(String path) {
        this.pool = HubSqlitePool.open(path);
    }

    /**
     * 获取大厅数据库门面单例。
     *
     * @return 数据库门面实例
     * @throws IllegalStateException 当尚未完成初始化时抛出
     */
    public static synchronized SqliteDatabase getInstance() {
        if (instance == null) {
            throw new IllegalStateException("Hub SQLite 尚未由统一配置初始化");
        }
        return instance;
    }

    /**
     * 按指定路径初始化或切换到对应的共享 SQLite 连接池。
     *
     * @param path 数据库文件路径
     */
    public static synchronized void initialize(String path) {
        // 测试或切换路径场景下允许重新绑定到目标路径的共享池，避免复用旧路径导致串库
        HubSqlitePool targetPool = HubSqlitePool.open(path);
        if (instance == null || instance.pool != targetPool) {
            instance = new SqliteDatabase(path);
        } else {
            instance.initSchema();
        }
    }

    /**
     * 从共享连接池借用一条数据库连接。
     *
     * @return 数据库连接对象
     * @throws SQLException 获取连接失败时抛出
     */
    public Connection getConnection() throws SQLException {
        return pool.getConnection();
    }

    /**
     * 幂等确保核心业务表结构已就绪。
     */
    public void initSchema() {
        pool.ensureCoreSchema();
    }

    /**
     * 关闭底层共享连接池。
     */
    public void close() {
        pool.close();
    }
}
