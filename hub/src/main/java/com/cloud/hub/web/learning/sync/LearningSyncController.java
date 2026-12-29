package com.cloud.hub.web.learning.sync;

import java.util.LinkedHashMap;
import java.util.Map;

import javax.servlet.http.HttpServletRequest;

import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.cloud.hub.web.identity.SessionResolver;
import com.cloud.hub.web.service.UserService;

/**
 * 新版 K-9 学习中心云端同步 REST 控制器。
 * <p>
 * 复用 Hub 统一账号会话（{@link SessionResolver} + {@link UserService}），
 * 为家庭学习页面提供免二次登录的跨设备练习记录、错题本与家长周报同步能力。
 *
 * @author cloud
 */
@RestController
@RequestMapping("/api/learning/v2/progress")
public class LearningSyncController {

    /** 学习云同步核心服务 */
    private final LearningSyncService syncService;
    /** Hub 账号会话服务 */
    private final UserService users;
    /** 请求会话令牌解析器 */
    private final SessionResolver sessions;

    /**
     * 构造学习同步控制器。
     *
     * @param syncService 云同步服务
     * @param users       账号会话服务
     * @param sessions    会话解析器
     */
    public LearningSyncController(LearningSyncService syncService, UserService users, SessionResolver sessions) {
        this.syncService = syncService;
        this.users = users;
        this.sessions = sessions;
    }

    /**
     * 读取当前登录用户的云端学习进度与近 7 天家长概况。
     *
     * @param req HTTP 请求
     * @return 200 返回进度与摘要，未登录返回 401
     * @throws Exception 查询异常时抛出
     */
    @GetMapping
    public ResponseEntity<Map<String, Object>> get(HttpServletRequest req) throws Exception {
        UserService.UserInfo user = resolveUser(req);
        if (user == null) {
            return unauthorized();
        }
        return ResponseEntity.ok(syncService.getProgress(user.getUserId()));
    }

    /**
     * 将本机练习记录、每日打卡与错题本同云端智能合并并返回最新结果。
     *
     * @param payload 客户端上报的本地快照
     * @param req     HTTP 请求
     * @return 200 返回合并后全量视图，未登录返回 401
     * @throws Exception 合并写库异常时抛出
     */
    @PostMapping("/sync")
    public ResponseEntity<Map<String, Object>> sync(@RequestBody(required = false) Map<String, Object> payload,
                                                    HttpServletRequest req) throws Exception {
        UserService.UserInfo user = resolveUser(req);
        if (user == null) {
            return unauthorized();
        }
        return ResponseEntity.ok(syncService.mergeAndSave(user.getUserId(), payload));
    }

    /**
     * 解析当前请求绑定的已登录 Hub 用户。
     */
    private UserService.UserInfo resolveUser(HttpServletRequest req) {
        String sessionId = sessions.resolve(req);
        return sessionId == null ? null : users.getSession(sessionId);
    }

    /**
     * 构造 401 未登录提示响应。
     */
    private ResponseEntity<Map<String, Object>> unauthorized() {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("code", 401);
        body.put("msg", "请先登录家庭账号");
        return ResponseEntity.status(401).body(body);
    }
}
