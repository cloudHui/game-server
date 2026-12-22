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

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;

/** 读取固定来源的 Antigravity 公告，统一显示北京时间。 */
final class ResetFeed {
    /** 第三方公告归档地址，不接收外部传入的请求目标。 */
    private static final String SOURCE = "https://www.whenreset.fyi/api/resets?provider=gemini";
    /** 与工程现有依赖共用的 JSON 解析器，仅读取树节点。 */
    private static final ObjectMapper JSON = new ObjectMapper();
    /** 北京时间格式。 */
    private static final DateTimeFormatter TIME = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss")
        .withZone(ZoneId.of("Asia/Shanghai"));

    private ResetFeed() {}

    /** 获取并验证公告快照。 */
    static JsonNode load() throws IOException {
        HttpURLConnection connection = (HttpURLConnection) new URL(SOURCE).openConnection();
        connection.setConnectTimeout(8000);
        connection.setReadTimeout(8000);
        connection.setInstanceFollowRedirects(false);
        connection.setRequestProperty("Accept", "application/json");
        connection.setRequestProperty("User-Agent", "ServerTool/1.0");
        try {
            if (connection.getResponseCode() != 200) {
                throw new IOException("公告接口 HTTP " + connection.getResponseCode());
            }
            JsonNode root = JSON.readTree(read(connection));
            validate(root);
            return root;
        } finally {
            connection.disconnect();
        }
    }

    /** 限制响应大小和持续读取时间，防止后台查询长期占用资源。 */
    private static byte[] read(HttpURLConnection connection) throws IOException {
        InputStream input = connection.getInputStream();
        try {
            ByteArrayOutputStream output = new ByteArrayOutputStream();
            byte[] buffer = new byte[4096];
            long deadline = System.nanoTime() + Duration.ofSeconds(20).toNanos();
            int count;
            while ((count = input.read(buffer)) != -1) {
                if (output.size() + count > 1024 * 1024 || System.nanoTime() > deadline) {
                    throw new IOException("公告响应超过大小或时间限制");
                }
                output.write(buffer, 0, count);
            }
            return output.toByteArray();
        } finally {
            input.close();
        }
    }

    private static void validate(JsonNode root) throws IOException {
        if (root == null || !root.path("events").isArray()) {
            throw new IOException("公告接口格式变化，缺少 events");
        }
        JsonNode provider = root.path("providers").path("gemini");
        Instant updated = date(provider, "lastSuccess");
        long age = Duration.between(updated, Instant.now()).getSeconds();
        if (!"ok".equals(provider.path("status").asText()) || age > 48 * 3600 || age < -300) {
            throw new IOException("来源状态异常或超过 48 小时未更新，最近成功时间 " + time(updated));
        }
        for (JsonNode event : root.path("events")) {
            if (!"gemini".equals(event.path("provider").asText())) {
                continue;
            }
            if (event.path("id").asText().isEmpty() || event.path("text").asText().isEmpty()) {
                throw new IOException("公告缺少编号或正文");
            }
            date(event, "date");
        }
    }

    /** 按发布时间选取最新一条，兼容来源返回无序记录。 */
    static JsonNode latest(JsonNode feed) throws IOException {
        JsonNode latest = null;
        for (JsonNode event : feed.path("events")) {
            if (!"gemini".equals(event.path("provider").asText())) {
                continue;
            }
            if (latest == null || date(event, "date").isAfter(date(latest, "date"))) {
                latest = event;
            }
        }
        return latest;
    }

    /** 解析带时区的源时间，拒绝猜测无时区日期。 */
    static Instant date(JsonNode node, String field) throws IOException {
        try {
            return Instant.parse(node.path(field).asText());
        } catch (RuntimeException error) {
            throw new IOException("公告时间字段无效 " + field, error);
        }
    }

    /** 格式化北京时间。 */
    static String time(Instant instant) {
        return TIME.format(instant);
    }

    /** 公告原文和链接只作为纯文本显示，不自动访问返回的 URL。 */
    static String describe(JsonNode event) throws IOException {
        return "公告发布时间（北京） " + time(date(event, "date"))
            + "\n适用范围 " + event.path("scopeZh").asText("请查看原文")
            + "\n归档状态 " + event.path("status").asText("未知")
            + "\n" + event.path("text").asText()
            + "\n原帖 " + event.path("url").asText();
    }
}
