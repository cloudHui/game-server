package com.cloud.hub.web.arpu;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.io.ClassPathResource;
import org.springframework.stereotype.Service;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.time.YearMonth;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import java.util.concurrent.Executor;

/**
 * 管理后台北京移动 ARPU 与活动资格直连查询服务。
 * <p>
 * 直接请求中国移动北京官方接口（ysmapp.bj.10086.cn），不依赖第三方转发站，
 * 并通过专用线程池执行异步查询。
 *
 * @author cloud
 */
@Service
public class ArpuLookupService {

    private static final String ARPU_PATH = "/app/channel-web/busiCore/customerValidateAndConsumption.action";
    private static final String VALIDATE_PATH = "/app/channel-web/busiCore/customerValidate.action";
    private static final String PLANS_PATH = "/app/channel-web/promiseGetFlow/queryWarePlansByTERMBUND.action";
    private static final String SHOW_INDEX_PATH = "/app/channel-web/busiCore/showIndexCommon.action";
    private static final DateTimeFormatter MONTH_FMT = DateTimeFormatter.ofPattern("yyyy-MM");
    private static final ZoneId SHANGHAI = ZoneId.of("Asia/Shanghai");

    private static final Map<String, BizSpec> BIZ_SPECS;

    static {
        Map<String, BizSpec> specs = new LinkedHashMap<>();
        specs.put("anxin", new BizSpec(
                "anxin", "10元流量安心包", "A1000885", "HB01005",
                "47defaae1acf0750048ead1447c55bc8", "B1001798"
        ));
        specs.put("double_flow", new BizSpec(
                "double_flow", "+1元流量加倍活动", "A1000806", "WWFZY001177",
                "b969987d7fcf8d2cd49a3fb3aeec0343", "B1001680"
        ));
        BIZ_SPECS = Collections.unmodifiableMap(specs);
    }

    private final ObjectMapper mapper;
    private final String baseUrl;
    private final String channel;
    private final String code;
    private final Executor executor;
    private volatile Map<String, Object> activitiesCache;

    public ArpuLookupService(ObjectMapper mapper,
                             @Value("${arpu.base-url:https://ysmapp.bj.10086.cn}") String baseUrl,
                             @Value("${arpu.channel:app_share}") String channel,
                             @Value("${arpu.code:HB01006}") String code,
                             @Qualifier("arpuExecutor") Executor executor) {
        this.mapper = mapper;
        this.baseUrl = trimTrailingSlash(baseUrl);
        this.channel = channel;
        this.code = code;
        this.executor = executor;
    }

    public CompletableFuture<Map<String, Object>> checkAsync(String phoneNo) {
        return async(() -> check(phoneNo));
    }

    public Map<String, Object> check(String phoneNo) throws IOException {
        Map<String, Object> envelope = parseJsonMap(httpRequest(requestUrl(phoneNo), "GET", null));
        if (!isSuccess(envelope)) {
            throw new IOException(extractError(envelope, "官方接口返回异常"));
        }
        Map<String, Object> entity = parseEntity(envelope.get("entity"), Map.class, Collections.emptyMap());
        return normalizeArpuData(entity, YearMonth.now(SHANGHAI));
    }

    public CompletableFuture<Map<String, Object>> checkEligibilityAsync(String phoneNo, String bizKey) {
        return async(() -> checkEligibility(phoneNo, bizKey));
    }

    public Map<String, Object> checkEligibility(String phoneNo, String bizKey) throws IOException {
        BizSpec spec = BIZ_SPECS.get(bizKey);
        if (spec == null) {
            throw new IOException("不支持的活动类型: " + bizKey);
        }
        String form = spec.formBody(phoneNo, channel);
        String applyUrl = spec.applyUrl(baseUrl, channel);

        Map<String, Object> validateResp = parseJsonMap(httpRequest(baseUrl + VALIDATE_PATH, "POST", form));
        if (!isSuccess(validateResp)) {
            return eligibilityResult(spec, applyUrl, false,
                    "校验未通过：" + extractError(validateResp, "未知原因"),
                    Collections.emptyList(), validateResp);
        }

        Map<String, Object> plansResp = parseJsonMap(httpRequest(baseUrl + PLANS_PATH, "POST", form));
        if (!isSuccess(plansResp)) {
            String title = stringValue(plansResp.get("errorTitle"));
            String msg = extractError(plansResp, "未知原因");
            String reason = title.isEmpty() ? ("业务校验不通过：" + msg) : ("业务校验不通过：" + title + " — " + msg);
            return eligibilityResult(spec, applyUrl, false, reason, Collections.emptyList(), plansResp);
        }

        List<?> plans = parseEntity(plansResp.get("entity"), List.class, Collections.emptyList());
        if (plans.isEmpty()) {
            return eligibilityResult(spec, applyUrl, false,
                    "该号码不在本活动开放范围内（无可订档位）", plans, plansResp);
        }
        return eligibilityResult(spec, applyUrl, true,
                "该号码符合办理条件，共 " + plans.size() + " 个可选档位", plans, plansResp);
    }

    public String bizName(String bizKey) {
        BizSpec spec = BIZ_SPECS.get(bizKey);
        return spec == null ? bizKey : spec.name;
    }

    public boolean supportsBiz(String bizKey) {
        return BIZ_SPECS.containsKey(bizKey);
    }

    @SuppressWarnings("unchecked")
    public Map<String, Object> loadActivities() throws IOException {
        Map<String, Object> cached = this.activitiesCache;
        if (cached != null) {
            return cached;
        }
        ClassPathResource resource = new ClassPathResource("data/cmcc-activities.json");
        try (InputStream stream = resource.getInputStream()) {
            Map<String, Object> loaded = Collections.unmodifiableMap(mapper.readValue(stream, Map.class));
            this.activitiesCache = loaded;
            return loaded;
        }
    }

    public String requestUrl(String phoneNo) {
        return baseUrl + ARPU_PATH
                + "?submitPhoneNO=" + encode(phoneNo)
                + "&submitChannel=" + encode(channel)
                + "&submitCode=" + encode(code);
    }

    Map<String, Object> normalizeArpuData(Map<String, Object> entity, YearMonth currentMonth) {
        List<Map<String, Object>> monthly = new ArrayList<>(7);
        Map<String, Object> current = new LinkedHashMap<>();
        current.put("month", currentMonth.format(MONTH_FMT));
        current.put("arpu", "4日0点后更新");
        monthly.add(current);

        for (int i = 1; i <= 6; i++) {
            Map<String, Object> item = new LinkedHashMap<>();
            item.put("month", currentMonth.minusMonths(i).format(MONTH_FMT));
            item.put("arpu", entity.get("arpu_" + i));
            monthly.add(item);
        }

        Map<String, Object> normalized = new LinkedHashMap<>();
        normalized.put("arpu", monthly);
        if (entity.get("arpu_avg6") != null) {
            normalized.put("avg_6", entity.get("arpu_avg6"));
        }
        normalized.put("raw", entity);
        return normalized;
    }

    private <T> CompletableFuture<T> async(IOSupplier<T> supplier) {
        return CompletableFuture.supplyAsync(() -> {
            try {
                return supplier.get();
            } catch (IOException e) {
                throw new CompletionException(e);
            }
        }, executor);
    }

    private Map<String, Object> eligibilityResult(BizSpec spec, String applyUrl, boolean eligible,
                                                  String reason, List<?> plans, Map<String, Object> raw) {
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("bizKey", spec.key);
        result.put("bizName", spec.name);
        result.put("eligible", eligible);
        result.put("reason", reason);
        result.put("applyUrl", applyUrl);
        result.put("plans", plans);
        result.put("raw", raw);
        return result;
    }

    private String httpRequest(String url, String method, String formBody) throws IOException {
        HttpURLConnection connection = (HttpURLConnection) new URL(url).openConnection();
        try {
            connection.setRequestMethod(method);
            connection.setConnectTimeout(6000);
            connection.setReadTimeout(12000);
            connection.setRequestProperty("Accept", "application/json, text/plain, */*");
            connection.setRequestProperty("Accept-Encoding", "identity");
            connection.setRequestProperty("User-Agent", "Mozilla/5.0");
            connection.setRequestProperty("Referer", baseUrl + "/");
            if (formBody != null) {
                connection.setDoOutput(true);
                connection.setRequestProperty("Content-Type", "application/x-www-form-urlencoded; charset=UTF-8");
                try (OutputStream out = connection.getOutputStream()) {
                    out.write(formBody.getBytes(StandardCharsets.UTF_8));
                }
            }
            int status = connection.getResponseCode();
            String body = readBody(connection, status);
            if (status < 200 || status >= 300) {
                throw new IOException("官方接口返回 HTTP " + status);
            }
            if (body.trim().isEmpty()) {
                throw new IOException("官方接口返回为空");
            }
            return body;
        } finally {
            connection.disconnect();
        }
    }

    @SuppressWarnings("unchecked")
    private Map<String, Object> parseJsonMap(String body) throws IOException {
        return mapper.readValue(body, Map.class);
    }

    @SuppressWarnings("unchecked")
    private <T> T parseEntity(Object entity, Class<T> type, T fallback) throws IOException {
        if (type.isInstance(entity)) {
            return (T) entity;
        }
        if (entity instanceof String && !((String) entity).trim().isEmpty()) {
            return mapper.readValue((String) entity, type);
        }
        return fallback;
    }

    private boolean isSuccess(Map<String, Object> envelope) {
        return "success".equalsIgnoreCase(stringValue(envelope.get("errorCode")));
    }

    private String extractError(Map<String, Object> envelope, String fallback) {
        String msg = stringValue(envelope.get("errorMsg"));
        return msg.isEmpty() ? fallback : msg;
    }

    private String stringValue(Object value) {
        return value == null ? "" : String.valueOf(value).trim();
    }

    private String encode(String value) {
        try {
            return URLEncoder.encode(value, "UTF-8");
        } catch (Exception e) {
            return value;
        }
    }

    private String trimTrailingSlash(String url) {
        if (url == null) {
            return "https://ysmapp.bj.10086.cn";
        }
        String trimmed = url.trim();
        while (trimmed.endsWith("/")) {
            trimmed = trimmed.substring(0, trimmed.length() - 1);
        }
        return trimmed;
    }

    private String readBody(HttpURLConnection connection, int status) throws IOException {
        InputStream stream = status >= 400 ? connection.getErrorStream() : connection.getInputStream();
        if (stream == null) {
            return "";
        }
        StringBuilder body = new StringBuilder();
        try (BufferedReader reader = new BufferedReader(new InputStreamReader(stream, StandardCharsets.UTF_8))) {
            String line;
            while ((line = reader.readLine()) != null) {
                body.append(line);
            }
        }
        return body.toString();
    }

    @FunctionalInterface
    private interface IOSupplier<T> {
        T get() throws IOException;
    }

    private static final class BizSpec {
        private final String key;
        private final String name;
        private final String warePackageId;
        private final String code;
        private final String nbc;
        private final String wareTypeId;

        private BizSpec(String key, String name, String warePackageId, String code, String nbc, String wareTypeId) {
            this.key = key;
            this.name = name;
            this.warePackageId = warePackageId;
            this.code = code;
            this.nbc = nbc;
            this.wareTypeId = wareTypeId;
        }

        private String formBody(String phoneNo, String channel) {
            return "submitPhoneNO=" + phoneNo
                    + "&submitChannel=" + channel
                    + "&submitEmpCode=" + code
                    + "&submitCode=" + code
                    + "&submitWarePackageId=" + warePackageId
                    + "&nbc=" + nbc
                    + "&IS_CHECK_WNFK=1"
                    + "&submitWareTypeId=" + wareTypeId;
        }

        private String applyUrl(String baseUrl, String channel) {
            return baseUrl + SHOW_INDEX_PATH
                    + "?submitWarePackageId=" + warePackageId
                    + "&channel=" + channel
                    + "&code=" + code
                    + "&empCode=" + code
                    + "&nbc=" + nbc;
        }
    }
}
