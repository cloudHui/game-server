/**
 * 小恐龙跑酷主逻辑（参考 wayou/t-rex-runner）
 */
(function () {
    'use strict';

    MiniKit.back();

    var W = 640, H = 240, GROUND_Y = 200;
    var canvas = document.getElementById('canvas');
    var ctx = canvas.getContext('2d');
    var elScore = document.getElementById('score');
    var elBest = document.getElementById('best');
    var elSpeed = document.getElementById('speed');

    var best = MiniKit.best('dino_best');
    elBest.textContent = String(best).padStart(5, '0');

    var s = {};
    var raf = 0;

    function reset(autoStart) {
        if (raf) cancelAnimationFrame(raf);
        s = {
            w: W, h: H, groundY: GROUND_Y,
            dino: { x: 56, y: GROUND_Y - 44, w: 36, h: 44, vy: 0, onGround: true, duck: false },
            obs: [],
            dist: 0,
            score: 0,
            speed: 5.8,
            spawnGap: 55,
            tick: 0,
            started: !!autoStart,
            over: false
        };
        raf = requestAnimationFrame(loop);
    }

    function jump() {
        if (s.over) { reset(true); return; }
        if (!s.started) s.started = true;
        if (s.dino.onGround) {
            s.dino.vy = -12.6;
            s.dino.onGround = false;
            MiniSound.slide(300, 560, 0.09);
        }
    }

    function setDuck(on) {
        if (s.over) return;
        s.dino.duck = on;
        if (on && !s.dino.onGround) s.dino.vy += 2.2;
    }

    function hit(a, b) {
        var pad = 6;
        return a.x + pad < b.x + b.w - pad && a.x + a.w - pad > b.x + pad &&
               a.y + pad < b.y + b.h - pad && a.y + a.h - pad > b.y + pad;
    }

    function loop() {
        if (s.started && !s.over) {
            s.tick++;
            s.speed = Math.min(12.5, 5.8 + s.score * 0.0022);
            s.dist += s.speed;
            s.score = Math.floor(s.dist / 8);

            if (s.score > 0 && s.score % 100 === 0 && s.tick % 8 === 0) MiniSound.beep(880, 0.08);

            // 恐龙跳跃物理
            var d = s.dino;
            d.h = (d.duck && d.onGround) ? 24 : 44;
            d.w = (d.duck && d.onGround) ? 48 : 34;
            if (!d.onGround) {
                d.vy += 0.68;
                d.y += d.vy;
                if (d.y >= GROUND_Y - d.h) {
                    d.y = GROUND_Y - d.h;
                    d.vy = 0;
                    d.onGround = true;
                }
            } else {
                d.y = GROUND_Y - d.h;
            }

            // 生成仙人掌或低空翼龙
            s.spawnGap--;
            if (s.spawnGap <= 0) {
                var isBird = s.score > 160 && Math.random() < 0.28;
                if (isBird) {
                    var high = Math.random() < 0.5 ? GROUND_Y - 56 : GROUND_Y - 34;
                    s.obs.push({ kind: 'bird', x: W + 20, y: high, w: 36, h: 24 });
                } else {
                    var tall = 30 + Math.floor(Math.random() * 20);
                    var wide = 22 + Math.floor(Math.random() * 22);
                    s.obs.push({ kind: 'cactus', x: W + 20, y: GROUND_Y - tall, w: wide, h: tall });
                }
                s.spawnGap = Math.max(34, Math.floor(78 - s.speed * 3 + Math.random() * 36));
            }

            for (var i = s.obs.length - 1; i >= 0; i--) {
                s.obs[i].x -= s.speed;
                if (hit(d, s.obs[i])) {
                    s.over = true;
                    MiniSound.hit();
                    break;
                }
                if (s.obs[i].x + s.obs[i].w < -10) s.obs.splice(i, 1);
            }

            elScore.textContent = String(s.score).padStart(5, '0');
            elSpeed.textContent = (s.speed / 5.8).toFixed(1) + 'x';
            best = MiniKit.best('dino_best', s.score);
            elBest.textContent = String(best).padStart(5, '0');
        }
        DinoDraw.render(ctx, s);
        raf = requestAnimationFrame(loop);
    }

    canvas.addEventListener('pointerdown', function (e) { e.preventDefault(); jump(); });
    document.getElementById('btnJump').addEventListener('pointerdown', function (e) { e.preventDefault(); jump(); });
    var btnDuck = document.getElementById('btnDuck');
    btnDuck.addEventListener('pointerdown', function (e) { e.preventDefault(); setDuck(true); });
    ['pointerup', 'pointerleave', 'pointercancel'].forEach(function (ev) {
        btnDuck.addEventListener(ev, function () { setDuck(false); });
    });
    document.addEventListener('keydown', function (e) {
        if (e.key === ' ' || e.key === 'ArrowUp' || e.key === 'w') { e.preventDefault(); jump(); }
        else if (e.key === 'ArrowDown' || e.key === 's') { e.preventDefault(); setDuck(true); }
    });
    document.addEventListener('keyup', function (e) {
        if (e.key === 'ArrowDown' || e.key === 's') setDuck(false);
    });
    document.getElementById('btnRestart').addEventListener('click', function () { reset(true); });

    reset(false);
})();
