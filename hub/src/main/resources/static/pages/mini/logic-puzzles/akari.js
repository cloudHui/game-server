/** 点灯谜题（Akari / Light Up）模块 */
window.LpAkari = (function () {
    'use strict';

    var LEVELS = [
        { name: '入门 5×5', map: ['..1..','.0...','..#..','...2.','..1..'] },
        { name: '庭院 5×5', map: ['.1...','....2','..2..','1....','...1.'] },
        { name: '迷宫 6×6', map: ['...1..','.2....','....2.','.1....','....1.','..1...'] },
        { name: '广场 6×6', map: ['1....1','..#...','...2..','..2...','...#..','1....1'] },
        { name: '星阵 7×7', map: ['...1...','.2...1.','.......','1..2..1','.......','.1...2.','...1...'] }
    ];
    var DIRS = [[-1,0],[1,0],[0,-1],[0,1]];
    var bulbs = [], cur = 0;

    function init(lv, ui) {
        cur = lv % LEVELS.length;
        var n = LEVELS[cur].map.length;
        bulbs = [];
        for (var r = 0; r < n; r++) bulbs.push(new Array(n).fill(false));
        ui.setRule('在白格放灯泡💡照亮上下左右直到黑墙：全部白格须照亮、灯泡不互照、数字墙相邻灯泡数等于数字。');
        ui.setModeBtn(false);
        draw(ui);
    }

    function draw(ui) {
        var lv = LEVELS[cur], n = lv.map.length;
        var lit = [], bad = [];
        for (var r = 0; r < n; r++) { lit.push(new Array(n).fill(false)); bad.push(new Array(n).fill(false)); }

        for (var rr = 0; rr < n; rr++) {
            for (var cc = 0; cc < n; cc++) {
                if (!bulbs[rr][cc]) continue;
                lit[rr][cc] = true;
                DIRS.forEach(function (d) {
                    var nr = rr + d[0], nc = cc + d[1];
                    while (nr >= 0 && nr < n && nc >= 0 && nc < n && lv.map[nr][nc] === '.') {
                        lit[nr][nc] = true;
                        if (bulbs[nr][nc]) { bad[rr][cc] = true; bad[nr][nc] = true; }
                        nr += d[0]; nc += d[1];
                    }
                });
            }
        }

        var grid = document.createElement('div');
        grid.className = 'grid-board';
        grid.style.gridTemplateColumns = 'repeat(' + n + ', auto)';
        var allLit = true, anyBad = false;

        for (var y = 0; y < n; y++) {
            for (var x = 0; x < n; x++) {
                (function (ry, rx) {
                    var ch = lv.map[ry][rx], btn = document.createElement('button');
                    btn.type = 'button'; btn.className = 'gcell';
                    if (ch !== '.') {
                        btn.classList.add('wall');
                        if (ch !== '#') {
                            var req = parseInt(ch, 10), adj = 0;
                            btn.textContent = ch;
                            DIRS.forEach(function (d) {
                                var ny = ry + d[0], nx = rx + d[1];
                                if (ny >= 0 && ny < n && nx >= 0 && nx < n && bulbs[ny][nx]) adj++;
                            });
                            if (adj > req) { btn.classList.add('bad'); anyBad = true; }
                            if (adj !== req) allLit = false;
                        }
                    } else {
                        if (lit[ry][rx]) btn.classList.add('lit'); else allLit = false;
                        if (bulbs[ry][rx]) { btn.textContent = '💡'; if (bad[ry][rx]) { btn.classList.add('bulb-bad'); anyBad = true; } }
                        btn.onclick = function () { bulbs[ry][rx] = !bulbs[ry][rx]; draw(ui); };
                    }
                    grid.appendChild(btn);
                })(y, x);
            }
        }
        ui.mount(grid);
        if (allLit && !anyBad) ui.win('点灯通关！', lv.name);
        else ui.setStatus(anyBad ? '⚠️ 有灯泡互相照射或数字超标' : '点击白格放置或取下灯泡');
    }

    return { names: function () { return LEVELS.map(function (l) { return l.name; }); }, init: init };
})();
