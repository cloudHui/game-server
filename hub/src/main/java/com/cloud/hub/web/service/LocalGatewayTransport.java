package com.cloud.hub.web.service;

import java.lang.reflect.Method;
import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.BiConsumer;

import javax.annotation.PreDestroy;

import org.springframework.context.annotation.Primary;
import org.springframework.stereotype.Component;

import com.cloud.hub.game.Game;
import com.cloud.hub.game.runtime.GamePushBus;
import com.cloud.hub.lobby.manager.User;
import com.cloud.hub.lobby.manager.UserManager;
import com.cloud.hub.lobby.manager.table.LobbyTableManager;
import com.cloud.hub.lobby.manager.table.TableInfo;
import com.google.protobuf.ByteString;
import com.google.protobuf.Message;

import io.netty.buffer.ByteBuf;
import model.tablemodel.TableModel;
import model.tablemodel.TableModelJson;
import msg.registor.message.GMsg;
import msg.registor.message.LMsg;
import net.client.Sender;
import net.handler.Handler;
import net.message.TCPMessage;
import proto.ConstProto;
import proto.LobbyProto;
import proto.ModelProto;
import utils.net.buffer.PooledByteBufUtil;
import utils.registry.HandlerRegistry;
import utils.registry.annotation.ProcessType;

/**
 * Hub 内置高性能进程内网关传输实现。
 * <p>
 * 完全替代历史外部 Gate TCP 网络中转，在单体进程内部直接通过本地虚拟连接完成请求分发与响应拦截。
 *
 * @author cloud
 */
@Primary
@Component
public final class LocalGatewayTransport implements GatewayTransport {

    /** 进程内牌局消息处理器注册表 <消息号, 处理器实例> */
    private static final Map<Integer, Handler> HANDLER_MAP =
            HandlerRegistry.buildSingle("com.cloud.hub.game.handle.role", Handler.class, ProcessType.class, Integer.class);

    @FunctionalInterface
    private interface PostSendHook {
        void apply(int userId, Message msg, CompletableFuture<Message> future);
    }

    private static final Map<Class<?>, Method> TABLE_ID_METHODS = new ConcurrentHashMap<>();

    private final Map<String, Integer> sessionUsers = new ConcurrentHashMap<>();
    private final Map<Integer, String> userSessions = new ConcurrentHashMap<>();
    private final Map<Integer, Long> activeTables = new ConcurrentHashMap<>();
    private volatile BiConsumer<String, TCPMessage> pushListener;
    private final Map<Integer, PostSendHook> postSendHooks = new HashMap<>();

    public LocalGatewayTransport() {
        GamePushBus.install(this::forwardPush);
        postSendHooks.put(GMsg.REQ_ENTER_TABLE_MSG, (userId, msg, future) ->
                activeTables.put(userId, tableId(userId, GMsg.REQ_ENTER_TABLE_MSG, msg)));
        postSendHooks.put(GMsg.REQ_LEAVE, (userId, msg, future) ->
                future.whenComplete((ok, error) -> activeTables.remove(userId)));
    }

    /**
     * 获取已注册的进程内牌局消息处理器数量，供启动自检与测试校验。
     *
     * @return 已注册处理器数量
     */
    public int registeredHandlerCount() {
        return HANDLER_MAP.size();
    }

    @Override
    public void bind(String sessionId, int userId, String username, String nickname) {
        String old = userSessions.put(userId, sessionId);
        if (old != null && !old.equals(sessionId)) {
            sessionUsers.remove(old);
        }
        sessionUsers.put(sessionId, userId);
        UserManager.getInstance().putOrUpdate(new User(userId, username, nickname, 0));
    }

    @Override
    public void removeConnection(String sessionId) {
        Integer userId = sessionUsers.remove(sessionId);
        if (userId != null) {
            userSessions.remove(userId, sessionId);
            UserManager.getInstance().removeUser(userId);
        }
    }

    @Override
    public CompletableFuture<Message> sendAndWait(String sessionId, int msgId, Message message, int timeoutSeconds) {
        Integer userId = requireUser(sessionId);
        if (userId == null) {
            return failed("会话不存在");
        }
        if (msgId == LMsg.REQ_ROOM_LIST_MSG) {
            return CompletableFuture.completedFuture(LobbyTableManager.getInstance().getAllRoomTable());
        }
        if (msgId == LMsg.REQ_JOIN_ROOM_TABLE_MSG) {
            return join(userId, (LobbyProto.ReqJoinRoomTable) message).thenApply(value -> value);
        }
        return dispatchToHandler(userId, msgId, message);
    }

    private CompletableFuture<Message> dispatchToHandler(int userId, int msgId, Message message) {
        Handler handler = handler(msgId);
        if (handler == null) {
            return failed("服务不支持消息: " + msgId);
        }
        LocalSender sender = new LocalSender();
        long tableId = tableId(userId, msgId, message);
        try {
            handler.handler(sender, userId, message, tableId, 1);
            PostSendHook hook = postSendHooks.get(msgId);
            if (hook != null) {
                hook.apply(userId, message, sender.message);
            }
            return sender.message;
        } catch (Exception error) {
            return failed(error.getMessage());
        }
    }

    @Override
    public CompletableFuture<TCPMessage> sendAndWaitTcp(String sessionId, int msgId, Message message,
                                                        int timeoutSeconds) {
        Integer userId = requireUser(sessionId);
        if (userId == null) {
            return failedTcp("会话不存在");
        }
        Handler handler = handler(msgId);
        if (handler == null) {
            return failedTcp("服务不支持消息: " + msgId);
        }
        LocalSender sender = new LocalSender();
        try {
            handler.handler(sender, userId, message, tableId(userId, msgId, message), 1);
            return sender.tcp;
        } catch (Exception error) {
            return failedTcp(error.getMessage());
        }
    }

    @Override
    public void send(String sessionId, int msgId, Message message) {
        Integer userId = requireUser(sessionId);
        Handler handler = handler(msgId);
        if (userId == null || handler == null) {
            return;
        }
        handler.handler(new LocalSender(), userId, message, tableId(userId, msgId, message), 0);
    }

    @Override
    public boolean isAuthenticated(String sessionId) {
        return sessionUsers.containsKey(sessionId);
    }

    @Override
    public void markAuthenticated(String sessionId) {
    }

    @Override
    public void setPushListener(BiConsumer<String, TCPMessage> listener) {
        pushListener = listener;
    }

    private CompletableFuture<LobbyProto.AckJoinRoomTable> join(int userId, LobbyProto.ReqJoinRoomTable request) {
        LobbyTableManager lobby = LobbyTableManager.getInstance();
        User user = UserManager.getInstance().getUser(userId);
        TableModel model = lobby.getTableModel(request.getRoomId());
        if (user == null || model == null) {
            return failedJoin("用户或房间不存在");
        }
        TableInfo available = lobby.getCanJoinTable(request.getRoomId());
        if (available != null && Game.getInstance().getTableManager().getTable(available.getTableId()) != null) {
            available.joinRole(user);
            activeTables.put(userId, available.getTableId());
            return CompletableFuture.completedFuture(joinAck(available.getTableId()));
        }
        return createAndJoinTable(userId, request, lobby, user, model);
    }

    private CompletableFuture<LobbyProto.AckJoinRoomTable> createAndJoinTable(int userId, LobbyProto.ReqJoinRoomTable request,
                                                                             LobbyTableManager lobby, User user, TableModel model) {
        ModelProto.RoomRole.Builder role = ModelProto.RoomRole.newBuilder().setRoleId(userId)
                .setNickName(ByteString.copyFromUtf8(user.getNick() == null ? user.getUsername() : user.getNick()));
        String json = TableModelJson.toJson(model);
        if (!json.isEmpty()) {
            role.setAvatar(ByteString.copyFromUtf8("TMJSON:" + json));
        }
        ModelProto.RoomRole created = role.build();
        return Game.getInstance().getTableManager().createTableAsync(request.getRoomId(), created)
                .thenApply(table -> {
                    ModelProto.RoomTableInfo info = ModelProto.RoomTableInfo.newBuilder()
                            .setTableId(table.getTableId()).setRoomId(request.getRoomId())
                            .setCreatorId(userId).setOwnerId(userId).setGameType(model.getType())
                            .addTableRoles(created).build();
                    TableInfo lobbyTable = lobby.putRoomInfo(info);
                    lobbyTable.joinRole(user);
                    activeTables.put(userId, table.getTableId());
                    return joinAck(table.getTableId());
                });
    }

    private static LobbyProto.AckJoinRoomTable joinAck(long tableId) {
        return LobbyProto.AckJoinRoomTable.newBuilder().setTableId(tableId).build();
    }

    private long tableId(int userId, int msgId, Message message) {
        if (message != null) {
            try {
                Method method = TABLE_ID_METHODS.computeIfAbsent(message.getClass(), clazz -> {
                    try {
                        return clazz.getMethod("getTableId");
                    } catch (NoSuchMethodException e) {
                        return null;
                    }
                });
                if (method != null) {
                    Object val = method.invoke(message);
                    if (val instanceof Number) {
                        return ((Number) val).longValue();
                    }
                }
            } catch (Exception ignored) {
            }
        }
        return activeTables.getOrDefault(userId, 0L);
    }

    private static Handler handler(int msgId) {
        return HANDLER_MAP.get(msgId);
    }

    private Integer requireUser(String sessionId) {
        return sessionUsers.get(sessionId);
    }

    private void forwardPush(int userId, TCPMessage message) {
        String sessionId = userSessions.get(userId);
        BiConsumer<String, TCPMessage> listener = pushListener;
        if (sessionId != null && listener != null) {
            listener.accept(sessionId, message);
        } else {
            // 用户当前未连接或会话已注销，主动释放池化 ByteBuf 防止内存泄漏
            message.release();
        }
    }

    @PreDestroy
    public void shutdown() {
        GamePushBus.clear();
        sessionUsers.clear();
        userSessions.clear();
        activeTables.clear();
    }

    private static <T> CompletableFuture<T> failed(String reason) {
        CompletableFuture<T> result = new CompletableFuture<>();
        result.completeExceptionally(new IllegalStateException(reason));
        return result;
    }

    private static CompletableFuture<TCPMessage> failedTcp(String reason) {
        return failed(reason);
    }

    private static CompletableFuture<LobbyProto.AckJoinRoomTable> failedJoin(String reason) {
        return failed(reason);
    }

    private static final class LocalSender implements Sender {
        private final CompletableFuture<Message> message = new CompletableFuture<>();
        private final CompletableFuture<TCPMessage> tcp = new CompletableFuture<>();

        @Override
        public void sendMessage(int msgId, Message msg, int sequence) {
            complete(msgId, 0, 0, msg, sequence);
        }

        @Override
        public void sendMessage(TCPMessage msg) {
            tcp.complete(msg);
            if (msg.getMessage() == null || msg.getMessage().length == 0) {
                message.completeExceptionally(new IllegalStateException("业务失败: " + msg.getResult()));
            }
        }

        @Override
        public void sendMessage(int clientId, int msgId, long mapId, Message msg, int sequence) {
            complete(msgId, clientId, mapId, msg, sequence);
        }

        private void complete(int msgId, int clientId, long mapId, Message body, int sequence) {
            if (sequence == 0) {
                return;
            }
            // 利用 PooledByteBufUtil 将 Protobuf 序列化为池化 ByteBuf，避免 byte[] 堆分配
            ByteBuf buf = PooledByteBufUtil.encodeProtobuf(body);
            TCPMessage packet = TCPMessage.newInstance(ConstProto.Result.SUCCESS_VALUE, msgId, clientId,
                    buf, mapId, sequence);
            message.complete(body);
            tcp.complete(packet);
        }

        @Override
        public CompletableFuture<TCPMessage> sendMessageBackTcp(Message msg, int msgId, int timeout) {
            return failedTcp("本地处理器不支持反向请求");
        }

        @Override
        public CompletableFuture<TCPMessage> sendTcpMessage(TCPMessage msg, int timeout) {
            return failedTcp("本地处理器不支持反向请求");
        }
    }
}
