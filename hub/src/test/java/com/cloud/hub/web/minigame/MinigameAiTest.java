package com.cloud.hub.web.minigame;

import game.minigame.ai.ChessAi;
import game.minigame.ai.Connect4Ai;
import game.minigame.ai.GomokuAi;
import game.minigame.ai.IntlChessAi;
import game.minigame.ai.ReversiAi;
import game.minigame.chess.ChessBoard;
import game.minigame.connect4.Connect4Board;
import game.minigame.gomoku.GomokuBoard;
import game.minigame.intlchess.IntlChessBoard;
import game.minigame.reversi.ReversiBoard;
import game.minigame.texas.TexasEval;
import org.junit.Test;

import static org.junit.Assert.*;

/**
 * 五子棋与中国象棋启发式 AI 引擎自动化测试。
 *
 * @author cloud
 */
public class MinigameAiTest {

    @Test
    public void testGomokuAiOpeningAndBlocking() {
        GomokuBoard board = new GomokuBoard();

        // 1. 空棋盘 AI 作为黑棋开局应落子天元 (7, 7)
        int[] firstMove = GomokuAi.bestMove(board.snapshot(), GomokuBoard.BLACK);
        assertNotNull(firstMove);
        assertEquals(7, firstMove[0]);
        assertEquals(7, firstMove[1]);

        // 2. 模拟黑棋即将连五 (4 连)，白棋 AI 必须进行强防守封堵
        board.place(1, 1, GomokuBoard.BLACK);
        board.place(0, 0, GomokuBoard.WHITE); // 白棋垫步
        board.place(2, 1, GomokuBoard.BLACK);
        board.place(0, 1, GomokuBoard.WHITE);
        board.place(3, 1, GomokuBoard.BLACK);
        board.place(0, 2, GomokuBoard.WHITE);
        board.place(4, 1, GomokuBoard.BLACK);

        int[] defenseMove = GomokuAi.bestMove(board.snapshot(), GomokuBoard.WHITE);
        assertNotNull(defenseMove);
        // 防守落点应在两端之一：(0, 1) 已被占，所以应在 (5, 1)
        assertEquals(5, defenseMove[0]);
        assertEquals(1, defenseMove[1]);
    }

    @Test
    public void testChessAiLegalMoveAndCapture() {
        ChessBoard board = new ChessBoard();

        // 红方先手，计算 AI 决策
        int[] redMove = ChessAi.bestMove(board, true);
        assertNotNull(redMove);
        assertEquals(4, redMove.length);

        // 验证移动合法性
        int fr = redMove[0];
        int fc = redMove[1];
        int tr = redMove[2];
        int tc = redMove[3];
        assertTrue("AI 生成的起点应有红方棋子", ChessBoard.isRedPiece(board.getPieceAt(fr, fc)));
        assertTrue("AI 生成的落子应符合规则", board.canMove(fr, fc, tr, tc, true));

        // 实际走子并切换至黑方回合
        boolean moved = board.move(fr, fc, tr, tc, true);
        assertTrue(moved);
        assertFalse(board.isRedTurn());

        // 黑方 AI 决策走子
        int[] blackMove = ChessAi.bestMove(board, false);
        assertNotNull(blackMove);
        assertTrue("AI 生成的黑方走子合法", board.canMove(blackMove[0], blackMove[1], blackMove[2], blackMove[3], false));
    }

    @Test
    public void testReversiConnect4IntlChessAndTexasEval() {
        // 1. 黑白棋规则与 AI 合法落子
        ReversiBoard rev = new ReversiBoard();
        int[] revMove = ReversiAi.bestMove(rev.snapshot(), ReversiBoard.BLACK, 3);
        assertNotNull(revMove);
        assertTrue("黑白棋 AI 落子应合法", rev.place(revMove[0], revMove[1], ReversiBoard.BLACK));
        assertEquals(4, rev.count(ReversiBoard.BLACK));

        // 2. 四子棋一步绝杀防守检验
        Connect4Board c4 = new Connect4Board();
        c4.drop(0, Connect4Board.RED);
        c4.drop(6, Connect4Board.YELLOW);
        c4.drop(1, Connect4Board.RED);
        c4.drop(6, Connect4Board.YELLOW);
        c4.drop(2, Connect4Board.RED);
        assertEquals("黄方必须拦截第 3 列防红方四连", 3, Connect4Ai.bestCol(c4.snapshot(), Connect4Board.YELLOW, 3));

        // 3. 国际象棋开局 AI 走子合法性
        IntlChessBoard ic = new IntlChessBoard();
        int[] wMove = IntlChessAi.bestMove(ic, true);
        assertNotNull(wMove);
        assertTrue("国际象棋白方 AI 走子合法", ic.move(wMove[0], wMove[1], wMove[2], wMove[3], true));
        assertFalse(ic.isWhiteTurn());

        // 4. 德州扑克 7 选 5 牌型评估（皇家同花顺 > 葫芦 > 两对 > 高牌）
        int royal = TexasEval.score(new int[]{8, 9, 10, 11, 12, 0, 13}); // 黑桃 10 J Q K A
        int fullHouse = TexasEval.score(new int[]{12, 25, 38, 11, 24, 0, 1}); // AAA KK
        int highCard = TexasEval.score(new int[]{0, 15, 30, 45, 7, 22, 37});
        assertEquals("皇家同花顺", TexasEval.rankName(royal));
        assertEquals("葫芦", TexasEval.rankName(fullHouse));
        assertTrue(royal > fullHouse);
        assertTrue(fullHouse > highCard);
    }
}
