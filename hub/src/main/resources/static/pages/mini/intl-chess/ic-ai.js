/** 国际象棋 Alpha-Beta 多档 AI（入门/标准/挑战） */
window.IcAi = (function () {
    'use strict';

    var VAL = { P: 100, N: 320, B: 330, R: 500, Q: 900, K: 20000 };

    function evalBoard(g, aiWhite) {
        var sum = 0;
        for (var r = 0; r < 8; r++) {
            for (var c = 0; c < 8; c++) {
                var p = g[r][c];
                if (p === '.') continue;
                var v = VAL[p.toUpperCase()] || 0;
                if (r >= 2 && r <= 5 && c >= 2 && c <= 5) v += 10;
                sum += (IcRule.isWhite(p) === aiWhite) ? v : -v;
            }
        }
        return sum;
    }

    function search(g, curWhite, aiWhite, depth, alpha, beta) {
        var moves = IcRule.legalMoves(g, curWhite, null);
        if (!moves.length) {
            if (IcRule.inCheck(g, curWhite)) return curWhite === aiWhite ? -99999 : 99999;
            return 0;
        }
        if (depth === 0) return evalBoard(g, aiWhite);
        var maxNode = curWhite === aiWhite;
        var best = maxNode ? -1e9 : 1e9;
        for (var i = 0; i < moves.length; i++) {
            var mv = moves[i], nb = IcRule.clone(g);
            IcRule.applyRaw(nb, mv[0], mv[1], mv[2], mv[3]);
            var v = search(nb, !curWhite, aiWhite, depth - 1, alpha, beta);
            if (maxNode) { if (v > best) best = v; if (best > alpha) alpha = best; }
            else { if (v < best) best = v; if (best < beta) beta = best; }
            if (beta <= alpha) break;
        }
        return best;
    }

    function pickMove(g, aiWhite, level, flags) {
        var moves = IcRule.legalMoves(g, aiWhite, flags);
        if (!moves.length) return null;
        if (level <= 1) return moves[Math.floor(Math.random() * moves.length)];
        var depth = level >= 3 ? 2 : 1;
        var best = moves[0], bestSc = -1e9;
        moves.forEach(function (mv) {
            var nb = IcRule.clone(g);
            IcRule.applyRaw(nb, mv[0], mv[1], mv[2], mv[3]);
            var sc = search(nb, !aiWhite, aiWhite, depth - 1, -1e9, 1e9) + Math.random() * 4;
            if (sc > bestSc) { bestSc = sc; best = mv; }
        });
        return best;
    }

    return { pickMove: pickMove };
})();
