package com.cloud.hub.storage;

import java.io.File;
import java.io.IOException;
import java.sql.Connection;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import com.zaxxer.hikari.HikariConfig;
import com.zaxxer.hikari.HikariDataSource;

/**
 * Hub 统一 SQLite 连接池与核心表结构初始化中心。
 * <p>
 * 同一数据库文件路径在进程内仅创建并复用唯一一个 HikariCP 连接池，
 * 避免 Account / Lobby / Score 等模块重复建池或频繁通过 {@code DriverManager} 短连接触发 {@code SQLITE_BUSY}。
 *
 * @author cloud
 */
public class HubSqlitePool {

    /** 日志记录器 */
    private static final Logger logger = LoggerFactory.getLogger(HubSqlitePool.class);
    /** 按规范文件路径缓存的进程内共享连接池映射 <规范文件路径, 连接池实例> */
    private static final Map<String, HubSqlitePool> POOL_CACHE = new ConcurrentHashMap<>();

    /** SQLite 数据库文件规范路径 */
    private final String canonicalPath;
    /** 底层 HikariCP 连接池数据源 */
    private final HikariDataSource dataSource;
    /** 标记是否已初始化核心业务表结构，避免重复执行 DDL */
    private volatile boolean coreSchemaInitialized;

    /**
     * 构造指定 SQLite 文件路径的托管连接池。
     *
     * @param canonicalPath 数据库文件规范绝对路径
     * @throws IllegalStateException 当目录无法创建或连接池初始化失败时抛出
     */
    private HubSqlitePool(String canonicalPath) {
        this.canonicalPath = canonicalPath;
        File dbFile = new File(canonicalPath);
        File parent = dbFile.getParentFile();
        if (parent != null) {
            // 若父路径已存在但不是目录（如被普通文件占用）或目录创建失败，必须立即失败以防静默落库异常
            if (parent.exists() && !parent.isDirectory()) {
                throw new IllegalStateException("数据库父路径不是有效目录: " + parent.getAbsolutePath());
            }
            if (!parent.exists() && !parent.mkdirs()) {
                throw new IllegalStateException("无法创建数据库目录: " + parent.getAbsolutePath());
            }
        }
        this.dataSource = createDataSource(dbFile.getAbsolutePath());
        logger.info("Hub 统一 SQLite 连接池初始化完成: {}", canonicalPath);
    }

    /**
     * 获取或创建指定路径对应的共享 SQLite 连接池（不初始化大厅/账号核心表）。
     * <p>
     * 适用于相册库、家庭学习库等独立业务 SQLite 文件，统一复用 HikariCP 连接池、
     * WAL 模式、外键约束与忙等待超时参数。
     *
     * @param dbPath SQLite 数据库文件路径（相对或绝对路径）
     * @return 进程内复用的连接池实例
     * @throws IllegalStateException 当路径非法或连接池初始化失败时抛出
     */
    public static HubSqlitePool openStandalone(String dbPath) {
        String key = resolveCanonicalPath(dbPath);
        return POOL_CACHE.compute(key, (k, existing) -> {
            if (existing != null && !existing.isClosed()) {
                return existing;
            }
            return new HubSqlitePool(k);
        });
    }

    /**
     * 获取或创建指定路径对应的共享 SQLite 连接池，并确保核心业务表已就绪。
     *
     * @param dbPath SQLite 数据库文件路径（相对或绝对路径）
     * @return 进程内复用的连接池实例
     * @throws IllegalStateException 当路径非法或建表失败时抛出
     */
    public static HubSqlitePool open(String dbPath) {
        HubSqlitePool pool = openStandalone(dbPath);
        pool.ensureCoreSchema();
        return pool;
    }

    /**
     * 获取一条已启用 WAL 与忙等待超时的数据库连接。
     *
     * @return 数据库连接对象
     * @throws SQLException 当连接池已关闭或获取连接失败时抛出
     */
    public Connection getConnection() throws SQLException {
        if (dataSource.isClosed()) {
            throw new SQLException("SQLite 连接池已关闭: " + canonicalPath);
        }
        return dataSource.getConnection();
    }

    /**
     * 获取当前连接池对应的数据库文件规范路径。
     *
     * @return 规范绝对路径
     */
    public String getCanonicalPath() {
        return canonicalPath;
    }

    /**
     * 判断当前连接池是否已经关闭。
     *
     * @return true 表示已关闭
     */
    public boolean isClosed() {
        return dataSource.isClosed();
    }

    /**
     * 幂等初始化核心四张业务表（user / invite / custom_room / score_record）。
     */
    public void ensureCoreSchema() {
        if (coreSchemaInitialized) {
            return;
        }
        synchronized (this) {
            if (coreSchemaInitialized) {
                return;
            }
            try (Connection conn = getConnection(); Statement st = conn.createStatement()) {
                st.execute(USER_TABLE_SQL);
                st.execute(INVITE_TABLE_SQL);
                st.execute(CUSTOM_ROOM_TABLE_SQL);
                st.execute(SCORE_RECORD_TABLE_SQL);
                coreSchemaInitialized = true;
                logger.info("Hub 核心 SQLite 表结构初始化完成: {}", canonicalPath);
            } catch (SQLException e) {
                throw new IllegalStateException("初始化核心 SQLite 表结构失败: " + canonicalPath, e);
            }
        }
    }

    /**
     * 关闭当前连接池并从进程缓存中移除。
     */
    public void close() {
        POOL_CACHE.remove(canonicalPath, this);
        if (!dataSource.isClosed()) {
            dataSource.close();
            logger.info("Hub 统一 SQLite 连接池已关闭: {}", canonicalPath);
        }
    }

    /**
     * 构造 SQLite 专用的 HikariCP 数据源。
     *
     * @param absolutePath 数据库文件绝对路径
     * @return 已启动的 HikariDataSource
     */
    private static HikariDataSource createDataSource(String absolutePath) {
        try {
            HikariConfig config = new HikariConfig();
            config.setJdbcUrl("jdbc:sqlite:" + absolutePath);
            config.setDriverClassName("org.sqlite.JDBC");
            // SQLite 为单写多读模型，控制最大池大小为 4 可兼顾并发读并避免多连接争抢文件写锁
            config.setMaximumPoolSize(4);
            config.setMinimumIdle(1);
            config.setConnectionTimeout(5000);
            config.setIdleTimeout(60000);
            config.setConnectionInitSql(
                    "PRAGMA busy_timeout=5000; PRAGMA journal_mode=WAL; PRAGMA synchronous=NORMAL; PRAGMA foreign_keys=ON;");
            // 使用文件名区分池名，避免多 SQLite 库并存时日志与监控指标混淆
            config.setPoolName("Hub-Sqlite-" + new File(absolutePath).getName());
            return new HikariDataSource(config);
        } catch (RuntimeException e) {
            throw new IllegalStateException("初始化 SQLite 连接池失败: " + absolutePath, e);
        }
    }

    /**
     * 将输入路径规范化，确保等价的相对/绝对路径命中同一个共享连接池。
     *
     * @param dbPath 原始路径
     * @return 规范绝对路径
     */
    private static String resolveCanonicalPath(String dbPath) {
        if (dbPath == null || dbPath.trim().isEmpty()) {
            throw new IllegalStateException("数据库路径不能为空");
        }
        File file = new File(dbPath);
        try {
            return file.getCanonicalPath();
        } catch (IOException e) {
            return file.getAbsolutePath();
        }
    }

    /** 用户账号表 DDL */
    private static final String USER_TABLE_SQL = "CREATE TABLE IF NOT EXISTS user ("
            + "id INTEGER PRIMARY KEY AUTOINCREMENT,"
            + "username TEXT NOT NULL UNIQUE,"
            + "nickname TEXT NOT NULL,"
            + "password_hash TEXT NOT NULL,"
            + "enabled INTEGER NOT NULL DEFAULT 1,"
            + "token TEXT,"
            + "created_at INTEGER NOT NULL,"
            + "last_login_at INTEGER"
            + ")";

    /** 注册邀请码表 DDL */
    private static final String INVITE_TABLE_SQL = "CREATE TABLE IF NOT EXISTS invite ("
            + "id INTEGER PRIMARY KEY AUTOINCREMENT,"
            + "token TEXT NOT NULL UNIQUE,"
            + "note TEXT,"
            + "created_by TEXT,"
            + "created_at INTEGER NOT NULL,"
            + "expires_at INTEGER,"
            + "max_uses INTEGER NOT NULL DEFAULT 1,"
            + "used_count INTEGER NOT NULL DEFAULT 0,"
            + "enabled INTEGER NOT NULL DEFAULT 1"
            + ")";

    /** 自定义房间模板表 DDL */
    private static final String CUSTOM_ROOM_TABLE_SQL = "CREATE TABLE IF NOT EXISTS custom_room ("
            + "model_id INTEGER PRIMARY KEY, model_json TEXT NOT NULL, game_type INTEGER NOT NULL,"
            + "created_by TEXT, created_at INTEGER NOT NULL, enabled INTEGER NOT NULL DEFAULT 1"
            + ")";

    /** 对局结算战绩表 DDL */
    private static final String SCORE_RECORD_TABLE_SQL = "CREATE TABLE IF NOT EXISTS score_record ("
            + "table_id INTEGER NOT NULL, room_id INTEGER NOT NULL, game_type INTEGER NOT NULL,"
            + "round INTEGER NOT NULL, user_id INTEGER NOT NULL, seat INTEGER NOT NULL,"
            + "score INTEGER NOT NULL, total_score INTEGER NOT NULL, winner_seat INTEGER NOT NULL,"
            + "score_value INTEGER NOT NULL, win_type TEXT NOT NULL, created_at INTEGER NOT NULL,"
            + "PRIMARY KEY(table_id, round, user_id)"
            + ")";
}
