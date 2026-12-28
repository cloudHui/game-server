/**
 * 经典塔防主逻辑（参考 chriscourses/tower-defense）
 */
(function () {
    'use strict';

    MiniKit.back();

    var C = TdConfig.CELL;
    var canvas = document.getElementById('canvas');
    var ctx = canvas.getContext('2d');
    var elGold = document.getElementById('gold');
    var elWave = document.getElementById('wave');
    var elHp = document.getElementById('hp');
    var elTip = document.getElementById('tipText');
    var elMap = document.getElementById('mapSelect');

    var kind = 'gun';
    var s = {};
    var raf = 0;

    function buildRoadSet(path) {
        var set = {};
        for (var i = 0; i < path.length - 1; i++) {
            var a = path[i], b = path[i + 1];
            var dc = Math.sign(b[0] - a[0]), dr = Math.sign(b[1] - a[1]);
            var cc = a[0], rr = a[1];
            while (true) {
                set[cc + ',' + rr] = true;
                if (cc === b[0] && rr === b[1]) break;
                cc += dc; rr += dr;
            }
        }
        return set;
    }

    function reset() {
        var path = TdConfig.MAPS[parseInt(elMap.value, 10) || 0];
        s = {
            path: path,
            roadSet: buildRoadSet(path),
            towers: [],
            enemies: [],
            shots: [],
            spawnQueue: [],
            spawnTick: 0,
            gold: 130,
            wave: 0,
            hp: 20,
            selTower: null,
            over: false
        };
        syncHud();
        elTip.textContent = '点击绿色空地建塔；点击已有塔可花费金币升级！';
    }

    function syncHud() {
        elGold.textContent = String(s.gold);
        elWave.textContent = String(s.wave);
        elHp.textContent = String(s.hp);
    }

    function startWave() {
        if (s.over || s.spawnQueue.length > 0) return;
        s.wave++;
        var count = 6 + s.wave * 2;
        var baseHp = 35 + s.wave * 24;
        for (var i = 0; i < count; i++) {
            var isBoss = (s.wave % 3 === 0) && (i === count - 1);
            s.spawnQueue.push({
                hp: isBoss ? baseHp * 3.2 : baseHp,
                speed: isBoss ? 0.95 : Math.min(2.3, 1.15 + s.wave * 0.06),
                reward: isBoss ? 45 : 14,
                boss: isBoss
            });
        }
        syncHud();
        MiniSound.beep(520, 0.08);
    }

    function clickBoard(e) {
        if (s.over) return;
        var rect = canvas.getBoundingClientRect();
        var c = Math.floor((((e.clientX - rect.left) / rect.width) * canvas.width) / C);
        var r = Math.floor((((e.clientY - rect.top) / rect.height) * canvas.height) / C);
        if (c < 0 || c >= TdConfig.COLS || r < 0 || r >= TdConfig.ROWS) return;

        var existing = s.towers.find(function (t) { return t.c === c && t.r === r; });
        if (existing) {
            var upCost = existing.lv * 45;
            s.selTower = existing;
            if (existing.lv >= 4) {
                elTip.textContent = existing.name + ' 已达满级 (L4)！';
                return;
            }
            if (s.gold < upCost) {
                elTip.textContent = '升级 ' + existing.name + ' 需要 ' + upCost + ' 金币（当前不足）';
                return;
            }
            s.gold -= upCost;
            existing.lv++;
            existing.dmg = Math.round(existing.dmg * 1.45);
            existing.range += 14;
            syncHud();
            MiniSound.pop();
            elTip.textContent = '⬆️ ' + existing.name + ' 升级至 L' + existing.lv + '（伤害 ' + existing.dmg + '）！';
            return;
        }

        if (s.roadSet[c + ',' + r]) {
            elTip.textContent = '不能在道路上建塔，请点绿色草地！';
            return;
        }
        var cfg = TdConfig.TOWERS[kind];
        if (s.gold < cfg.cost) {
            elTip.textContent = '金币不足！建造 ' + cfg.name + ' 需要 ' + cfg.cost + ' 金币';
            return;
        }
        s.gold -= cfg.cost;
        var tower = Object.assign({ c: c, r: r, lv: 1, cd: 0 }, cfg);
        s.towers.push(tower);
        s.selTower = tower;
        syncHud();
        MiniSound.beep(640, 0.06);
        elTip.textContent = '已建造 ' + cfg.name + '，点击该塔可继续升级';
    }

    function loop() {
        if (!s.over) {
            // 刷怪
            if (s.spawnQueue.length > 0) {
                s.spawnTick--;
                if (s.spawnTick <= 0) {
                    var info = s.spawnQueue.shift();
                    var p0 = s.path[0];
                    s.enemies.push({
                        x: p0[0] * C + C / 2, y: p0[1] * C + C / 2,
                        wp: 1, hp: info.hp, maxHp: info.hp,
                        speed: info.speed, reward: info.reward, boss: info.boss, slow: 0
                    });
                    s.spawnTick = 32;
                }
            }

            // 怪物寻路
            for (var i = s.enemies.length - 1; i >= 0; i--) {
                var e = s.enemies[i];
                if (e.slow > 0) e.slow--;
                var tgt = s.path[e.wp];
                var tx = tgt[0] * C + C / 2, ty = tgt[1] * C + C / 2;
                var dx = tx - e.x, dy = ty - e.y, d = Math.hypot(dx, dy);
                var sp = e.slow > 0 ? e.speed * 0.45 : e.speed;
                if (d <= sp) {
                    e.x = tx; e.y = ty; e.wp++;
                    if (e.wp >= s.path.length) {
                        s.enemies.splice(i, 1);
                        s.hp -= e.boss ? 5 : 1;
                        MiniSound.hit();
                        if (s.hp <= 0) { s.hp = 0; s.over = true; }
                        syncHud();
                    }
                } else {
                    e.x += (dx / d) * sp;
                    e.y += (dy / d) * sp;
                }
            }

            // 防御塔开火
            s.towers.forEach(function (t) {
                if (t.cd > 0) { t.cd--; return; }
                var tx = t.c * C + C / 2, ty = t.r * C + C / 2;
                var best = null;
                s.enemies.forEach(function (e) {
                    if (Math.hypot(e.x - tx, e.y - ty) <= t.range && (!best || e.wp > best.wp)) best = e;
                });
                if (best) {
                    t.cd = t.rate;
                    s.shots.push({
                        x: tx, y: ty, target: best,
                        dmg: t.dmg, speed: t.speed, color: t.color, splash: t.splash, slow: t.slow
                    });
                }
            });

            // 子弹飞行与命中
            for (var k = s.shots.length - 1; k >= 0; k--) {
                var sh = s.shots[k];
                if (s.enemies.indexOf(sh.target) < 0) { s.shots.splice(k, 1); continue; }
                var sx = sh.target.x - sh.x, sy = sh.target.y - sh.y, sd = Math.hypot(sx, sy);
                if (sd <= sh.speed + 6) {
                    if (sh.splash > 0) {
                        s.enemies.forEach(function (e) {
                            if (Math.hypot(e.x - sh.target.x, e.y - sh.target.y) <= sh.splash) e.hp -= sh.dmg;
                        });
                    } else {
                        sh.target.hp -= sh.dmg;
                    }
                    if (sh.slow > 0) sh.target.slow = sh.slow;
                    s.shots.splice(k, 1);
                } else {
                    sh.x += (sx / sd) * sh.speed;
                    sh.y += (sy / sd) * sh.speed;
                }
            }

            // 清理阵亡敌人并给金币
            for (var m = s.enemies.length - 1; m >= 0; m--) {
                if (s.enemies[m].hp <= 0) {
                    s.gold += s.enemies[m].reward;
                    s.enemies.splice(m, 1);
                    syncHud();
                }
            }
        }
        TdDraw.render(ctx, s);
        raf = requestAnimationFrame(loop);
    }

    document.querySelectorAll('#shop .tower-btn').forEach(function (btn) {
        btn.addEventListener('click', function () {
            document.querySelectorAll('#shop .tower-btn').forEach(function (b) { b.classList.remove('active'); });
            btn.classList.add('active');
            kind = btn.getAttribute('data-kind');
        });
    });
    canvas.addEventListener('click', clickBoard);
    document.getElementById('btnWave').addEventListener('click', startWave);
    document.getElementById('btnRestart').addEventListener('click', reset);
    elMap.addEventListener('change', reset);

    reset();
    raf = requestAnimationFrame(loop);
})();
