/**
 * 六边形消除 · Hextris 玩法纯净重写版
 * 玩法灵感源自六边形旋转消除，全部渲染、环形碰撞与 BFS 连通消除均为本项目独立编写。
 */
(function () {
    'use strict';

    var SIZE = 520;
    var CX = SIZE / 2;
    var CY = SIZE / 2;
    var HEX_R = 66;
    var LAYER_H = 19;
    var MAX_LAYERS = 8;
    var SPAWN_R = 248;
    var COLORS = ['#ef4444', '#f59e0b', '#22c55e', '#3b82f6', '#a855f7'];

    var canvas = document.getElementById('canvas');
    var ctx = canvas.getContext('2d');
    var elScore = document.getElementById('score');
    var elBest = document.getElementById('best');
    var elCombo = document.getElementById('combo');
    var elOverlay = document.getElementById('overlay');
    var elOverTitle = document.getElementById('overTitle');
    var elOverMsg = document.getElementById('overMsg');
    var elBtnPause = document.getElementById('btnPause');

    MiniKit.back();

    function beep(freq, dur) { MiniSound.beep(freq, dur, 'triangle', 0.11); }

    var stacks, falling, rotSteps, visualAngle, score, best, combo, comboTimer;
    var spawnAcc, elapsed, paused, over, lastTs, rafId, flashes;

    best = MiniKit.best('hextris_best');
    elBest.textContent = String(best);

    function mod6(n) { return ((n % 6) + 6) % 6; }

    function initGame() {
        if (rafId) cancelAnimationFrame(rafId);
        stacks = [[], [], [], [], [], []];
        falling = [];
        flashes = [];
        rotSteps = 0;
        visualAngle = 0;
        score = 0;
        combo = 1;
        comboTimer = 0;
        spawnAcc = 0;
        elapsed = 0;
        paused = false;
        over = false;
        elOverlay.hidden = true;
        elBtnPause.textContent = '暂停';
        updateHud();
        spawnBlock();
        lastTs = performance.now();
        rafId = requestAnimationFrame(loop);
    }

    function updateHud() {
        elScore.textContent = String(score);
        elCombo.textContent = '×' + combo;
        best = MiniKit.best('hextris_best', score);
        elBest.textContent = String(best);
    }

    function rotateHex(dir) {
        if (paused || over) return;
        rotSteps += dir;
        beep(dir > 0 ? 340 : 300, 0.04);
    }

    function spawnBlock() {
        var lane = Math.floor(Math.random() * 6);
        var colorIdx = Math.floor(Math.random() * (score > 400 ? 5 : 4));
        var speed = 78 + Math.min(115, elapsed * 1.15);
        falling.push({ lane: lane, dist: SPAWN_R, color: colorIdx, speed: speed });
    }

    /** 6 通道环形 + 径向 BFS 查找 >= 3 同色连通块 */
    function resolveMatches() {
        var visited = {};
        var toRemove = [];
        for (var s = 0; s < 6; s++) {
            for (var l = 0; l < stacks[s].length; l++) {
                var key = s + ':' + l;
                if (visited[key]) continue;
                var color = stacks[s][l];
                var q = [[s, l]];
                var group = [];
                visited[key] = true;
                while (q.length) {
                    var cur = q.shift();
                    var cs = cur[0], cl = cur[1];
                    group.push(cur);
                    var neighbors = [
                        [cs, cl - 1],
                        [cs, cl + 1],
                        [mod6(cs - 1), cl],
                        [mod6(cs + 1), cl]
                    ];
                    neighbors.forEach(function (nb) {
                        var ns = nb[0], nl = nb[1];
                        var nk = ns + ':' + nl;
                        if (!visited[nk] && nl >= 0 && nl < stacks[ns].length && stacks[ns][nl] === color) {
                            visited[nk] = true;
                            q.push(nb);
                        }
                    });
                }
                if (group.length >= 3) {
                    group.forEach(function (pt) { toRemove.push(pt); });
                }
            }
        }
        if (!toRemove.length) return false;

        var mark = {};
        toRemove.forEach(function (pt) {
            mark[pt[0] + ':' + pt[1]] = true;
            flashes.push({ side: pt[0], layer: pt[1], color: COLORS[stacks[pt[0]][pt[1]]], life: 1 });
        });
        for (var side = 0; side < 6; side++) {
            stacks[side] = stacks[side].filter(function (_, idx) { return !mark[side + ':' + idx]; });
        }

        score += toRemove.length * 10 * combo;
        combo = Math.min(8, combo + 1);
        comboTimer = 3.2;
        updateHud();
        beep(520 + combo * 75, 0.14);
        return true;
    }

    function drawTrapezoid(sideAngle, rInner, rOuter, fill, stroke, alpha) {
        var half = Math.PI / 6;
        var a1 = sideAngle - half;
        var a2 = sideAngle + half;
        ctx.save();
        ctx.globalAlpha = alpha === undefined ? 1 : alpha;
        ctx.beginPath();
        ctx.moveTo(CX + Math.cos(a1) * rInner, CY + Math.sin(a1) * rInner);
        ctx.lineTo(CX + Math.cos(a2) * rInner, CY + Math.sin(a2) * rInner);
        ctx.lineTo(CX + Math.cos(a2) * rOuter, CY + Math.sin(a2) * rOuter);
        ctx.lineTo(CX + Math.cos(a1) * rOuter, CY + Math.sin(a1) * rOuter);
        ctx.closePath();
        ctx.fillStyle = fill;
        ctx.fill();
        if (stroke) {
            ctx.strokeStyle = stroke;
            ctx.lineWidth = 1.5;
            ctx.stroke();
        }
        ctx.restore();
    }

    function drawHexagon(radius, rot, fill, stroke, lineW) {
        ctx.beginPath();
        for (var i = 0; i < 6; i++) {
            var a = rot + (i * Math.PI) / 3 - Math.PI / 6;
            var x = CX + Math.cos(a) * radius;
            var y = CY + Math.sin(a) * radius;
            if (i === 0) ctx.moveTo(x, y);
            else ctx.lineTo(x, y);
        }
        ctx.closePath();
        if (fill) { ctx.fillStyle = fill; ctx.fill(); }
        if (stroke) { ctx.strokeStyle = stroke; ctx.lineWidth = lineW || 2; ctx.stroke(); }
    }

    function loop(ts) {
        var dt = Math.min(0.05, (ts - lastTs) / 1000 || 0.016);
        lastTs = ts;

        var targetAngle = rotSteps * (Math.PI / 3);
        visualAngle += (targetAngle - visualAngle) * Math.min(1, dt * 18);

        if (!paused && !over) {
            elapsed += dt;
            if (comboTimer > 0) {
                comboTimer -= dt;
                if (comboTimer <= 0) { combo = 1; updateHud(); }
            }
            spawnAcc += dt;
            var spawnInterval = Math.max(0.75, 1.85 - elapsed * 0.009);
            if (spawnAcc >= spawnInterval) {
                spawnAcc = 0;
                spawnBlock();
            }

            for (var i = falling.length - 1; i >= 0; i--) {
                var blk = falling[i];
                blk.dist -= blk.speed * dt;
                var side = mod6(blk.lane - rotSteps);
                var landR = HEX_R + stacks[side].length * LAYER_H;
                if (blk.dist <= landR) {
                    stacks[side].push(blk.color);
                    falling.splice(i, 1);
                    beep(240, 0.05);
                    while (resolveMatches()) {}
                    if (stacks[side].length > MAX_LAYERS) {
                        over = true;
                        elOverTitle.textContent = '六边形溢出';
                        elOverMsg.textContent = '本局得分：' + score + ' · 历史最高：' + best;
                        elOverlay.hidden = false;
                        beep(130, 0.35);
                        break;
                    }
                }
            }
        }

        // 绘制
        ctx.clearRect(0, 0, SIZE, SIZE);

        // 外围警戒六边形
        var outerR = HEX_R + MAX_LAYERS * LAYER_H;
        drawHexagon(outerR, visualAngle, 'rgba(30,41,59,0.55)', 'rgba(148,163,184,0.35)', 2);

        // 导轨辅助线
        ctx.save();
        ctx.strokeStyle = 'rgba(148,163,184,0.12)';
        for (var l = 0; l < 6; l++) {
            var a = (l * Math.PI) / 3 - Math.PI / 6;
            ctx.beginPath();
            ctx.moveTo(CX + Math.cos(a) * HEX_R, CY + Math.sin(a) * HEX_R);
            ctx.lineTo(CX + Math.cos(a) * SPAWN_R, CY + Math.sin(a) * SPAWN_R);
            ctx.stroke();
        }
        ctx.restore();

        // 已堆叠色块
        for (var s = 0; s < 6; s++) {
            var sideAngle = visualAngle + (s * Math.PI) / 3;
            for (var k = 0; k < stacks[s].length; k++) {
                var r0 = HEX_R + k * LAYER_H;
                drawTrapezoid(sideAngle, r0 + 1, r0 + LAYER_H - 1, COLORS[stacks[s][k]], '#0f172a', 1);
            }
        }

        // 消除闪光
        for (var f = flashes.length - 1; f >= 0; f--) {
            var fl = flashes[f];
            fl.life -= dt * 3.5;
            if (fl.life <= 0) {
                flashes.splice(f, 1);
            } else {
                var fa = visualAngle + (fl.side * Math.PI) / 3;
                var fr = HEX_R + fl.layer * LAYER_H;
                drawTrapezoid(fa, fr, fr + LAYER_H, '#ffffff', null, fl.life * 0.85);
            }
        }

        // 下落中色块
        falling.forEach(function (blk) {
            var laneAngle = (blk.lane * Math.PI) / 3;
            drawTrapezoid(laneAngle, blk.dist, blk.dist + LAYER_H - 2, COLORS[blk.color], '#ffffff', 0.96);
        });

        // 中心六边形
        drawHexagon(HEX_R, visualAngle, '#334155', '#94a3b8', 3);
        ctx.fillStyle = '#f8fafc';
        ctx.font = 'bold 26px sans-serif';
        ctx.textAlign = 'center';
        ctx.textBaseline = 'middle';
        ctx.fillText(String(score), CX, CY);

        rafId = requestAnimationFrame(loop);
    }

    document.addEventListener('keydown', function (e) {
        if (e.key === 'ArrowLeft' || e.key === 'a' || e.key === 'A') { e.preventDefault(); rotateHex(-1); }
        else if (e.key === 'ArrowRight' || e.key === 'd' || e.key === 'D') { e.preventDefault(); rotateHex(1); }
        else if (e.key === 'p' || e.key === 'P') { togglePause(); }
    });

    canvas.addEventListener('pointerdown', function (e) {
        var rect = canvas.getBoundingClientRect();
        var relX = e.clientX - rect.left;
        rotateHex(relX < rect.width / 2 ? -1 : 1);
    });

    function togglePause() {
        if (over) return;
        paused = !paused;
        elBtnPause.textContent = paused ? '继续' : '暂停';
    }

    document.getElementById('btnLeft').addEventListener('click', function () { rotateHex(-1); });
    document.getElementById('btnRight').addEventListener('click', function () { rotateHex(1); });
    elBtnPause.addEventListener('click', togglePause);
    document.getElementById('btnRestart').addEventListener('click', initGame);
    document.getElementById('btnPlay').addEventListener('click', initGame);

    initGame();
})();
