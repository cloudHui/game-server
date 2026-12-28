package com.cloud.hub.web.minigame.connect4;

import java.util.Map;

import com.cloud.hub.web.minigame.BoardEngine;

import game.minigame.connect4.Connect4Board;

/**
 * 四子棋 1v1 联机对战引擎。
 */
public class Connect4Engine extends BoardEngine {

    /** 四子棋 6×7 棋盘实例 */
    private final Connect4Board board = new Connect4Board();

    public Connect4Engine() {
        super("connect4", "red", "yellow");
    }

    /** 获取底层四子棋盘（供 AI 计算调用） */
    public Connect4Board getBoard() {
        return board;
    }

    @Override
    public boolean isFinished() {
        return board.isFinished();
    }

    @Override
    public MoveResult applyMove(Map<String, Object> data, boolean isSideA) {
        Integer col = intArg(data, "col");
        if (col == null) {
            return MoveResult.fail("缺少列号");
        }
        int color = isSideA ? Connect4Board.RED : Connect4Board.YELLOW;
        int row = board.drop(col, color);
        if (row < 0) {
            return MoveResult.fail("该列无法落子");
        }
        return MoveResult.success(mapOf(
                "col", col,
                "row", row,
                "color", color,
                "turn", board.getTurn(),
                "finished", board.isFinished(),
                "winner", board.getWinner()
        ));
    }

    @Override
    public Map<String, Object> resign(boolean isSideA) {
        return endMap(isSideA ? Connect4Board.YELLOW : Connect4Board.RED, "认输");
    }

    @Override
    public Map<String, Object> snapshot() {
        return mapOf("board", board.snapshot(), "turn", board.getTurn());
    }

    @Override
    public Map<String, Object> gameResult() {
        return endMap(board.getWinner(), board.getWinner() == 0 ? "和棋" : "四子连线");
    }
}
