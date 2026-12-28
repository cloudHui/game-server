package game.minigame.ai;

import java.util.List;

import game.minigame.GridCopy;
import game.minigame.reversi.ReversiBoard;

/**
 * 黑白棋启发式 Alpha-Beta AI 决策引擎。
 * <p>
 * 结合经典角点权重矩阵与行动力（合法步数量）进行极小极大剪枝搜索。
 */
public final class ReversiAi {

    /** 经典 8×8 位置权重表：四角极高，紧邻角点的 X/C 位给负分避免送角 */
    private static final int[][] WEIGHTS = {
            {120, -25, 20, 10, 10, 20, -25, 120},
            {-25, -45, -5, -5, -5, -5, -45, -25},
            {20, -5, 15, 3, 3, 15, -5, 20},
            {10, -5, 3, 3, 3, 3, -5, 10},
            {10, -5, 3, 3, 3, 3, -5, 10},
            {20, -5, 15, 3, 3, 15, -5, 20},
            {-25, -45, -5, -5, -5, -5, -45, -25},
            {120, -25, 20, 10, 10, 20, -25, 120}
    };

    private ReversiAi() {
    }

    /**
     * 计算当前局面默认深度（4 层）的最佳落子坐标。
     *
     * @param board 8×8 棋盘快照
     * @param color AI 执棋颜色
     * @return 长度为 2 的数组 [x, y]，无合法步时返回 null
     */
    public static int[] bestMove(int[][] board, int color) {
        return bestMove(board, color, 4);
    }

    /**
     * 按指定搜索深度计算黑白棋最佳落子。
     *
     * @param board 8×8 棋盘快照
     * @param color AI 执棋颜色
     * @param depth 搜索深度（1~5）
     * @return 长度为 2 的数组 [x, y]，无合法步时返回 null
     */
    public static int[] bestMove(int[][] board, int color, int depth) {
        List<int[]> moves = ReversiBoard.listMovesOn(board, color);
        if (moves.isEmpty()) {
            return null;
        }
        int[] best = moves.get(0);
        int bestScore = Integer.MIN_VALUE;
        int alpha = Integer.MIN_VALUE / 2;
        int beta = Integer.MAX_VALUE / 2;

        for (int[] mv : moves) {
            int[][] next = GridCopy.ints(board);
            ReversiBoard.applyOn(next, mv[0], mv[1], color);
            int score = search(next, ReversiBoard.opponent(color), color, Math.max(0, depth - 1), alpha, beta);
            if (score > bestScore) {
                bestScore = score;
                best = mv;
            }
            if (score > alpha) {
                alpha = score;
            }
        }
        return best;
    }

    private static int search(int[][] board, int cur, int aiColor, int depth, int alpha, int beta) {
        List<int[]> moves = ReversiBoard.listMovesOn(board, cur);
        int opp = ReversiBoard.opponent(cur);
        if (depth == 0 || (moves.isEmpty() && !ReversiBoard.hasMoveOn(board, opp))) {
            return evaluate(board, aiColor);
        }
        // 当前方无合法步时直接换手继续搜索
        if (moves.isEmpty()) {
            return search(board, opp, aiColor, depth - 1, alpha, beta);
        }

        boolean maxNode = (cur == aiColor);
        int val = maxNode ? Integer.MIN_VALUE / 2 : Integer.MAX_VALUE / 2;
        for (int[] mv : moves) {
            int[][] next = GridCopy.ints(board);
            ReversiBoard.applyOn(next, mv[0], mv[1], cur);
            int score = search(next, opp, aiColor, depth - 1, alpha, beta);
            if (maxNode) {
                val = Math.max(val, score);
                alpha = Math.max(alpha, val);
            } else {
                val = Math.min(val, score);
                beta = Math.min(beta, val);
            }
            if (beta <= alpha) {
                break;
            }
        }
        return val;
    }

    private static int evaluate(int[][] board, int aiColor) {
        int opp = ReversiBoard.opponent(aiColor);
        int posScore = 0;
        int myCount = 0;
        int oppCount = 0;
        for (int r = 0; r < ReversiBoard.SIZE; r++) {
            for (int c = 0; c < ReversiBoard.SIZE; c++) {
                if (board[r][c] == aiColor) {
                    posScore += WEIGHTS[r][c];
                    myCount++;
                } else if (board[r][c] == opp) {
                    posScore -= WEIGHTS[r][c];
                    oppCount++;
                }
            }
        }
        int mobility = ReversiBoard.listMovesOn(board, aiColor).size() - ReversiBoard.listMovesOn(board, opp).size();
        // 残局阶段（总子数 > 52）提高真实子数差权重
        int pieceWeight = (myCount + oppCount > 52) ? 12 : 1;
        return posScore + mobility * 8 + (myCount - oppCount) * pieceWeight;
    }
}
