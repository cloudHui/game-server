package game.minigame.texas;

import java.util.Arrays;

/**
 * 德州扑克 7 选 5 标准牌型评估工具（参考 ostigter/texasholdem-java）。
 * <p>
 * 牌码编码约定：0~51，花色 = card / 13（0黑桃/1红桃/2梅花/3方块），点数 = (card % 13) + 2（2~14，14为A）。
 * 返回值为单调递增整数得分，直接比较大小即可决出胜负与平分底池。
 */
public final class TexasEval {

    /** 10 档中文牌型名称（索引 0~9 对应高牌到皇家同花顺） */
    private static final String[] NAMES = {
            "高牌", "一对", "两对", "三条", "顺子",
            "同花", "葫芦", "四条", "同花顺", "皇家同花顺"
    };

    private TexasEval() {
    }

    /**
     * 评估 5~7 张手牌+公共牌能组成的最大牌型得分。
     *
     * @param cards 牌码数组（长度 5~7，每张取值 0~51）
     * @return 综合大小得分（高 4 位为牌型档位 0~9，低位按关键点数从高到低编码）
     */
    public static int score(int[] cards) {
        int n = cards.length;
        int best = 0;
        int[] hand = new int[5];
        for (int a = 0; a < n; a++) {
            for (int b = a + 1; b < n; b++) {
                for (int c = b + 1; c < n; c++) {
                    for (int d = c + 1; d < n; d++) {
                        for (int e = d + 1; e < n; e++) {
                            hand[0] = cards[a];
                            hand[1] = cards[b];
                            hand[2] = cards[c];
                            hand[3] = cards[d];
                            hand[4] = cards[e];
                            int v = scoreFive(hand);
                            if (v > best) {
                                best = v;
                            }
                        }
                    }
                }
            }
        }
        return best;
    }

    /**
     * 根据评估得分提取中文牌型名称。
     *
     * @param score {@link #score(int[])} 返回的得分
     * @return 中文牌型名称（如 "葫芦"、"同花顺"）
     */
    public static String rankName(int score) {
        int tier = (score >> 20) & 0xF;
        return (tier >= 0 && tier < NAMES.length) ? NAMES[tier] : "高牌";
    }

    private static int scoreFive(int[] hand) {
        int[] ranks = new int[5];
        int[] counts = new int[15];
        boolean flush = true;
        int suit0 = hand[0] / 13;

        for (int i = 0; i < 5; i++) {
            int s = hand[i] / 13;
            int r = (hand[i] % 13) + 2;
            ranks[i] = r;
            counts[r]++;
            if (s != suit0) {
                flush = false;
            }
        }
        Arrays.sort(ranks);

        // 顺子判定（含 A-2-3-4-5 最小顺子特判）
        boolean straight = true;
        for (int i = 1; i < 5; i++) {
            if (ranks[i] != ranks[i - 1] + 1) {
                straight = false;
                break;
            }
        }
        int straightHigh = ranks[4];
        if (!straight && ranks[0] == 2 && ranks[1] == 3 && ranks[2] == 4 && ranks[3] == 5 && ranks[4] == 14) {
            straight = true;
            straightHigh = 5;
        }

        if (flush && straight) {
            int tier = (straightHigh == 14) ? 9 : 8;
            return pack(tier, straightHigh, 0, 0, 0, 0);
        }

        // 按出现频次（4/3/2/1）由高到低提取点数
        int four = 0, three = 0, pair1 = 0, pair2 = 0;
        int[] singles = new int[5];
        int sIdx = 0;
        for (int r = 14; r >= 2; r--) {
            if (counts[r] == 4) four = r;
            else if (counts[r] == 3) three = r;
            else if (counts[r] == 2) {
                if (pair1 == 0) pair1 = r;
                else pair2 = r;
            } else if (counts[r] == 1) {
                singles[sIdx++] = r;
            }
        }

        if (four > 0) return pack(7, four, singles[0], 0, 0, 0);
        if (three > 0 && pair1 > 0) return pack(6, three, pair1, 0, 0, 0);
        if (flush) return pack(5, ranks[4], ranks[3], ranks[2], ranks[1], ranks[0]);
        if (straight) return pack(4, straightHigh, 0, 0, 0, 0);
        if (three > 0) return pack(3, three, singles[0], singles[1], 0, 0);
        if (pair1 > 0 && pair2 > 0) return pack(2, pair1, pair2, singles[0], 0, 0);
        if (pair1 > 0) return pack(1, pair1, singles[0], singles[1], singles[2], 0);
        return pack(0, ranks[4], ranks[3], ranks[2], ranks[1], ranks[0]);
    }

    private static int pack(int tier, int a, int b, int c, int d, int e) {
        return (tier << 20) | (a << 16) | (b << 12) | (c << 8) | (d << 4) | e;
    }
}
