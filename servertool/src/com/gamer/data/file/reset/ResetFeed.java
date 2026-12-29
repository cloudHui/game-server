package com.gamer.data.file.reset;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.time.temporal.ChronoUnit;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;

/** 读取 WhenReset 全量公告归档，按来源校验并统一格式化为北京时间。 */
final class ResetFeed {
    /** 固定全量归档地址，单次拉取覆盖全部来源。 */
    private static final String API = "https://www.whenreset.fyi/api/resets";
    /** 单次响应大小上限（2 MB）。 */
    private static final int MAX_BYTES = 2 * 1024 * 1024;
    /** 东八区时区。 */
    private static final ZoneId ZONE = ZoneId.of("Asia/Shanghai");
    /** 共用 JSON 解析器。 */
    private static final ObjectMapper JSON = new ObjectMapper();
    /** 日志用完整时间格式。 */
    private static final DateTimeFormatter TIME = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss").withZone(ZONE);
    /** 状态栏用紧凑时间格式。 */
    private static final DateTimeFormatter SHORT = DateTimeFormatter.ofPattern("MM-dd HH:mm:ss").withZone(ZONE);

    private ResetFeed() {}

    /** 拉取全量快照并校验顶层结构。 */
    static JsonNode load() throws IOException {
        HttpURLConnection conn = (HttpURLConnection) new URL(API).openConnection();
        conn.setConnectTimeout(10000);
        conn.setReadTimeout(10000);
        conn.setInstanceFollowRedirects(false);
        conn.setRequestProperty("Accept", "application/json");
        conn.setRequestProperty("User-Agent", "ServerTool/1.0");
        try {
            if (conn.getResponseCode() != 200) {
                throw new IOException("公告接口 HTTP " + conn.getResponseCode());
            }
            JsonNode root = JSON.readTree(read(conn));
            if (root == null || !root.path("events").isArray() || !root.path("providers").isObject()) {
                throw new IOException("公告接口格式变化，缺少 providers 或 events");
            }
            return root;
        } finally {
            conn.disconnect();
        }
    }

    /** 限制响应体积与耗时，防止后台读取长占资源。 */
    private static byte[] read(HttpURLConnection conn) throws IOException {
        try (InputStream in = conn.getInputStream()) {
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            byte[] buf = new byte[4096];
            long end = System.nanoTime() + Duration.ofSeconds(20).toNanos();
            int n;
            while ((n = in.read(buf)) != -1) {
                if (out.size() + n > MAX_BYTES || System.nanoTime() > end) {
                    throw new IOException("公告响应超过大小或时间限制");
                }
                out.write(buf, 0, n);
            }
            return out.toByteArray();
        }
    }

    /** 校验单个来源状态并返回最新一条公告（无公告返回 null）。 */
    static JsonNode latest(JsonNode feed, ResetSource src) throws IOException {
        JsonNode p = feed.path("providers").path(src.key);
        if (!p.isObject()) {
            throw new IOException("缺少来源状态 " + src.key);
        }
        Instant okAt = date(p, "lastSuccess");
        long age = Duration.between(okAt, Instant.now()).getSeconds();
        if (!"ok".equals(p.path("status").asText()) || age > 48 * 3600 || age < -300) {
            throw new IOException("来源异常或超 48 小时未更新，最近成功 " + time(okAt));
        }

        JsonNode best = null;
        Instant bestAt = null;
        for (JsonNode ev : feed.path("events")) {
            if (!src.key.equals(ev.path("provider").asText())) {
                continue;
            }
            if (ev.path("id").asText().isEmpty() || ev.path("text").asText().isEmpty()) {
                throw new IOException("公告缺少编号或正文");
            }
            Instant at = date(ev, "date");
            if (best == null || at.isAfter(bestAt)) {
                best = ev;
                bestAt = at;
            }
        }
        return best;
    }

    /** 解析带时区的源时间。 */
    static Instant date(JsonNode node, String key) throws IOException {
        try {
            return Instant.parse(node.path(key).asText());
        } catch (RuntimeException e) {
            throw new IOException("公告时间无效 " + key, e);
        }
    }

    /** 计算基准时刻后的下一个北京整点。 */
    static Instant nextHour(Instant base) {
        return base.atZone(ZONE).truncatedTo(ChronoUnit.HOURS).plusHours(1).toInstant();
    }

    /** 格式化完整北京时间。 */
    static String time(Instant t) {
        return TIME.format(t);
    }

    /** 格式化紧凑北京时间。 */
    static String shortTime(Instant t) {
        return SHORT.format(t);
    }

    /** 格式化单条公告纯文本，不自动访问原帖链接。 */
    static String text(ResetSource src, JsonNode ev) throws IOException {
        String author = ev.path("author").asText("");
        String head = author.isEmpty() ? "平台 " + src.name : "平台 " + src.name + "（@" + author + "）";
        return head
            + "\n公告发布时间（北京） " + time(date(ev, "date"))
            + "\n适用范围 " + ev.path("scopeZh").asText("请查看原文")
            + "\n归档状态 " + ev.path("status").asText("未知")
            + "\n" + ev.path("text").asText()
            + "\n原帖 " + ev.path("url").asText();
    }
}
