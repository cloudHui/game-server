/**
 * 德州扑克 7 选 5 牌型评估器（与 tool 模块 TexasEval.java 算法完全一致）
 * 牌码：0~51，花色 = Math.floor(c/13)，点数 = (c % 13) + 2 (2~14)
 */
window.TexasEval = (function () {
    'use strict';

    var SUITS = ['♠', '♥', '♣', '♦'];
    var RANKS = { 2:'2', 3:'3', 4:'4', 5:'5', 6:'6', 7:'7', 8:'8', 9:'9', 10:'10', 11:'J', 12:'Q', 13:'K', 14:'A' };
    var NAMES = ['高牌', '一对', '两对', '三条', '顺子', '同花', '葫芦', '四条', '同花顺', '皇家同花顺'];

    function pack(tier, a, b, c, d, e) {
        return (((((tier * 16 + a) * 16 + b) * 16 + c) * 16 + d) * 16 + e);
    }

    function scoreFive(hand) {
        var ranks = [], counts = new Array(15).fill(0), flush = true, s0 = Math.floor(hand[0] / 13);
        for (var i = 0; i < 5; i++) {
            var s = Math.floor(hand[i] / 13), r = (hand[i] % 13) + 2;
            ranks.push(r); counts[r]++;
            if (s !== s0) flush = false;
        }
        ranks.sort(function (a, b) { return a - b; });
        var straight = true;
        for (var j = 1; j < 5; j++) if (ranks[j] !== ranks[j - 1] + 1) { straight = false; break; }
        var high = ranks[4];
        if (!straight && ranks[0] === 2 && ranks[1] === 3 && ranks[2] === 4 && ranks[3] === 5 && ranks[4] === 14) {
            straight = true; high = 5;
        }
        if (flush && straight) return pack(high === 14 ? 9 : 8, high, 0, 0, 0, 0);

        var four = 0, three = 0, p1 = 0, p2 = 0, singles = [];
        for (var r2 = 14; r2 >= 2; r2--) {
            if (counts[r2] === 4) four = r2;
            else if (counts[r2] === 3) three = r2;
            else if (counts[r2] === 2) { if (!p1) p1 = r2; else p2 = r2; }
            else if (counts[r2] === 1) singles.push(r2);
        }
        if (four) return pack(7, four, singles[0] || 0, 0, 0, 0);
        if (three && p1) return pack(6, three, p1, 0, 0, 0);
        if (flush) return pack(5, ranks[4], ranks[3], ranks[2], ranks[1], ranks[0]);
        if (straight) return pack(4, high, 0, 0, 0, 0);
        if (three) return pack(3, three, singles[0] || 0, singles[1] || 0, 0, 0);
        if (p1 && p2) return pack(2, p1, p2, singles[0] || 0, 0, 0);
        if (p1) return pack(1, p1, singles[0] || 0, singles[1] || 0, singles[2] || 0, 0);
        return pack(0, ranks[4], ranks[3], ranks[2], ranks[1], ranks[0]);
    }

    function evaluate(cards) {
        if (cards.length < 5) return { score: 0, tier: 0, name: '' };
        var best = 0, n = cards.length;
        for (var a = 0; a < n; a++)
            for (var b = a + 1; b < n; b++)
                for (var c = b + 1; c < n; c++)
                    for (var d = c + 1; d < n; d++)
                        for (var e = d + 1; e < n; e++) {
                            var v = scoreFive([cards[a], cards[b], cards[c], cards[d], cards[e]]);
                            if (v > best) best = v;
                        }
        var tier = Math.floor(best / Math.pow(16, 5));
        return { score: best, tier: tier, name: NAMES[tier] || '高牌' };
    }

    function cardText(code) {
        var s = Math.floor(code / 13), r = (code % 13) + 2;
        return { text: RANKS[r] + SUITS[s], red: s === 1 || s === 3 };
    }

    return { evaluate: evaluate, cardText: cardText };
})();
