/**
 * 盖楼大师主逻辑（参考 iamkun/tower_game MIT License）
 */
(function () {
    'use strict';

    MiniKit.back();

    var W = 380, H = 540, BLOCK_W = 104, BLOCK_H = 44;
    var canvas = document.getElementById('canvas');
    var ctx = canvas.getContext('2d');
    var elFloor = document.getElementById('floorNum');
    var elScore = document.getElementById('scoreNum');
    var elBest = document.getElementById('bestNum');
    var elLife = document.getElementById('lifeText');
    var elOver = document.getElementById('overModal');
    var elDesc = document.getElementById('overDesc');

    var best = MiniKit.best('tower_best');
    elBest.textContent = String(best);

    var s = {};
    var raf = 0;

    function spawnHook() {
        var speed = 1.9 + Math.min(2.6, s.floors.length * 0.08);
        s.hook = {
            state: 'swing',
            angle: -0.9,
            speed: speed,
            w: BLOCK_W,
            h: BLOCK_H,
            x: W / 2 - BLOCK_W / 2,
            y: 86,
            vy: 0
        };
    }

    function start() {
        if (raf) cancelAnimationFrame(raf);
        s = {
            w: W, h: H,
            floors: [{ x: W / 2 - 70, y: H - 40 - BLOCK_H, w: 140, h: BLOCK_H }],
            camY: 0,
            targetCamY: 0,
            score: 0,
            combo: 0,
            life: 3,
            over: false,
            tips: [],
            hook: null
        };
        elOver.hidden = true;
        spawnHook();
        syncHud();
        raf = requestAnimationFrame(loop);
    }

    function syncHud() {
        elFloor.textContent = String(s.floors.length - 1);
        elScore.textContent = String(s.score);
        elLife.textContent = '❤️'.repeat(Math.max(0, s.life));
        best = MiniKit.best('tower_best', s.score);
        elBest.textContent = String(best);
    }

    function drop() {
        if (s.over || !s.hook || s.hook.state !== 'swing') return;
        s.hook.state = 'fall';
        s.hook.y = s.hook.y - s.camY;
        s.hook.vy = 2;
        MiniSound.beep(360, 0.05);
    }

    function loop() {
        if (!s.over && s.hook) {
            if (s.hook.state === 'swing') {
                s.hook.angle += 0.024 * s.hook.speed;
                var swingX = W / 2 + Math.sin(s.hook.angle) * 118;
                s.hook.x = swingX - s.hook.w / 2;
                s.hook.y = 78 + Math.abs(Math.cos(s.hook.angle)) * 16;
            } else {
                s.hook.vy += 0.55;
                s.hook.y += s.hook.vy;
                var top = s.floors[s.floors.length - 1];
                var landY = top.y - s.hook.h;
                if (s.hook.y >= landY) {
                    var dx = (s.hook.x + s.hook.w / 2) - (top.x + top.w / 2);
                    var maxOff = (top.w + s.hook.w) * 0.44;
                    if (Math.abs(dx) <= maxOff) {
                        var perfect = Math.abs(dx) <= 10;
                        var nx = perfect ? (top.x + (top.w - s.hook.w) / 2) : s.hook.x;
                        s.floors.push({ x: nx, y: landY, w: s.hook.w, h: s.hook.h });
                        if (perfect) {
                            s.combo++;
                            var bonus = 25 * s.combo;
                            s.score += bonus;
                            s.tips.push({ x: W / 2, y: 180, text: '✨ 完美 ×' + s.combo + ' +' + bonus, color: '#facc15', life: 1 });
                            MiniSound.slide(520, 880, 0.14);
                        } else {
                            s.combo = 0;
                            s.score += 10;
                            s.tips.push({ x: W / 2, y: 190, text: '+10', color: '#ffffff', life: 1 });
                            MiniSound.pop();
                        }
                        var topScreenY = landY + s.camY;
                        if (topScreenY < 260) s.targetCamY += BLOCK_H;
                        syncHud();
                        spawnHook();
                    } else if (s.hook.y + s.camY > H + 40) {
                        s.life--;
                        s.combo = 0;
                        MiniSound.hit();
                        syncHud();
                        if (s.life <= 0) {
                            s.over = true;
                            elDesc.textContent = '共盖起 ' + (s.floors.length - 1) + ' 层 · 得分 ' + s.score;
                            elOver.hidden = false;
                        } else {
                            spawnHook();
                        }
                    }
                }
            }
        }
        s.camY += (s.targetCamY - s.camY) * 0.12;
        for (var i = s.tips.length - 1; i >= 0; i--) {
            s.tips[i].y -= 1.2;
            s.tips[i].life -= 0.025;
            if (s.tips[i].life <= 0) s.tips.splice(i, 1);
        }
        TowerDraw.render(ctx, s);
        raf = requestAnimationFrame(loop);
    }

    canvas.addEventListener('pointerdown', function (e) { e.preventDefault(); drop(); });
    document.addEventListener('keydown', function (e) {
        if (e.key === ' ' || e.key === 'ArrowDown') { e.preventDefault(); drop(); }
    });
    document.getElementById('btnRestart').addEventListener('click', start);
    document.getElementById('btnAgain').addEventListener('click', start);

    start();
})();
