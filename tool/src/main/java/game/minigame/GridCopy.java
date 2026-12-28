package game.minigame;

/**
 * 棋盘二维数组公共拷贝工具，避免各棋类与 AI 重复手写深拷贝循环。
 */
public final class GridCopy {

    private GridCopy() {
    }

    /**
     * 深拷贝二维整型棋盘。
     *
     * @param src 原棋盘数组
     * @return 新的深拷贝数组
     */
    public static int[][] ints(int[][] src) {
        int[][] dst = new int[src.length][];
        for (int i = 0; i < src.length; i++) {
            dst[i] = new int[src[i].length];
            System.arraycopy(src[i], 0, dst[i], 0, src[i].length);
        }
        return dst;
    }

    /**
     * 判断坐标是否在矩形棋盘范围内。
     *
     * @param r    行号
     * @param c    列号
     * @param rows 总行数
     * @param cols 总列数
     * @return true 表示坐标有效
     */
    public static boolean inRange(int r, int c, int rows, int cols) {
        return r >= 0 && r < rows && c >= 0 && c < cols;
    }

    /**
     * 深拷贝二维字符棋盘。
     *
     * @param src 原棋盘数组
     * @return 新的深拷贝数组
     */
    public static char[][] chars(char[][] src) {
        char[][] dst = new char[src.length][];
        for (int i = 0; i < src.length; i++) {
            dst[i] = new char[src[i].length];
            System.arraycopy(src[i], 0, dst[i], 0, src[i].length);
        }
        return dst;
    }
}
