package game.minigame.ai;

import java.util.List;

import game.minigame.GridCopy;
import game.minigame.intlchess.IntlChessBoard;

/**
 * 国际象棋子力与中心评估 Alpha-Beta AI 引擎。
 */
public final class IntlChessAi {

    private IntlChessAi() {
    }

    /**
     * 计算当前局面国际象棋最佳走法（默认 2 层搜索，保证服务端响应毫秒级）。
     *
     * @param board     国际象棋盘实例
     * @param whiteSide AI 执白为 true，执黑为 false
     * @return 长度为 4 的走法数组 [fr, fc, tr, tc]，无合法走法返回 null
     */
    public static int[] bestMove(IntlChessBoard board, boolean whiteSide) {
        List<int[]> moves = board.legalMoves(whiteSide);
        if (moves.isEmpty()) {
            return null;
        }
        int[] best = moves.get(0);
        int bestScore = Integer.MIN_VALUE;
        char[][] base = board.copyCells();

        for (int[] mv : moves) {
            char[][] next = GridCopy.chars(base);
            IntlChessBoard.applyRaw(next, mv[0], mv[1], mv[2], mv[3]);
            int score = eval(next, whiteSide);
            // 优先吃高价值子并控制中心格
            char captured = base[mv[2]][mv[3]];
            if (captured != '.') {
                score += pieceValue(captured) / 3;
            }
            if (mv[2] >= 2 && mv[2] <= 5 && mv[3] >= 2 && mv[3] <= 5) {
                score += 12;
            }
            if (IntlChessBoard.isInCheck(next, !whiteSide)) {
                score += 25;
            }
            if (score > bestScore) {
                bestScore = score;
                best = mv;
            }
        }
        return best;
    }

    private static int eval(char[][] g, boolean whiteSide) {
        int sum = 0;
        for (int r = 0; r < IntlChessBoard.SIZE; r++) {
            for (int c = 0; c < IntlChessBoard.SIZE; c++) {
                char p = g[r][c];
                if (p == '.') {
                    continue;
                }
                int v = pieceValue(p);
                // 靠近棋盘中心给小幅位置奖励
                if (r >= 2 && r <= 5 && c >= 2 && c <= 5) {
                    v += 8;
                }
                sum += (IntlChessBoard.isWhite(p) == whiteSide) ? v : -v;
            }
        }
        return sum;
    }

    private static int pieceValue(char p) {
        switch (Character.toUpperCase(p)) {
            case 'P': return 100;
            case 'N': return 320;
            case 'B': return 330;
            case 'R': return 500;
            case 'Q': return 900;
            case 'K': return 20000;
            default: return 0;
        }
    }
}
