/** 国际象棋 8×8 走法规则引擎（白大写 PNBRQK，黑小写 pnbrqk） */
window.IcRule = (function () {
    'use strict';

    var GLYPH = { K:'♔', Q:'♕', R:'♖', B:'♗', N:'♘', P:'♙', k:'♚', q:'♛', r:'♜', b:'♝', n:'♞', p:'♟' };

    function isWhite(ch) { return ch >= 'A' && ch <= 'Z'; }
    function inBox(r, c) { return r >= 0 && r < 8 && c >= 0 && c < 8; }
    function clone(g) { return g.map(function (r) { return r.slice(); }); }

    function initGrid() {
        return ['rnbqkbnr','pppppppp','........','........','........','........','PPPPPPPP','RNBQKBNR']
            .map(function (row) { return row.split(''); });
    }

    function fromText(str) {
        var g = [];
        for (var r = 0; r < 8; r++) g.push(str.slice(r * 8, r * 8 + 8).split(''));
        return g;
    }

    function applyRaw(g, fr, fc, tr, tc) {
        var p = g[fr][fc];
        g[tr][tc] = p;
        g[fr][fc] = '.';
        if (p === 'P' && tr === 0) g[tr][tc] = 'Q';
        if (p === 'p' && tr === 7) g[tr][tc] = 'q';
        if ((p === 'K' || p === 'k') && Math.abs(tc - fc) === 2) {
            if (tc > fc) { g[fr][5] = g[fr][7]; g[fr][7] = '.'; }
            else { g[fr][3] = g[fr][0]; g[fr][0] = '.'; }
        }
    }

    function attacked(g, tr, tc, byWhite) {
        var pDir = byWhite ? 1 : -1, pawn = byWhite ? 'P' : 'p';
        if (inBox(tr + pDir, tc - 1) && g[tr + pDir][tc - 1] === pawn) return true;
        if (inBox(tr + pDir, tc + 1) && g[tr + pDir][tc + 1] === pawn) return true;
        var kn = byWhite ? 'N' : 'n';
        var kd = [[-2,-1],[-2,1],[-1,-2],[-1,2],[1,-2],[1,2],[2,-1],[2,1]];
        for (var i = 0; i < 8; i++) if (inBox(tr + kd[i][0], tc + kd[i][1]) && g[tr + kd[i][0]][tc + kd[i][1]] === kn) return true;
        var kg = byWhite ? 'K' : 'k';
        for (var dr = -1; dr <= 1; dr++) for (var dc = -1; dc <= 1; dc++)
            if ((dr || dc) && inBox(tr + dr, tc + dc) && g[tr + dr][tc + dc] === kg) return true;
        var rk = byWhite ? 'R' : 'r', qn = byWhite ? 'Q' : 'q', bs = byWhite ? 'B' : 'b';
        var straights = [[-1,0],[1,0],[0,-1],[0,1]], diags = [[-1,-1],[-1,1],[1,-1],[1,1]];
        for (var s = 0; s < 4; s++) {
            var nr = tr + straights[s][0], nc = tc + straights[s][1];
            while (inBox(nr, nc)) { if (g[nr][nc] !== '.') { if (g[nr][nc] === rk || g[nr][nc] === qn) return true; break; } nr += straights[s][0]; nc += straights[s][1]; }
            nr = tr + diags[s][0]; nc = tc + diags[s][1];
            while (inBox(nr, nc)) { if (g[nr][nc] !== '.') { if (g[nr][nc] === bs || g[nr][nc] === qn) return true; break; } nr += diags[s][0]; nc += diags[s][1]; }
        }
        return false;
    }

    function inCheck(g, white) {
        var king = white ? 'K' : 'k';
        for (var r = 0; r < 8; r++) for (var c = 0; c < 8; c++)
            if (g[r][c] === king) return attacked(g, r, c, !white);
        return true;
    }

    function legalMoves(g, white, flags) {
        var raw = [];
        for (var r = 0; r < 8; r++) {
            for (var c = 0; c < 8; c++) {
                var p = g[r][c];
                if (p === '.' || isWhite(p) !== white) continue;
                var u = p.toUpperCase();
                if (u === 'P') {
                    var dir = white ? -1 : 1, sr = white ? 6 : 1;
                    if (inBox(r + dir, c) && g[r + dir][c] === '.') {
                        raw.push([r, c, r + dir, c]);
                        if (r === sr && g[r + 2 * dir][c] === '.') raw.push([r, c, r + 2 * dir, c]);
                    }
                    [-1, 1].forEach(function (dc) {
                        if (inBox(r + dir, c + dc) && g[r + dir][c + dc] !== '.' && isWhite(g[r + dir][c + dc]) !== white) raw.push([r, c, r + dir, c + dc]);
                    });
                } else if (u === 'N' || u === 'K') {
                    var ds = u === 'N' ? [[-2,-1],[-2,1],[-1,-2],[-1,2],[1,-2],[1,2],[2,-1],[2,1]] : [[-1,-1],[-1,0],[-1,1],[0,-1],[0,1],[1,-1],[1,0],[1,1]];
                    ds.forEach(function (d) {
                        var nr = r + d[0], nc = c + d[1];
                        if (inBox(nr, nc) && (g[nr][nc] === '.' || isWhite(g[nr][nc]) !== white)) raw.push([r, c, nr, nc]);
                    });
                    if (u === 'K' && flags) {
                        var row = white ? 7 : 0;
                        if (r === row && c === 4 && !flags[white ? 'wk' : 'bk'] && !attacked(g, row, 4, !white)) {
                            if (!flags[white ? 'wrh' : 'brh'] && g[row][5] === '.' && g[row][6] === '.' && !attacked(g, row, 5, !white) && !attacked(g, row, 6, !white)) raw.push([row, 4, row, 6]);
                            if (!flags[white ? 'wra' : 'bra'] && g[row][1] === '.' && g[row][2] === '.' && g[row][3] === '.' && !attacked(g, row, 3, !white) && !attacked(g, row, 2, !white)) raw.push([row, 4, row, 2]);
                        }
                    }
                } else {
                    var rays = u === 'R' ? [[-1,0],[1,0],[0,-1],[0,1]] : (u === 'B' ? [[-1,-1],[-1,1],[1,-1],[1,1]] : [[-1,0],[1,0],[0,-1],[0,1],[-1,-1],[-1,1],[1,-1],[1,1]]);
                    rays.forEach(function (d) {
                        var nr = r + d[0], nc = c + d[1];
                        while (inBox(nr, nc)) {
                            if (g[nr][nc] === '.') raw.push([r, c, nr, nc]);
                            else { if (isWhite(g[nr][nc]) !== white) raw.push([r, c, nr, nc]); break; }
                            nr += d[0]; nc += d[1];
                        }
                    });
                }
            }
        }
        return raw.filter(function (mv) {
            var copy = clone(g);
            applyRaw(copy, mv[0], mv[1], mv[2], mv[3]);
            return !inCheck(copy, white);
        });
    }

    return { GLYPH: GLYPH, isWhite: isWhite, initGrid: initGrid, fromText: fromText, clone: clone, applyRaw: applyRaw, inCheck: inCheck, legalMoves: legalMoves };
})();
