package com.cloud.hub.web.command;

import com.cloud.hub.web.service.GatewayTransport;
import com.cloud.hub.web.service.UserService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.socket.WebSocketSession;

import java.util.Map;

/**
 * 客户端连接鉴权命令处理器（auth）。
 * <p>
 * 验证客户端传入的业务会话 Token，恢复网关层会话绑定并完成物理连接与用户的双向映射。
 *
 * @author cloud
 */
@Component
public class AuthCommand implements WsCommandHandler {

    private static final Logger logger = LoggerFactory.getLogger(AuthCommand.class);

    private final UserService userService;
    private final GatewayTransport gateClient;

    /**
     * 构造连接鉴权处理器。
     *
     * @param userService 用户服务
     * @param gateClient  网关传输服务
     */
    public AuthCommand(UserService userService, GatewayTransport gateClient) {
        this.userService = userService;
        this.gateClient = gateClient;
    }

    @Override
    public String action() {
        return "auth";
    }

    @Override
    public void handle(WsContext ctx, WebSocketSession ws, int seq, Map<String, Object> data) {
        String sessionId = (String) data.get("sessionId");
        if (sessionId == null) {
            ctx.sendError(ws, seq, "缺少sessionId");
            return;
        }
        UserService.UserInfo user = userService.getSession(sessionId);
        if (user == null) {
            ctx.sendError(ws, seq, "会话无效");
            return;
        }
        // 断线重连或切页重新认证时同步恢复网关层与大厅在线映射，避免进桌报「会话不存在」
        gateClient.bind(sessionId, user.getUserId(), user.getUsername(), user.getNickname());
        ctx.bind(ws, sessionId);
        ctx.sendSuccess(ws, "auth", seq, "认证成功", null);
        logger.info("WebSocket认证成功, userId: {}, sessionId: {}", user.getUserId(), sessionId);
    }
}