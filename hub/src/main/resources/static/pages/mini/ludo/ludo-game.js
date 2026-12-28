/**
 * 中国飞行棋主逻辑（1~4 人同屏与 AI 自由搭配，参考 netmanfisher/chinese-ludo MIT）
 */
(function () {
    'use strict';

    MiniKit.back();

    var canvas = document.getElementById('canvas');
    var ctx = canvas.getContext('2d');
    var elSetup = document.getElementById('setupBox');
    var elTurn = document.getElementById('turnText');
    var elDice = document.getElementById('diceText');
    var elRoll = document.getElementById('btnRoll');
    var elLog = document.getElementById('logText');

    var s = {
        seats: ['human', 'ai', 'ai', 'ai'],
        active: [true, true, true, true],
        pieces: [],
        turn: 0,
        dice: 0,
        phase: 'idle', // idle | roll | pick | over
        movableIds: []
    };

    function startGame() {
        s.seats = [0, 1, 2, 3].map(function (i) { return document.getElementById('seat' + i).value; });
        s.active = s.seats.map(function (v) { return v !== 'off'; });
        if (s.active.filter(Boolean).length < 2) {
            elLog.textContent = '至少需要 2 方参与，请开启至少两个颜色！';
            return;
        }
        s.pieces = [];
        for (var c = 0; c < 4; c++) {
            for (var k = 0; k < 4; k++) {
                s.pieces.push({ id: c * 4 + k, color: c, slot: k, step: -1 });
            }
        }
        s.turn = s.active.indexOf(true);
        s.dice = 0;
        s.phase = 'roll';
        s.movableIds = [];
        elSetup.hidden = true;
        updateTurnUi();
    }

    function nextTurn() {
        for (var i = 1; i <= 4; i++) {
            var nxt = (s.turn + i) % 4;
            if (s.active[nxt]) { s.turn = nxt; break; }
        }
        s.phase = 'roll';
        s.movableIds = [];
        updateTurnUi();
    }

    function updateTurnUi() {
        var c = LudoMap.COLORS[s.turn];
        var isAi = s.seats[s.turn] === 'ai';
        elTurn.textContent = '当前回合：' + c.name + (isAi ? ' (电脑)' : ' (玩家)');
        elTurn.style.color = c.hex;
        elRoll.disabled = isAi || s.phase !== 'roll';
        LudoDraw.render(ctx, s);
        if (isAi && s.phase === 'roll') {
            setTimeout(rollDice, 520);
        }
    }

    function findMovable(color, dice) {
        return s.pieces.filter(function (p) {
            if (p.color !== color || p.step >= 56) return false;
            if (p.step < 0) return dice >= 5; // 5 或 6 起飞
            return true;
        }).map(function (p) { return p.id; });
    }

    function rollDice() {
        if (s.phase !== 'roll') return;
        s.dice = 1 + Math.floor(Math.random() * 6);
        elDice.textContent = '🎲 ' + s.dice;
        MiniSound.beep(480, 0.06);

        s.movableIds = findMovable(s.turn, s.dice);
        if (!s.movableIds.length) {
            elLog.textContent = LudoMap.COLORS[s.turn].name + ' 掷出 ' + s.dice + ' 点，暂无可移动飞机';
            LudoDraw.render(ctx, s);
            setTimeout(nextTurn, 750);
            return;
        }
        s.phase = 'pick';
        elRoll.disabled = true;
        LudoDraw.render(ctx, s);

        if (s.seats[s.turn] === 'ai' || s.movableIds.length === 1) {
            var chosen = pickBestForAi(s.movableIds);
            setTimeout(function () { movePiece(chosen); }, s.seats[s.turn] === 'ai' ? 520 : 280);
        } else {
            elLog.textContent = '掷出 ' + s.dice + ' 点！请点击金色高亮的己方飞机移动';
        }
    }

    function pickBestForAi(ids) {
        var bestId = ids[0], bestScore = -999;
        ids.forEach(function (id) {
            var p = s.pieces[id];
            var sc = p.step < 0 ? 45 : (p.step + s.dice === 56 ? 100 : p.step);
            if (sc > bestScore) { bestScore = sc; bestId = id; }
        });
        return bestId;
    }

    function movePiece(id) {
        if (s.phase !== 'pick' || s.movableIds.indexOf(id) < 0) return;
        var p = s.pieces[id];
        var c = LudoMap.COLORS[p.color];
        var note = c.name;

        if (p.step < 0) {
            p.step = 0;
            note += ' 飞机顺利起飞！';
        } else {
            p.step += s.dice;
            if (p.step > 56) {
                var over = p.step - 56;
                p.step = 56 - over;
                note += ' 超过终点弹回 ' + over + ' 步';
            } else if (p.step === 56) {
                note += ' 一架飞机抵达终点 🏆！';
            } else {
                note += ' 前进 ' + s.dice + ' 步';
            }
            // 主环内触发飞航或同色跳跃
            if (p.step > 0 && p.step < 50) {
                var ringIdx = (c.start + p.step) % 52;
                if (ringIdx === c.shortcut) {
                    p.step += 12;
                    note += ' · 触发超级飞航 ✈️！';
                } else if (LudoMap.RING[ringIdx].color === p.color && p.step <= 45) {
                    p.step += 4;
                    note += ' · 同色顺风跳跃！';
                }
            }
        }

        // 撞落主环同格敌机
        if (p.step >= 0 && p.step < 50) {
            var myRing = (c.start + p.step) % 52;
            s.pieces.forEach(function (other) {
                if (other.color !== p.color && other.step >= 0 && other.step < 50) {
                    var oRing = (LudoMap.COLORS[other.color].start + other.step) % 52;
                    if (oRing === myRing) {
                        other.step = -1;
                        note += ' · 💥 撞落 ' + LudoMap.COLORS[other.color].name + '！';
                        MiniSound.hit();
                    }
                }
            });
        }
        MiniSound.pop();
        elLog.textContent = note;

        // 校验胜利（4 架飞机全部抵达终点）
        var doneCnt = s.pieces.filter(function (x) { return x.color === p.color && x.step >= 56; }).length;
        if (doneCnt >= 4) {
            s.phase = 'over';
            s.movableIds = [];
            elTurn.textContent = '🏆 ' + c.name + ' 获得胜利！';
            LudoDraw.render(ctx, s);
            MiniSound.win();
            if (window.MiniCelebrate) MiniCelebrate.play({ tone: 'milestone', title: c.name + '夺冠！', note: '四架飞机全部凯旋！' });
            return;
        }

        // 掷出 6 点再掷一次
        if (s.dice === 6) {
            s.phase = 'roll';
            s.movableIds = [];
            elLog.textContent += '（掷出 6 点，奖励再掷一次！）';
            updateTurnUi();
        } else {
            nextTurn();
        }
    }

    canvas.addEventListener('click', function (e) {
        if (s.phase !== 'pick' || s.seats[s.turn] === 'ai') return;
        var rect = canvas.getBoundingClientRect();
        var mx = ((e.clientX - rect.left) / rect.width) * 520;
        var my = ((e.clientY - rect.top) / rect.height) * 520;
        for (var i = 0; i < s.movableIds.length; i++) {
            var pid = s.movableIds[i];
            var pos = LudoMap.piecePos(s.pieces[pid]);
            if (Math.hypot(mx - pos.x, my - pos.y) <= 22) {
                movePiece(pid);
                return;
            }
        }
    });

    elRoll.addEventListener('click', rollDice);
    document.getElementById('btnStart').addEventListener('click', startGame);
    document.getElementById('btnSetup').addEventListener('click', function () {
        s.phase = 'idle';
        elSetup.hidden = false;
    });

    LudoDraw.render(ctx, s);
})();
