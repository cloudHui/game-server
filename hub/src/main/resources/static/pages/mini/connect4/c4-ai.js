/** 四子棋规则与 Alpha-Beta 极小极大 AI（参考 four-in-a-row-js-minimax MIT） */
window.C4Ai = (function () {
    'use strict';

    var ROWS = 6, COLS = 7, ORDER = [3, 2, 4, 1, 5, 0, 6];

    function findRow(b, col) {
        if (col < 0 || col >= COLS) return -1;
        for (var r = ROWS - 1; r >= 0; r--) if (b[r][col] === 0) return r;
        return -1;
    }

    function isWin(b, r, c, color) {
        var dirs = [[0,1],[1,0],[1,1],[1,-1]];
        for (var i = 0; i < 4; i++) {
            var cnt = 1, dr = dirs[i][0], dc = dirs[i][1];
            for (var s = -1; s <= 1; s += 2) {
                var nr = r + dr * s, nc = c + dc * s;
                while (nr >= 0 && nr < ROWS && nc >= 0 && nc < COLS && b[nr][nc] === color) {
                    cnt++; nr += dr * s; nc += dc * s;
                }
            }
            if (cnt >= 4) return true;
        }
        return false;
    }

    function evalBoard(b, ai) {
        var opp = ai === 1 ? 2 : 1, sc = 0;
        for (var r = 0; r < ROWS; r++) {
            if (b[r][3] === ai) sc += 6; else if (b[r][3] === opp) sc -= 6;
        }
        var dirs = [[0,1],[1,0],[1,1],[1,-1]];
        for (var r2 = 0; r2 < ROWS; r2++) {
            for (var c = 0; c < COLS; c++) {
                for (var d = 0; d < 4; d++) {
                    var er = r2 + 3 * dirs[d][0], ec = c + 3 * dirs[d][1];
                    if (er < 0 || er >= ROWS || ec < 0 || ec >= COLS) continue;
                    var me = 0, en = 0;
                    for (var k = 0; k < 4; k++) {
                        var v = b[r2 + k * dirs[d][0]][c + k * dirs[d][1]];
                        if (v === ai) me++; else if (v === opp) en++;
                    }
                    if (me > 0 && en > 0) continue;
                    if (me === 3) sc += 18; else if (me === 2) sc += 4;
                    else if (en === 3) sc -= 22; else if (en === 2) sc -= 4;
                }
            }
        }
        return sc;
    }

    function search(b, cur, ai, depth, alpha, beta) {
        var opp = cur === 1 ? 2 : 1;
        if (depth === 0) return evalBoard(b, ai);
        var maxNode = cur === ai, best = maxNode ? -1e9 : 1e9, any = false;
        for (var i = 0; i < ORDER.length; i++) {
            var col = ORDER[i], row = findRow(b, col);
            if (row < 0) continue;
            any = true;
            b[row][col] = cur;
            var v = isWin(b, row, col, cur) ? (maxNode ? 1e6 + depth : -1e6 - depth) : search(b, opp, ai, depth - 1, alpha, beta);
            b[row][col] = 0;
            if (maxNode) { if (v > best) best = v; if (best > alpha) alpha = best; }
            else { if (v < best) best = v; if (best < beta) beta = best; }
            if (beta <= alpha) break;
        }
        return any ? best : 0;
    }

    function bestCol(b, ai, depth) {
        var opp = ai === 1 ? 2 : 1;
        for (var i = 0; i < ORDER.length; i++) {
            var c = ORDER[i], r = findRow(b, c);
            if (r >= 0) { b[r][c] = ai; var w = isWin(b, r, c, ai); b[r][c] = 0; if (w) return c; }
        }
        for (var j = 0; j < ORDER.length; j++) {
            var c2 = ORDER[j], r2 = findRow(b, c2);
            if (r2 >= 0) { b[r2][c2] = opp; var d = isWin(b, r2, c2, opp); b[r2][c2] = 0; if (d) return c2; }
        }
        var best = -1, bestSc = -1e9;
        for (var k = 0; k < ORDER.length; k++) {
            var col = ORDER[k], row = findRow(b, col);
            if (row < 0) continue;
            if (best < 0) best = col;
            b[row][col] = ai;
            var sc = search(b, opp, ai, Math.max(1, (depth || 4) - 1), -1e9, 1e9);
            b[row][col] = 0;
            if (sc > bestSc) { bestSc = sc; best = col; }
        }
        return best;
    }

    return { findRow: findRow, isWin: isWin, bestCol: bestCol };
})();
