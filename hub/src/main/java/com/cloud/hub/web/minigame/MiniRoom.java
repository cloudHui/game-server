package com.cloud.hub.web.minigame;

import java.util.Map;
import java.util.UUID;

import com.cloud.hub.web.minigame.chess.ChessEngine;
import com.cloud.hub.web.minigame.connect4.Connect4Engine;
import com.cloud.hub.web.minigame.gomoku.GomokuEngine;
import com.cloud.hub.web.minigame.intlchess.IntlChessEngine;
import com.cloud.hub.web.minigame.reversi.ReversiEngine;

import utils.replay.ReplayTape;

/**
 * 休闲小游戏房间（1v1 对局）。
 * <p>
 * <b>职责边界与使用场景：</b>
 * <ul>
 *   <li>管理房间内双方玩家的会话、ID 与昵称映射；</li>
 *   <li>持有 {@link MiniGameEngine} 引擎实例，将具体棋类的差异性操作委托给引擎多态处理；</li>
 *   <li>由 {@link com.cloud.hub.web.handler.MiniGameWebSocketHandler} 在匹配成功时创建。</li>
 * </ul>
 */
public class MiniRoom {
    public enum GameType {
        GOMOKU, CHESS, REVERSI, CONNECT4, INTL_CHESS
    }

    public static final String BOT_SESSION = "BOT_SESSION";

    public boolean isBotGame() {
        return BOT_SESSION.equals(playerBSession) || BOT_SESSION.equals(playerASession);
    }

    private final String roomId = UUID.randomUUID().toString().replace("-", "").substring(0, 12);
    private final GameType gameType;
    private final String playerASession;
    private final int playerAUserId;
    private final String playerAName;
    private final String playerBSession;
    private final int playerBUserId;
    private final String playerBName;

    /** 统一引擎实例，封装具体棋类的全部差异化操作 */
    private final MiniGameEngine engine;

    /** 对局回放动作带，记录整场对弈时序数据 */
    private final ReplayTape<Map<String, Object>> replayTape;

    /** 玩家 A 初始天梯积分 */
    private int playerARating = 1200;

    /** 玩家 B 初始天梯积分 */
    private int playerBRating = 1200;

    public MiniRoom(GameType gameType,
                    String aSession, int aUserId, String aName,
                    String bSession, int bUserId, String bName) {
        this.gameType = gameType;
        this.playerASession = aSession;
        this.playerAUserId = aUserId;
        this.playerAName = aName == null || aName.isEmpty() ? ("玩家" + aUserId) : aName;
        this.playerBSession = bSession;
        this.playerBUserId = bUserId;
        this.playerBName = bName == null || bName.isEmpty() ? ("玩家" + bUserId) : bName;
        // 根据游戏类型创建对应引擎与回放编号，新增棋类只需在此追加一个分支
        this.engine = createEngine(gameType);
        this.replayTape = new ReplayTape<>(roomId, 101 + gameType.ordinal(), System.currentTimeMillis());
    }

    private static MiniGameEngine createEngine(GameType type) {
        switch (type) {
            case CHESS: return new ChessEngine();
            case REVERSI: return new ReversiEngine();
            case CONNECT4: return new Connect4Engine();
            case INTL_CHESS: return new IntlChessEngine();
            default: return new GomokuEngine();
        }
    }

    public ReplayTape<Map<String, Object>> getReplayTape() {
        return replayTape;
    }

    public int getPlayerARating() {
        return playerARating;
    }

    public void setPlayerARating(int playerARating) {
        this.playerARating = playerARating;
    }

    public int getPlayerBRating() {
        return playerBRating;
    }

    public void setPlayerBRating(int playerBRating) {
        this.playerBRating = playerBRating;
    }

    public String getRoomId() {
        return roomId;
    }

    public GameType getGameType() {
        return gameType;
    }

    /**
     * 获取统一引擎实例。
     * <p>
     * Handler 通过此方法多态调用落子、认输、快照等操作，无需关心具体棋类。
     */
    public MiniGameEngine getEngine() {
        return engine;
    }

    public String getPlayerASession() {
        return playerASession;
    }

    public String getPlayerBSession() {
        return playerBSession;
    }

    public int getPlayerAUserId() {
        return playerAUserId;
    }

    public int getPlayerBUserId() {
        return playerBUserId;
    }

    public String getPlayerAName() {
        return playerAName;
    }

    public String getPlayerBName() {
        return playerBName;
    }

    public boolean containsSession(String sessionId) {
        return playerASession.equals(sessionId) || playerBSession.equals(sessionId);
    }

    public String opponentSession(String sessionId) {
        if (playerASession.equals(sessionId)) {
            return playerBSession;
        }
        if (playerBSession.equals(sessionId)) {
            return playerASession;
        }
        return null;
    }

    /**
     * 判断指定会话是否为 A 方（先手）。
     * <p>
     * 五子棋中 A 执黑先手，象棋中 A 执红先手。
     */
    public boolean isSideA(String sessionId) {
        return playerASession.equals(sessionId);
    }
}

