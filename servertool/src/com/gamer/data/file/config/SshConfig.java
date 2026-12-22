package com.gamer.data.file.config;

import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.logging.Level;
import java.util.logging.Logger;

import com.gamer.data.file.ssh.ShCmds;
import com.gamer.data.file.utils.SysFiles;

/**
 * 测服 SSH / 拉日志。连接和日志目录在 SshConfig.txt。
 * 密码与密钥二选一：密钥路径非空走密钥。
 */
public final class SshConfig {

    private static final Logger LOGGER = Logger.getLogger(SshConfig.class.getName());

    /** 远端暂存父目录。每次在其下建 pull-时间。 */
    public static final String STAGE = "/tmp/servertool-log";

    /** 默认勾选的日志源，逗号分隔。空表示都不勾。 */
    public static String KEEP_SOURCES = "";

    /** 界面可改的连接。 */
    private static final List<String[]> LIVE = new ArrayList<String[]>();
    /** 当前选中的连接。 */
    private static volatile String[] current;
    /** 各连接已保存的日志目录。 */
    private static final List<String[]> DIRS = new ArrayList<String[]>();

    /** 日志源短名与默认勾选。路径随当前连接的区服根变化，见 byId。 */
    public static Source[] SOURCES;

    static {
        load();
    }

    /**
     * 查日志源。
     */
    public static final class Source {
        /** 勾选/命令 id。 */
        public final String id;
        /** 勾选文案。 */
        public final String label;
        /** 默认勾选。 */
        public final boolean defaultOn;
        /** 远端日志目录。 */
        public final String logDir;
        /** 结果子目录名。 */
        public final String outName;
        /** nohup 目录；空则不扫。只收文件名 nohup*。 */
        public final String nohupDir;
        /** true 时该目录下所有文件都参与，不限 .log / .out。 */
        public final boolean resin;

        /**
         * @param id
         *            id
         * @param label
         *            文案
         * @param defaultOn
         *            默认
         * @param logDir
         *            日志目录
         * @param outName
         *            结果名
         * @param nohupDir
         *            nohup 目录，可空
         * @param resin
         *            是否 resin 目录
         */
        public Source(String id, String label, boolean defaultOn, String logDir, String outName, String nohupDir,
            boolean resin) {
            this.id = id;
            this.label = label;
            this.defaultOn = defaultOn;
            this.logDir = logDir;
            this.outName = outName;
            this.nohupDir = nohupDir;
            this.resin = resin;
        }
    }

    private SshConfig() {}

    /**
     * 从 SshConfig.txt 装入。
     */
    public static void load() {
        String keepName = current == null ? null : current[0];
        String text;
        try {
            text = ConfigFiles.require("SshConfig.txt");
        } catch (IOException e) {
            throw new IllegalStateException(e.getMessage());
        }
        LIVE.clear();
        DIRS.clear();
        Map<String, List<String>> sections = ConfigFiles.sections(text);
        KEEP_SOURCES = ConfigFiles.value(sections, "KEEP_SOURCES", "");
        addRows(LIVE, table(sections, "servers", 7));
        addRows(DIRS, table(sections, "dirs", 4));
        selectNamed(keepName);
        SOURCES = buildSources(rootOf(current), true);
    }

    /**
     * 写回 SshConfig.txt。
     */
    public static void save() {
        StringBuilder sb = new StringBuilder();
        sb.append("# 测服 SSH 与拉日志目录。改完在 WindowsTools 点「重载配置」。\n");
        sb.append("# KEEP_SOURCES 是逗号分隔的默认勾选，空表示都不勾。\n");
        sb.append("# 连接列：名字、地址、端口、用户、密码、密钥、区服根。目录列：连接、服务、日志目录、nohup。用制表符分隔。\n");
        sb.append("[value]\n");
        ConfigFiles.appendValue(sb, "KEEP_SOURCES", KEEP_SOURCES);
        ConfigFiles.appendTable(sb, "servers", grid());
        ConfigFiles.appendTable(sb, "dirs", dirGrid());
        try {
            ConfigFiles.write(ConfigFiles.file("SshConfig.txt"), sb.toString());
        } catch (IOException e) {
            LOGGER.log(Level.WARNING, "写入 SshConfig.txt 失败", e);
        }
    }

    /**
     * @param target 目标列表
     * @param rows 来源
     */
    private static void addRows(List<String[]> target, String[][] rows) {
        if (rows == null) {
            return;
        }
        for (int i = 0; i < rows.length; i++) {
            target.add(rows[i].clone());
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
     * 尽量保持原来选中的连接名。
     *
     * @param name 原名字
     */
    private static void selectNamed(String name) {
        for (int i = 0; i < LIVE.size(); i++) {
            if (LIVE.get(i)[0].equals(name)) {
                current = LIVE.get(i).clone();
                return;
            }
        }
        if (LIVE.isEmpty()) {
            current = new String[] {"", "", "22", "", "", "", ""};
            return;
        }
        current = LIVE.get(0).clone();
    }

    /**
     * @return 日志目录表
     */
    private static String[][] dirGrid() {
        String[][] rows = new String[DIRS.size()][];
        for (int i = 0; i < DIRS.size(); i++) {
            rows[i] = DIRS.get(i).clone();
        }
        return rows;
    }

    /**
     * 当前用户目录下的 {@code .ssh}。选择密钥时以此为起始目录，配置里不写本机用户名。
     *
     * @return 用户主目录下的 .ssh
     */
    public static File sshDir() {
        return SysFiles.home(".ssh");
    }

    /**
     * 配置中的密钥还原成实际文件。绝对路径原样使用；文件名拼到用户目录 {@code .ssh} 下。
     *
     * @param stored
     *            配置里的密钥，可为空、文件名或绝对路径
     * @return 实际路径；空配置返回空串
     */
    public static String resolveKey(String stored) {
        if (stored == null || stored.trim().isEmpty()) {
            return "";
        }
        File file = new File(stored.trim());
        if (file.isAbsolute()) {
            return file.getPath();
        }
        return new File(sshDir(), stored.trim()).getPath();
    }

    /**
     * 选中的密钥写回配置。就在用户 {@code .ssh} 下时只保留文件名，其它位置保留绝对路径。
     *
     * @param selected
     *            文件选择框选中的密钥
     * @return 写入配置的值
     */
    public static String storeKey(File selected) {
        File parent = selected.getParentFile();
        if (parent != null && parent.getAbsolutePath().equalsIgnoreCase(sshDir().getAbsolutePath())) {
            return selected.getName();
        }
        return selected.getAbsolutePath();
    }

    /**
     * 换成界面编辑后的连接，并选中第一条。只改名时保留该连接的日志目录。
     *
     * @param rows
     *            行；至少一行
     */
    public static void replace(String[][] rows) {
        // 从旧快照生成新记录，避免交换名称时连锁改名；删除行后也不能按行号对应。
        List<String[]> previous = copyDirs();
        DIRS.clear();
        for (String[] row : rows) {
            String from = previousName(row);
            for (String[] dir : previous) {
                if (from.equals(dir[0])) {
                    String[] copy = dir.clone();
                    copy[0] = row[0];
                    DIRS.add(copy);
                }
            }
        }
        LIVE.clear();
        for (String[] row : rows) {
            LIVE.add(row.clone());
        }
        current = LIVE.get(0).clone();
        SOURCES = buildSources(rootOf(current), true);
        save();
    }

    /**
     * @return 连接副本，给编辑框用
     */
    public static String[][] grid() {
        String[][] rows = new String[LIVE.size()][];
        for (int i = 0; i < LIVE.size(); i++) {
            rows[i] = LIVE.get(i).clone();
        }
        return rows;
    }

    /**
     * @return 连接副本列表
     */
    public static List<String[]> copyRows() {
        List<String[]> rows = new ArrayList<>();
        for (String[] strings : LIVE) {
            rows.add(strings.clone());
        }
        return rows;
    }

    /**
     * 选中一条连接。已保存的日志目录优先，否则按这条的区服根计算。
     *
     * @param index
     *            下标
     */
    public static void select(int index) {
        current = LIVE.get(index).clone();
    }

    /**
     * @return 当前连接的名字
     */
    public static String currentName() {
        return current[0];
    }

    /**
     * @param id
     *            源 id
     * @return 按当前区服根拼好的源
     */
    public static Source byId(String id) {
        Source[] now = sourcesNow();
        for (Source source : now) {
            if (source.id.equals(id)) {
                return source;
            }
        }
        throw new IllegalArgumentException("未知源: " + id);
    }

    /**
     * @return 当前区服根对应的日志源
     */
    public static Source[] sourcesNow() {
        return buildSources(rootOf(current), false);
    }

    /**
     * 当前连接下这个服务的目录。有保存记录就用记录，空 nohup 也算保存。
     *
     * @param id
     *            服务
     * @param fallback
     *            没有记录时的默认目录
     * @param log
     *            true 取日志目录，false 取 nohup
     * @return 目录，可空
     */
    public static String dir(String id, String fallback, boolean log) {
        String server = currentName();
        for (int i = 0; i < DIRS.size(); i++) {
            String[] row = DIRS.get(i);
            if (server.equals(row[0]) && id.equals(row[1])) {
                String value = log ? row[2] : row[3];
                return value == null ? "" : value;
            }
        }
        return fallback == null ? "" : fallback;
    }

    /**
     * 记下某台连接这个服务的两个目录。
     *
     * @param server
     *            连接名
     * @param id
     *            服务
     * @param logDir
     *            日志目录
     * @param nohupDir
     *            nohup 目录，可空
     * @return 和原来不同
     */
    public static boolean saveDir(String server, String id, String logDir, String nohupDir) {
        String log = logDir == null ? "" : logDir.trim();
        String nohup = nohupDir == null ? "" : nohupDir.trim();
        for (int i = 0; i < DIRS.size(); i++) {
            String[] row = DIRS.get(i);
            if (server.equals(row[0]) && id.equals(row[1])) {
                if (log.equals(row[2]) && nohup.equals(row[3])) {
                    return false;
                }
                row[2] = log;
                row[3] = nohup;
                save();
                return true;
            }
        }
        DIRS.add(new String[] {server, id, log, nohup});
        save();
        return true;
    }

    /**
     * @return 日志目录副本
     */
    public static List<String[]> copyDirs() {
        List<String[]> rows = new ArrayList<>();
        for (int i = 0; i < DIRS.size(); i++) {
            rows.add(DIRS.get(i).clone());
        }
        return rows;
    }

    /**
     * 按除名字外的配置识别改名。没有唯一匹配时沿用当前名字，不猜测目录归属。
     *
     * @param row
     *            编辑后的连接
     * @return 原目录所属的连接名
     */
    private static String previousName(String[] row) {
        String[] values = row.clone();
        String matched = null;
        for (String[] old : LIVE) {
            values[0] = old[0];
            if (Arrays.equals(old, values)) {
                if (old[0].equals(row[0]) || matched != null) {
                    return row[0];
                }
                matched = old[0];
            }
        }
        return matched == null ? row[0] : matched;
    }

    /**
     * 本次进程连接参数，取当前选中的测服。
     */
    public static final class Conn {
        /** 地址。 */
        public final String host;
        /** 端口。 */
        public final int port;
        /** 用户。 */
        public final String user;
        /** 密码；密钥非空时忽略。 */
        public final String pass;
        /** 私钥路径。 */
        public final String key;

        /**
         * @param host
         *            地址
         * @param port
         *            端口
         * @param user
         *            用户
         * @param pass
         *            密码
         * @param key
         *            密钥路径
         */
        public Conn(String host, int port, String user, String pass, String key) {
            this.host = host;
            this.port = port;
            this.user = user;
            this.pass = pass == null ? "" : pass;
            this.key = resolveKey(key);
        }

        /**
         * @return 密钥路径非空则走密钥
         */
        public boolean useKey() {
            return !key.trim().isEmpty();
        }

        /**
         * @return 日志用简述，不含密码
         */
        public String brief() {
            return user + "@" + host + ":" + port + (useKey() ? " 密钥" : " 密码");
        }

        /**
         * @return 当前选中连接
         */
        public static Conn defaults() {
            String[] row = current;
            return new Conn(row[1], portOf(row[2]), row[3], row[4], row[5]);
        }
    }

    /**
     * 按区服根拼日志源。game/world/common 的 nohup 跟区服根，其余目录固定。
     *
     * @param root
     *            区服根
     * @param defaults
     *            是否带上默认勾选
     * @return 源
     */
    private static Source[] buildSources(String root, boolean defaults) {
        String zone = "/data/log/" + zoneOf(root) + "/";
        return new Source[] {
            source("game", "game", defaults, zone + "gameserver", "gameserver", root + "/gameserver", false),
            source("world", "world", defaults, zone + "worldserver", "worldserver", root + "/worldserver", false),
            source("common", "common", defaults, zone + "commonserver", "commonserver", root + "/commonserver", false),
            source("login", "login", defaults, "/data/log/loginserver", "loginserver", "", false),
            source("upload", "upload", defaults, "/data/log/uploadserver", "uploadserver", "", false),
            source("websrv", "websrv", defaults, "/data/log/webserver", "webserver", "", false),
            source("central", "central", defaults, "/data/log/centralserver", "centralserver",
                "/data/server/centralserver", false),
            source("resin", "resin", defaults, "/data/resin/log", "resin", "", true)};
    }

    /**
     * 一条日志源。默认勾选看 {@link #KEEP_SOURCES}。
     *
     * @param id
     *            id
     * @param label
     *            文案
     * @param defaults
     *            是否应用默认勾选
     * @param logDir
     *            日志目录
     * @param outName
     *            包内目录名
     * @param nohupDir
     *            nohup 目录，可空
     * @param resin
     *            resin 目录
     * @return 源
     */
    private static Source source(String id, String label, boolean defaults, String logDir, String outName,
        String nohupDir, boolean resin) {
        return new Source(id, label, defaults && listed(id), logDir, outName, nohupDir, resin);
    }

    /**
     * 空区服根按 90001。
     *
     * @param row
     *            连接行的区服根
     * @return 无尾斜杠的根
     */
    private static String rootOf(String[] row) {
        String root = row == null || row.length < 7 || row[6] == null ? "" : row[6].trim();
        if (root.isEmpty()) {
            return "/data/server/90001";
        }
        return root.endsWith("/") ? root.substring(0, root.length() - 1) : root;
    }

    /**
     * 区服根最后一段当作区号。
     *
     * @param root
     *            区服根
     * @return 区号
     */
    private static String zoneOf(String root) {
        int slash = root.lastIndexOf('/');
        String zone = slash < 0 ? root : root.substring(slash + 1);
        return zone.isEmpty() ? "90001" : zone;
    }

    /**
     * 逗号分隔的 id 里是否包含这一项。
     *
     * @param id id
     * @return 包含
     */
    private static boolean listed(String id) {
        String[] parts = SshConfig.KEEP_SOURCES.split(",");
        for (String part : parts) {
            if (id.equals(part.trim())) {
                return true;
            }
        }
        return false;
    }

    /**
     * 端口，非法时用 22。
     *
     * @param text
     *            端口文本
     * @return 端口
     */
    private static int portOf(String text) {
        try {
            int port = Integer.parseInt(text);
            return port > 0 && port <= 65535 ? port : 22;
        } catch (NumberFormatException e) {
            return 22;
        }
    }

    /** @return 本机 Desktop/log */
    public static File localLog() {
        return SysFiles.home("Desktop/log");
    }

    /**
     * 校验结果在输出目录下，返回单层文件/目录名。
     *
     * @param remote
     *            远端结果路径
     * @param outputDir
     *            远端输出根
     * @return 本次结果名
     */
    public static String exportName(String remote, String outputDir) {
        String root = ShCmds.trimSlash(outputDir);
        String path = ShCmds.trimSlash(remote);
        if (path.equals(root)) {
            int slash = path.lastIndexOf('/');
            return slash < 0 ? path : path.substring(slash + 1);
        }
        String prefix = root + "/";
        if (!path.startsWith(prefix)) {
            throw new IllegalArgumentException("结果不在约定目录: " + outputDir);
        }
        String name = path.substring(prefix.length());
        if (name.isEmpty() || name.indexOf('/') >= 0 || name.contains("..")) {
            throw new IllegalArgumentException("结果名无效");
        }
        return name;
    }
}
