package com.cloud.hub.web.learning.sync;

import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;

import javax.annotation.PostConstruct;
import javax.annotation.PreDestroy;

import org.springframework.stereotype.Repository;

import com.cloud.hub.storage.DataPathResolver;
import com.cloud.hub.storage.HubSqlitePool;

/**
 * 新版 K-9 学习中心云端进度与家长自定义题单 SQLite 仓储。
 * <p>
 * 使用独立数据库 {@code data/learning/progress_v2.sqlite}，托管于统一 {@link HubSqlitePool} 连接池，
 * 按 {@code user_id} 保存练习次数、错题本、每日打卡与家长自定义听写题单 JSON 快照。
 *
 * @author cloud
 */
@Repository
public class LearningSyncRepository {

    /** 统一数据根路径解析器 */
    private final DataPathResolver pathResolver;
    /** 托管 progress_v2.sqlite 的进程内共享连接池 */
    private HubSqlitePool pool;

    /**
     * 构造学习同步仓储。
     *
     * @param pathResolver 统一数据路径解析器
     */
    public LearningSyncRepository(DataPathResolver pathResolver) {
        this.pathResolver = pathResolver;
    }

    /**
     * 容器启动时初始化目录、连接池与进度表（自动向后兼容旧表补加 decks_json 列）。
     *
     * @throws Exception 目录创建或建表失败时抛出
     */
    @PostConstruct
    public void init() throws Exception {
        Path dbPath = pathResolver.resolve("data/learning/progress_v2.sqlite");
        if (dbPath.getParent() != null) {
            Files.createDirectories(dbPath.getParent());
        }
        this.pool = HubSqlitePool.openStandalone(dbPath.toString());
        try (Connection conn = open(); Statement stmt = conn.createStatement()) {
            stmt.execute("CREATE TABLE IF NOT EXISTS learning_progress_v2 ("
                    + "user_id INTEGER PRIMARY KEY, "
                    + "done_json TEXT NOT NULL, "
                    + "wrongs_json TEXT NOT NULL, "
                    + "daily_json TEXT NOT NULL, "
                    + "decks_json TEXT NOT NULL DEFAULT '[]', "
                    + "stickers_json TEXT NOT NULL DEFAULT '{}', "
                    + "updated_at INTEGER NOT NULL)");
            ensureColumn(stmt, "decks_json", "'[]'");
            ensureColumn(stmt, "stickers_json", "'{}'");
        }
    }

    /**
     * 容器关闭时释放 SQLite 连接池句柄。
     */
    @PreDestroy
    public void close() {
        if (pool != null) {
            pool.close();
        }
    }

    /**
     * 按用户 ID 查询云端学习进度与自定义题单快照。
     *
     * @param userId Hub 账号用户 ID
     * @return 快照记录，首次同步前返回 {@code null}
     * @throws SQLException 查询失败时抛出
     */
    public ProgressRecord find(long userId) throws SQLException {
        String sql = "SELECT user_id, done_json, wrongs_json, daily_json, decks_json, stickers_json, updated_at "
                + "FROM learning_progress_v2 WHERE user_id = ?";
        try (Connection conn = open(); PreparedStatement stmt = conn.prepareStatement(sql)) {
            stmt.setLong(1, userId);
            try (ResultSet rs = stmt.executeQuery()) {
                if (!rs.next()) {
                    return null;
                }
                return new ProgressRecord(
                        rs.getLong("user_id"),
                        rs.getString("done_json"),
                        rs.getString("wrongs_json"),
                        rs.getString("daily_json"),
                        rs.getString("decks_json"),
                        rs.getString("stickers_json"),
                        rs.getLong("updated_at"));
            }
        }
    }

    /**
     * 插入或覆盖更新指定用户的云端学习进度、自定义题单与贴纸墙快照。
     *
     * @param record 待保存的进度快照
     * @throws SQLException 写入失败时抛出
     */
    public void upsert(ProgressRecord record) throws SQLException {
        String sql = "INSERT INTO learning_progress_v2(user_id, done_json, wrongs_json, daily_json, decks_json, stickers_json, updated_at) "
                + "VALUES(?, ?, ?, ?, ?, ?, ?) "
                + "ON CONFLICT(user_id) DO UPDATE SET "
                + "done_json = excluded.done_json, "
                + "wrongs_json = excluded.wrongs_json, "
                + "daily_json = excluded.daily_json, "
                + "decks_json = excluded.decks_json, "
                + "stickers_json = excluded.stickers_json, "
                + "updated_at = excluded.updated_at";
        try (Connection conn = open(); PreparedStatement stmt = conn.prepareStatement(sql)) {
            stmt.setLong(1, record.userId);
            stmt.setString(2, record.doneJson);
            stmt.setString(3, record.wrongsJson);
            stmt.setString(4, record.dailyJson);
            stmt.setString(5, record.decksJson == null ? "[]" : record.decksJson);
            stmt.setString(6, record.stickersJson == null ? "{}" : record.stickersJson);
            stmt.setLong(7, record.updatedAt);
            stmt.executeUpdate();
        }
    }

    /**
     * 兼容历史已创建的表：若缺少新增扩展列则自动无损补齐。
     */
    private void ensureColumn(Statement stmt, String colName, String defaultSql) {
        try {
            stmt.execute("ALTER TABLE learning_progress_v2 ADD COLUMN " + colName + " TEXT NOT NULL DEFAULT " + defaultSql);
        } catch (SQLException ignored) {
            // 列已存在时会抛出 duplicate column name，属于正常情况直接忽略
        }
    }

    /**
     * 从连接池借出一条 SQLite 连接。
     */
    private Connection open() throws SQLException {
        if (pool == null) {
            throw new SQLException("学习同步 SQLite 连接池尚未初始化");
        }
        return pool.getConnection();
    }

    /**
     * 单用户云端进度与自定义题单持久化记录。
     */
    public static final class ProgressRecord {
        /** 所属用户 ID */
        public final long userId;
        /** 各模块完成次数 JSON（stage:subject -> count） */
        public final String doneJson;
        /** 错题本列表 JSON */
        public final String wrongsJson;
        /** 每日练习次数 JSON（yyyy-MM-dd -> count） */
        public final String dailyJson;
        /** 家长自定义听写与题单列表 JSON */
        public final String decksJson;
        /** 宝宝星星贴纸墙 JSON（scene/owned/placed） */
        public final String stickersJson;
        /** 最近同步时间戳（毫秒） */
        public final long updatedAt;

        public ProgressRecord(long userId, String doneJson, String wrongsJson, String dailyJson,
                              String decksJson, String stickersJson, long updatedAt) {
            this.userId = userId;
            this.doneJson = doneJson;
            this.wrongsJson = wrongsJson;
            this.dailyJson = dailyJson;
            this.decksJson = decksJson;
            this.stickersJson = stickersJson;
            this.updatedAt = updatedAt;
        }
    }
}
