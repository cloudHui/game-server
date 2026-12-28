package com.cloud.hub.web.minigame.intlchess;

import java.util.Map;

import com.cloud.hub.web.minigame.BoardEngine;

import game.minigame.intlchess.IntlChessBoard;

/**
 * 国际象棋 1v1 联机对战引擎。
 */
public class IntlChessEngine extends BoardEngine {

    /** 国际象棋 8×8 棋盘实例 */
    private final IntlChessBoard board = new IntlChessBoard();

    public IntlChessEngine() {
        super("intlchess", "white", "black");
    }

    /** 获取底层国际象棋盘（供 AI 计算调用） */
    public IntlChessBoard getBoard() {
        return board;
    }

    @Override
    public boolean isFinished() {
        return board.isFinished();
    }

    @Override
    public MoveResult applyMove(Map<String, Object> data, boolean isSideA) {
        Integer fr = intArg(data, "fr");
        Integer fc = intArg(data, "fc");
        Integer tr = intArg(data, "tr");
        Integer tc = intArg(data, "tc");
        if (fr == null || fc == null || tr == null || tc == null) {
            return MoveResult.fail("缺少走法坐标");
        }
        if (!board.move(fr, fc, tr, tc, isSideA)) {
            return MoveResult.fail("非法走法");
        }
        Map<String, Object> out = snapshot();
        out.put("fr", fr);
        out.put("fc", fc);
        out.put("tr", tr);
        out.put("tc", tc);
        out.put("finished", board.isFinished());
        out.put("winner", board.getWinner());
        out.put("reason", board.getEndReason());
        return MoveResult.success(out);
    }

    @Override
    public Map<String, Object> resign(boolean isSideA) {
        board.resign(isSideA);
        return gameResult();
    }

    @Override
    public Map<String, Object> snapshot() {
        return mapOf("board", board.boardText(), "whiteTurn", board.isWhiteTurn());
    }

    @Override
    public Map<String, Object> gameResult() {
        Map<String, Object> out = endMap(board.getWinner(), board.getEndReason());
        out.put("board", board.boardText());
        return out;
    }
}
