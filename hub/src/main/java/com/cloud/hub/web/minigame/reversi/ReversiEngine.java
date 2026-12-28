package com.cloud.hub.web.minigame.reversi;

import java.util.Map;

import com.cloud.hub.web.minigame.BoardEngine;

import game.minigame.reversi.ReversiBoard;

/**
 * 黑白棋 1v1 联机对战引擎。
 */
public class ReversiEngine extends BoardEngine {

    /** 黑白棋 8×8 棋盘实例 */
    private final ReversiBoard board = new ReversiBoard();

    public ReversiEngine() {
        super("reversi", "black", "white");
    }

    /** 获取底层黑白棋盘（供 AI 计算调用） */
    public ReversiBoard getBoard() {
        return board;
    }

    @Override
    public boolean isFinished() {
        return board.isFinished();
    }

    @Override
    public MoveResult applyMove(Map<String, Object> data, boolean isSideA) {
        Integer x = intArg(data, "x");
        Integer y = intArg(data, "y");
        if (x == null || y == null) {
            return MoveResult.fail("缺少落子坐标");
        }
        int color = isSideA ? ReversiBoard.BLACK : ReversiBoard.WHITE;
        if (!board.place(x, y, color)) {
            return MoveResult.fail("该位置无法翻转对方棋子");
        }
        Map<String, Object> out = snapshot();
        out.put("x", x);
        out.put("y", y);
        out.put("color", color);
        out.put("finished", board.isFinished());
        out.put("winner", board.getWinner());
        return MoveResult.success(out);
    }

    @Override
    public Map<String, Object> resign(boolean isSideA) {
        return endMap(isSideA ? ReversiBoard.WHITE : ReversiBoard.BLACK, "认输");
    }

    @Override
    public Map<String, Object> snapshot() {
        return mapOf(
                "board", board.snapshot(),
                "turn", board.getTurn(),
                "blackCount", board.count(ReversiBoard.BLACK),
                "whiteCount", board.count(ReversiBoard.WHITE)
        );
    }

    @Override
    public Map<String, Object> gameResult() {
        int b = board.count(ReversiBoard.BLACK);
        int w = board.count(ReversiBoard.WHITE);
        return endMap(board.getWinner(), "终局比分 黑 " + b + " : 白 " + w);
    }
}
