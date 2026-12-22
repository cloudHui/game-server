package com.gamer.data.file.db;

import java.sql.Connection;
import java.sql.Driver;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.ResultSetMetaData;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Properties;

import com.gamer.data.util.IoUtils;

/**
 * 基于外挂 mysql jar 的 JDBC 客户端。浏览只拼固定 SQL；{@link #run} 执行已经检查过的语句。
 */
public final class JdbcClient {

    /** 单条 SQL 超时秒数 */
    private static final int QUERY_TIMEOUT_SEC = 30;

    /** 行数据：列名 → 单元格值（BLOB 为 byte[]，其余为 Object） */
    public static final class RowData {
        /** 列值 */
        private final Map<String, Object> values = new LinkedHashMap<>();

        /**
         * @param column
         *            列名
         * @param value
         *            值
         */
        public void put(String column, Object value) {
            values.put(column, value);
        }

        /**
         * @param column
         *            列名
         * @return 值
         */
        public Object get(String column) {
            return values.get(column);
        }
    }

    /** 分页查询结果 */
    public static final class QueryResult {
        /** 列名 */
        private final List<String> columns = new ArrayList<>();

        /** 行数据 */
        private final List<RowData> rows = new ArrayList<>();

        /** 满足条件的总行数 */
        private long totalCount;

        /**
         * @return 列名
         */
        public List<String> getColumns() {
            return columns;
        }

        /**
         * @return 行
         */
        public List<RowData> getRows() {
            return rows;
        }

        /**
         * @return 总行数
         */
        public long getTotalCount() {
            return totalCount;
        }

        /**
         * @param totalCount
         *            总行数
         */
        public void setTotalCount(long totalCount) {
            this.totalCount = totalCount;
        }
    }

    /** 单条语句的执行结果。查询时 {@link #table} 有值。 */
    public static final class Exec {
        /** 查询结果，非查询为 null */
        private QueryResult table;
        /** 影响行数，查询时为 -1 */
        private int updateCount = -1;
        /** 查询行数超过上限 */
        private boolean truncated;

        /**
         * @return 是否查询结果
         */
        public boolean query() {
            return table != null;
        }

        /**
         * @return 查询结果
         */
        public QueryResult table() {
            return table;
        }

        /**
         * @return 影响行数
         */
        public int updateCount() {
            return updateCount;
        }

        /**
         * @return 是否截断
         */
        public boolean truncated() {
            return truncated;
        }
    }

    /**
     * 测试连接是否可用。
     *
     * @param config
     *            连接配置
     * @param mysqlLoader
     *            mysql ClassLoader
     * @throws Exception
     *             连接失败
     */
    public void testConnection(ConnectionConfig config, ClassLoader mysqlLoader) throws Exception {
        Connection conn = openConnection(config, mysqlLoader);
        conn.close();
    }

    /**
     * 执行单值查询，无行返回 null。
     */
    public Object queryScalar(ConnectionConfig config, ClassLoader mysqlLoader, String sql, Object... params)
        throws Exception {
        Connection conn = null;
        PreparedStatement ps = null;
        ResultSet rs = null;
        try {
            conn = openConnection(config, mysqlLoader);
            ps = prepare(conn, sql, params);
            rs = ps.executeQuery();
            return rs.next() ? rs.getObject(1) : null;
        } finally {
            IoUtils.closeQuietly(rs, ps, conn);
        }
    }

    /**
     * 表名和表注释。注释来自 information_schema，没有权限时为空串。
     */
    public static final class TableInfo {
        /** 表名 */
        private final String name;
        /** 表注释，没有时为空串 */
        private final String comment;

        /**
         * @param name
         *            表名
         * @param comment
         *            表注释
         */
        public TableInfo(String name, String comment) {
            this.name = name;
            this.comment = comment == null ? "" : comment;
        }

        /**
         * @return 表名
         */
        public String getName() {
            return name;
        }

        /**
         * @return 表注释
         */
        public String getComment() {
            return comment;
        }
    }

    /**
     * 列出当前库的表名和注释。注释查询失败或没有结果时退回 SHOW TABLES，注释为空。
     *
     * @param config
     *            连接配置
     * @param mysqlLoader
     *            mysql ClassLoader
     * @return 表信息
     * @throws Exception
     *             查询失败
     */
    public List<TableInfo> listTableInfos(ConnectionConfig config, ClassLoader mysqlLoader) throws Exception {
        Connection conn = null;
        Statement st = null;
        ResultSet rs = null;
        try {
            conn = openConnection(config, mysqlLoader);
            List<TableInfo> commented = readComments(conn, config.getDatabase());
            if (commented != null && !commented.isEmpty()) {
                return commented;
            }
            st = conn.createStatement();
            st.setQueryTimeout(QUERY_TIMEOUT_SEC);
            rs = st.executeQuery("SHOW TABLES");
            List<TableInfo> tables = new ArrayList<>();
            while (rs.next()) {
                String name = rs.getString(1);
                if (name != null && !name.isEmpty()) {
                    tables.add(new TableInfo(name, ""));
                }
            }
            return tables;
        } finally {
            IoUtils.closeQuietly(rs, st, conn);
        }
    }

    /**
     * 读 information_schema 的表注释。失败返回 null，调用方改走 SHOW TABLES。
     *
     * @param conn
     *            已打开的连接
     * @param database
     *            库名
     * @return 表信息；查询失败时 null
     */
    private List<TableInfo> readComments(Connection conn, String database) {
        PreparedStatement ps = null;
        ResultSet rs = null;
        try {
            ps = conn.prepareStatement("SELECT TABLE_NAME, TABLE_COMMENT FROM information_schema.TABLES "
                + "WHERE TABLE_SCHEMA = ? AND TABLE_TYPE IN ('BASE TABLE', 'VIEW') ORDER BY TABLE_NAME");
            ps.setQueryTimeout(QUERY_TIMEOUT_SEC);
            ps.setString(1, database);
            rs = ps.executeQuery();
            List<TableInfo> list = new ArrayList<>();
            while (rs.next()) {
                String name = rs.getString(1);
                if (name == null || name.isEmpty()) {
                    continue;
                }
                String comment = rs.getString(2);
                if (comment != null) {
                    comment = comment.replace('\r', ' ').replace('\n', ' ').trim();
                }
                list.add(new TableInfo(name, comment));
            }
            return list;
        } catch (Exception e) {
            return null;
        } finally {
            IoUtils.closeQuietly(rs, ps);
        }
    }

    /**
     * 列出这个账号能看到的库。不包含 information_schema、mysql、performance_schema、sys。
     *
     * @param config
     *            连接配置，库名可空
     * @param mysqlLoader
     *            mysql ClassLoader
     * @return 库名
     * @throws Exception
     *             查询失败
     */
    public List<String> listDatabases(ConnectionConfig config, ClassLoader mysqlLoader) throws Exception {
        List<String> names = new ArrayList<>();
        Connection conn = null;
        Statement st = null;
        ResultSet rs = null;
        try {
            conn = openConnection(config.forDatabase(""), mysqlLoader);
            st = conn.createStatement();
            st.setQueryTimeout(QUERY_TIMEOUT_SEC);
            rs = st.executeQuery("SHOW DATABASES");
            while (rs.next()) {
                String name = rs.getString(1);
                if (name == null || name.isEmpty() || systemSchema(name)) {
                    continue;
                }
                names.add(name);
            }
        } finally {
            IoUtils.closeQuietly(rs, st, conn);
        }
        return names;
    }

    /**
     * @param name
     *            库名
     * @return 是否系统库
     */
    private static boolean systemSchema(String name) {
        return "information_schema".equalsIgnoreCase(name) || "mysql".equalsIgnoreCase(name)
            || "performance_schema".equalsIgnoreCase(name) || "sys".equalsIgnoreCase(name);
    }

    /**
     * 分页查询表数据（可选 WHERE 条件）。
     *
     * @param config
     *            连接配置
     * @param mysqlLoader
     *            mysql ClassLoader
     * @param table
     *            表名
     * @param filter
     *            筛选条件，可为 null
     * @param orderBy
     *            排序列，空则不排序
     * @param offset
     *            偏移
     * @param limit
     *            每页条数
     * @return 查询结果（含 totalCount）
     * @throws Exception
     *             查询失败
     */
    public QueryResult queryTablePage(ConnectionConfig config, ClassLoader mysqlLoader, String table,
                                      QueryFilter filter, String orderBy, int offset, int limit) throws Exception {
        if (!WhereBuilder.isSafeIdentifier(table)) {
            throw new IllegalArgumentException("非法表名: " + table);
        }
        if (offset < 0 || limit <= 0) {
            throw new IllegalArgumentException("非法分页参数");
        }
        WhereBuilder.WhereClause where = WhereBuilder.build(filter);
        String orderSql = orderSql(orderBy);
        QueryResult result = new QueryResult();
        Connection conn = null;
        try {
            conn = openConnection(config, mysqlLoader);
            result.setTotalCount(countRows(conn, table, where));
            loadPageRows(conn, table, where, orderSql, offset, limit, result);
        } finally {
            IoUtils.closeQuietly(conn);
        }
        return result;
    }

    /**
     * 列类型和注释，给表头第二行用。查不到时返回空表。
     *
     * @param config
     *            连接
     * @param mysqlLoader
     *            mysql ClassLoader
     * @param table
     *            表名
     * @return 列名 → 类型和注释
     * @throws Exception
     *             表名非法或连接失败
     */
    public Map<String, String> columnTips(ConnectionConfig config, ClassLoader mysqlLoader, String table)
        throws Exception {
        if (!WhereBuilder.isSafeIdentifier(table)) {
            throw new IllegalArgumentException("非法表名: " + table);
        }
        Map<String, String> tips = new LinkedHashMap<>();
        Connection conn = null;
        PreparedStatement ps = null;
        ResultSet rs = null;
        try {
            conn = openConnection(config, mysqlLoader);
            ps = conn.prepareStatement("SELECT COLUMN_NAME, COLUMN_TYPE, COLUMN_COMMENT FROM information_schema.COLUMNS "
                + "WHERE TABLE_SCHEMA = ? AND TABLE_NAME = ? ORDER BY ORDINAL_POSITION");
            ps.setQueryTimeout(QUERY_TIMEOUT_SEC);
            ps.setString(1, config.getDatabase());
            ps.setString(2, table);
            rs = ps.executeQuery();
            while (rs.next()) {
                String name = rs.getString(1);
                if (name == null || name.isEmpty()) {
                    continue;
                }
                String type = rs.getString(2);
                String comment = rs.getString(3);
                StringBuilder tip = new StringBuilder(type == null ? "" : type);
                if (comment != null && !comment.trim().isEmpty()) {
                    if (tip.length() > 0) {
                        tip.append(" · ");
                    }
                    tip.append(comment.replace('\r', ' ').replace('\n', ' ').trim());
                }
                tips.put(name, tip.toString());
            }
        } finally {
            IoUtils.closeQuietly(rs, ps, conn);
        }
        return tips;
    }

    /**
     * @param orderBy
     *            排序列，空则不排序
     * @return ORDER BY 片段
     */
    private static String orderSql(String orderBy) {
        if (orderBy == null || orderBy.trim().isEmpty()) {
            return "";
        }
        if (!WhereBuilder.isSafeIdentifier(orderBy)) {
            throw new IllegalArgumentException("非法排序列: " + orderBy);
        }
        return " ORDER BY `" + orderBy.trim() + "`";
    }

    /**
     * 统计满足条件的行数。
     */
    private long countRows(Connection conn, String table, WhereBuilder.WhereClause where) throws Exception {
        String sql = "SELECT COUNT(*) FROM `" + table + "`" + where.getSql();
        PreparedStatement ps = null;
        ResultSet rs = null;
        try {
            ps = prepare(conn, sql, where.getParams().toArray());
            rs = ps.executeQuery();
            return rs.next() ? rs.getLong(1) : 0;
        } finally {
            IoUtils.closeQuietly(rs, ps);
        }
    }

    /**
     * 读取一页数据。
     */
    private void loadPageRows(Connection conn, String table, WhereBuilder.WhereClause where, String orderSql,
                              int offset, int limit, QueryResult result) throws Exception {
        String sql = "SELECT * FROM `" + table + "`" + where.getSql() + orderSql + " LIMIT " + offset + "," + limit;
        PreparedStatement ps = null;
        ResultSet rs = null;
        try {
            ps = prepare(conn, sql, where.getParams().toArray());
            rs = ps.executeQuery();
            ResultSetMetaData meta = rs.getMetaData();
            int columnCount = meta.getColumnCount();
            for (int i = 1; i <= columnCount; i++) {
                result.columns.add(meta.getColumnLabel(i));
            }
            while (rs.next()) {
                RowData row = new RowData();
                for (int i = 1; i <= columnCount; i++) {
                    String col = result.columns.get(i - 1);
                    int type = meta.getColumnType(i);
                    row.put(col, isBinaryType(type) ? rs.getBytes(i) : rs.getObject(i));
                }
                result.rows.add(row);
            }
        } finally {
            IoUtils.closeQuietly(rs, ps);
        }
    }

    /**
     * 打开连接，由调用方关闭。
     *
     * @param config
     *            连接配置
     * @param mysqlLoader
     *            mysql ClassLoader
     * @return 连接
     * @throws Exception
     *             连接失败
     */
    public Connection open(ConnectionConfig config, ClassLoader mysqlLoader) throws Exception {
        return openConnection(config, mysqlLoader);
    }

    /**
     * 执行一条已经检查过的语句。查询最多保留 maxRows 行。
     *
     * @param conn
     *            连接
     * @param sql
     *            单条语句，不含分号
     * @param maxRows
     *            查询行数上限
     * @return 执行结果
     * @throws Exception
     *             执行失败
     */
    public Exec run(Connection conn, String sql, int maxRows) throws Exception {
        if (maxRows <= 0) {
            throw new IllegalArgumentException("非法行数上限");
        }
        Statement st = null;
        ResultSet rs = null;
        try {
            st = conn.createStatement();
            st.setQueryTimeout(QUERY_TIMEOUT_SEC);
            st.setMaxRows(maxRows + 1);
            boolean query = st.execute(sql);
            Exec exec = new Exec();
            if (!query) {
                exec.updateCount = st.getUpdateCount();
                return exec;
            }
            rs = st.getResultSet();
            if (rs == null) {
                exec.updateCount = st.getUpdateCount();
                return exec;
            }
            exec.table = new QueryResult();
            fill(rs, exec.table, maxRows, exec);
            return exec;
        } finally {
            IoUtils.closeQuietly(rs, st);
        }
    }

    /**
     * 把结果集写入 QueryResult，多读一行用来判断是否截断。
     */
    private void fill(ResultSet rs, QueryResult result, int maxRows, Exec exec) throws Exception {
        ResultSetMetaData meta = rs.getMetaData();
        int columnCount = meta.getColumnCount();
        for (int i = 1; i <= columnCount; i++) {
            result.columns.add(uniqueLabel(result.columns, meta.getColumnLabel(i)));
        }
        while (rs.next()) {
            if (result.rows.size() == maxRows) {
                exec.truncated = true;
                break;
            }
            RowData row = new RowData();
            for (int i = 1; i <= columnCount; i++) {
                int type = meta.getColumnType(i);
                Object value = isBinaryType(type) ? rs.getBytes(i) : rs.getObject(i);
                row.put(result.columns.get(i - 1), value);
            }
            result.rows.add(row);
        }
    }

    /**
     * 同名列追加序号，避免 Map 覆盖。
     */
    private String uniqueLabel(List<String> columns, String label) {
        String name = label;
        int n = 2;
        while (columns.contains(name)) {
            name = label + " (" + n + ")";
            n++;
        }
        return name;
    }

    /**
     * 创建带超时与参数的 PreparedStatement。
     */
    private PreparedStatement prepare(Connection conn, String sql, Object[] params) throws Exception {
        PreparedStatement ps = conn.prepareStatement(sql);
        ps.setQueryTimeout(QUERY_TIMEOUT_SEC);
        if (params != null) {
            for (int i = 0; i < params.length; i++) {
                ps.setObject(i + 1, params[i]);
            }
        }
        return ps;
    }

    /**
     * 是否二进制列类型。
     */
    private boolean isBinaryType(int type) {
        return type == java.sql.Types.BLOB || type == java.sql.Types.BINARY || type == java.sql.Types.VARBINARY
            || type == java.sql.Types.LONGVARBINARY;
    }

    /**
     * 通过外挂 Driver 打开连接。
     */
    private Connection openConnection(ConnectionConfig config, ClassLoader mysqlLoader) throws Exception {
        Class<?> driverClass = Class.forName("com.mysql.cj.jdbc.Driver", true, mysqlLoader);
        Driver driver = (Driver) driverClass.getDeclaredConstructor().newInstance();
        Properties props = new Properties();
        props.put("user", config.getUser());
        props.put("password", config.getPassword());
        Connection conn = driver.connect(config.buildJdbcUrl(), props);
        if (conn == null) {
            throw new IllegalStateException("无法建立连接: " + config.summary());
        }
        return conn;
    }

}
