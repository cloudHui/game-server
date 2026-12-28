package game.minigame.ai;

import game.minigame.connect4.Connect4Board;

/**
 * 四子棋 Alpha-Beta 极小极大 AI 引擎。
 * <p>
 * 优先搜索中路列提高剪枝效率，并通过 4 格滑动窗口评估攻防态势。
 */
public final class Connect4Ai {

    /** 从中间向两侧展开的列搜索顺序，显著提升 Alpha-Beta 剪枝率 */
    private static final int[] COL_ORDER = {3, 2, 4, 1, 5, 0, 6};

    private Connect4Ai() {
    }

    /**
     * 计算四子棋推荐落子列（默认深度 5 层）。
     *
     * @param board 6×7 棋盘快照
     * @param color AI 颜色（1 红 / 2 黄）
     * @return 推荐列号（0~6），无列可落返回 -1
     */
    public static int bestCol(int[][] board, int color) {
        return bestCol(board, color, 5);
    }

    /**
     * 按指定深度计算四子棋推荐落子列。
     *
     * @param board 6×7 棋盘快照
     * @param color AI 颜色
     * @param depth 搜索深度（1~6）
     * @return 推荐列号（0~6），棋盘满返回 -1
     */
    public static int bestCol(int[][] board, int color, int depth) {
        int opp = (color == Connect4Board.RED) ? Connect4Board.YELLOW : Connect4Board.RED;
        // 一步绝杀或一步必防优先直接返回，确保响应迅速且不犯低级错
        int winCol = findWinCol(board, color);
        if (winCol >= 0) {
            return winCol;
        }
        int blockCol = findWinCol(board, opp);
        if (blockCol >= 0) {
            return blockCol;
        }

        int bestCol = -1;
        int bestScore = Integer.MIN_VALUE;
        int alpha = Integer.MIN_VALUE / 2;
        int beta = Integer.MAX_VALUE / 2;

        for (int col : COL_ORDER) {
            int row = Connect4Board.findRow(board, col);
            if (row < 0) {
                continue;
            }
            if (bestCol < 0) {
                bestCol = col;
            }
            board[row][col] = color;
            int score = search(board, opp, color, Math.max(0, depth - 1), alpha, beta);
            board[row][col] = Connect4Board.EMPTY;
            if (score > bestScore) {
                bestScore = score;
                bestCol = col;
            }
            alpha = Math.max(alpha, score);
        }
        return bestCol;
    }

    private static int findWinCol(int[][] board, int color) {
        for (int col : COL_ORDER) {
            int r = Connect4Board.findRow(board, col);
            if (r >= 0) {
                board[r][col] = color;
                boolean win = Connect4Board.isWinAt(board, r, col, color);
                board[r][col] = Connect4Board.EMPTY;
                if (win) {
                    return col;
                }
            }
        }
        return -1;
    }

    private static int search(int[][] board, int cur, int ai, int depth, int alpha, int beta) {
        int opp = (cur == Connect4Board.RED) ? Connect4Board.YELLOW : Connect4Board.RED;
        if (depth == 0) {
            return eval(board, ai);
        }
        boolean any = false;
        boolean maxNode = (cur == ai);
        int best = maxNode ? Integer.MIN_VALUE / 2 : Integer.MAX_VALUE / 2;

        for (int col : COL_ORDER) {
            int row = Connect4Board.findRow(board, col);
            if (row < 0) {
                continue;
            }
            any = true;
            board[row][col] = cur;
            int val;
            if (Connect4Board.isWinAt(board, row, col, cur)) {
                val = maxNode ? (100000 + depth) : (-100000 - depth);
            } else {
                val = search(board, opp, ai, depth - 1, alpha, beta);
            }
            board[row][col] = Connect4Board.EMPTY;

            if (maxNode) {
                best = Math.max(best, val);
                alpha = Math.max(alpha, best);
            } else {
                best = Math.min(best, val);
                beta = Math.min(beta, best);
            }
            if (beta <= alpha) {
                break;
            }
        }
        return any ? best : 0;
    }

    private static int eval(int[][] board, int ai) {
        int opp = (ai == Connect4Board.RED) ? Connect4Board.YELLOW : Connect4Board.RED;
        int score = 0;
        // 中列控制加权
        for (int r = 0; r < Connect4Board.ROWS; r++) {
            if (board[r][3] == ai) {
                score += 6;
            } else if (board[r][3] == opp) {
                score -= 6;
            }
        }
        // 横、竖、双斜 4 格窗口评分
        int[][] dirs = {{0, 1}, {1, 0}, {1, 1}, {1, -1}};
        for (int r = 0; r < Connect4Board.ROWS; r++) {
            for (int c = 0; c < Connect4Board.COLS; c++) {
                for (int[] d : dirs) {
                    int er = r + 3 * d[0];
                    int ec = c + 3 * d[1];
                    if (er < 0 || er >= Connect4Board.ROWS || ec < 0 || ec >= Connect4Board.COLS) {
                        continue;
                    }
                    score += windowScore(board, r, c, d[0], d[1], ai, opp);
                }
            }
        }
        return score;
    }

    private static int windowScore(int[][] b, int r, int c, int dr, int dc, int ai, int opp) {
        int me = 0;
        int en = 0;
        for (int i = 0; i < 4; i++) {
            int v = b[r + i * dr][c + i * dc];
            if (v == ai) {
                me++;
            } else if (v == opp) {
                en++;
            }
        }
        if (me > 0 && en > 0) {
            return 0;
        }
        if (me == 3) {
            return 18;
        }
        if (me == 2) {
            return 4;
        }
        if (en == 3) {
            return -22;
        }
        if (en == 2) {
            return -4;
        }
        return 0;
    }
}
