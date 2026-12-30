package com.cloud.hub.web.command;

import java.lang.reflect.Proxy;

import org.junit.Test;
import org.springframework.web.socket.WebSocketSession;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertSame;

/**
 * WebSocket 会话重连竞态防误踢单元测试。
 * <p>
 * 覆盖同会话旧连接延迟关闭不误删新连接、活跃连接正常关闭正确返回 sessionId 等核心场景。
 *
 * @author cloud
 */
public class WsReconnectAndZombieTableTest {

    /**
     * 验证新连接接管同一 sessionId 后，旧连接后触发关闭时不会把新连接从上下文中误删。
     */
    @Test
    public void staleSocketCloseDoesNotEvictNewerSocket() {
        WsContext ctx = new WsContext();
        WebSocketSession oldWs = fakeSession("ws-old");
        WebSocketSession newWs = fakeSession("ws-new");

        ctx.bind(oldWs, "sess-1");
        ctx.bind(newWs, "sess-1");

        // 旧连接后关闭：应返回 null 且新连接仍保留为该会话的活跃连接
        assertNull(ctx.remove(oldWs));
        assertSame(newWs, ((org.springframework.web.socket.handler.ConcurrentWebSocketSessionDecorator)
                ctx.session("sess-1")).getDelegate());

        // 真正关闭新连接时才返回 sessionId 并清空映射
        assertEquals("sess-1", ctx.remove(newWs));
        assertNull(ctx.session("sess-1"));
    }

    /** 构造轻量模拟 WebSocketSession（仅需 id 与 isOpen 行为）。 */
    private static WebSocketSession fakeSession(String id) {
        return (WebSocketSession) Proxy.newProxyInstance(
                WebSocketSession.class.getClassLoader(),
                new Class<?>[]{WebSocketSession.class},
                (proxy, method, args) -> {
                    if ("getId".equals(method.getName())) {
                        return id;
                    }
                    if ("isOpen".equals(method.getName())) {
                        return true;
                    }
                    if ("hashCode".equals(method.getName())) {
                        return System.identityHashCode(proxy);
                    }
                    if ("equals".equals(method.getName())) {
                        return proxy == args[0];
                    }
                    if ("toString".equals(method.getName())) {
                        return "FakeWs[" + id + "]";
                    }
                    return null;
                });
    }
}
