/**
 * 经典推箱子 · Sokoban（20 关渐进式精选关卡）
 * 参考 taniarascia/sokoban (MIT License)。
 * 地图符号：# 墙, . 目标点, $ 箱子, * 已就位箱子, @ 玩家, + 站在目标上的玩家, 空格 地板
 */
(function () {
    'use strict';

    var LEVELS = window.SOKOBAN_LEVELS || [];

    var canvas = document.getElementById('canvas');
    var ctx = canvas.getContext('2d');
    var elSelect = document.getElementById('levelSelect');
    var elLvNum = document.getElementById('lvNum');
    var elSteps = document.getElementById('steps');
    var elPushes = document.getElementById('pushes');
    var elCleared = document.getElementById('clearedCount');

    MiniKit.back();

    var clearedSet = {};
    try {
        JSON.parse(MiniKit.get('sokoban_cleared', '[]') || '[]').forEach(function (i) { clearedSet[i] = true; });
    } catch (e) {}

    var curLv = 0;
    var rows = 0, cols = 0;
    var walls = [], goals = [], boxes = [];
    var player = { x: 0, y: 0, dir: 0 };
    var history = [];
    var steps = 0, pushes = 0;
    var won = false;

    function rebuildSelect() {
        elSelect.innerHTML = '';
        LEVELS.forEach(function (_, idx) {
            var opt = document.createElement('option');
            opt.value = String(idx);
            opt.textContent = '第 ' + (idx + 1) + ' 关' + (clearedSet[idx] ? ' ✓' : '');
            if (idx === curLv) opt.selected = true;
            elSelect.appendChild(opt);
        });
        elCleared.textContent = Object.keys(clearedSet).length + '/' + LEVELS.length;
    }

    function loadLevel(idx) {
        curLv = ((idx % LEVELS.length) + LEVELS.length) % LEVELS.length;
        var map = LEVELS[curLv];
        rows = map.length;
        cols = Math.max.apply(null, map.map(function (r) { return r.length; }));
        walls = [];
        goals = [];
        boxes = [];
        history = [];
        steps = 0;
        pushes = 0;
        won = false;

        for (var y = 0; y < rows; y++) {
            walls[y] = [];
            goals[y] = [];
            for (var x = 0; x < cols; x++) {
                var ch = map[y][x] || ' ';
                walls[y][x] = ch === '#';
                goals[y][x] = ch === '.' || ch === '*' || ch === '+';
                if (ch === '$' || ch === '*') boxes.push({ x: x, y: y });
                if (ch === '@' || ch === '+') player = { x: x, y: y, dir: 1 };
            }
        }
        rebuildSelect();
        updateHud();
        draw();
    }

    function boxAt(x, y) {
        for (var i = 0; i < boxes.length; i++) {
            if (boxes[i].x === x && boxes[i].y === y) return boxes[i];
        }
        return null;
    }

    function move(dx, dy) {
        if (won) return;
        var nx = player.x + dx;
        var ny = player.y + dy;
        if (ny < 0 || ny >= rows || nx < 0 || nx >= cols || walls[ny][nx]) return;

        var b = boxAt(nx, ny);
        var pushed = false;
        if (b) {
            var bx = nx + dx;
            var by = ny + dy;
            if (by < 0 || by >= rows || bx < 0 || bx >= cols || walls[by][bx] || boxAt(bx, by)) return;
            history.push({ px: player.x, py: player.y, boxIdx: boxes.indexOf(b), bx: b.x, by: b.y });
            b.x = bx;
            b.y = by;
            pushes++;
            pushed = true;
        } else {
            history.push({ px: player.x, py: player.y, boxIdx: -1 });
        }
        player.x = nx;
        player.y = ny;
        steps++;
        updateHud();
        draw();

        if (pushed && boxes.every(function (bk) { return goals[bk.y][bk.x]; })) {
            won = true;
            clearedSet[curLv] = true;
            MiniKit.set('sokoban_cleared', JSON.stringify(Object.keys(clearedSet).map(Number)));
            rebuildSelect();
            if (window.MiniCelebrate) {
                MiniCelebrate.play({ tone: 'success', title: '第 ' + (curLv + 1) + ' 关通关！', note: '共 ' + steps + ' 步，推箱 ' + pushes + ' 次' });
            }
            setTimeout(function () {
                if (won && curLv < LEVELS.length - 1) loadLevel(curLv + 1);
            }, 1300);
        }
    }

    function undo() {
        if (!history.length || won) return;
        var last = history.pop();
        player.x = last.px;
        player.y = last.py;
        steps = Math.max(0, steps - 1);
        if (last.boxIdx >= 0) {
            boxes[last.boxIdx].x = last.bx;
            boxes[last.boxIdx].y = last.by;
            pushes = Math.max(0, pushes - 1);
        }
        updateHud();
        draw();
    }

    function updateHud() {
        elLvNum.textContent = String(curLv + 1);
        elSteps.textContent = String(steps);
        elPushes.textContent = String(pushes);
    }

    function draw() {
        var cell = Math.floor(Math.min(460 / cols, 400 / rows));
        canvas.width = cols * cell;
        canvas.height = rows * cell;
        ctx.clearRect(0, 0, canvas.width, canvas.height);

        for (var y = 0; y < rows; y++) {
            for (var x = 0; x < cols; x++) {
                var px = x * cell, py = y * cell;
                if (walls[y][x]) {
                    ctx.fillStyle = '#5c4b41';
                    ctx.fillRect(px, py, cell, cell);
                    ctx.strokeStyle = '#3b2f28';
                    ctx.lineWidth = 2;
                    ctx.strokeRect(px + 1, py + 1, cell - 2, cell - 2);
                    ctx.fillStyle = '#735e52';
                    ctx.fillRect(px + 3, py + 3, cell - 6, Math.floor(cell * 0.35));
                } else {
                    ctx.fillStyle = '#e7dcc8';
                    ctx.fillRect(px, py, cell, cell);
                    ctx.strokeStyle = 'rgba(0,0,0,0.06)';
                    ctx.lineWidth = 1;
                    ctx.strokeRect(px, py, cell, cell);
                    if (goals[y][x]) {
                        ctx.fillStyle = '#f59e0b';
                        ctx.beginPath();
                        ctx.arc(px + cell / 2, py + cell / 2, cell * 0.22, 0, Math.PI * 2);
                        ctx.fill();
                        ctx.strokeStyle = '#b45309';
                        ctx.lineWidth = 2;
                        ctx.stroke();
                    }
                }
            }
        }

        // 木箱
        boxes.forEach(function (b) {
            var onGoal = goals[b.y][b.x];
            var pad = Math.max(3, Math.floor(cell * 0.1));
            var bx = b.x * cell + pad, by = b.y * cell + pad, bs = cell - pad * 2;
            ctx.fillStyle = onGoal ? '#22c55e' : '#d97706';
            ctx.fillRect(bx, by, bs, bs);
            ctx.strokeStyle = onGoal ? '#14532d' : '#78350f';
            ctx.lineWidth = 2.5;
            ctx.strokeRect(bx, by, bs, bs);
            ctx.beginPath();
            ctx.moveTo(bx + 4, by + 4); ctx.lineTo(bx + bs - 4, by + bs - 4);
            ctx.moveTo(bx + bs - 4, by + 4); ctx.lineTo(bx + 4, by + bs - 4);
            ctx.stroke();
        });

        // 玩家
        var cx = player.x * cell + cell / 2;
        var cy = player.y * cell + cell / 2;
        ctx.fillStyle = '#2563eb';
        ctx.beginPath();
        ctx.arc(cx, cy, cell * 0.34, 0, Math.PI * 2);
        ctx.fill();
        ctx.strokeStyle = '#ffffff';
        ctx.lineWidth = 2.5;
        ctx.stroke();
        ctx.fillStyle = '#ffffff';
        ctx.beginPath();
        ctx.arc(cx - cell * 0.1, cy - cell * 0.06, cell * 0.06, 0, Math.PI * 2);
        ctx.arc(cx + cell * 0.1, cy - cell * 0.06, cell * 0.06, 0, Math.PI * 2);
        ctx.fill();
    }

    document.addEventListener('keydown', function (e) {
        if (e.key === 'ArrowUp' || e.key === 'w' || e.key === 'W') { e.preventDefault(); move(0, -1); }
        else if (e.key === 'ArrowDown' || e.key === 's' || e.key === 'S') { e.preventDefault(); move(0, 1); }
        else if (e.key === 'ArrowLeft' || e.key === 'a' || e.key === 'A') { e.preventDefault(); move(-1, 0); }
        else if (e.key === 'ArrowRight' || e.key === 'd' || e.key === 'D') { e.preventDefault(); move(1, 0); }
        else if (e.key === 'z' || e.key === 'Z') undo();
        else if (e.key === 'r' || e.key === 'R') loadLevel(curLv);
    });

    // 棋盘触摸滑动手势
    var sx = 0, sy = 0;
    canvas.addEventListener('pointerdown', function (e) { sx = e.clientX; sy = e.clientY; });
    canvas.addEventListener('pointerup', function (e) {
        var dx = e.clientX - sx, dy = e.clientY - sy;
        if (Math.hypot(dx, dy) < 22) return;
        if (Math.abs(dx) > Math.abs(dy)) move(dx > 0 ? 1 : -1, 0);
        else move(0, dy > 0 ? 1 : -1);
    });

    document.querySelectorAll('.pad-btn').forEach(function (btn) {
        btn.addEventListener('click', function () {
            var p = btn.getAttribute('data-dir').split(',').map(Number);
            move(p[0], p[1]);
        });
    });

    elSelect.addEventListener('change', function () { loadLevel(parseInt(elSelect.value, 10)); });
    document.getElementById('btnPrev').addEventListener('click', function () { loadLevel(curLv - 1); });
    document.getElementById('btnNext').addEventListener('click', function () { loadLevel(curLv + 1); });
    document.getElementById('btnUndo').addEventListener('click', undo);
    document.getElementById('btnRestart').addEventListener('click', function () { loadLevel(curLv); });

    loadLevel(0);
})();
