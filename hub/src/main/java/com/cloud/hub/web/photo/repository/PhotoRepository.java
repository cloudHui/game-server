package com.cloud.hub.web.photo.repository;

import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.List;

import javax.annotation.PostConstruct;
import javax.annotation.PreDestroy;

import org.springframework.stereotype.Repository;

import com.cloud.hub.storage.HubSqlitePool;
import com.cloud.hub.web.photo.config.PhotoProperties;
import com.cloud.hub.web.photo.model.PhotoRecord;

/**
 * 相册元数据与可见性配置 SQLite 仓储。
 * <p>
 * 通过 {@link HubSqlitePool#openStandalone(String)} 统一托管 {@code photos.sqlite} 连接池与 WAL/忙等待参数，
 * 避免短连接直连引发 {@code SQLITE_BUSY}。支持时间线分页查询与基于 SHA-256 的同用户秒传查重。
 *
 * @author cloud
 */
@Repository
public class PhotoRepository {

    /** 相册模块目录与存储配置 */
    private final PhotoProperties properties;
    /** 托管 {@code photos.sqlite} 的进程内共享连接池 */
    private HubSqlitePool pool;

    /**
     * 构造相册元数据仓储。
     *
     * @param properties 相册存储路径等配置项
     */
    public PhotoRepository(PhotoProperties properties) {
        this.properties = properties;
    }

    /**
     * 容器启动时初始化相册数据库目录、统一连接池、核心表结构与查询索引。
     *
     * @throws Exception 当目录创建或建表失败时抛出
     */
    @PostConstruct
    public void init() throws Exception {
        Path root = Paths.get(properties.getDataDir()).toAbsolutePath().normalize();
        Files.createDirectories(root);
        Path dbFile = root.resolve("photos.sqlite");
        this.pool = HubSqlitePool.openStandalone(dbFile.toString());
        try (Connection c = open(); Statement s = c.createStatement()) {
            s.execute(
                    "CREATE TABLE IF NOT EXISTS photo (id INTEGER PRIMARY KEY AUTOINCREMENT, display_name TEXT NOT NULL, original_name TEXT NOT NULL, owner_user_id INTEGER NOT NULL, owner_username TEXT NOT NULL, captured_at INTEGER NOT NULL, captured_at_source TEXT NOT NULL, captured_at_raw TEXT, uploaded_at INTEGER NOT NULL, media_type TEXT NOT NULL, extension TEXT NOT NULL, width INTEGER NOT NULL, height INTEGER NOT NULL, original_size INTEGER NOT NULL, checksum TEXT NOT NULL, archive_path TEXT NOT NULL, archive_entry TEXT NOT NULL, thumbnail_path TEXT NOT NULL, status TEXT NOT NULL DEFAULT 'ACTIVE', deleted_at INTEGER)");
            s.execute("CREATE INDEX IF NOT EXISTS idx_photo_timeline ON photo(status,captured_at DESC,id DESC)");
            s.execute("CREATE INDEX IF NOT EXISTS idx_photo_owner ON photo(owner_user_id,status,captured_at DESC)");
            // 联合哈希索引用于上传前同用户秒传查重，避免重复解码与重复占盘
            s.execute("CREATE INDEX IF NOT EXISTS idx_photo_owner_checksum ON photo(owner_user_id,checksum,status)");
            s.execute(
                    "CREATE TABLE IF NOT EXISTS photo_setting (setting_key TEXT PRIMARY KEY, setting_value TEXT NOT NULL, updated_at INTEGER NOT NULL, updated_by TEXT NOT NULL)");
            s.execute(
                    "INSERT OR IGNORE INTO photo_setting(setting_key,setting_value,updated_at,updated_by) VALUES('visibility_mode','ALL',strftime('%s','now')*1000,'system')");
        }
    }

    /**
     * 容器销毁时关闭相册 SQLite 连接池，释放文件句柄与 WAL 锁。
     */
    @PreDestroy
    public void close() {
        if (pool != null) {
            pool.close();
        }
    }

    /**
     * 从相册独立连接池借出一条 SQLite 连接。
     *
     * @return JDBC 数据库连接
     * @throws SQLException 连接池未就绪或借出失败时抛出
     */
    Connection open() throws SQLException {
        if (pool == null) {
            throw new SQLException("相册 SQLite 连接池尚未初始化");
        }
        return pool.getConnection();
    }

    /**
     * 新增一条有效相册元数据记录并返回自增主键 ID。
     *
     * @param record 待入库的照片记录
     * @return 生成的照片主键 ID
     * @throws SQLException 写入数据库失败时抛出
     */
    public long insert(PhotoRecord record) throws SQLException {
        String sql = "INSERT INTO photo(display_name,original_name,owner_user_id,owner_username,captured_at,captured_at_source,captured_at_raw,uploaded_at,media_type,extension,width,height,original_size,checksum,archive_path,archive_entry,thumbnail_path,status) VALUES(?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,'ACTIVE')";
        try (Connection c = open(); PreparedStatement s = c.prepareStatement(sql, Statement.RETURN_GENERATED_KEYS)) {
            bindInsertParams(s, record);
            s.executeUpdate();
            try (ResultSet rs = s.getGeneratedKeys()) {
                if (rs.next()) {
                    return rs.getLong(1);
                }
            }
        }
        throw new SQLException("无法生成图片 ID");
    }

    /**
     * 按上传者 ID 与文件内容 SHA-256 查找已存在的有效照片（用于同用户秒传去重）。
     *
     * @param ownerUserId 上传者用户 ID
     * @param checksum    文件内容小写 SHA-256 摘要
     * @return 已存在的有效照片记录；无重复时返回 {@code null}
     * @throws SQLException 数据库查询失败时抛出
     */
    public PhotoRecord findByOwnerAndChecksum(long ownerUserId, String checksum) throws SQLException {
        String sql = "SELECT * FROM photo WHERE owner_user_id=? AND checksum=? AND status='ACTIVE' ORDER BY id DESC LIMIT 1";
        try (Connection c = open(); PreparedStatement s = c.prepareStatement(sql)) {
            s.setLong(1, ownerUserId);
            s.setString(2, checksum);
            try (ResultSet rs = s.executeQuery()) {
                return rs.next() ? mapRow(rs) : null;
            }
        }
    }

    /**
     * 按主键查询单条有效照片记录。
     *
     * @param id 照片 ID
     * @return 照片记录；不存在或已删除返回 {@code null}
     * @throws SQLException 数据库查询失败时抛出
     */
    public PhotoRecord find(long id) throws SQLException {
        try (Connection c = open();
                PreparedStatement s = c.prepareStatement("SELECT * FROM photo WHERE id=? AND status='ACTIVE'")) {
            s.setLong(1, id);
            try (ResultSet rs = s.executeQuery()) {
                return rs.next() ? mapRow(rs) : null;
            }
        }
    }

    /**
     * 按拍摄时间倒序分页查询有效照片列表。
     *
     * @param ownerUserId 可选的归属用户 ID 过滤条件（为 null 时不限归属）
     * @param page        页码（从 1 开始）
     * @param size        每页条数
     * @param username    可选的用户名模糊筛选（管理端使用）
     * @return 当前页照片记录集合
     * @throws SQLException 数据库查询失败时抛出
     */
    public List<PhotoRecord> list(Long ownerUserId, int page, int size, String username) throws SQLException {
        String where = "status='ACTIVE'" + (ownerUserId != null ? " AND owner_user_id=?" : "")
                + (username != null && !username.isEmpty() ? " AND owner_username LIKE ?" : "");
        String sql = "SELECT * FROM photo WHERE " + where + " ORDER BY captured_at DESC,id DESC LIMIT ? OFFSET ?";
        try (Connection c = open(); PreparedStatement s = c.prepareStatement(sql)) {
            int idx = 1;
            if (ownerUserId != null) {
                s.setLong(idx++, ownerUserId);
            }
            if (username != null && !username.isEmpty()) {
                s.setString(idx++, "%" + username + "%");
            }
            s.setInt(idx++, size);
            s.setInt(idx, (page - 1) * size);
            try (ResultSet rs = s.executeQuery()) {
                List<PhotoRecord> rows = new ArrayList<>();
                while (rs.next()) {
                    rows.add(mapRow(rs));
                }
                return rows;
            }
        }
    }

    /**
     * 统计指定筛选条件下的有效照片总数。
     *
     * @param ownerUserId 可选的归属用户 ID
     * @param username    可选的用户名模糊筛选
     * @return 符合条件的照片总张数
     * @throws SQLException 数据库查询失败时抛出
     */
    public long count(Long ownerUserId, String username) throws SQLException {
        String sql = "SELECT count(*) FROM photo WHERE status='ACTIVE'"
                + (ownerUserId != null ? " AND owner_user_id=?" : "")
                + (username != null && !username.isEmpty() ? " AND owner_username LIKE ?" : "");
        try (Connection c = open(); PreparedStatement s = c.prepareStatement(sql)) {
            int idx = 1;
            if (ownerUserId != null) {
                s.setLong(idx++, ownerUserId);
            }
            if (username != null && !username.isEmpty()) {
                s.setString(idx, "%" + username + "%");
            }
            try (ResultSet rs = s.executeQuery()) {
                return rs.next() ? rs.getLong(1) : 0;
            }
        }
    }

    /**
     * 更新有效照片的显示名称。
     *
     * @param id          照片 ID
     * @param displayName 新的显示名称
     * @throws SQLException 数据库更新失败时抛出
     */
    public void rename(long id, String displayName) throws SQLException {
        try (Connection c = open();
                PreparedStatement s = c.prepareStatement(
                        "UPDATE photo SET display_name=? WHERE id=? AND status='ACTIVE'")) {
            s.setString(1, displayName);
            s.setLong(2, id);
            s.executeUpdate();
        }
    }

    /**
     * 将照片标记为逻辑删除并记录删除时间戳。
     *
     * @param id 照片 ID
     * @throws SQLException 数据库更新失败时抛出
     */
    public void delete(long id) throws SQLException {
        try (Connection c = open();
                PreparedStatement s = c.prepareStatement(
                        "UPDATE photo SET status='DELETED',deleted_at=? WHERE id=? AND status='ACTIVE'")) {
            s.setLong(1, System.currentTimeMillis());
            s.setLong(2, id);
            s.executeUpdate();
        }
    }

    /**
     * 读取全局相册可见性配置（ALL 全部家庭成员可见 / OWN 仅看自己上传）。
     *
     * @return 可见性模式字符串
     * @throws SQLException 数据库查询失败时抛出
     */
    public String visibility() throws SQLException {
        try (Connection c = open();
                PreparedStatement s = c.prepareStatement(
                        "SELECT setting_value FROM photo_setting WHERE setting_key='visibility_mode'");
                ResultSet rs = s.executeQuery()) {
            return rs.next() && ("ALL".equals(rs.getString(1)) || "OWN".equals(rs.getString(1)))
                    ? rs.getString(1) : "ALL";
        }
    }

    /**
     * 更新全局相册可见性配置。
     *
     * @param mode 可见性模式（ALL / OWN）
     * @param by   操作管理员用户名
     * @throws SQLException 数据库写入失败时抛出
     */
    public void visibility(String mode, String by) throws SQLException {
        try (Connection c = open();
                PreparedStatement s = c.prepareStatement(
                        "INSERT INTO photo_setting(setting_key,setting_value,updated_at,updated_by) VALUES('visibility_mode',?,?,?) ON CONFLICT(setting_key) DO UPDATE SET setting_value=excluded.setting_value,updated_at=excluded.updated_at,updated_by=excluded.updated_by")) {
            s.setString(1, mode);
            s.setLong(2, System.currentTimeMillis());
            s.setString(3, by);
            s.executeUpdate();
        }
    }

    /**
     * 绑定新增照片 SQL 预处理语句的全部字段参数。
     *
     * @param stmt   预处理语句
     * @param record 照片记录对象
     * @throws SQLException 参数绑定失败时抛出
     */
    private void bindInsertParams(PreparedStatement stmt, PhotoRecord record) throws SQLException {
        int idx = 1;
        stmt.setString(idx++, record.displayName);
        stmt.setString(idx++, record.originalName);
        stmt.setLong(idx++, record.ownerUserId);
        stmt.setString(idx++, record.ownerUsername);
        stmt.setLong(idx++, record.capturedAt);
        stmt.setString(idx++, record.capturedAtSource);
        stmt.setString(idx++, record.capturedAtRaw);
        stmt.setLong(idx++, record.uploadedAt);
        stmt.setString(idx++, record.mediaType);
        stmt.setString(idx++, record.extension);
        stmt.setInt(idx++, record.width);
        stmt.setInt(idx++, record.height);
        stmt.setLong(idx++, record.originalSize);
        stmt.setString(idx++, record.checksum);
        stmt.setString(idx++, record.archivePath);
        stmt.setString(idx++, record.archiveEntry);
        stmt.setString(idx, record.thumbnailPath);
    }

    /**
     * 将 SQLite 查询结果集当前行映射为 {@link PhotoRecord} 对象。
     *
     * @param rs 结果集游标
     * @return 映射后的照片记录
     * @throws SQLException 读取列值失败时抛出
     */
    private PhotoRecord mapRow(ResultSet rs) throws SQLException {
        PhotoRecord record = new PhotoRecord();
        record.id = rs.getLong("id");
        record.displayName = rs.getString("display_name");
        record.originalName = rs.getString("original_name");
        record.ownerUserId = rs.getLong("owner_user_id");
        record.ownerUsername = rs.getString("owner_username");
        record.capturedAt = rs.getLong("captured_at");
        record.capturedAtSource = rs.getString("captured_at_source");
        record.capturedAtRaw = rs.getString("captured_at_raw");
        record.uploadedAt = rs.getLong("uploaded_at");
        record.mediaType = rs.getString("media_type");
        record.extension = rs.getString("extension");
        record.width = rs.getInt("width");
        record.height = rs.getInt("height");
        record.originalSize = rs.getLong("original_size");
        record.checksum = rs.getString("checksum");
        record.archivePath = rs.getString("archive_path");
        record.archiveEntry = rs.getString("archive_entry");
        record.thumbnailPath = rs.getString("thumbnail_path");
        record.status = rs.getString("status");
        return record;
    }
}
