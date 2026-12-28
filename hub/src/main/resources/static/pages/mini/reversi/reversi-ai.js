/** 黑白棋规则与 4 档 Alpha-Beta AI（与服务端 ReversiBoard/ReversiAi 保持一致） */
window.ReversiAi = (function () {
    'use strict';

    var SIZE = 8;
    var DR = [-1,-1,-1,0,0,1,1,1];
    var DC = [-1,0,1,-1,1,-1,0,1];
    var W = [
        [120,-25,20,10,10,20,-25,120],
        [-25,-45,-5,-5,-5,-5,-45,-25],
        [20,-5,15,3,3,15,-5,20],
        [10,-5,3,3,3,3,-5,10],
        [10,-5,3,3,3,3,-5,10],
        [20,-5,15,3,3,15,-5,20],
        [-25,-45,-5,-5,-5,-5,-45,-25],
        [120,-25,20,10,10,20,-25,120]
    ];

    function opp(c) { return c === 1 ? 2 : 1; }
    function clone(b) { return b.map(function (r) { return r.slice(); }); }

    function canMove(b, x, y, color) {
        if (x < 0 || x >= SIZE || y < 0 || y >= SIZE || b[y][x] !== 0) return false;
        var en = opp(color);
        for (var d = 0; d < 8; d++) {
            var r = y + DR[d], c = x + DC[d], seen = 0;
            while (r >= 0 && r < SIZE && c >= 0 && c < SIZE && b[r][c] === en) { seen++; r += DR[d]; c += DC[d]; }
            if (seen > 0 && r >= 0 && r < SIZE && c >= 0 && c < SIZE && b[r][c] === color) return true;
        }
        return false;
    }

    function listMoves(b, color) {
        var res = [];
        for (var y = 0; y < SIZE; y++)
            for (var x = 0; x < SIZE; x++)
                if (canMove(b, x, y, color)) res.push([x, y]);
        return res;
    }

    function apply(b, x, y, color) {
        if (!canMove(b, x, y, color)) return 0;
        var en = opp(color), flip = 0;
        for (var d = 0; d < 8; d++) {
            var r = y + DR[d], c = x + DC[d], seen = 0;
            while (r >= 0 && r < SIZE && c >= 0 && c < SIZE && b[r][c] === en) { seen++; r += DR[d]; c += DC[d]; }
            if (seen > 0 && r >= 0 && r < SIZE && c >= 0 && c < SIZE && b[r][c] === color) {
                var fr = y + DR[d], fc = x + DC[d];
                while (fr !== r || fc !== c) { b[fr][fc] = color; flip++; fr += DR[d]; fc += DC[d]; }
            }
        }
        b[y][x] = color;
        return flip;
    }

    function evalBoard(b, ai) {
        var en = opp(ai), sc = 0, mc = 0, oc = 0;
        for (var r = 0; r < SIZE; r++) {
            for (var c = 0; c < SIZE; c++) {
                if (b[r][c] === ai) { sc += W[r][c]; mc++; }
                else if (b[r][c] === en) { sc -= W[r][c]; oc++; }
            }
        }
        var mob = listMoves(b, ai).length - listMoves(b, en).length;
        return sc + mob * 7 + (mc - oc) * (mc + oc > 52 ? 12 : 1);
    }

    function search(b, cur, ai, depth, alpha, beta) {
        var moves = listMoves(b, cur), next = opp(cur);
        if (depth === 0 || (!moves.length && !listMoves(b, next).length)) return evalBoard(b, ai);
        if (!moves.length) return search(b, next, ai, depth - 1, alpha, beta);
        var maxNode = cur === ai;
        var best = maxNode ? -1e9 : 1e9;
        for (var i = 0; i < moves.length; i++) {
            var nb = clone(b);
            apply(nb, moves[i][0], moves[i][1], cur);
            var v = search(nb, next, ai, depth - 1, alpha, beta);
            if (maxNode) { if (v > best) best = v; if (best > alpha) alpha = best; }
            else { if (v < best) best = v; if (best < beta) beta = best; }
            if (beta <= alpha) break;
        }
        return best;
    }

    function pickMove(b, color, level) {
        var moves = listMoves(b, color);
        if (!moves.length) return null;
        if (level <= 1) return moves[Math.floor(Math.random() * moves.length)];
        var depth = level === 2 ? 2 : (level === 3 ? 3 : 4);
        var best = moves[0], bestSc = -1e9;
        moves.forEach(function (mv) {
            var nb = clone(b);
            apply(nb, mv[0], mv[1], color);
            var sc = search(nb, opp(color), color, depth - 1, -1e9, 1e9);
            if (sc > bestSc) { bestSc = sc; best = mv; }
        });
        return best;
    }

    return { canMove: canMove, listMoves: listMoves, apply: apply, pickMove: pickMove };
})();
