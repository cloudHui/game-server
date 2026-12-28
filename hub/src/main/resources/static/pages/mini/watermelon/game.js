/**
 * 合成大西瓜 · 物理堆叠合并
 * 物理引擎基于 Matter.js (MIT)，玩法参考 yhw032/fruits-maker 与 liyupi/daxigua。
 */
(function () {
    'use strict';

    var W = 400;
    var H = 580;
    var DANGER_Y = 92;
    var DROP_Y = 48;

    var FRUITS = [
        { name: '樱桃', r: 16, bg: '#ff4d6d', rim: '#c9184a', emoji: '🍒', score: 2 },
        { name: '草莓', r: 22, bg: '#ff6b6b', rim: '#d90429', emoji: '🍓', score: 4 },
        { name: '葡萄', r: 28, bg: '#9b5de5', rim: '#6a1b9a', emoji: '🍇', score: 8 },
        { name: '橘子', r: 34, bg: '#ff9f1c', rim: '#e76f00', emoji: '🍊', score: 14 },
        { name: '柠檬', r: 41, bg: '#ffd166', rim: '#d4a017', emoji: '🍋', score: 22 },
        { name: '猕猴桃', r: 48, bg: '#80ed99', rim: '#2d9348', emoji: '🥝', score: 32 },
        { name: '番茄', r: 56, bg: '#f94144', rim: '#b5171e', emoji: '🍅', score: 46 },
        { name: '桃子', r: 65, bg: '#ffadad', rim: '#e07a7a', emoji: '🍑', score: 64 },
        { name: '菠萝', r: 75, bg: '#f4c430', rim: '#b8860b', emoji: '🍍', score: 90 },
        { name: '椰子', r: 86, bg: '#d6ccc2', rim: '#7f5539', emoji: '🥥', score: 120 },
        { name: '大西瓜', r: 98, bg: '#2dc653', rim: '#157a2e', emoji: '🍉', score: 200 }
    ];

    var Engine = Matter.Engine;
    var World = Matter.World;
    var Bodies = Matter.Bodies;
    var Events = Matter.Events;
    var Composite = Matter.Composite;

    var canvas = document.getElementById('gameCanvas');
    var ctx = canvas.getContext('2d');
    var elScore = document.getElementById('score');
    var elBest = document.getElementById('best');
    var elNextIcon = document.getElementById('nextIcon');
    var elOverlay = document.getElementById('overOverlay');
    var elFinalScore = document.getElementById('finalScore');
    var elFinalBest = document.getElementById('finalBest');
    var elBtnSound = document.getElementById('btnSound');

    MiniKit.back();

    var chainBar = document.getElementById('chainBar');
    FRUITS.forEach(function (f) {
        var sp = document.createElement('span');
        sp.textContent = f.emoji;
        sp.title = f.name;
        chainBar.appendChild(sp);
    });

    function playPop(level) { MiniSound.pop(level); }

    var engine, world;
    var score = 0;
    var best = MiniKit.best('watermelon_best');
    var curIdx = 0;
    var nextIdx = 0;
    var aimX = W / 2;
    var canDrop = true;
    var gameOver = false;
    var gotMelon = false;
    var particles = [];
    var popups = [];
    var dangerStart = 0;
    var rafId = 0;
    var lastTs = 0;

    elBest.textContent = best;

    function randomSpawnIdx() {
        return Math.floor(Math.random() * 5);
    }

    function spawnParticles(x, y, color, count) {
        for (var i = 0; i < count; i++) {
            var angle = (Math.PI * 2 * i) / count + Math.random() * 0.4;
            var speed = 1.6 + Math.random() * 3.8;
            particles.push({
                x: x, y: y,
                vx: Math.cos(angle) * speed,
                vy: Math.sin(angle) * speed - 1,
                r: 3 + Math.random() * 4,
                color: color,
                life: 1
            });
        }
    }

    function createFruitBody(x, y, idx) {
        var f = FRUITS[idx];
        var body = Bodies.circle(x, y, f.r, {
            restitution: 0.22,
            friction: 0.35,
            frictionAir: 0.005,
            density: 0.0018
        });
        body.fruitIdx = idx;
        body.bornAt = Date.now();
        body.merged = false;
        return body;
    }

    function initGame() {
        if (rafId) cancelAnimationFrame(rafId);
        engine = Engine.create({ gravity: { x: 0, y: 1.15 } });
        world = engine.world;
        var wallOpts = { isStatic: true, friction: 0.5, restitution: 0.1 };
        World.add(world, [
            Bodies.rectangle(W / 2, H + 25, W + 60, 50, wallOpts),
            Bodies.rectangle(-25, H / 2, 50, H * 2, wallOpts),
            Bodies.rectangle(W + 25, H / 2, 50, H * 2, wallOpts)
        ]);

        score = 0;
        elScore.textContent = '0';
        curIdx = randomSpawnIdx();
        nextIdx = randomSpawnIdx();
        elNextIcon.textContent = FRUITS[nextIdx].emoji;
        aimX = W / 2;
        canDrop = true;
        gameOver = false;
        gotMelon = false;
        particles = [];
        popups = [];
        dangerStart = 0;
        elOverlay.hidden = true;

        Events.on(engine, 'collisionStart', function (ev) {
            if (gameOver) return;
            ev.pairs.forEach(function (pair) {
                var a = pair.bodyA;
                var b = pair.bodyB;
                if (a.fruitIdx === undefined || b.fruitIdx === undefined) return;
                if (a.merged || b.merged) return;
                if (a.fruitIdx !== b.fruitIdx || a.fruitIdx >= FRUITS.length - 1) return;

                a.merged = true;
                b.merged = true;
                var newIdx = a.fruitIdx + 1;
                var mx = (a.position.x + b.position.x) / 2;
                var my = (a.position.y + b.position.y) / 2;
                var nf = FRUITS[newIdx];
                mx = Math.max(nf.r + 2, Math.min(W - nf.r - 2, mx));
                my = Math.min(H - nf.r - 2, my);

                World.remove(world, a);
                World.remove(world, b);
                World.add(world, createFruitBody(mx, my, newIdx));

                score += nf.score;
                elScore.textContent = String(score);
                best = MiniKit.best('watermelon_best', score);
                elBest.textContent = String(best);
                spawnParticles(mx, my, nf.bg, 12 + newIdx);
                popups.push({ x: mx, y: my - 10, text: '+' + nf.score, life: 1 });
                playPop(newIdx);

                if (newIdx === FRUITS.length - 1 && !gotMelon) {
                    gotMelon = true;
                    if (window.MiniCelebrate) {
                        MiniCelebrate.play({ tone: 'milestone', title: '合成大西瓜啦！', note: '太厉害了，继续冲击更高分！' });
                    }
                }
            });
        });

        lastTs = performance.now();
        rafId = requestAnimationFrame(loop);
    }

    function dropCurrent() {
        if (!canDrop || gameOver) return;
        canDrop = false;
        var f = FRUITS[curIdx];
        var x = Math.max(f.r + 3, Math.min(W - f.r - 3, aimX));
        World.add(world, createFruitBody(x, DROP_Y, curIdx));
        playPop(0);
        setTimeout(function () {
            if (gameOver) return;
            curIdx = nextIdx;
            nextIdx = randomSpawnIdx();
            elNextIcon.textContent = FRUITS[nextIdx].emoji;
            canDrop = true;
        }, 420);
    }

    function checkDanger() {
        var now = Date.now();
        var bodies = Composite.allBodies(world);
        var high = false;
        for (var i = 0; i < bodies.length; i++) {
            var b = bodies[i];
            if (b.fruitIdx === undefined) continue;
            if (now - b.bornAt < 1100) continue;
            if (b.position.y - FRUITS[b.fruitIdx].r < DANGER_Y) {
                high = true;
                break;
            }
        }
        if (high) {
            if (!dangerStart) dangerStart = now;
            if (now - dangerStart > 2200) {
                gameOver = true;
                elFinalScore.textContent = String(score);
                elFinalBest.textContent = String(best);
                elOverlay.hidden = false;
            }
        } else {
            dangerStart = 0;
        }
    }

    function drawFruit(x, y, angle, idx, alpha) {
        var f = FRUITS[idx];
        ctx.save();
        ctx.globalAlpha = alpha === undefined ? 1 : alpha;
        ctx.translate(x, y);
        ctx.rotate(angle || 0);

        var grad = ctx.createRadialGradient(-f.r * 0.3, -f.r * 0.3, f.r * 0.12, 0, 0, f.r);
        grad.addColorStop(0, '#ffffff');
        grad.addColorStop(0.28, f.bg);
        grad.addColorStop(1, f.rim);
        ctx.beginPath();
        ctx.arc(0, 0, f.r, 0, Math.PI * 2);
        ctx.fillStyle = grad;
        ctx.fill();
        ctx.lineWidth = 2;
        ctx.strokeStyle = 'rgba(255,255,255,0.55)';
        ctx.stroke();

        ctx.font = Math.round(f.r * 1.15) + 'px "Segoe UI Emoji","Apple Color Emoji","Noto Color Emoji",sans-serif';
        ctx.textAlign = 'center';
        ctx.textBaseline = 'middle';
        ctx.fillText(f.emoji, 0, 2);
        ctx.restore();
    }

    function loop(ts) {
        var dt = Math.min(24, ts - lastTs || 16);
        lastTs = ts;
        if (!gameOver) {
            Engine.update(engine, dt);
            checkDanger();
        }

        ctx.clearRect(0, 0, W, H);

        // 顶部警戒红线
        ctx.save();
        ctx.setLineDash([7, 6]);
        ctx.strokeStyle = dangerStart ? 'rgba(220,38,38,0.85)' : 'rgba(220,38,38,0.28)';
        ctx.lineWidth = dangerStart ? 3 : 1.5;
        ctx.beginPath();
        ctx.moveTo(0, DANGER_Y);
        ctx.lineTo(W, DANGER_Y);
        ctx.stroke();
        ctx.restore();

        // 瞄准垂线与待落水果
        if (canDrop && !gameOver) {
            var f = FRUITS[curIdx];
            var cx = Math.max(f.r + 3, Math.min(W - f.r - 3, aimX));
            ctx.save();
            ctx.setLineDash([4, 6]);
            ctx.strokeStyle = 'rgba(180,110,40,0.38)';
            ctx.lineWidth = 1.5;
            ctx.beginPath();
            ctx.moveTo(cx, DROP_Y + f.r);
            ctx.lineTo(cx, H);
            ctx.stroke();
            ctx.restore();
            drawFruit(cx, DROP_Y, 0, curIdx, 0.95);
        }

        // 所有水果刚体
        var bodies = Composite.allBodies(world);
        for (var i = 0; i < bodies.length; i++) {
            var b = bodies[i];
            if (b.fruitIdx !== undefined) {
                drawFruit(b.position.x, b.position.y, b.angle, b.fruitIdx, 1);
            }
        }

        // 粒子
        for (var p = particles.length - 1; p >= 0; p--) {
            var pt = particles[p];
            pt.x += pt.vx;
            pt.y += pt.vy;
            pt.vy += 0.14;
            pt.life -= 0.032;
            if (pt.life <= 0) {
                particles.splice(p, 1);
            } else {
                ctx.save();
                ctx.globalAlpha = pt.life;
                ctx.fillStyle = pt.color;
                ctx.beginPath();
                ctx.arc(pt.x, pt.y, pt.r * pt.life, 0, Math.PI * 2);
                ctx.fill();
                ctx.restore();
            }
        }

        // 加分浮字
        for (var q = popups.length - 1; q >= 0; q--) {
            var pp = popups[q];
            pp.y -= 1.1;
            pp.life -= 0.025;
            if (pp.life <= 0) {
                popups.splice(q, 1);
            } else {
                ctx.save();
                ctx.globalAlpha = pp.life;
                ctx.font = 'bold 18px sans-serif';
                ctx.fillStyle = '#c84b31';
                ctx.textAlign = 'center';
                ctx.fillText(pp.text, pp.x, pp.y);
                ctx.restore();
            }
        }

        rafId = requestAnimationFrame(loop);
    }

    function updateAim(clientX) {
        var rect = canvas.getBoundingClientRect();
        aimX = ((clientX - rect.left) / rect.width) * W;
    }

    var dragging = false;
    canvas.addEventListener('pointerdown', function (e) {
        if (gameOver) return;
        dragging = true;
        updateAim(e.clientX);
        if (canvas.setPointerCapture) canvas.setPointerCapture(e.pointerId);
    });
    canvas.addEventListener('pointermove', function (e) {
        if (gameOver) return;
        if (dragging || e.pointerType === 'mouse') {
            updateAim(e.clientX);
        }
    });
    canvas.addEventListener('pointerup', function (e) {
        if (!dragging || gameOver) return;
        dragging = false;
        updateAim(e.clientX);
        dropCurrent();
    });

    elBtnSound.addEventListener('click', function () {
        elBtnSound.textContent = MiniSound.toggle() ? '🔊 音效' : '🔇 静音';
    });
    document.getElementById('btnRestart').addEventListener('click', initGame);
    document.getElementById('btnAgain').addEventListener('click', initGame);

    initGame();
})();
