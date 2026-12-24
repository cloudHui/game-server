package com.cloud.hub.web.account;

import java.io.File;
import java.sql.Connection;
import java.sql.SQLException;

import javax.annotation.PostConstruct;
import javax.annotation.PreDestroy;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import com.cloud.hub.storage.DataPathResolver;
import com.cloud.hub.storage.HubSqlitePool;

/**
 * 账号与 Web 业务共享数据库连接入口。
 * <p>
 * 底层委托给 {@link HubSqlitePool}，与 Lobby 及 Score 共享同一个 {@code data/lobby.db} HikariCP 连接池，
 * 消除重复建池与重复建表逻辑。
 *
 * @author cloud
 */
@Component
public class AccountDatabase {

    /** 账号数据库相对或绝对路径配置 */
    @Value("${account.db-path:data/lobby.db}")
    private String dbPath;

    /** 统一数据目录解析器 */
    private final DataPathResolver paths;
    /** 托管的共享 SQLite 连接池 */
    private volatile HubSqlitePool pool;

    /**
     * 构造账号数据库管理器。
     *
     * @param paths 数据路径解析器
     */
    public AccountDatabase(DataPathResolver paths) {
        this.paths = paths;
    }

    /**
     * 初始化或接入进程内共享 SQLite 连接池。
     */
    @PostConstruct
    public void init() {
        File dbFile = paths.resolve(dbPath).toFile();
        this.pool = HubSqlitePool.open(dbFile.getAbsolutePath());
    }

    /**
     * 获取已初始化的数据库连接。
     *
     * @return 数据库连接对象
     * @throws SQLException 获取连接失败或数据源未初始化时抛出
     */
    public Connection getConnection() throws SQLException {
        HubSqlitePool current = pool;
        if (current == null) {
            throw new SQLException("数据源尚未初始化");
        }
        return current.getConnection();
    }

    /**
     * 获取当前托管的共享连接池对象。
     *
     * @return 共享 SQLite 连接池
     */
    public HubSqlitePool getPool() {
        return pool;
    }

    /**
     * 优雅关闭共享数据库连接池。
     */
    @PreDestroy
    public void close() {
        HubSqlitePool current = pool;
        if (current != null) {
            current.close();
        }
    }
}
