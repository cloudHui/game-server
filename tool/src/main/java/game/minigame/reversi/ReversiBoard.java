package game.minigame.reversi;

import java.util.ArrayList;
import java.util.List;

import game.minigame.GridCopy;

/**
 * 黑白棋（翻转棋 / Othello）8×8 核心棋盘规则。
 * <p>
 * 约定：0 = 空位，1 = 黑棋（先手），2 = 白棋（后手）。
 * 落子必须至少夹住对方 1 枚棋子；若一方无合法步则自动跳过回合，双方均无步时终局并按子数判胜负。
 */
public class ReversiBoard {

    /** 棋盘边长（8 格） */
    public static final int SIZE = 8;

    /** 空位标记 */
    public static final int EMPTY = 0;

    /** 黑棋标记（先手） */
    public static final int BLACK = 1;

    /** 白棋标记（后手） */
    public static final int WHITE = 2;

    /** 八方向行偏移 */
    private static final int[] DR = {-1, -1, -1, 0, 0, 1, 1, 1};

    /** 八方向列偏移 */
    private static final int[] DC = {-1, 0, 1, -1, 1, -1, 0, 1};

    /** 8×8 棋盘状态矩阵 [行][列] */
    private final int[][] cells = new int[SIZE][SIZE];

    /** 当前行棋方颜色（1 黑 / 2 白） */
    private int turn = BLACK;

    /** 胜方标记（0 和棋，1 黑胜，2 白胜） */
    private int winner = EMPTY;

    /** 终局标记 */
    private boolean finished;

    /**
     * 构造标准黑白棋开局（中央四子交叉摆放，黑先）。
     */
    public ReversiBoard() {
        cells[3][3] = WHITE;
        cells[3][4] = BLACK;
        cells[4][3] = BLACK;
        cells[4][4] = WHITE;
    }

    /**
     * 获取当前行棋方。
     *
     * @return 1 表示黑棋，2 表示白棋
     */
    public int getTurn() {
        return turn;
    }

    /**
     * 获取胜方颜色。
     *
     * @return 0 表示和棋或未终局，1 表示黑胜，2 表示白胜
     */
    public int getWinner() {
        return winner;
    }

    /**
     * 判断对局是否结束。
     *
     * @return true 表示已终局
     */
    public boolean isFinished() {
        return finished;
    }

    /**
     * 复制当前 8×8 棋盘快照。
     *
     * @return 深拷贝的二维整型数组
     */
    public int[][] snapshot() {
        return GridCopy.ints(cells);
    }

    /**
     * 统计指定颜色当前棋子总数。
     *
     * @param color 棋子颜色（1 黑 / 2 白）
     * @return 棋盘上该颜色的棋子数量
     */
    public int count(int color) {
        int n = 0;
        for (int r = 0; r < SIZE; r++) {
            for (int c = 0; c < SIZE; c++) {
                if (cells[r][c] == color) {
                    n++;
                }
            }
        }
        return n;
    }

    /**
     * 判断指定颜色在 (x, y) 落子是否合法。
     *
     * @param x     列号（0~7）
     * @param y     行号（0~7）
     * @param color 落子颜色
     * @return true 表示合法可翻子
     */
    public boolean canMove(int x, int y, int color) {
        return canMoveOn(cells, x, y, color);
    }

    /**
     * 静态检查任意棋盘矩阵上某点是否为合法落点。
     *
     * @param board 8×8 棋盘矩阵
     * @param x     列号（0~7）
     * @param y     行号（0~7）
     * @param color 落子颜色
     * @return true 表示该落点能翻转至少 1 枚对方棋子
     */
    public static boolean canMoveOn(int[][] board, int x, int y, int color) {
        if (!GridCopy.inRange(y, x, SIZE, SIZE) || board[y][x] != EMPTY) {
            return false;
        }
        for (int d = 0; d < 8; d++) {
            if (flipsInDir(board, x, y, DR[d], DC[d], color) > 0) {
                return true;
            }
        }
        return false;
    }

    /** 统计单个方向上能夹住并翻转的对手子数 */
    private static int flipsInDir(int[][] board, int x, int y, int dr, int dc, int color) {
        int opp = opponent(color);
        int r = y + dr;
        int c = x + dc;
        int seen = 0;
        while (GridCopy.inRange(r, c, SIZE, SIZE) && board[r][c] == opp) {
            seen++;
            r += dr;
            c += dc;
        }
        return (seen > 0 && GridCopy.inRange(r, c, SIZE, SIZE) && board[r][c] == color) ? seen : 0;
    }

    /**
     * 检查指定颜色在当前棋盘是否存在至少一个合法落点。
     *
     * @param color 棋子颜色
     * @return true 表示有棋可走
     */
    public boolean hasMove(int color) {
        return hasMoveOn(cells, color);
    }

    /**
     * 静态检查任意棋盘上指定颜色是否存在合法落点。
     *
     * @param board 8×8 棋盘矩阵
     * @param color 棋子颜色
     * @return true 表示存在合法落点
     */
    public static boolean hasMoveOn(int[][] board, int color) {
        return !listMovesOn(board, color).isEmpty();
    }

    /**
     * 列出任意棋盘上指定颜色的全部合法落子点。
     *
     * @param board 8×8 棋盘矩阵
     * @param color 落子颜色
     * @return 合法落点坐标列表，每项为 [x, y]
     */
    public static List<int[]> listMovesOn(int[][] board, int color) {
        List<int[]> list = new ArrayList<>();
        for (int y = 0; y < SIZE; y++) {
            for (int x = 0; x < SIZE; x++) {
                if (canMoveOn(board, x, y, color)) {
                    list.add(new int[]{x, y});
                }
            }
        }
        return list;
    }

    /**
     * 在任意棋盘矩阵上执行落子并翻转被夹住的棋子（供 AI 搜索复用）。
     *
     * @param board 8×8 棋盘矩阵
     * @param x     列号
     * @param y     行号
     * @param color 落子颜色
     * @return 本步翻转的对方棋子数，0 表示非法落子
     */
    public static int applyOn(int[][] board, int x, int y, int color) {
        if (!GridCopy.inRange(y, x, SIZE, SIZE) || board[y][x] != EMPTY) {
            return 0;
        }
        int flipped = 0;
        for (int d = 0; d < 8; d++) {
            int n = flipsInDir(board, x, y, DR[d], DC[d], color);
            for (int i = 1; i <= n; i++) {
                board[y + DR[d] * i][x + DC[d] * i] = color;
            }
            flipped += n;
        }
        if (flipped > 0) {
            board[y][x] = color;
        }
        return flipped;
    }

    /**
     * 执行当前对局落子并推进回合状态。
     *
     * @param x     列号（0~7）
     * @param y     行号（0~7）
     * @param color 落子方颜色
     * @return true 表示落子成功
     */
    public boolean place(int x, int y, int color) {
        if (finished || color != turn) {
            return false;
        }
        if (applyOn(cells, x, y, color) <= 0) {
            return false;
        }
        int next = opponent(color);
        // 规则要求对手无合法步时自动跳过其回合，双方均无步则立即结算
        if (hasMove(next)) {
            turn = next;
        } else if (hasMove(color)) {
            turn = color;
        } else {
            finished = true;
            int b = count(BLACK);
            int w = count(WHITE);
            winner = b > w ? BLACK : (w > b ? WHITE : EMPTY);
        }
        return true;
    }

    /**
     * 获取对方颜色。
     *
     * @param color 当前颜色
     * @return 对手颜色
     */
    public static int opponent(int color) {
        return color == BLACK ? WHITE : BLACK;
    }
}
