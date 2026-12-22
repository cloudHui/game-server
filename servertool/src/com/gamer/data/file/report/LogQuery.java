package com.gamer.data.file.report;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

import com.gamer.data.file.config.SshConfig;

/**
 * 一次列日志或下载的参数。日期留空时在 {@link Draft#build()} 里补成昨天到今天。
 */
public final class LogQuery {

    /** 文件名日期起，yyyy-MM-dd。 */
    public final String from;
    /** 文件名日期止，yyyy-MM-dd。 */
    public final String to;
    /** 内容关键字，同一行都要包含。 */
    public final List<String> keywords;
    /** 勾选的服务目录。 */
    public final List<Root> roots;
    /** 列出时的连接快照，下载沿用，避免切服后使用另一台服务器。 */
    public final SshConfig.Conn conn;
    /** 远端暂存父目录。 */
    public final String stage;
    /** 本机下载目录。 */
    public final String localDir;
    /** 下载后做活跃统计。 */
    public final boolean stats;

    /**
     * @param from
     *            起，可空
     * @param to
     *            止，可空
     * @param keywords
     *            关键字
     * @param roots
     *            服务
     * @param conn
     *            列出时的连接
     * @param stage
     *            暂存父目录
     * @param localDir
     *            本机目录
     * @param stats
     *            活跃统计
     */
    private LogQuery(String from, String to, List<String> keywords, List<Root> roots, SshConfig.Conn conn, String stage,
        String localDir, boolean stats) {
        String[] range = range(from, to);
        this.from = range[0];
        this.to = range[1];
        this.keywords = keywords;
        this.roots = roots;
        this.conn = conn;
        this.stage = dir(stage);
        this.localDir = localDir == null ? "" : localDir.trim();
        this.stats = stats;
        if (this.roots.isEmpty()) {
            throw new IllegalArgumentException("请勾选服务");
        }
        for (Root root : this.roots) {
            if (root.logDir.contains("..") || root.extra.contains("..")) {
                throw new IllegalArgumentException("目录不能包含 ..");
            }
            if (root.logDir.isEmpty() && root.extra.isEmpty()) {
                throw new IllegalArgumentException("日志目录未填");
            }
        }
        if (this.stage.contains("..") || !this.stage.startsWith("/")) {
            throw new IllegalArgumentException("结果目录无效");
        }
        if (this.localDir.isEmpty()) {
            throw new IllegalArgumentException("本机目录未填");
        }
    }

    /**
     * 一个服务的日志目录和 nohup 目录。
     */
    public static final class Root {
        /** 包内第一层目录名。 */
        public final String out;
        /** 统一日志或 resin 目录。 */
        public final String logDir;
        /** nohup 目录，可空。 */
        public final String extra;
        /** resin 目录里所有文件都参与。 */
        public final boolean resin;

        /**
         * @param out
         *            包内目录
         * @param logDir
         *            日志目录
         * @param extra
         *            nohup 目录
         * @param resin
         *            是否 resin
         */
        public Root(String out, String logDir, String extra, boolean resin) {
            this.out = out;
            this.logDir = dir(logDir);
            this.extra = dir(extra);
            this.resin = resin;
        }
    }

    /**
     * 界面读完后的可变稿，校验放在 {@link #build()}。
     */
    public static final class Draft {
        /** 起。 */
        public String from = "";
        /** 止。 */
        public String to = "";
        /** 关键字。 */
        public List<String> keywords = new ArrayList<>();
        /** 服务。 */
        public List<Root> roots = new ArrayList<>();
        /** 界面线程读取的连接快照。 */
        public SshConfig.Conn conn;
        /** 暂存父目录。 */
        public String stage = "";
        /** 本机目录。 */
        public String localDir = "";
        /** 活跃统计。 */
        public boolean stats;

        /**
         * @return 校验后的查询
         */
        public LogQuery build() {
            return new LogQuery(from, to, keywords, roots, conn, stage, localDir, stats);
        }
    }

    /**
     * 空格分词。
     *
     * @param text
     *            条件框
     * @return 关键字
     */
    public static List<String> words(String text) {
        List<String> words = new ArrayList<>();
        if (text == null || text.trim().isEmpty()) {
            return words;
        }
        String[] parts = text.trim().split("\\s+");
        Collections.addAll(words, parts);
        return words;
    }

    /**
     * 留空则昨天到今天。已填的必须是 yyyy-MM-dd。
     *
     * @param from
     *            起
     * @param to
     *            止
     * @return 起、止
     */
    private static String[] range(String from, String to) {
        LocalDate end = to == null || to.isEmpty() ? LocalDate.now() : day(to);
        LocalDate start = from == null || from.isEmpty() ? end.minusDays(1) : day(from);
        if (start.isAfter(end)) {
            throw new IllegalArgumentException("起始日期不能晚于结束日期");
        }
        return new String[] {start.toString(), end.toString()};
    }

    /**
     * @param text
     *            日期
     * @return 日期
     */
    private static LocalDate day(String text) {
        if (!text.matches("[0-9]{4}-[0-9]{2}-[0-9]{2}")) {
            throw new IllegalArgumentException("日期请填 yyyy-MM-dd，留空则为昨天到今天");
        }
        return LocalDate.parse(text);
    }

    /**
     * 去掉尾部斜杠。空串保持空。
     *
     * @param text
     *            目录
     * @return 目录
     */
    private static String dir(String text) {
        if (text == null) {
            return "";
        }
        String path = text.trim();
        while (path.endsWith("/")) {
            path = path.substring(0, path.length() - 1);
        }
        return path;
    }
}
