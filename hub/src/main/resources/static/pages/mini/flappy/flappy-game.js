/**
 * 笨鸟先飞主逻辑（参考 ellisonleao/clumsy-bird MIT License）
 */
(function () {
    'use strict';

    MiniKit.back();

    var W = 380, H = 520;
    var canvas = document.getElementById('canvas');
    var ctx = canvas.getContext('2d');
    var elScore = document.getElementById('score');
    var elBest = document.getElementById('best');
    var elMedal = document.getElementById('medal');

    var best = MiniKit.best('flappy_best');
    elBest.textContent = String(best);

    var s = {};
    var raf = 0;

    function medalName(sc) {
        if (sc >= 50) return '🥇 金牌';
        if (sc >= 25) return '🥈 银牌';
        if (sc >= 10) return '🥉 铜牌';
        return '-';
    }

    function reset() {
        if (raf) cancelAnimationFrame(raf);
        s = {
            w: W, h: H,
            bird: { x: 100, y: 220, r: 15, vy: 0 },
            pipes: [],
            score: 0,
            tick: 0,
            started: false,
            over: false
        };
        elScore.textContent = '0';
        elMedal.textContent = medalName(best);
        raf = requestAnimationFrame(loop);
    }

    function flap() {
        if (s.over) { reset(); return; }
        s.started = true;
        s.bird.vy = -7.2;
        MiniSound.slide(340, 520, 0.08);
    }

    function loop() {
        s.tick++;
        if (s.started && !s.over) {
            var b = s.bird;
            b.vy += 0.38;
            b.y += b.vy;

            if (s.tick % 92 === 0) {
                var gap = Math.max(122, 152 - s.score * 0.6);
                var top = 56 + Math.random() * (H - 56 - gap - 112);
                s.pipes.push({ x: W + 16, w: 54, top: top, gap: gap, passed: false });
            }

            for (var i = s.pipes.length - 1; i >= 0; i--) {
                var p = s.pipes[i];
                p.x -= 2.6;
                if (!p.passed && p.x + p.w < b.x) {
                    p.passed = true;
                    s.score++;
                    elScore.textContent = String(s.score);
                    MiniSound.beep(720, 0.08);
                    best = MiniKit.best('flappy_best', s.score);
                    elBest.textContent = String(best);
                    elMedal.textContent = medalName(Math.max(s.score, best));
                }
                var inX = b.x + b.r - 3 > p.x && b.x - b.r + 3 < p.x + p.w;
                if (inX && (b.y - b.r + 3 < p.top || b.y + b.r - 3 > p.top + p.gap)) {
                    s.over = true;
                    MiniSound.hit();
                }
                if (p.x + p.w < -20) s.pipes.splice(i, 1);
            }

            if (b.y + b.r >= H - 56 || b.y - b.r <= 0) {
                s.over = true;
                MiniSound.hit();
            }
        }
        FlappyDraw.render(ctx, s);
        raf = requestAnimationFrame(loop);
    }

    canvas.addEventListener('pointerdown', function (e) { e.preventDefault(); flap(); });
    document.addEventListener('keydown', function (e) {
        if (e.key === ' ' || e.key === 'ArrowUp') { e.preventDefault(); flap(); }
    });
    document.getElementById('btnRestart').addEventListener('click', reset);

    reset();
})();
