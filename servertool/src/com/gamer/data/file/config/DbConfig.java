package com.gamer.data.file.config;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.logging.Level;
import java.util.logging.Logger;

import com.gamer.data.file.db.BlobParseRule;
import com.gamer.data.file.db.ConnectionConfig;

/**
 * WindowsTools 与 MCP 共用的数据库配置。
 * 连接和 BLOB 规则在 DbConfig.txt。jar 路径随 PathConfig 的工作区计算。
 */
public final class DbConfig {

    private static final Logger LOGGER = Logger.getLogger(DbConfig.class.getName());

    /** 数据库 Tab 懒加载用 common-proto.jar。 */
    public static String PROTO_JAR;

    /** protobuf-java 运行时 jar。 */
    public static String PROTOBUF_JAVA_JAR;

    /** MySQL JDBC 驱动 jar。 */
    public static String MYSQL_JAR;

    /** 查表默认每页行数。 */
    public static int ROW_LIMIT = 50;

    /** 本地 kingdom_game 连接别名（MCP target=local）。 */
    public static String ALIAS_LOCAL_GAME = "本地game";

    /** 测试服 kingdom_game 连接别名（MCP target=test）。 */
    public static String ALIAS_TEST_GAME = "测试服game";

    /** 当前连接。 */
    private static List<ConnectionConfig> connectionList = new ArrayList<ConnectionConfig>();

    /** 当前 BLOB 规则。 */
    private static List<BlobParseRule> blobRuleList = new ArrayList<BlobParseRule>();

    static {
        load();
    }

    private DbConfig() {}

    /**
     * 从 DbConfig.txt 装入。
     */
    public static void load() {
        PROTO_JAR = PathConfig.COMMON_DIR + "\\lib\\common-proto.jar";
        PROTOBUF_JAVA_JAR = PathConfig.COMMON_DIR + "\\lib\\protobuf-java-3.14.0.jar";
        MYSQL_JAR = PathConfig.SERVERTOOL_DIR + "\\lib\\mysql-connector-java-8.0.22.jar";
        String text;
        try {
            text = ConfigFiles.require("DbConfig.txt");
        } catch (IOException e) {
            throw new IllegalStateException(e.getMessage());
        }
        Map<String, List<String>> sections = ConfigFiles.sections(text);
        ROW_LIMIT = ConfigFiles.intValue(sections, "ROW_LIMIT", 50);
        if (ROW_LIMIT < 1) {
            ROW_LIMIT = 50;
        }
        ALIAS_LOCAL_GAME = ConfigFiles.value(sections, "ALIAS_LOCAL", "本地game");
        ALIAS_TEST_GAME = ConfigFiles.value(sections, "ALIAS_TEST", "测试服game");
        connectionList = buildConnections(table(sections, "connections", 6));
        blobRuleList = buildBlobRules(table(sections, "blobs", 3));
    }

    /**
     * 把当前连接和规则写回 DbConfig.txt。
     */
    public static void save() {
        StringBuilder sb = new StringBuilder();
        sb.append("# 数据库连接与 BLOB 规则。改完在 WindowsTools 点「重载配置」。\n");
        sb.append("# MCP 重启后读取同一文件。jar 路径不在这里，随 PathConfig 的工作区。\n");
        sb.append("# 连接列：别名、地址、端口、用户、密码、库名。BLOB 列：表、列、消息名。用制表符分隔。\n");
        sb.append("[value]\n");
        ConfigFiles.appendValue(sb, "ROW_LIMIT", String.valueOf(ROW_LIMIT));
        ConfigFiles.appendValue(sb, "ALIAS_LOCAL", ALIAS_LOCAL_GAME);
        ConfigFiles.appendValue(sb, "ALIAS_TEST", ALIAS_TEST_GAME);
        ConfigFiles.appendTable(sb, "connections", rowsOf(connectionRows()));
        ConfigFiles.appendTable(sb, "blobs", rowsOf(blobRows()));
        try {
            ConfigFiles.write(ConfigFiles.file("DbConfig.txt"), sb.toString());
        } catch (IOException e) {
            LOGGER.log(Level.WARNING, "写入 DbConfig.txt 失败", e);
        }
    }

    /**
     * @param sections 分段
     * @param name 段名
     * @param columns 列数
     * @return 表格，没有这段则为空
     */
    private static String[][] table(Map<String, List<String>> sections, String name, int columns) {
        return ConfigFiles.table(ConfigFiles.lines(sections, name), columns);
    }

    /**
     * @param rows 行列表
     * @return 二维数组
     */
    private static String[][] rowsOf(List<String[]> rows) {
        String[][] data = new String[rows.size()][];
        for (int i = 0; i < rows.size(); i++) {
            data[i] = rows.get(i);
        }
        return data;
    }

    /**
     * 用编辑结果替换当前连接。
     *
     * @param rows
     *            别名、地址、端口、用户、密码、库名
     */
    public static void setConnectionRows(String[][] rows) {
        connectionList = buildConnections(rows);
        save();
    }

    /**
     * @return 当前连接的行副本
     */
    public static List<String[]> connectionRows() {
        List<String[]> rows = new ArrayList<>();
        for (ConnectionConfig conn : connectionList) {
            rows.add(new String[]{conn.getAlias(), conn.getHost(), String.valueOf(conn.getPort()), conn.getUser(),
                    conn.getPassword(), conn.getDatabase()});
        }
        return rows;
    }

    /**
     * 用编辑结果替换当前 BLOB 规则。
     *
     * @param rows
     *            表、列、消息名
     */
    public static void setBlobRows(String[][] rows) {
        blobRuleList = buildBlobRules(rows);
        save();
    }

    /**
     * @return 当前 BLOB 规则的行副本
     */
    public static List<String[]> blobRows() {
        List<String[]> rows = new ArrayList<>();
        for (BlobParseRule rule : blobRuleList) {
            rows.add(new String[]{rule.getTable(), rule.getColumn(), rule.getProtoMsg()});
        }
        return rows;
    }

    /**
     * 解析一行连接。列不够或别名为空时返回 null。
     *
     * @param parts
     *            别名、地址、端口、用户、密码、库名
     * @return 连接
     */
    private static ConnectionConfig parseConnection(String[] parts) {
        if (parts == null || parts.length < 6) {
            return null;
        }
        ConnectionConfig conn = new ConnectionConfig();
        conn.setAlias(parts[0] == null ? "" : parts[0].trim());
        conn.setHost(parts[1] == null ? "" : parts[1].trim());
        String portText = parts[2] == null ? "" : parts[2].trim();
        try {
            conn.setPort(Integer.parseInt(portText));
        } catch (NumberFormatException e) {
            conn.setPort(3306);
        }
        conn.setUser(parts[3] == null ? "" : parts[3].trim());
        conn.setPassword(parts[4] == null ? "" : parts[4]);
        conn.setDatabase(parts[5] == null ? "" : parts[5].trim());
        if (conn.getAlias().isEmpty() || conn.getHost().isEmpty() || conn.getDatabase().isEmpty()) {
            return null;
        }
        return conn;
    }

    /**
     * 按别名从当前连接列表查找。
     *
     * @param alias
     *            连接别名
     * @return 连接；无则 null
     */
    public static ConnectionConfig findConnection(String alias) {
        if (alias == null) {
            return null;
        }
        for (ConnectionConfig conn : connectionList) {
            if (alias.equals(conn.getAlias())) {
                return conn;
            }
        }
        return null;
    }

    /**
     * @return 当前连接（跳过格式错误行）
     */
    public static List<ConnectionConfig> connections() {
        return connectionList;
    }

    /**
     * 按表.列查找 BLOB 规则。
     *
     * @param table
     *            表名
     * @param column
     *            列名
     * @return 规则；无则 null
     */
    public static BlobParseRule findBlobRule(String table, String column) {
        if (table == null || column == null) {
            return null;
        }
        String tableName = table.trim();
        String columnName = column.trim();
        for (BlobParseRule rule : blobRuleList) {
            if (tableName.equals(rule.getTable()) && columnName.equals(rule.getColumn())) {
                return rule;
            }
        }
        return null;
    }

    /**
     * @return 当前 BLOB 规则（跳过不完整行）
     */
    public static List<BlobParseRule> blobRules() {
        return blobRuleList;
    }

    /**
     * @param rows
     *            连接行
     * @return 解析后的列表
     */
    private static List<ConnectionConfig> buildConnections(String[][] rows) {
        List<ConnectionConfig> list = new ArrayList<>();
        if (rows == null) {
            return list;
        }
        for (String[] row : rows) {
            ConnectionConfig conn = parseConnection(row);
            if (conn != null) {
                list.add(conn);
            }
        }
        return list;
    }

    /**
     * @param rows
     *            规则行
     * @return 解析后的列表
     */
    private static List<BlobParseRule> buildBlobRules(String[][] rows) {
        List<BlobParseRule> list = new ArrayList<>();
        if (rows == null) {
            return list;
        }
        for (String[] row : rows) {
            BlobParseRule rule = parseBlobRule(row);
            if (rule != null) {
                list.add(rule);
            }
        }
        return list;
    }

    /**
     * 解析 BLOB 规则行：表、列、proto 消息名。
     *
     * @param row
     *            规则行
     * @return 规则；不完整时 null
     */
    private static BlobParseRule parseBlobRule(String[] row) {
        if (row == null || row.length < 3) {
            return null;
        }
        String table = row[0] == null ? "" : row[0].trim();
        String column = row[1] == null ? "" : row[1].trim();
        String protoMsg = row[2] == null ? "" : row[2].trim();
        if (table.isEmpty() || column.isEmpty() || protoMsg.isEmpty()) {
            return null;
        }
        return new BlobParseRule(table, column, protoMsg);
    }
}
