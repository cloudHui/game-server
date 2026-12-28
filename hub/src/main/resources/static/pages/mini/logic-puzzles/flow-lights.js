/** 同色连线（Flow）与翻灯（Lights Out）合并轻量模块 */
window.LpFlowLights = (function () {
    'use strict';

    var COLORS = ['#ef4444', '#3b82f6', '#22c55e', '#f59e0b', '#a855f7'];
    var FLOWS = [
        { name: '入门 5×5', n: 5, pairs: [[0,0,1,4],[0,2,3,2],[1,1,4,1],[2,4,4,3],[4,0,4,4]] },
        { name: '回旋 5×5', n: 5, pairs: [[0,0,4,1],[0,4,3,3],[1,2,4,4],[2,1,2,3]] },
        { name: '交错 6×6', n: 6, pairs: [[0,0,4,1],[0,5,5,4],[1,1,4,4],[2,2,5,0],[1,4,3,2]] }
    ];
    var paths = [], drawing = -1, curFlow = 0;

    function epAt(lv, r, c) {
        for (var i = 0; i < lv.pairs.length; i++) {
            var p = lv.pairs[i];
            if ((p[0] === r && p[1] === c) || (p[2] === r && p[3] === c)) return i;
        }
        return -1;
    }

    function colorAt(r, c) {
        for (var i = 0; i < paths.length; i++) {
            if (paths[i].some(function (pt) { return pt[0] === r && pt[1] === c; })) return i;
        }
        return -1;
    }

    function stepFlow(lv, r, c, ui) {
        if (drawing < 0) return;
        var path = paths[drawing];
        if (!path.length) return;
        var last = path[path.length - 1];
        if (Math.abs(last[0] - r) + Math.abs(last[1] - c) !== 1) return;
        if (path.length >= 2 && path[path.length - 2][0] === r && path[path.length - 2][1] === c) { path.pop(); drawFlow(ui); return; }
        var ep = epAt(lv, r, c);
        if (ep >= 0 && ep !== drawing) return;
        var self = path.findIndex(function (pt) { return pt[0] === r && pt[1] === c; });
        if (self >= 0) { paths[drawing] = path.slice(0, self + 1); drawFlow(ui); return; }
        var other = colorAt(r, c);
        if (other >= 0 && other !== drawing) {
            var oi = paths[other].findIndex(function (pt) { return pt[0] === r && pt[1] === c; });
            if (oi >= 0) paths[other] = paths[other].slice(0, oi);
        }
        path.push([r, c]);
        if (ep === drawing && path.length > 1) drawing = -1;
        drawFlow(ui);
    }

    function initFlow(lv, ui) {
        curFlow = lv % FLOWS.length;
        paths = FLOWS[curFlow].pairs.map(function () { return []; });
        drawing = -1;
        ui.setRule('按住同色圆点拖动连线，将全部同色端点相连且互不交叉！');
        ui.setStatus('当前关卡：' + FLOWS[curFlow].name);
        ui.setModeBtn(false);
        drawFlow(ui);
    }

    function drawFlow(ui) {
        var lv = FLOWS[curFlow], grid = document.createElement('div');
        grid.className = 'grid-board';
        grid.style.gridTemplateColumns = 'repeat(' + lv.n + ', auto)';
        for (var r = 0; r < lv.n; r++) {
            for (var c = 0; c < lv.n; c++) {
                (function (rr, cc) {
                    var cell = document.createElement('div');
                    cell.className = 'gcell'; cell.dataset.r = rr; cell.dataset.c = cc;
                    var ep = epAt(lv, rr, cc), pc = colorAt(rr, cc);
                    if (ep >= 0) {
                        var dot = document.createElement('div'); dot.className = 'flow-dot'; dot.style.background = COLORS[ep];
                        cell.appendChild(dot);
                        if (pc === ep) cell.style.background = COLORS[ep] + '26';
                    } else if (pc >= 0) {
                        cell.style.background = COLORS[pc] + '26';
                        var pn = document.createElement('div'); pn.className = 'flow-path'; pn.style.background = COLORS[pc];
                        cell.appendChild(pn);
                    }
                    cell.onpointerdown = function (e) {
                        e.preventDefault();
                        if (ep >= 0) { drawing = ep; paths[ep] = [[rr, cc]]; drawFlow(ui); }
                        else if (pc >= 0) {
                            drawing = pc;
                            var idx = paths[pc].findIndex(function (pt) { return pt[0] === rr && pt[1] === cc; });
                            paths[pc] = paths[pc].slice(0, idx + 1); drawFlow(ui);
                        }
                    };
                    grid.appendChild(cell);
                })(r, c);
            }
        }
        grid.onpointermove = function (e) {
            if (drawing < 0) return;
            var el = document.elementFromPoint(e.clientX, e.clientY);
            var cell = el && el.closest ? el.closest('.gcell') : null;
            if (cell && cell.dataset.r !== undefined) stepFlow(lv, Number(cell.dataset.r), Number(cell.dataset.c), ui);
        };
        window.onpointerup = function () { drawing = -1; };
        ui.mount(grid);
        var ok = lv.pairs.every(function (p, i) {
            var pa = paths[i];
            if (pa.length < 2) return false;
            var a = pa[0], b = pa[pa.length - 1];
            return (a[0] === p[0] && a[1] === p[1] && b[0] === p[2] && b[1] === p[3]) ||
                   (a[0] === p[2] && a[1] === p[3] && b[0] === p[0] && b[1] === p[1]);
        });
        if (ok) ui.win('连线通关！', lv.name);
    }

    /* 翻灯 Lights Out */
    var loN = 5, loGrid = [], loMoves = 0;
    function flip(g, n, r, c) {
        [[0,0],[-1,0],[1,0],[0,-1],[0,1]].forEach(function (d) {
            var nr = r + d[0], nc = c + d[1];
            if (nr >= 0 && nr < n && nc >= 0 && nc < n) g[nr][nc] = !g[nr][nc];
        });
    }
    function initLights(lv, ui) {
        loN = lv % 2 === 0 ? 5 : 6;
        loGrid = [];
        for (var r = 0; r < loN; r++) loGrid.push(new Array(loN).fill(false));
        for (var k = 0; k < 6 + (lv % 5); k++) flip(loGrid, loN, Math.floor(Math.random() * loN), Math.floor(Math.random() * loN));
        if (loGrid.every(function (row) { return row.every(function (v) { return !v; }); })) flip(loGrid, loN, 2, 2);
        loMoves = 0;
        ui.setRule('点击任意一盏灯会同时翻转它与上下左右相邻灯。把全部黄色灯光熄灭即通关！');
        ui.setStatus('当前步数：0');
        ui.setModeBtn(false);
        drawLights(ui);
    }
    function drawLights(ui) {
        var grid = document.createElement('div');
        grid.className = 'grid-board';
        grid.style.gridTemplateColumns = 'repeat(' + loN + ', auto)';
        var allOff = true;
        for (var r = 0; r < loN; r++) {
            for (var c = 0; c < loN; c++) {
                if (loGrid[r][c]) allOff = false;
                (function (rr, cc) {
                    var btn = document.createElement('button');
                    btn.type = 'button';
                    btn.className = 'gcell ' + (loGrid[rr][cc] ? 'lo-on' : 'lo-off');
                    btn.textContent = loGrid[rr][cc] ? '💡' : '';
                    btn.onclick = function () { flip(loGrid, loN, rr, cc); loMoves++; ui.setStatus('当前步数：' + loMoves); drawLights(ui); };
                    grid.appendChild(btn);
                })(r, c);
            }
        }
        ui.mount(grid);
        if (allOff) ui.win('翻灯通关！', '共用 ' + loMoves + ' 步');
    }

    return {
        flowNames: function () { return FLOWS.map(function (l) { return l.name; }); },
        lightNames: function () { return ['5×5 简单', '6×6 进阶', '5×5 挑战', '6×6 大师']; },
        initFlow: initFlow,
        initLights: initLights
    };
})();
