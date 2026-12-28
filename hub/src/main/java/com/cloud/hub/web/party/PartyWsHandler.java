package com.cloud.hub.web.party;

import java.io.IOException;
import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ThreadLocalRandom;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.socket.CloseStatus;
import org.springframework.web.socket.TextMessage;
import org.springframework.web.socket.WebSocketSession;
import org.springframework.web.socket.handler.TextWebSocketHandler;

import com.fasterxml.jackson.databind.ObjectMapper;

/**
 * 家庭多人派对 WebSocket 处理器（挂载于 {@code /ws/party}）。
 * <p>
 * 支撑你画我猜多人同步画板与实时猜词计分，按 4 位数字房号快速建房/加房。
 */
@Component
public class PartyWsHandler extends TextWebSocketHandler {

    private static final Logger log = LoggerFactory.getLogger(PartyWsHandler.class);

    /** JSON 编解码器 */
    private final ObjectMapper mapper = new ObjectMapper();

    /** 活跃房间表 <房号, 房间对象> */
    private final Map<String, PartyRoom> rooms = new ConcurrentHashMap<>();

    /** 在线会话表 <wsId, WebSocketSession> */
    private final Map<String, WebSocketSession> sessions = new ConcurrentHashMap<>();

    /** 会话所属房号映射 <wsId, 房号> */
    private final Map<String, String> wsToRoom = new ConcurrentHashMap<>();

    @Override
    public void afterConnectionEstablished(WebSocketSession session) {
        sessions.put(session.getId(), session);
    }

    @Override
    public void afterConnectionClosed(WebSocketSession session, CloseStatus status) {
        sessions.remove(session.getId());
        leaveCurrent(session.getId());
    }

    @Override
    protected void handleTextMessage(WebSocketSession session, TextMessage message) {
        try {
            @SuppressWarnings("unchecked")
            Map<String, Object> msg = mapper.readValue(message.getPayload(), Map.class);
            String act = String.valueOf(msg.getOrDefault("action", ""));
            switch (act) {
                case "join":
                    handleJoin(session, msg);
                    break;
                case "stroke":
                case "clear":
                    relayDrawing(session, act, msg);
                    break;
                case "guess":
                    handleGuess(session, msg);
                    break;
                case "nextRound":
                    handleNextRound(session);
                    break;
                default:
                    break;
            }
        } catch (Exception e) {
            log.warn("处理派对消息异常: {}", e.getMessage());
        }
    }

    private void handleJoin(WebSocketSession ws, Map<String, Object> msg) {
        leaveCurrent(ws.getId());
        String code = msg.get("roomCode") == null ? "" : String.valueOf(msg.get("roomCode")).trim();
        if (code.isEmpty()) {
            code = String.valueOf(1000 + ThreadLocalRandom.current().nextInt(9000));
        }
        String name = msg.get("name") == null ? "玩家" : String.valueOf(msg.get("name"));
        PartyRoom room = rooms.computeIfAbsent(code, PartyRoom::new);
        room.join(ws.getId(), name);
        wsToRoom.put(ws.getId(), code);
        syncRoom(room);
    }

    private void relayDrawing(WebSocketSession ws, String act, Map<String, Object> msg) {
        PartyRoom room = roomOf(ws.getId());
        if (room == null || !ws.getId().equals(room.getDrawerId())) {
            return;
        }
        Map<String, Object> out = new HashMap<>(msg);
        out.put("action", act);
        broadcast(room, out, ws.getId());
    }

    private void handleGuess(WebSocketSession ws, Map<String, Object> msg) {
        PartyRoom room = roomOf(ws.getId());
        if (room == null) {
            return;
        }
        String text = msg.get("text") == null ? "" : String.valueOf(msg.get("text")).trim();
        if (text.isEmpty()) {
            return;
        }
        boolean hit = room.tryGuess(ws.getId(), text);
        Map<String, Object> chat = new HashMap<>();
        chat.put("action", "chat");
        chat.put("name", room.nameOf(ws.getId()));
        chat.put("hit", hit);
        // 猜中时不泄露明文答案，避免尚未猜中的玩家直接抄答案
        chat.put("text", hit ? "🎉 猜中啦！(+10分)" : text);
        broadcast(room, chat, null);

        if (hit) {
            if (room.allGuessed()) {
                finishRound(room);
            } else {
                syncRoom(room);
            }
        }
    }

    private void handleNextRound(WebSocketSession ws) {
        PartyRoom room = roomOf(ws.getId());
        if (room != null) {
            finishRound(room);
        }
    }

    private void finishRound(PartyRoom room) {
        String ans = room.getWord();
        room.startNextRound();
        Map<String, Object> notice = new HashMap<>();
        notice.put("action", "roundOver");
        notice.put("answer", ans);
        broadcast(room, notice, null);
        syncRoom(room);
    }

    private void syncRoom(PartyRoom room) {
        Map<String, Object> pub = room.publicState();
        pub.put("action", "state");
        for (String pid : room.playerIds()) {
            Map<String, Object> copy = new HashMap<>(pub);
            copy.put("myId", pid);
            if (pid.equals(room.getDrawerId())) {
                copy.put("word", room.getWord());
            }
            send(sessions.get(pid), copy);
        }
    }

    private void leaveCurrent(String wsId) {
        String code = wsToRoom.remove(wsId);
        if (code == null) {
            return;
        }
        PartyRoom room = rooms.get(code);
        if (room == null) {
            return;
        }
        if (room.leave(wsId)) {
            rooms.remove(code);
        } else {
            syncRoom(room);
        }
    }

    private PartyRoom roomOf(String wsId) {
        String code = wsToRoom.get(wsId);
        return code == null ? null : rooms.get(code);
    }

    private void broadcast(PartyRoom room, Map<String, Object> data, String skipId) {
        for (String pid : room.playerIds()) {
            if (pid.equals(skipId)) {
                continue;
            }
            send(sessions.get(pid), data);
        }
    }

    private void send(WebSocketSession ws, Map<String, Object> data) {
        if (ws == null || !ws.isOpen()) {
            return;
        }
        try {
            synchronized (ws) {
                ws.sendMessage(new TextMessage(mapper.writeValueAsString(data)));
            }
        } catch (IOException e) {
            log.warn("发送派对消息失败: {}", e.getMessage());
        }
    }
}
