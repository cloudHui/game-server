/**
 * 俄罗斯方块 · 经典掌机版
 * 核心循环参考 dionyziz/canvas-tetris (MIT) 与 chvin/react-tetris (Apache-2.0) 掌机交互。
 */
(function () {
    'use strict';

    var COLS = 10;
    var ROWS = 20;
    var CELL = 24;
    var COLORS = [null, '#06b6d4', '#3b82f6', '#f97316', '#eab308', '#22c55e', '#a855f7', '#ef4444'];
    var SHAPES = [
        null,
        [[0,0,0,0],[1,1,1,1],[0,0,0,0],[0,0,0,0]], // I
        [[2,0,0],[2,2,2],[0,0,0]],                 // J
        [[0,0,3],[3,3,3],[0,0,0]],                 // L
        [[4,4],[4,4]],                             // O
        [[0,5,5],[5,5,0],[0,0,0]],                 // S
        [[0,6,0],[6,6,6],[0,0,0]],                 // T
        [[7,7,0],[0,7,7],[0,0,0]]                  // Z
    ];

    var canvas = document.getElementById('board');
    var ctx = canvas.getContext('2d');
    var nextCtx = document.getElementById('nextCanvas').getContext('2d');
    var holdCtx = document.getElementById('holdCanvas').getContext('2d');
    var elScore = document.getElementById('score');
    var elBest = document.getElementById('best');
    var elLines = document.getElementById('lines');
    var elLevel = document.getElementById('level');
    var elOverlay = document.getElementById('overlay');
    var elOverTitle = document.getElementById('overTitle');
    var elOverText = document.getElementById('overText');
    var elBtnSound = document.getElementById('btnSound');
    var elBtnPause = document.getElementById('btnPause');

    MiniKit.back();

    function tone(freq, dur, type) { MiniSound.beep(freq, dur, type || 'square', 0.08); }

    var board, bag, current, nextType, holdType, holdUsed;
    var score, best, lines, level, paused, over, dropAcc, lastTime, rafId;
    best = MiniKit.best('tetris_best');
    elBest.textContent = String(best);

    function cloneMatrix(m) {
        return m.map(function (row) { return row.slice(); });
    }

    function nextFromBag() {
        if (!bag.length) {
            bag = [1, 2, 3, 4, 5, 6, 7];
            for (var i = bag.length - 1; i > 0; i--) {
                var j = Math.floor(Math.random() * (i + 1));
                var t = bag[i]; bag[i] = bag[j]; bag[j] = t;
            }
        }
        return bag.pop();
    }

    function spawnPiece(typeId) {
        var shape = cloneMatrix(SHAPES[typeId]);
        var x = Math.floor((COLS - shape[0].length) / 2);
        var y = 0;
        current = { type: typeId, shape: shape, x: x, y: y };
        holdUsed = false;
        if (collides(current.shape, current.x, current.y)) {
            over = true;
            elOverTitle.textContent = '游戏结束';
            elOverText.textContent = '本局得分：' + score + ' · 消行：' + lines;
            elOverlay.hidden = false;
            tone(140, 0.35, 'sawtooth');
        }
    }

    function collides(shape, ox, oy) {
        for (var r = 0; r < shape.length; r++) {
            for (var c = 0; c < shape[r].length; c++) {
                if (!shape[r][c]) continue;
                var nx = ox + c;
                var ny = oy + r;
                if (nx < 0 || nx >= COLS || ny >= ROWS) return true;
                if (ny >= 0 && board[ny][nx]) return true;
            }
        }
        return false;
    }

    function rotateMatrix(m) {
        var n = m.length;
        var out = [];
        for (var r = 0; r < n; r++) {
            out[r] = [];
            for (var c = 0; c < n; c++) {
                out[r][c] = m[n - 1 - c][r];
            }
        }
        return out;
    }

    function move(dx, dy) {
        if (paused || over) return false;
        if (!collides(current.shape, current.x + dx, current.y + dy)) {
            current.x += dx;
            current.y += dy;
            if (dx !== 0) tone(320, 0.04);
            return true;
        }
        return false;
    }

    function rotate() {
        if (paused || over) return;
        var rotated = rotateMatrix(current.shape);
        var kicks = [0, -1, 1, -2, 2];
        for (var i = 0; i < kicks.length; i++) {
            if (!collides(rotated, current.x + kicks[i], current.y)) {
                current.shape = rotated;
                current.x += kicks[i];
                tone(460, 0.05);
                return;
            }
        }
    }

    function hardDrop() {
        if (paused || over) return;
        var dist = 0;
        while (!collides(current.shape, current.x, current.y + 1)) {
            current.y++;
            dist++;
        }
        score += dist * 2;
        tone(220, 0.07);
        lockPiece();
    }

    function holdPiece() {
        if (paused || over || holdUsed) return;
        var curType = current.type;
        if (holdType === null) {
            holdType = curType;
            var nt = nextType;
            nextType = nextFromBag();
            spawnPiece(nt);
        } else {
            var swap = holdType;
            holdType = curType;
            spawnPiece(swap);
        }
        holdUsed = true;
        tone(540, 0.06);
        drawMini(nextCtx, nextType);
        drawMini(holdCtx, holdType);
    }

    function lockPiece() {
        var s = current.shape;
        for (var r = 0; r < s.length; r++) {
            for (var c = 0; c < s[r].length; c++) {
                if (s[r][c] && current.y + r >= 0) {
                    board[current.y + r][current.x + c] = s[r][c];
                }
            }
        }
        var cleared = 0;
        for (var row = ROWS - 1; row >= 0; row--) {
            if (board[row].every(function (v) { return v !== 0; })) {
                board.splice(row, 1);
                board.unshift(new Array(COLS).fill(0));
                cleared++;
                row++;
            }
        }
        if (cleared > 0) {
            var pts = [0, 100, 300, 500, 800][cleared] || 800;
            score += pts * level;
            lines += cleared;
            level = Math.min(15, 1 + Math.floor(lines / 10));
            tone(cleared === 4 ? 880 : 660, 0.14);
        }
        updateHud();
        var nt = nextType;
        nextType = nextFromBag();
        spawnPiece(nt);
        drawMini(nextCtx, nextType);
    }

    function updateHud() {
        elScore.textContent = String(score);
        elLines.textContent = String(lines);
        elLevel.textContent = String(level);
        best = MiniKit.best('tetris_best', score);
        elBest.textContent = String(best);
    }

    function drawBlock(c2d, x, y, size, color, alpha) {
        c2d.save();
        c2d.globalAlpha = alpha === undefined ? 1 : alpha;
        c2d.fillStyle = color;
        c2d.fillRect(x + 1, y + 1, size - 2, size - 2);
        c2d.fillStyle = 'rgba(255,255,255,0.28)';
        c2d.fillRect(x + 2, y + 2, size - 4, 4);
        c2d.fillStyle = 'rgba(0,0,0,0.22)';
        c2d.fillRect(x + 2, y + size - 5, size - 4, 3);
        c2d.restore();
    }

    function drawMini(c2d, typeId) {
        c2d.clearRect(0, 0, 84, 84);
        if (!typeId) return;
        var s = SHAPES[typeId];
        var unit = 18;
        var ox = Math.floor((84 - s[0].length * unit) / 2);
        var oy = Math.floor((84 - s.length * unit) / 2);
        for (var r = 0; r < s.length; r++) {
            for (var c = 0; c < s[r].length; c++) {
                if (s[r][c]) drawBlock(c2d, ox + c * unit, oy + r * unit, unit, COLORS[typeId], 1);
            }
        }
    }

    function draw() {
        ctx.clearRect(0, 0, COLS * CELL, ROWS * CELL);
        // 背景网格
        ctx.strokeStyle = 'rgba(148,163,184,0.08)';
        ctx.lineWidth = 1;
        for (var x = 0; x <= COLS; x++) {
            ctx.beginPath(); ctx.moveTo(x * CELL, 0); ctx.lineTo(x * CELL, ROWS * CELL); ctx.stroke();
        }
        for (var y = 0; y <= ROWS; y++) {
            ctx.beginPath(); ctx.moveTo(0, y * CELL); ctx.lineTo(COLS * CELL, y * CELL); ctx.stroke();
        }
        // 已落方块
        for (var r = 0; r < ROWS; r++) {
            for (var c = 0; c < COLS; c++) {
                if (board[r][c]) drawBlock(ctx, c * CELL, r * CELL, CELL, COLORS[board[r][c]], 1);
            }
        }
        if (current && !over) {
            // 幽灵影子
            var gy = current.y;
            while (!collides(current.shape, current.x, gy + 1)) gy++;
            for (var gr = 0; gr < current.shape.length; gr++) {
                for (var gc = 0; gc < current.shape[gr].length; gc++) {
                    if (current.shape[gr][gc]) {
                        drawBlock(ctx, (current.x + gc) * CELL, (gy + gr) * CELL, CELL, COLORS[current.type], 0.22);
                    }
                }
            }
            // 当前方块
            for (var pr = 0; pr < current.shape.length; pr++) {
                for (var pc = 0; pc < current.shape[pr].length; pc++) {
                    if (current.shape[pr][pc] && current.y + pr >= 0) {
                        drawBlock(ctx, (current.x + pc) * CELL, (current.y + pr) * CELL, CELL, COLORS[current.type], 1);
                    }
                }
            }
        }
    }

    function step(ts) {
        var dt = ts - lastTime;
        lastTime = ts;
        if (!paused && !over) {
            dropAcc += dt;
            var interval = Math.max(95, 760 - (level - 1) * 52);
            if (dropAcc >= interval) {
                dropAcc = 0;
                if (!move(0, 1)) lockPiece();
            }
        }
        draw();
        rafId = requestAnimationFrame(step);
    }

    function startNew() {
        if (rafId) cancelAnimationFrame(rafId);
        board = [];
        for (var r = 0; r < ROWS; r++) board.push(new Array(COLS).fill(0));
        bag = [];
        holdType = null;
        holdUsed = false;
        score = 0;
        lines = 0;
        level = 1;
        paused = false;
        over = false;
        dropAcc = 0;
        elOverlay.hidden = true;
        elBtnPause.textContent = '暂停';
        nextType = nextFromBag();
        spawnPiece(nextFromBag());
        updateHud();
        drawMini(nextCtx, nextType);
        drawMini(holdCtx, null);
        lastTime = performance.now();
        rafId = requestAnimationFrame(step);
    }

    function togglePause() {
        if (over) return;
        paused = !paused;
        elBtnPause.textContent = paused ? '继续' : '暂停';
        if (paused) {
            elOverTitle.textContent = '已暂停';
            elOverText.textContent = '点击继续或按 P 键恢复';
            elOverlay.hidden = false;
            document.getElementById('btnStart').textContent = '继续游戏';
        } else {
            elOverlay.hidden = true;
            document.getElementById('btnStart').textContent = '开始新局';
            lastTime = performance.now();
        }
    }

    document.addEventListener('keydown', function (e) {
        if (e.key === 'p' || e.key === 'P') { togglePause(); return; }
        if (paused || over) return;
        if (e.key === 'ArrowLeft' || e.key === 'a') { e.preventDefault(); move(-1, 0); }
        else if (e.key === 'ArrowRight' || e.key === 'd') { e.preventDefault(); move(1, 0); }
        else if (e.key === 'ArrowDown' || e.key === 's') { e.preventDefault(); if (move(0, 1)) { score += 1; updateHud(); } }
        else if (e.key === 'ArrowUp' || e.key === 'w' || e.key === 'x' || e.key === 'X') { e.preventDefault(); rotate(); }
        else if (e.key === ' ') { e.preventDefault(); hardDrop(); }
        else if (e.key === 'c' || e.key === 'C') { e.preventDefault(); holdPiece(); }
    });

    function runAction(act) {
        if (act === 'left') move(-1, 0);
        else if (act === 'right') move(1, 0);
        else if (act === 'down') { if (move(0, 1)) { score += 1; updateHud(); } }
        else if (act === 'rotate') rotate();
        else if (act === 'drop') hardDrop();
        else if (act === 'hold') holdPiece();
    }

    document.querySelectorAll('.pad-btn').forEach(function (btn) {
        var act = btn.getAttribute('data-act');
        var holdTimer = null;
        btn.addEventListener('pointerdown', function (e) {
            e.preventDefault();
            runAction(act);
            if (act === 'left' || act === 'right' || act === 'down') {
                holdTimer = setInterval(function () { runAction(act); }, 95);
            }
        });
        ['pointerup', 'pointerleave', 'pointercancel'].forEach(function (ev) {
            btn.addEventListener(ev, function () { if (holdTimer) { clearInterval(holdTimer); holdTimer = null; } });
        });
    });

    elBtnSound.addEventListener('click', function () {
        elBtnSound.textContent = MiniSound.toggle() ? '🔊 音效' : '🔇 静音';
    });
    elBtnPause.addEventListener('click', togglePause);
    document.getElementById('btnRestart').addEventListener('click', startNew);
    document.getElementById('btnStart').addEventListener('click', function () {
        if (paused && !over) togglePause();
        else startNew();
    });

    startNew();
})();
