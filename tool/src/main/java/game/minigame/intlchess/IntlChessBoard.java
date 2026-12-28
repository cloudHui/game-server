package game.minigame.intlchess;

import java.util.ArrayList;
import java.util.List;

import game.minigame.GridCopy;

/**
 * 国际象棋 8×8 核心棋盘规则（白方大写 PNBRQK，黑方小写 pnbrqk，空格 '.'）。
 * <p>
 * 支持所有标准走法、兵升变皇后、王车易位、将军检测与将死/逼和终局判定。
 */
public class IntlChessBoard {

    /** 棋盘边长（8×8） */
    public static final int SIZE = 8;

    /** 马的八个日字偏移 */
    private static final int[][] KNIGHT_D = {{-2, -1}, {-2, 1}, {-1, -2}, {-1, 2}, {1, -2}, {1, 2}, {2, -1}, {2, 1}};

    /** 象的四条斜线方向 */
    private static final int[][] BISHOP_D = {{-1, -1}, {-1, 1}, {1, -1}, {1, 1}};

    /** 车的四条直线方向 */
    private static final int[][] ROOK_D = {{-1, 0}, {1, 0}, {0, -1}, {0, 1}};

    /** 后与王共用的八方向偏移 */
    private static final int[][] ALL_D = {{-1, -1}, {-1, 0}, {-1, 1}, {0, -1}, {0, 1}, {1, -1}, {1, 0}, {1, 1}};

    /** 8×8 棋盘字符矩阵（行 0 为黑方底线第 8 排，行 7 为白方底线第 1 排） */
    private final char[][] cells = new char[SIZE][SIZE];

    /** 当前是否轮到白方行棋（白先） */
    private boolean whiteTurn = true;

    /** 对局是否已结束 */
    private boolean finished;

    /** 胜方标识（"white" / "black" / "draw" / ""） */
    private String winner = "";

    /** 终局原因说明 */
    private String endReason = "";

    /** 白王、白左车、白右车是否已移动（用于王车易位合法性检查） */
    private boolean wkMoved, wraMoved, wrhMoved;

    /** 黑王、黑左车、黑右车是否已移动 */
    private boolean bkMoved, braMoved, brhMoved;

    /**
     * 构造标准国际象棋初始开局。
     */
    public IntlChessBoard() {
        String[] init = {
                "rnbqkbnr",
                "pppppppp",
                "........",
                "........",
                "........",
                "........",
                "PPPPPPPP",
                "RNBQKBNR"
        };
        for (int r = 0; r < SIZE; r++) {
            cells[r] = init[r].toCharArray();
        }
    }

    /**
     * 判断当前是否轮到白方。
     *
     * @return true 表示白方回合
     */
    public boolean isWhiteTurn() {
        return whiteTurn;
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
     * 获取胜方标识。
     *
     * @return "white"、"black"、"draw" 或空字符串
     */
    public String getWinner() {
        return winner;
    }

    /**
     * 获取终局原因。
     *
     * @return 中文终局说明
     */
    public String getEndReason() {
        return endReason;
    }

    /**
     * 读取指定位置棋子字符。
     *
     * @param r 行号（0~7）
     * @param c 列号（0~7）
     * @return 棋子字符或 '.'
     */
    public char pieceAt(int r, int c) {
        if (r < 0 || r >= SIZE || c < 0 || c >= SIZE) {
            return '.';
        }
        return cells[r][c];
    }

    /**
     * 导出 64 字符紧凑棋盘串（按行拼接）。
     *
     * @return 长度为 64 的棋盘文本
     */
    public String boardText() {
        StringBuilder sb = new StringBuilder(64);
        for (int r = 0; r < SIZE; r++) {
            sb.append(cells[r]);
        }
        return sb.toString();
    }

    /**
     * 标记某方认输并结束对局。
     *
     * @param whiteResign true 表示白方认输，false 表示黑方认输
     */
    public void resign(boolean whiteResign) {
        finished = true;
        winner = whiteResign ? "black" : "white";
        endReason = whiteResign ? "白方认输" : "黑方认输";
    }

    /**
     * 校验指定走法是否完全合法（包含不能送王被将军的校验）。
     *
     * @param fr        起点行
     * @param fc        起点列
     * @param tr        目标行
     * @param tc        目标列
     * @param whiteSide 行棋方是否为白方
     * @return true 表示合法
     */
    public boolean canMove(int fr, int fc, int tr, int tc, boolean whiteSide) {
        if (finished || whiteSide != whiteTurn) {
            return false;
        }
        for (int[] mv : legalMoves(whiteSide)) {
            if (mv[0] == fr && mv[1] == fc && mv[2] == tr && mv[3] == tc) {
                return true;
            }
        }
        return false;
    }

    /**
     * 执行一步国际象棋走法并更新将军/将死/逼和状态。
     *
     * @param fr        起点行
     * @param fc        起点列
     * @param tr        目标行
     * @param tc        目标列
     * @param whiteSide 行棋方是否为白方
     * @return true 表示走棋成功
     */
    public boolean move(int fr, int fc, int tr, int tc, boolean whiteSide) {
        if (!canMove(fr, fc, tr, tc, whiteSide)) {
            return false;
        }
        char p = cells[fr][fc];
        applyRaw(cells, fr, fc, tr, tc);
        updateCastleFlags(p, fr, fc, tr, tc);
        whiteTurn = !whiteTurn;

        // 走完后检测对手是否无合法步：被将军为将死，否则逼和
        if (legalMoves(whiteTurn).isEmpty()) {
            finished = true;
            if (isInCheck(cells, whiteTurn)) {
                winner = whiteSide ? "white" : "black";
                endReason = whiteSide ? "白方将死" : "黑方将死";
            } else {
                winner = "draw";
                endReason = "逼和";
            }
        }
        return true;
    }

    /**
     * 列出指定阵营当前全部合法走法（已过滤导致己方被将军的走法）。
     *
     * @param whiteSide true 为白方，false 为黑方
     * @return 走法列表，每项为 [fr, fc, tr, tc]
     */
    public List<int[]> legalMoves(boolean whiteSide) {
        List<int[]> raw = pseudoMoves(cells, whiteSide, true);
        List<int[]> ok = new ArrayList<>();
        for (int[] mv : raw) {
            char[][] copy = GridCopy.chars(cells);
            applyRaw(copy, mv[0], mv[1], mv[2], mv[3]);
            if (!isInCheck(copy, whiteSide)) {
                ok.add(mv);
            }
        }
        return ok;
    }

    /**
     * 判断给定棋盘上指定阵营是否正在被将军。
     *
     * @param g         8×8 棋盘
     * @param whiteSide true 检查白王，false 检查黑王
     * @return true 表示正处于被将军状态
     */
    public static boolean isInCheck(char[][] g, boolean whiteSide) {
        char king = whiteSide ? 'K' : 'k';
        int kr = -1, kc = -1;
        for (int r = 0; r < SIZE; r++) {
            for (int c = 0; c < SIZE; c++) {
                if (g[r][c] == king) {
                    kr = r;
                    kc = c;
                }
            }
        }
        if (kr < 0) {
            return true;
        }
        return isAttacked(g, kr, kc, !whiteSide);
    }

    /**
     * 复制当前内部棋盘供 AI 搜索使用。
     *
     * @return 8×8 字符矩阵拷贝
     */
    public char[][] copyCells() {
        return GridCopy.chars(cells);
    }

    /**
     * 在给定棋盘上原地执行走子（含兵升变皇后与王车易位补移车）。
     *
     * @param g  8×8 棋盘
     * @param fr 起点行
     * @param fc 起点列
     * @param tr 目标行
     * @param tc 目标列
     */
    public static void applyRaw(char[][] g, int fr, int fc, int tr, int tc) {
        char p = g[fr][fc];
        g[tr][tc] = p;
        g[fr][fc] = '.';
        // 兵抵底线自动升变皇后
        if (p == 'P' && tr == 0) {
            g[tr][tc] = 'Q';
        } else if (p == 'p' && tr == 7) {
            g[tr][tc] = 'q';
        }
        // 王车易位时联动移车
        if ((p == 'K' || p == 'k') && Math.abs(tc - fc) == 2) {
            if (tc > fc) {
                g[fr][5] = g[fr][7];
                g[fr][7] = '.';
            } else {
                g[fr][3] = g[fr][0];
                g[fr][0] = '.';
            }
        }
    }

    private void updateCastleFlags(char p, int fr, int fc, int tr, int tc) {
        if (p == 'K') wkMoved = true;
        if (p == 'k') bkMoved = true;
        if ((fr == 7 && fc == 0) || (tr == 7 && tc == 0)) wraMoved = true;
        if ((fr == 7 && fc == 7) || (tr == 7 && tc == 7)) wrhMoved = true;
        if ((fr == 0 && fc == 0) || (tr == 0 && tc == 0)) braMoved = true;
        if ((fr == 0 && fc == 7) || (tr == 0 && tc == 7)) brhMoved = true;
    }

    private List<int[]> pseudoMoves(char[][] g, boolean white, boolean allowCastle) {
        List<int[]> list = new ArrayList<>();
        for (int r = 0; r < SIZE; r++) {
            for (int c = 0; c < SIZE; c++) {
                char p = g[r][c];
                if (p == '.' || isWhite(p) != white) {
                    continue;
                }
                char u = Character.toUpperCase(p);
                if (u == 'P') {
                    addPawnMoves(g, r, c, white, list);
                } else if (u == 'N') {
                    addStepMoves(g, r, c, white, KNIGHT_D, list);
                } else if (u == 'B') {
                    addSlideMoves(g, r, c, white, BISHOP_D, list);
                } else if (u == 'R') {
                    addSlideMoves(g, r, c, white, ROOK_D, list);
                } else if (u == 'Q') {
                    addSlideMoves(g, r, c, white, ALL_D, list);
                } else if (u == 'K') {
                    addStepMoves(g, r, c, white, ALL_D, list);
                    if (allowCastle) {
                        addCastleMoves(g, white, list);
                    }
                }
            }
        }
        return list;
    }

    private void addCastleMoves(char[][] g, boolean white, List<int[]> list) {
        int row = white ? 7 : 0;
        boolean km = white ? wkMoved : bkMoved;
        if (km || isAttacked(g, row, 4, !white)) {
            return;
        }
        boolean rh = white ? wrhMoved : brhMoved;
        if (!rh && g[row][5] == '.' && g[row][6] == '.'
                && !isAttacked(g, row, 5, !white) && !isAttacked(g, row, 6, !white)) {
            list.add(new int[]{row, 4, row, 6});
        }
        boolean ra = white ? wraMoved : braMoved;
        if (!ra && g[row][1] == '.' && g[row][2] == '.' && g[row][3] == '.'
                && !isAttacked(g, row, 3, !white) && !isAttacked(g, row, 2, !white)) {
            list.add(new int[]{row, 4, row, 2});
        }
    }

    private static void addPawnMoves(char[][] g, int r, int c, boolean white, List<int[]> list) {
        int dir = white ? -1 : 1;
        int startRow = white ? 6 : 1;
        int nr = r + dir;
        if (inRange(nr, c) && g[nr][c] == '.') {
            list.add(new int[]{r, c, nr, c});
            if (r == startRow && g[r + 2 * dir][c] == '.') {
                list.add(new int[]{r, c, r + 2 * dir, c});
            }
        }
        for (int dc : new int[]{-1, 1}) {
            int nc = c + dc;
            if (inRange(nr, nc) && g[nr][nc] != '.' && isWhite(g[nr][nc]) != white) {
                list.add(new int[]{r, c, nr, nc});
            }
        }
    }

    private static void addStepMoves(char[][] g, int r, int c, boolean white, int[][] deltas, List<int[]> list) {
        for (int[] d : deltas) {
            int nr = r + d[0], nc = c + d[1];
            if (inRange(nr, nc) && (g[nr][nc] == '.' || isWhite(g[nr][nc]) != white)) {
                list.add(new int[]{r, c, nr, nc});
            }
        }
    }

    private static void addSlideMoves(char[][] g, int r, int c, boolean white, int[][] dirs, List<int[]> list) {
        for (int[] d : dirs) {
            int nr = r + d[0], nc = c + d[1];
            while (inRange(nr, nc)) {
                if (g[nr][nc] == '.') {
                    list.add(new int[]{r, c, nr, nc});
                } else {
                    if (isWhite(g[nr][nc]) != white) {
                        list.add(new int[]{r, c, nr, nc});
                    }
                    break;
                }
                nr += d[0];
                nc += d[1];
            }
        }
    }

    private static boolean isAttacked(char[][] g, int tr, int tc, boolean byWhite) {
        int pDir = byWhite ? 1 : -1;
        char pawn = byWhite ? 'P' : 'p';
        for (int dc : new int[]{-1, 1}) {
            if (inRange(tr + pDir, tc + dc) && g[tr + pDir][tc + dc] == pawn) {
                return true;
            }
        }
        char knight = byWhite ? 'N' : 'n';
        for (int[] d : KNIGHT_D) {
            if (inRange(tr + d[0], tc + d[1]) && g[tr + d[0]][tc + d[1]] == knight) {
                return true;
            }
        }
        char king = byWhite ? 'K' : 'k';
        for (int[] d : ALL_D) {
            if (inRange(tr + d[0], tc + d[1]) && g[tr + d[0]][tc + d[1]] == king) {
                return true;
            }
        }
        char rook = byWhite ? 'R' : 'r';
        char queen = byWhite ? 'Q' : 'q';
        char bishop = byWhite ? 'B' : 'b';
        for (int[] d : ROOK_D) {
            if (rayHit(g, tr, tc, d[0], d[1], rook, queen)) {
                return true;
            }
        }
        for (int[] d : BISHOP_D) {
            if (rayHit(g, tr, tc, d[0], d[1], bishop, queen)) {
                return true;
            }
        }
        return false;
    }

    private static boolean rayHit(char[][] g, int r, int c, int dr, int dc, char t1, char t2) {
        int nr = r + dr, nc = c + dc;
        while (inRange(nr, nc)) {
            char p = g[nr][nc];
            if (p != '.') {
                return p == t1 || p == t2;
            }
            nr += dr;
            nc += dc;
        }
        return false;
    }

    /**
     * 判断给定棋子字符是否属于白方（大写）。
     *
     * @param p 棋子字符
     * @return true 表示白方棋子
     */
    public static boolean isWhite(char p) {
        return p >= 'A' && p <= 'Z';
    }

    private static boolean inRange(int r, int c) {
        return GridCopy.inRange(r, c, SIZE, SIZE);
    }
}
