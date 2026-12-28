package game.minigame.connect4;

import game.minigame.GridCopy;

/**
 * 四子棋（Connect 4）7 列 × 6 行重力棋盘规则。
 * <p>
 * 约定：0 = 空，1 = 红方（先手），2 = 黄方（后手）；行号 0 为顶部，5 为底部。
 */
public class Connect4Board {

    /** 棋盘行数 */
    public static final int ROWS = 6;

    /** 棋盘列数 */
    public static final int COLS = 7;

    /** 空位标记 */
    public static final int EMPTY = 0;

    /** 红方（先手） */
    public static final int RED = 1;

    /** 黄方（后手） */
    public static final int YELLOW = 2;

    /** 6×7 棋盘矩阵 [行][列] */
    private final int[][] cells = new int[ROWS][COLS];

    /** 当前轮到的落子方（1 红 / 2 黄） */
    private int turn = RED;

    /** 赢家标记（0 和棋或未结束，1 红胜，2 黄胜） */
    private int winner = EMPTY;

    /** 已落子总数 */
    private int moves;

    /** 是否已终局 */
    private boolean finished;

    /**
     * 获取当前行棋方。
     *
     * @return 1 红方，2 黄方
     */
    public int getTurn() {
        return turn;
    }

    /**
     * 获取胜方标记。
     *
     * @return 0 和棋/未结束，1 红胜，2 黄胜
     */
    public int getWinner() {
        return winner;
    }

    /**
     * 判断是否终局。
     *
     * @return true 表示已结束
     */
    public boolean isFinished() {
        return finished;
    }

    /**
     * 复制当前棋盘二维数组。
     *
     * @return 6×7 棋盘深拷贝
     */
    public int[][] snapshot() {
        return GridCopy.ints(cells);
    }

    /**
     * 查询某列可落子的最低空行索引。
     *
     * @param board 6×7 棋盘
     * @param col   列号（0~6）
     * @return 空行索引（0~5），该列已满或越界返回 -1
     */
    public static int findRow(int[][] board, int col) {
        if (col < 0 || col >= COLS) {
            return -1;
        }
        for (int r = ROWS - 1; r >= 0; r--) {
            if (board[r][col] == EMPTY) {
                return r;
            }
        }
        return -1;
    }

    /**
     * 在指定列投入一枚棋子并推进回合。
     *
     * @param col   列号（0~6）
     * @param color 棋子颜色（1 红 / 2 黄）
     * @return 落子停落的行号（0~5），失败返回 -1
     */
    public int drop(int col, int color) {
        if (finished || color != turn) {
            return -1;
        }
        int row = findRow(cells, col);
        if (row < 0) {
            return -1;
        }
        cells[row][col] = color;
        moves++;
        if (isWinAt(cells, row, col, color)) {
            winner = color;
            finished = true;
        } else if (moves >= ROWS * COLS) {
            winner = EMPTY;
            finished = true;
        } else {
            turn = (color == RED) ? YELLOW : RED;
        }
        return row;
    }

    /**
     * 检查 (row, col) 落子后是否构成四连。
     *
     * @param board 棋盘矩阵
     * @param row   行号
     * @param col   列号
     * @param color 棋子颜色
     * @return true 表示达成四子连线
     */
    public static boolean isWinAt(int[][] board, int row, int col, int color) {
        int[][] dirs = {{0, 1}, {1, 0}, {1, 1}, {1, -1}};
        for (int[] d : dirs) {
            int cnt = 1;
            cnt += countDir(board, row, col, d[0], d[1], color);
            cnt += countDir(board, row, col, -d[0], -d[1], color);
            if (cnt >= 4) {
                return true;
            }
        }
        return false;
    }

    private static int countDir(int[][] board, int r, int c, int dr, int dc, int color) {
        int n = 0;
        int nr = r + dr;
        int nc = c + dc;
        while (GridCopy.inRange(nr, nc, ROWS, COLS) && board[nr][nc] == color) {
            n++;
            nr += dr;
            nc += dc;
        }
        return n;
    }
}
