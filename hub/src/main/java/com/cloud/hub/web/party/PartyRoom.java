package com.cloud.hub.web.party;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 家庭多人派对房间（支持你画我猜轮流作画与猜词计分）。
 */
public class PartyRoom {

    /** 6 位房间邀请码 */
    private final String roomCode;

    /** 在房玩家列表 <WebSocketSessionId, 昵称> */
    private final Map<String, String> players = new LinkedHashMap<>();

    /** 玩家积分表 <WebSocketSessionId, 当前分数> */
    private final Map<String, Integer> scores = new HashMap<>();

    /** 本轮已猜中的玩家会话 ID 集合 */
    private final Set<String> guessed = new HashSet<>();

    /** 当前画手会话 ID */
    private String drawerId;

    /** 当前题词 */
    private String word = "";

    /** 当前轮次序号 */
    private int round;

    /**
     * 创建指定房号的派对房间。
     *
     * @param roomCode 房号
     */
    public PartyRoom(String roomCode) {
        this.roomCode = roomCode;
    }

    /** 获取房号 */
    public String getRoomCode() {
        return roomCode;
    }

    /** 获取当前画手会话 ID */
    public String getDrawerId() {
        return drawerId;
    }

    /** 获取当前题词 */
    public String getWord() {
        return word;
    }

    /** 获取在房玩家会话 ID 集合 */
    public List<String> playerIds() {
        return new ArrayList<>(players.keySet());
    }

    /** 获取指定玩家昵称 */
    public String nameOf(String wsId) {
        return players.getOrDefault(wsId, "玩家");
    }

    /** 加入房间 */
    public synchronized void join(String wsId, String name) {
        players.put(wsId, (name == null || name.trim().isEmpty()) ? "游客" : name.trim());
        scores.putIfAbsent(wsId, 0);
        if (drawerId == null) {
            startNextRound();
        }
    }

    /** 离开房间，返回房间是否已空 */
    public synchronized boolean leave(String wsId) {
        players.remove(wsId);
        scores.remove(wsId);
        guessed.remove(wsId);
        if (players.isEmpty()) {
            drawerId = null;
            word = "";
            return true;
        }
        if (wsId.equals(drawerId)) {
            startNextRound();
        }
        return false;
    }

    /** 开启下一轮并轮换画手与随机词条 */
    public synchronized void startNextRound() {
        List<String> ids = new ArrayList<>(players.keySet());
        if (ids.isEmpty()) {
            drawerId = null;
            word = "";
            return;
        }
        int nextIdx = 0;
        if (drawerId != null) {
            int cur = ids.indexOf(drawerId);
            nextIdx = (cur + 1) % ids.size();
        }
        drawerId = ids.get(nextIdx);
        word = DrawWords.pick();
        guessed.clear();
        round++;
    }

    /**
     * 校验某玩家的猜测文本是否命中当前题词并计分。
     *
     * @param wsId 猜词玩家会话 ID
     * @param text 猜测内容
     * @return true 表示首次猜中并已加分
     */
    public synchronized boolean tryGuess(String wsId, String text) {
        if (word == null || word.isEmpty() || wsId.equals(drawerId) || guessed.contains(wsId)) {
            return false;
        }
        if (text != null && text.trim().equals(word)) {
            guessed.add(wsId);
            scores.put(wsId, scores.getOrDefault(wsId, 0) + 10);
            if (drawerId != null) {
                scores.put(drawerId, scores.getOrDefault(drawerId, 0) + 5);
            }
            return true;
        }
        return false;
    }

    /** 是否除画手外全部玩家均已猜中 */
    public synchronized boolean allGuessed() {
        return players.size() > 1 && guessed.size() >= players.size() - 1;
    }

    /** 构造广播给全房间的公开状态快照（不含明文答案） */
    public synchronized Map<String, Object> publicState() {
        List<Map<String, Object>> list = new ArrayList<>();
        for (Map.Entry<String, String> e : players.entrySet()) {
            Map<String, Object> p = new HashMap<>();
            p.put("id", e.getKey());
            p.put("name", e.getValue());
            p.put("score", scores.getOrDefault(e.getKey(), 0));
            p.put("drawer", e.getKey().equals(drawerId));
            p.put("guessed", guessed.contains(e.getKey()));
            list.add(p);
        }
        Map<String, Object> m = new HashMap<>();
        m.put("roomCode", roomCode);
        m.put("round", round);
        m.put("drawerId", drawerId);
        m.put("drawerName", nameOf(drawerId));
        m.put("wordLen", word == null ? 0 : word.length());
        m.put("players", list);
        return m;
    }
}
