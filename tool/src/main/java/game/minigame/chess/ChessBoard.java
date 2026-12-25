package game.minigame.chess;

import java.util.ArrayList;
import java.util.List;

/**
 * 中国象棋规则与落子合法性校验引擎（共享核心，供 Hub 与分布式 Web 共用）。
 * <p>
 * 采用 10 行 9 列棋盘矩阵：红方在下（行 7-9），黑方在上（行 0-2）。
 * 棋子标识：K帅/将 A仕 B相 N马 R车 C炮 P兵；大写字母为红方，小写字母为黑方。
 * 完整支持将帅对面校验、自陷将军拦截、应将过滤与绝杀（将死）判定，同时为 AI 提供走法探测接口。
 *
 * @author cloud
 */
public class ChessBoard {

    /** 棋盘总行数 */
    public static final int ROWS = 10;
    /** 棋盘总列数 */
    public static final int COLS = 9;

    /** 棋盘矩阵（'.' 表示空位，大写红棋，小写黑棋） */
    private final char[][] cells = new char[ROWS][COLS];
    /** 当前是否轮到红方行棋 */
    private boolean redTurn = true;
    /** 棋局是否已结束 */
    private boolean finished;
    /** 胜方标识（"red" / "black" / "draw"） */
    private String winner;
    /** 终局原因说明（如 "将死" / "认输"） */
    private String endReason = "";

    /**
     * 构造并初始化标准中国象棋开局棋盘。
     */
    public ChessBoard() {
        reset();
    }

    /**
     * 重置棋盘到标准开局布局。
     */
    public void reset() {
        for (int r = 0; r < ROWS; r++) {
            for (int c = 0; c < COLS; c++) {
                cells[r][c] = '.';
            }
        }
        String black = "rnbakabnr";
        String red = "RNBAKABNR";
        for (int c = 0; c < COLS; c++) {
            cells[0][c] = black.charAt(c);
            cells[9][c] = red.charAt(c);
        }
        cells[2][1] = 'c';
        cells[2][7] = 'c';
        cells[7][1] = 'C';
        cells[7][7] = 'C';
        for (int c = 0; c < COLS; c += 2) {
            cells[3][c] = 'p';
            cells[6][c] = 'P';
        }
        redTurn = true;
        finished = false;
        winner = null;
        endReason = "";
    }

    /**
     * 判断当前是否轮到红方行棋。
     *
     * @return true 表示红方回合
     */
    public boolean isRedTurn() {
        return redTurn;
    }

    /**
     * 判断当前棋局是否已经结束。
     *
     * @return true 表示已结束
     */
    public boolean isFinished() {
        return finished;
    }

    /**
     * 获取胜方标识。
     *
     * @return "red" / "black" / "draw"，未结束时为 null
     */
    public String getWinner() {
        return winner;
    }

    /**
     * 获取棋局结束原因。
     *
     * @return 结束原因描述
     */
    public String getEndReason() {
        return endReason;
    }

    /**
     * 获取指定坐标的棋子字符（越界返回 '.'）。
     *
     * @param r 行索引（0-9）
     * @param c 列索引（0-8）
     * @return 棋子字符或空位 '.'
     */
    public char getPieceAt(int r, int c) {
        return inBoard(r, c) ? cells[r][c] : '.';
    }

    /**
     * 判断字符是否代表红方棋子。
     *
     * @param ch 棋子字符
     * @return true 为红方棋子
     */
    public static boolean isRedPiece(char ch) {
        return ch >= 'A' && ch <= 'Z';
    }

    /**
     * 判断字符是否代表黑方棋子。
     *
     * @param ch 棋子字符
     * @return true 为黑方棋子
     */
    public static boolean isBlackPiece(char ch) {
        return ch >= 'a' && ch <= 'z';
    }

    /**
     * 导出当前棋盘矩阵的深拷贝快照。
     *
     * @return 10x9 字符矩阵副本
     */
    public char[][] snapshot() {
        char[][] copy = new char[ROWS][COLS];
        for (int r = 0; r < ROWS; r++) {
            System.arraycopy(cells[r], 0, copy[r], 0, COLS);
        }
        return copy;
    }

    /**
     * 序列化棋盘为长度 90 的紧凑字符串，用于前后端同步与回放存储。
     *
     * @return 棋盘编码字符串
     */
    public String boardString() {
        StringBuilder sb = new StringBuilder(ROWS * COLS);
        for (int r = 0; r < ROWS; r++) {
            sb.append(cells[r]);
        }
        return sb.toString();
    }

    /**
     * 探测指定走法在当前回合下是否合法（供 AI 与前端预检复用）。
     *
     * @param fr    起始行
     * @param fc    起始列
     * @param tr    目标行
     * @param tc    目标列
     * @param asRed 是否以红方身份行棋
     * @return true 表示合法
     */
    public boolean canMove(int fr, int fc, int tr, int tc, boolean asRed) {
        if (finished || asRed != redTurn) {
            return false;
        }
        if (!inBoard(fr, fc) || !inBoard(tr, tc)) {
            return false;
        }
        char p = cells[fr][fc];
        if (p == '.' || isRedPiece(p) != asRed) {
            return false;
        }
        return isMoveLegal(fr, fc, tr, tc);
    }

    /**
     * 执行一步合法走棋，并在走子后检测对方是否已被绝杀（将死）。
     *
     * @param fr    起始行
     * @param fc    起始列
     * @param tr    目标行
     * @param tc    目标列
     * @param asRed 是否以红方身份行棋
     * @return true 表示走棋成功
     */
    public boolean move(int fr, int fc, int tr, int tc, boolean asRed) {
        if (!canMove(fr, fc, tr, tc, asRed)) {
            return false;
        }
        char p = cells[fr][fc];
        cells[tr][tc] = p;
        cells[fr][fc] = '.';
        redTurn = !redTurn;
        if (isCheckmate(redTurn)) {
            finished = true;
            winner = asRed ? "red" : "black";
            endReason = "将死";
        }
        return true;
    }

    /**
     * 某一方认输并立即结束对局。
     *
     * @param redResigns true 表示红方认输，false 表示黑方认输
     */
    public void resign(boolean redResigns) {
        if (finished) {
            return;
        }
        finished = true;
        winner = redResigns ? "black" : "red";
        endReason = "认输";
    }

    /**
     * 列举指定坐标棋子的全部合法落点（已过滤导致自陷将军或将帅照面的走法）。
     *
     * @param r 棋子所在行
     * @param c 棋子所在列
     * @return 合法落点列表（每个元素为 {@code [tr, tc]}）
     */
    public List<int[]> legalMovesFrom(int r, int c) {
        List<int[]> list = new ArrayList<>();
        if (!inBoard(r, c) || cells[r][c] == '.') {
            return list;
        }
        for (int tr = 0; tr < ROWS; tr++) {
            for (int tc = 0; tc < COLS; tc++) {
                if (isMoveLegal(r, c, tr, tc)) {
                    list.add(new int[]{tr, tc});
                }
            }
        }
        return list;
    }

    private boolean isLegalMove(int fr, int fc, int tr, int tc) {
        char p = cells[fr][fc];
        char t = cells[tr][tc];
        if (t != '.' && isRedPiece(t) == isRedPiece(p)) {
            return false;
        }
        // 标准象棋规则禁止直接吃掉对方将/帅，胜负必须由将死或无子可动判定
        if (Character.toLowerCase(t) == 'k') {
            return false;
        }
        return isPseudoLegal(fr, fc, tr, tc);
    }

    private boolean isPseudoLegal(int fr, int fc, int tr, int tc) {
        char p = cells[fr][fc];
        char t = cells[tr][tc];
        if (t != '.' && isRedPiece(t) == isRedPiece(p)) {
            return false;
        }
        int dr = tr - fr;
        int dc = tc - fc;
        char type = Character.toLowerCase(p);
        switch (type) {
            case 'k':
                return inPalace(tr, tc, isRedPiece(p)) && Math.abs(dr) + Math.abs(dc) == 1;
            case 'a':
                return inPalace(tr, tc, isRedPiece(p)) && Math.abs(dr) == 1 && Math.abs(dc) == 1;
            case 'b':
                return Math.abs(dr) == 2 && Math.abs(dc) == 2
                        && cells[fr + dr / 2][fc + dc / 2] == '.'
                        && (isRedPiece(p) ? tr >= 5 : tr <= 4);
            case 'n': {
                if (!((Math.abs(dr) == 2 && Math.abs(dc) == 1) || (Math.abs(dr) == 1 && Math.abs(dc) == 2))) {
                    return false;
                }
                int br = Math.abs(dr) == 2 ? fr + dr / 2 : fr;
                int bc = Math.abs(dc) == 2 ? fc + dc / 2 : fc;
                return cells[br][bc] == '.';
            }
            case 'r':
                return (dr == 0 || dc == 0) && countBlocks(fr, fc, tr, tc) == 0;
            case 'c': {
                if (dr != 0 && dc != 0) {
                    return false;
                }
                int blocks = countBlocks(fr, fc, tr, tc);
                return t == '.' ? blocks == 0 : blocks == 1;
            }
            case 'p':
                if (isRedPiece(p)) {
                    if (fr >= 5) {
                        return dr == -1 && dc == 0;
                    }
                    return (dr == -1 && dc == 0) || (dr == 0 && Math.abs(dc) == 1);
                }
                if (fr <= 4) {
                    return dr == 1 && dc == 0;
                }
                return (dr == 1 && dc == 0) || (dr == 0 && Math.abs(dc) == 1);
            default:
                return false;
        }
    }

    private boolean isMoveLegal(int fr, int fc, int tr, int tc) {
        if (!isLegalMove(fr, fc, tr, tc)) {
            return false;
        }
        // 试探落子并检查是否造成将帅照面或己方被将军，随后还原现场
        char piece = cells[fr][fc];
        char captured = cells[tr][tc];
        cells[tr][tc] = piece;
        cells[fr][fc] = '.';
        boolean invalid = faceToFace() || isInCheck(isRedPiece(piece));
        cells[fr][fc] = piece;
        cells[tr][tc] = captured;
        return !invalid;
    }

    private boolean isInCheck(boolean red) {
        char king = red ? 'K' : 'k';
        int kingRow = -1;
        int kingCol = -1;
        for (int r = 0; r < ROWS; r++) {
            for (int c = 0; c < COLS; c++) {
                if (cells[r][c] == king) {
                    kingRow = r;
                    kingCol = c;
                }
            }
        }
        if (kingRow < 0 || faceToFace()) {
            return true;
        }
        for (int r = 0; r < ROWS; r++) {
            for (int c = 0; c < COLS; c++) {
                char attacker = cells[r][c];
                if (attacker != '.' && isRedPiece(attacker) != red
                        && isPseudoLegal(r, c, kingRow, kingCol)) {
                    return true;
                }
            }
        }
        return false;
    }

    private boolean isCheckmate(boolean red) {
        if (!isInCheck(red)) {
            return false;
        }
        for (int r = 0; r < ROWS; r++) {
            for (int c = 0; c < COLS; c++) {
                if (cells[r][c] != '.' && isRedPiece(cells[r][c]) == red
                        && !legalMovesFrom(r, c).isEmpty()) {
                    return false;
                }
            }
        }
        return true;
    }

    private int countBlocks(int fr, int fc, int tr, int tc) {
        int dr = Integer.compare(tr, fr);
        int dc = Integer.compare(tc, fc);
        int r = fr + dr;
        int c = fc + dc;
        int count = 0;
        while (r != tr || c != tc) {
            if (cells[r][c] != '.') {
                count++;
            }
            r += dr;
            c += dc;
        }
        return count;
    }

    private boolean faceToFace() {
        int rk = -1;
        int rc = -1;
        int bk = -1;
        int bc = -1;
        for (int r = 0; r < ROWS; r++) {
            for (int c = 0; c < COLS; c++) {
                if (cells[r][c] == 'K') {
                    rk = r;
                    rc = c;
                } else if (cells[r][c] == 'k') {
                    bk = r;
                    bc = c;
                }
            }
        }
        if (rk < 0 || bk < 0 || rc != bc) {
            return false;
        }
        return countBlocks(rk, rc, bk, bc) == 0;
    }

    private static boolean inPalace(int r, int c, boolean red) {
        if (c < 3 || c > 5) {
            return false;
        }
        return red ? r >= 7 && r <= 9 : r >= 0 && r <= 2;
    }

    private static boolean inBoard(int r, int c) {
        return r >= 0 && r < ROWS && c >= 0 && c < COLS;
    }
}
