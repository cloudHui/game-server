package com.cloud.hub.web.config;

import org.springframework.context.annotation.Configuration;
import org.springframework.web.socket.config.annotation.EnableWebSocket;
import org.springframework.web.socket.config.annotation.WebSocketConfigurer;
import org.springframework.web.socket.config.annotation.WebSocketHandlerRegistry;

import com.cloud.hub.web.handler.GameWebSocketHandler;
import com.cloud.hub.web.handler.MiniGameWebSocketHandler;
import com.cloud.hub.web.party.PartyWsHandler;

/**
 * Hub 一体化服务 WebSocket 路由配置中心。
 * <p>
 * 注册棋牌游戏长连接通道（{@code /ws/game}）与休闲对战小游戏长连接通道（{@code /ws/mini}）。
 *
 * @author cloud
 */
@Configuration
@EnableWebSocket
public class WebSocketConfig implements WebSocketConfigurer {

    private final GameWebSocketHandler gameWebSocketHandler;
    private final MiniGameWebSocketHandler miniGameWebSocketHandler;
    private final PartyWsHandler partyWsHandler;

    /**
     * 注入游戏、休闲对战与家庭派对 WebSocket 处理器。
     *
     * @param gameWebSocketHandler     棋牌游戏处理器
     * @param miniGameWebSocketHandler 休闲小游戏处理器
     * @param partyWsHandler           家庭多人派对处理器
     */
    public WebSocketConfig(GameWebSocketHandler gameWebSocketHandler,
                           MiniGameWebSocketHandler miniGameWebSocketHandler,
                           PartyWsHandler partyWsHandler) {
        this.gameWebSocketHandler = gameWebSocketHandler;
        this.miniGameWebSocketHandler = miniGameWebSocketHandler;
        this.partyWsHandler = partyWsHandler;
    }

    @Override
    public void registerWebSocketHandlers(WebSocketHandlerRegistry registry) {
        // 注册标准端点与容错别名端点，兼容前端子路径相对解析差异
        registry.addHandler(gameWebSocketHandler, "/ws/game", "/pages/ws/game")
                .setAllowedOrigins("*");
        registry.addHandler(miniGameWebSocketHandler, "/ws/mini", "/pages/ws/mini")
                .setAllowedOrigins("*");
        registry.addHandler(partyWsHandler, "/ws/party", "/pages/ws/party")
                .setAllowedOrigins("*");
    }
}
