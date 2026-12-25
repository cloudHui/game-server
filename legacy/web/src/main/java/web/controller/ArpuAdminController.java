package web.controller;

import java.io.IOException;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;

import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import web.arpu.ArpuAverageCalculator;
import web.arpu.ArpuEligibilityPollService;
import web.arpu.ArpuLookupService;
import web.service.UserService;

/**
 * 管理员 ARPU、北京移动权益查询与活动轮询控制器（分布式版）。
 *
 * @author cloud
 */
@RestController
@RequestMapping("/api/admin/arpu")
public class ArpuAdminController {

    /** Web 用户会话服务 */
    private final UserService users;
    /** 移动 ARPU 与活动资格查询服务 */
    private final ArpuLookupService lookup;
    /** 半月定时活动资格轮询服务 */
    private final ArpuEligibilityPollService pollService;

    /**
     * 构造管理员 ARPU 控制器。
     *
     * @param users       用户会话服务
     * @param lookup      ARPU 外部查询服务
     * @param pollService 活动资格轮询服务
     */
    public ArpuAdminController(UserService users,
                               ArpuLookupService lookup,
                               ArpuEligibilityPollService pollService) {
        this.users = users;
        this.lookup = lookup;
        this.pollService = pollService;
    }

    /**
     * 异步查询指定手机号的月度 ARPU 与 3/6 个月均值。
     *
     * @param authorization 可选 Bearer Token
     * @param body          请求载荷（含 phoneNo、可选 sessionId）
     * @return 异步查询结果
     */
    @PostMapping("/check")
    public CompletableFuture<ResponseEntity<Map<String, Object>>> check(
            @RequestHeader(value = "Authorization", required = false) String authorization,
            @RequestBody Map<String, Object> body) {
        if (body == null || !isAdmin(text(body.get("sessionId")), authorization)) {
            return completed(error(403, "需要管理员账号"));
        }
        String phoneNo = text(body.get("phoneNo"));
        if (!phoneNo.matches("1[3-9]\\d{9}")) {
            return completed(error(400, "请输入 11 位有效手机号"));
        }
        return lookup.checkAsync(phoneNo)
                .thenApply(data -> ResponseEntity.ok(success(phoneNo, data)))
                .exceptionally(failure -> ResponseEntity.ok(error(502, "ARPU 查询失败：" + cause(failure))));
    }

    /**
     * 查询指定手机号对特定移动活动的办理资格。
     *
     * @param authorization 可选 Bearer Token
     * @param body          请求载荷（含 phoneNo、bizKey、可选 sessionId）
     * @return 异步资格查询结果
     */
    @PostMapping("/eligibility")
    public CompletableFuture<ResponseEntity<Map<String, Object>>> eligibility(
            @RequestHeader(value = "Authorization", required = false) String authorization,
            @RequestBody Map<String, Object> body) {
        if (body == null || !isAdmin(text(body.get("sessionId")), authorization)) {
            return completed(error(403, "需要管理员账号"));
        }
        String phoneNo = text(body.get("phoneNo"));
        if (!phoneNo.matches("1[3-9]\\d{9}")) {
            return completed(error(400, "请输入 11 位有效手机号"));
        }
        String bizKey = text(body.get("bizKey")).isEmpty() ? "double_flow" : text(body.get("bizKey"));
        return lookup.checkEligibilityAsync(phoneNo, bizKey)
                .thenApply(data -> {
                    Map<String, Object> result = ok();
                    result.put("phoneNo", phoneNo);
                    result.put("data", data);
                    return ResponseEntity.ok(result);
                })
                .exceptionally(failure -> ResponseEntity.ok(error(502, "资格查询失败：" + cause(failure))));
    }

    /**
     * 获取内置北京移动活动与业务大全。
     *
     * @param sessionId     可选会话标识
     * @param authorization 可选 Bearer Token
     * @return 活动清单
     */
    @GetMapping("/activities")
    public ResponseEntity<Map<String, Object>> activities(
            @RequestParam(required = false) String sessionId,
            @RequestHeader(value = "Authorization", required = false) String authorization) {
        if (!isAdmin(text(sessionId), authorization)) {
            return ResponseEntity.ok(error(403, "需要管理员账号"));
        }
        try {
            Map<String, Object> result = ok();
            result.put("data", lookup.loadActivities());
            return ResponseEntity.ok(result);
        } catch (IOException e) {
            return ResponseEntity.ok(error(500, "加载业务大全失败：" + e.getMessage()));
        }
    }

    /**
     * 查询当前所有已配置的资格轮询任务。
     *
     * @param sessionId     可选会话标识
     * @param authorization 可选 Bearer Token
     * @return 任务列表与邮件配置状态
     */
    @GetMapping("/poll")
    public ResponseEntity<Map<String, Object>> listPolls(
            @RequestParam(required = false) String sessionId,
            @RequestHeader(value = "Authorization", required = false) String authorization) {
        if (!isAdmin(text(sessionId), authorization)) {
            return ResponseEntity.ok(error(403, "需要管理员账号"));
        }
        Map<String, Object> result = ok();
        result.put("tasks", pollService.list());
        result.put("mailConfigured", pollService.isMailConfigured(""));
        return ResponseEntity.ok(result);
    }

    /**
     * 新增或更新活动资格自动轮询任务。
     *
     * @param authorization 可选 Bearer Token
     * @param body          请求体（含 phoneNo、bizKey、email）
     * @return 更新后的轮询任务
     */
    @PostMapping("/poll")
    public ResponseEntity<Map<String, Object>> addPoll(
            @RequestHeader(value = "Authorization", required = false) String authorization,
            @RequestBody Map<String, Object> body) {
        if (body == null || !isAdmin(text(body.get("sessionId")), authorization)) {
            return ResponseEntity.ok(error(403, "需要管理员账号"));
        }
        String phoneNo = text(body.get("phoneNo"));
        if (!phoneNo.matches("1[3-9]\\d{9}")) {
            return ResponseEntity.ok(error(400, "请输入 11 位有效手机号"));
        }
        try {
            ArpuEligibilityPollService.PollTask task = pollService.upsert(
                    phoneNo, text(body.get("bizKey")), text(body.get("email")));
            Map<String, Object> result = ok("已加入自动轮询");
            result.put("task", task);
            return ResponseEntity.ok(result);
        } catch (IllegalArgumentException e) {
            return ResponseEntity.ok(error(400, e.getMessage()));
        }
    }

    /**
     * 删除指定的活动资格轮询任务。
     *
     * @param authorization 可选 Bearer Token
     * @param body          请求体（含 phoneNo、bizKey）
     * @return 删除结果
     */
    @PostMapping("/poll/delete")
    public ResponseEntity<Map<String, Object>> removePoll(
            @RequestHeader(value = "Authorization", required = false) String authorization,
            @RequestBody Map<String, Object> body) {
        if (body == null || !isAdmin(text(body.get("sessionId")), authorization)) {
            return ResponseEntity.ok(error(403, "需要管理员账号"));
        }
        boolean removed = pollService.remove(text(body.get("phoneNo")), text(body.get("bizKey")));
        return ResponseEntity.ok(removed ? ok("已删除轮询任务") : error(404, "未找到该轮询任务"));
    }

    /**
     * 立即手动触发一次全量活动资格轮询检测。
     *
     * @param sessionId     可选会话标识
     * @param authorization 可选 Bearer Token
     * @param body          可选请求体（兼容从 body 传 sessionId）
     * @return 轮询汇总结果
     */
    @PostMapping("/poll/run")
    public ResponseEntity<Map<String, Object>> runPollNow(
            @RequestParam(required = false) String sessionId,
            @RequestHeader(value = "Authorization", required = false) String authorization,
            @RequestBody(required = false) Map<String, Object> body) {
        String sid = !text(sessionId).isEmpty() ? text(sessionId) : (body == null ? "" : text(body.get("sessionId")));
        if (!isAdmin(sid, authorization)) {
            return ResponseEntity.ok(error(403, "需要管理员账号"));
        }
        Map<String, Object> result = ok("轮询检测完成");
        result.put("summary", pollService.runNow());
        return ResponseEntity.ok(result);
    }

    private CompletableFuture<ResponseEntity<Map<String, Object>>> completed(Map<String, Object> body) {
        return CompletableFuture.completedFuture(ResponseEntity.ok(body));
    }

    private String cause(Throwable error) {
        Throwable current = error;
        while (current instanceof CompletionException && current.getCause() != null) {
            current = current.getCause();
        }
        return current.getMessage() == null ? "上游无错误信息" : current.getMessage();
    }

    private Map<String, Object> success(String phoneNo, Map<String, Object> data) {
        Object monthly = data.get("arpu");
        List<?> values = monthly instanceof List ? (List<?>) monthly : Collections.emptyList();
        ArpuAverageCalculator.Result averages = ArpuAverageCalculator.calculate(values);
        Map<String, Object> result = ok();
        result.put("phoneNo", phoneNo);
        result.put("requestUrl", lookup.requestUrl(phoneNo));
        result.put("data", data);
        result.put("calculated", averageMap(averages));
        return result;
    }

    private Map<String, Object> averageMap(ArpuAverageCalculator.Result averages) {
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("average3", averages.getAverage3());
        result.put("available3", averages.getAvailable3());
        result.put("average6", averages.getAverage6());
        result.put("available6", averages.getAvailable6());
        return result;
    }

    private boolean isAdmin(String sessionId, String authorization) {
        if (!sessionId.isEmpty()) {
            UserService.UserInfo user = users.getSession(sessionId);
            if (user != null && user.isAdmin()) {
                return true;
            }
        }
        if (authorization != null && authorization.startsWith("Bearer ")) {
            UserService.UserInfo user = users.validateToken(authorization.substring(7).trim());
            return user != null && user.isAdmin();
        }
        return false;
    }

    private static Map<String, Object> ok() {
        return ok("success");
    }

    private static Map<String, Object> ok(String msg) {
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("code", 0);
        result.put("msg", msg);
        return result;
    }

    private static Map<String, Object> error(int code, String message) {
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("code", code);
        result.put("msg", message);
        return result;
    }

    private static String text(Object value) {
        return value == null ? "" : String.valueOf(value).trim();
    }
}
