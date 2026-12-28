/**
 * 0h n0（视野数字）出题与规则校验（参考 Techdojo/0hn0 MIT）
 */
(function (w) {
    'use strict';

    var DIRS = [[-1, 0], [1, 0], [0, -1], [0, 1]];

    function visibleBlue(arr, n, r, c) {
        var sum = 0;
        DIRS.forEach(function (d) {
            var nr = r + d[0], nc = c + d[1];
            while (nr >= 0 && nr < n && nc >= 0 && nc < n && arr[nr * n + nc] === 2) {
                sum++;
                nr += d[0];
                nc += d[1];
            }
        });
        return sum;
    }

    function make(n) {
        var sol = [];
        for (var i = 0; i < n * n; i++) sol.push(Math.random() < 0.62 ? 2 : 1);
        for (var r = 0; r < n; r++) {
            for (var c = 0; c < n; c++) {
                if (sol[r * n + c] === 2 && visibleBlue(sol, n, r, c) === 0) sol[r * n + c] = 1;
            }
        }
        var locked = new Array(n * n).fill(false);
        var grid = new Array(n * n).fill(0);
        var clues = new Array(n * n).fill(0);
        var blues = [], reds = [];
        for (var k = 0; k < n * n; k++) (sol[k] === 2 ? blues : reds).push(k);

        blues = MiniKit.shuffle(blues);
        var clueCnt = Math.max(n, Math.round(blues.length * 0.45));
        for (var m = 0; m < clueCnt && m < blues.length; m++) {
            var idx = blues[m];
            locked[idx] = true;
            grid[idx] = 2;
            clues[idx] = visibleBlue(sol, n, Math.floor(idx / n), idx % n);
        }
        reds = MiniKit.shuffle(reds);
        var redKeep = Math.max(1, Math.round(reds.length * 0.25));
        for (var t = 0; t < redKeep && t < reds.length; t++) {
            locked[reds[t]] = true;
            grid[reds[t]] = 1;
        }
        return { solution: sol, locked: locked, grid: grid, clues: clues };
    }

    function check(grid, n, clues) {
        for (var i = 0; i < n * n; i++) {
            if (clues[i] > 0) {
                var vis = visibleBlue(grid, n, Math.floor(i / n), i % n);
                if (vis > clues[i]) return '数字 ' + clues[i] + ' 看到的蓝点过多（当前 ' + vis + '）！';
            }
        }
        if (grid.every(function (v) { return v !== 0; })) {
            for (var j = 0; j < n * n; j++) {
                var r = Math.floor(j / n), c = j % n;
                if (clues[j] > 0 && visibleBlue(grid, n, r, c) !== clues[j]) {
                    return '数字 ' + clues[j] + ' 看到的蓝点数量尚未匹配！';
                }
                if (grid[j] === 2 && visibleBlue(grid, n, r, c) === 0) {
                    return '存在孤立的蓝点（每个蓝点至少能看见 1 个邻居）！';
                }
            }
            return 'WIN';
        }
        return '';
    }

    w.OhN0 = {
        name: '0h n0',
        sizes: [4, 5, 6, 7],
        defSize: 5,
        rule: '规则：蓝色数字表示它上下左右直视能看到的蓝点总数（不含自己），红点会阻挡视线。',
        tip: '点一下变蓝 🔵 · 再点变红 🔴 · 第三次清空',
        nextVal: function (v) { return v === 0 ? 2 : (v === 2 ? 1 : 0); },
        make: make,
        check: check
    };
})(window);
