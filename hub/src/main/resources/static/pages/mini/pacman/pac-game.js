/**
 * 经典吃豆人主逻辑（参考 daleharvey/pacman）
 */
(function () {
    'use strict';

    MiniKit.back();

    var CELL = 24;
    var canvas = document.getElementById('canvas');
    var ctx = canvas.getContext('2d');
    var elScore = document.getElementById('score');
    var elBest = document.getElementById('best');
    var elLv = document.getElementById('lv');
    var elLives = document.getElementById('lives');
    var elTip = document.getElementById('statusTip');

    var best = MiniKit.best('pacman_best');
    elBest.textContent = String(best);

    var s = {};
    var raf = 0;

    function spawnActors() {
        s.pac = { x: 9, y: 15, dx: 1, dy: 0, nx: 1, ny: 0 };
        s.ghosts = [
            { x: 9, y: 8,  dx: 1,  dy: 0, color: '#ef4444' },
            { x: 8, y: 9,  dx: 0,  dy: -1, color: '#ec4899' },
            { x: 9, y: 9,  dx: 0,  dy: -1, color: '#06b6d4' },
            { x: 10, y: 9, dx: -1, dy: 0, color: '#f97316' }
        ];
        s.fright = 0;
    }

    function startLevel(lv, keepScore) {
        var map = PacMap.build();
        s = {
            rows: map.rows, cols: map.cols, cell: CELL,
            grid: map.grid, dotsLeft: map.dots,
            score: keepScore ? s.score : 0,
            lv: lv || 1,
            lives: keepScore ? s.lives : 3,
            tick: 0, fright: 0, over: false
        };
        spawnActors();
        syncHud();
        elTip.textContent = '第 ' + s.lv + ' 关 · 吃光所有豆子过关！';
    }

    function syncHud() {
        elScore.textContent = String(s.score);
        elLv.textContent = String(s.lv);
        elLives.textContent = '❤️'.repeat(Math.max(0, s.lives));
        best = MiniKit.best('pacman_best', s.score);
        elBest.textContent = String(best);
    }

    function isWall(x, y) {
        var cx = ((x % s.cols) + s.cols) % s.cols;
        if (y < 0 || y >= s.rows) return true;
        return s.grid[y][cx] === 1;
    }

    function stepPac() {
        var p = s.pac;
        if (!isWall(p.x + p.nx, p.y + p.ny)) {
            p.dx = p.nx;
            p.dy = p.ny;
        }
        if (!isWall(p.x + p.dx, p.y + p.dy)) {
            p.x = ((p.x + p.dx) % s.cols + s.cols) % s.cols;
            p.y += p.dy;
        }
        var cellVal = s.grid[p.y][p.x];
        if (cellVal === 2) {
            s.grid[p.y][p.x] = 0;
            s.dotsLeft--;
            s.score += 10;
            MiniSound.beep(520, 0.03);
        } else if (cellVal === 3) {
            s.grid[p.y][p.x] = 0;
            s.dotsLeft--;
            s.score += 50;
            s.fright = 320;
            MiniSound.slide(400, 820, 0.14);
        }
        if (s.dotsLeft <= 0) {
            MiniSound.win();
            if (window.MiniCelebrate) MiniCelebrate.play({ tone: 'success', title: '第 ' + s.lv + ' 关通关！', note: '进入下一关' });
            startLevel(s.lv + 1, true);
        }
    }

    function stepGhosts() {
        var dirs = [[1,0],[-1,0],[0,1],[0,-1]];
        s.ghosts.forEach(function (gh) {
            var opts = dirs.filter(function (d) {
                if (d[0] === -gh.dx && d[1] === -gh.dy) return false;
                return !isWall(gh.x + d[0], gh.y + d[1]);
            });
            if (!opts.length) opts = dirs.filter(function (d) { return !isWall(gh.x + d[0], gh.y + d[1]); });
            if (!opts.length) return;

            // 追逐或逃跑选择
            var pick = opts[Math.floor(Math.random() * opts.length)];
            if (Math.random() < 0.65) {
                opts.sort(function (a, b) {
                    var da = Math.hypot(gh.x + a[0] - s.pac.x, gh.y + a[1] - s.pac.y);
                    var db = Math.hypot(gh.x + b[0] - s.pac.x, gh.y + b[1] - s.pac.y);
                    return s.fright > 0 ? db - da : da - db;
                });
                pick = opts[0];
            }
            gh.dx = pick[0];
            gh.dy = pick[1];
            gh.x = ((gh.x + gh.dx) % s.cols + s.cols) % s.cols;
            gh.y += gh.dy;
        });
    }

    function checkHits() {
        s.ghosts.forEach(function (gh) {
            if (gh.x === s.pac.x && gh.y === s.pac.y) {
                if (s.fright > 0) {
                    s.score += 200;
                    gh.x = 9; gh.y = 9;
                    MiniSound.pop();
                } else {
                    s.lives--;
                    MiniSound.hit();
                    if (s.lives <= 0) {
                        s.over = true;
                        elTip.textContent = '游戏结束！最终得分 ' + s.score + ' · 点右上角重开';
                    } else {
                        spawnActors();
                    }
                }
            }
        });
        syncHud();
    }

    function loop() {
        s.tick++;
        if (!s.over) {
            if (s.fright > 0) s.fright--;
            var pacStep = Math.max(6, 10 - Math.floor(s.lv / 2));
            var ghostStep = s.fright > 0 ? pacStep + 5 : Math.max(7, 12 - Math.floor(s.lv / 2));
            if (s.tick % pacStep === 0) { stepPac(); checkHits(); }
            if (s.tick % ghostStep === 0) { stepGhosts(); checkHits(); }
        }
        PacDraw.render(ctx, s);
        raf = requestAnimationFrame(loop);
    }

    function setDir(dx, dy) {
        if (!s.pac) return;
        s.pac.nx = dx;
        s.pac.ny = dy;
    }

    document.addEventListener('keydown', function (e) {
        if (e.key === 'ArrowUp' || e.key === 'w') { e.preventDefault(); setDir(0, -1); }
        else if (e.key === 'ArrowDown' || e.key === 's') { e.preventDefault(); setDir(0, 1); }
        else if (e.key === 'ArrowLeft' || e.key === 'a') { e.preventDefault(); setDir(-1, 0); }
        else if (e.key === 'ArrowRight' || e.key === 'd') { e.preventDefault(); setDir(1, 0); }
    });
    document.querySelectorAll('.pbtn').forEach(function (b) {
        b.addEventListener('pointerdown', function (e) {
            e.preventDefault();
            var d = b.getAttribute('data-dir').split(',').map(Number);
            setDir(d[0], d[1]);
        });
    });

    var sx = 0, sy = 0;
    canvas.addEventListener('pointerdown', function (e) { sx = e.clientX; sy = e.clientY; });
    canvas.addEventListener('pointerup', function (e) {
        var dx = e.clientX - sx, dy = e.clientY - sy;
        if (Math.hypot(dx, dy) < 20) return;
        if (Math.abs(dx) > Math.abs(dy)) setDir(dx > 0 ? 1 : -1, 0);
        else setDir(0, dy > 0 ? 1 : -1);
    });

    document.getElementById('btnRestart').addEventListener('click', function () { startLevel(1, false); });

    startLevel(1, false);
    raf = requestAnimationFrame(loop);
})();
