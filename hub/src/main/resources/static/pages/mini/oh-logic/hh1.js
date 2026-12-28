/**
 * 0h h1（红蓝平衡）出题与规则校验（参考 florisluiten/0hh1 MIT）
 */
(function (w) {
    'use strict';

    /** 回溯生成合法 0h h1 终盘（1=红, 2=蓝） */
    function genSolution(n) {
        var b = new Array(n * n).fill(0);
        var half = n / 2;

        function validAt(r, c, v) {
            if (c >= 2 && b[r * n + c - 1] === v && b[r * n + c - 2] === v) return false;
            if (r >= 2 && b[(r - 1) * n + c] === v && b[(r - 2) * n + c] === v) return false;
            var rc = 0, cc = 0;
            for (var j = 0; j < c; j++) if (b[r * n + j] === v) rc++;
            if (rc + 1 > half) return false;
            for (var i = 0; i < r; i++) if (b[i * n + c] === v) cc++;
            if (cc + 1 > half) return false;
            if (c === n - 1) {
                for (var pr = 0; pr < r; pr++) {
                    var same = true;
                    for (var k = 0; k < n; k++) {
                        if (b[pr * n + k] !== (k === c ? v : b[r * n + k])) { same = false; break; }
                    }
                    if (same) return false;
                }
            }
            if (r === n - 1) {
                for (var pc = 0; pc < c; pc++) {
                    var sameC = true;
                    for (var k2 = 0; k2 < n; k2++) {
                        if (b[k2 * n + pc] !== (k2 === r ? v : b[k2 * n + c])) { sameC = false; break; }
                    }
                    if (sameC) return false;
                }
            }
            return true;
        }

        function dfs(pos) {
            if (pos === n * n) return true;
            var r = Math.floor(pos / n), c = pos % n;
            var vals = Math.random() < 0.5 ? [1, 2] : [2, 1];
            for (var i = 0; i < 2; i++) {
                if (validAt(r, c, vals[i])) {
                    b[pos] = vals[i];
                    if (dfs(pos + 1)) return true;
                    b[pos] = 0;
                }
            }
            return false;
        }
        dfs(0);
        return b;
    }

    function make(n) {
        var sol = genSolution(n);
        var locked = new Array(n * n).fill(false);
        var grid = new Array(n * n).fill(0);
        var keep = Math.round(n * n * (n === 4 ? 0.38 : n === 6 ? 0.34 : 0.30));
        var idxs = [];
        for (var i = 0; i < n * n; i++) idxs.push(i);
        idxs = MiniKit.shuffle(idxs);
        for (var k = 0; k < keep; k++) {
            locked[idxs[k]] = true;
            grid[idxs[k]] = sol[idxs[k]];
        }
        return { solution: sol, locked: locked, grid: grid, clues: new Array(n * n).fill(0) };
    }

    function check(grid, n) {
        var half = n / 2;
        for (var i = 0; i < n; i++) {
            var rr = 0, rb = 0, cr = 0, cb = 0;
            for (var j = 0; j < n; j++) {
                var vr = grid[i * n + j];
                if (vr === 1) rr++; else if (vr === 2) rb++;
                if (j >= 2 && vr && vr === grid[i * n + j - 1] && vr === grid[i * n + j - 2]) {
                    return '第 ' + (i + 1) + ' 行出现三个连续同色！';
                }
                var vc = grid[j * n + i];
                if (vc === 1) cr++; else if (vc === 2) cb++;
                if (j >= 2 && vc && vc === grid[(j - 1) * n + i] && vc === grid[(j - 2) * n + i]) {
                    return '第 ' + (i + 1) + ' 列出现三个连续同色！';
                }
            }
            if (rr > half || rb > half) return '第 ' + (i + 1) + ' 行红蓝数量失衡！';
            if (cr > half || cb > half) return '第 ' + (i + 1) + ' 列红蓝数量失衡！';
        }
        if (grid.every(function (v) { return v !== 0; })) {
            var rowSet = {}, colSet = {};
            for (var r = 0; r < n; r++) {
                var rs = '', cs = '';
                for (var c = 0; c < n; c++) { rs += grid[r * n + c]; cs += grid[c * n + r]; }
                if (rowSet[rs]) return '存在两行完全相同！';
                if (colSet[cs]) return '存在两列完全相同！';
                rowSet[rs] = true;
                colSet[cs] = true;
            }
            return 'WIN';
        }
        return '';
    }

    w.OhH1 = {
        name: '0h h1',
        sizes: [4, 6, 8],
        defSize: 6,
        rule: '规则：① 同色不可连续 3 格；② 每行每列红蓝数量相等；③ 任意两行或两列不能完全相同。',
        tip: '点一下变红 🔴 · 再点变蓝 🔵 · 第三次清空',
        nextVal: function (v) { return v === 0 ? 1 : (v === 1 ? 2 : 0); },
        make: make,
        check: check
    };
})(window);
