/**
 * 鱼了个鱼 · 层级三消
 * 核心 24x24 网格遮挡算法与难度配置移植自 liyupi/yulegeyu (MIT License)。
 */
(function () {
    'use strict';

    var BOX_W = 24;
    var BOX_H = 24;
    var UNIT = 14; // 每格 14px，3x3 卡片 = 42x42px，盘面 = 336x336px

    var THEMES = window.YULE_DATA.themes;
    var CONFIGS = window.YULE_DATA.configs;

    var elBoard = document.getElementById('levelBoard');
    var elRandomRow = document.getElementById('randomRow');
    var elHoldRow = document.getElementById('holdRow');
    var elHoldCards = document.getElementById('holdCards');
    var elSlotArea = document.getElementById('slotArea');
    var elProgress = document.getElementById('progressText');
    var elStatusTag = document.getElementById('statusTag');
    var elDiff = document.getElementById('diffSelect');
    var elTheme = document.getElementById('themeSelect');
    var elEndModal = document.getElementById('endModal');
    var elEndTitle = document.getElementById('endTitle');
    var elEndDesc = document.getElementById('endDesc');

    MiniKit.back();

    var state = {};

    function initGame() {
        var cfg = CONFIGS[elDiff.value] || CONFIGS.middle;
        var theme = THEMES[elTheme.value] || THEMES.animals;

        var boardGrid = [];
        for (var x = 0; x < BOX_W; x++) {
            boardGrid[x] = [];
            for (var y = 0; y < BOX_H; y++) boardGrid[x][y] = [];
        }

        var unitNum = cfg.composeNum * cfg.typeNum;
        var totalRandom = cfg.randomBlocks.reduce(function (a, b) { return a + b; }, 0);
        var minTotal = cfg.levelNum * cfg.levelBlockNum + totalRandom;
        var total = minTotal % unitNum === 0 ? minTotal : (Math.floor(minTotal / unitNum) + 1) * unitNum;

        var pool = [];
        for (var i = 0; i < total; i++) {
            pool.push(i % cfg.typeNum);
        }
        pool = MiniKit.shuffle(pool);

        var allBlocks = pool.map(function (typeIdx, id) {
            return {
                id: id,
                typeIdx: typeIdx,
                status: 0, // 0=未消 1=在槽 2=已消 3=暂存
                zone: 'board', // board | random | hold
                pileIdx: -1,
                x: 0,
                y: 0,
                level: 0,
                higher: [],
                lower: []
            };
        });

        var pos = 0;
        var randomPiles = cfg.randomBlocks.map(function (count, pIdx) {
            var pile = [];
            for (var k = 0; k < count; k++) {
                var blk = allBlocks[pos++];
                blk.zone = 'random';
                blk.pileIdx = pIdx;
                pile.push(blk);
            }
            return pile;
        });

        var left = total - totalRandom;
        var levelBlocks = [];
        var minX = 0, maxX = 21, minY = 0, maxY = 21;

        for (var lv = 0; lv < cfg.levelNum && left > 0; lv++) {
            var cnt = lv === cfg.levelNum - 1 ? left : Math.min(cfg.levelBlockNum, left);
            if (cfg.borderStep > 0 && lv > 0) {
                var dir = lv % 4;
                if (dir === 0) minX = Math.min(minX + cfg.borderStep, 8);
                else if (dir === 1) maxY = Math.max(maxY - cfg.borderStep, 12);
                else if (dir === 2) minY = Math.min(minY + cfg.borderStep, 8);
                else maxX = Math.max(maxX - cfg.borderStep, 12);
            }
            var batch = allBlocks.slice(pos, pos + cnt);
            pos += cnt;
            left -= cnt;

            var used = {};
            batch.forEach(function (blk) {
                var rx, ry, key, tries = 0;
                do {
                    rx = minX + Math.floor(Math.random() * Math.max(1, maxX - minX + 1));
                    ry = minY + Math.floor(Math.random() * Math.max(1, maxY - minY + 1));
                    key = rx + ',' + ry;
                    tries++;
                } while (used[key] && tries < 60);
                used[key] = true;
                blk.x = rx;
                blk.y = ry;
                boardGrid[rx][ry].push(blk);

                // 计算与 3x3 邻域已有下层块的遮挡关系
                var maxBelow = 0;
                var sx = Math.max(0, rx - 2), ex = Math.min(BOX_W - 1, rx + 2);
                var sy = Math.max(0, ry - 2), ey = Math.min(BOX_H - 1, ry + 2);
                for (var gx = sx; gx <= ex; gx++) {
                    for (var gy = sy; gy <= ey; gy++) {
                        var arr = boardGrid[gx][gy];
                        if (!arr.length) continue;
                        var top = arr[arr.length - 1];
                        if (top.id === blk.id) continue;
                        maxBelow = Math.max(maxBelow, top.level);
                        blk.higher.push(top);
                        top.lower.push(blk);
                    }
                }
                blk.level = maxBelow + 1;
                levelBlocks.push(blk);
            });
        }

        state = {
            cfg: cfg,
            theme: theme,
            total: total,
            cleared: 0,
            levelBlocks: levelBlocks,
            randomPiles: randomPiles,
            holdBlocks: [],
            slots: [],
            history: [],
            holyActive: false,
            peekActive: false,
            finished: false,
            skills: { undo: 2, remove: 1, shuffle: 2, holy: 1, peek: 1 }
        };
        elEndModal.hidden = true;
        elStatusTag.textContent = '三张相同即可消除';
        render();
    }

    function isClickable(blk) {
        if (blk.status !== 0 && blk.status !== 3) return false;
        if (blk.zone === 'hold') return true;
        if (blk.zone === 'random') {
            var pile = state.randomPiles[blk.pileIdx];
            return pile.length > 0 && pile[pile.length - 1].id === blk.id;
        }
        return state.holyActive || blk.lower.length === 0;
    }

    function pickBlock(blk) {
        if (state.finished || !isClickable(blk)) return;
        if (state.slots.length >= state.cfg.slotNum) return;

        var usedHoly = false;
        if (blk.zone === 'board' && blk.lower.length > 0 && state.holyActive) {
            usedHoly = true;
            state.holyActive = false;
            elStatusTag.textContent = '圣光已发动！';
        }

        // 记录撤回快照
        var prevZone = blk.zone;
        var prevPile = blk.pileIdx;
        var removedFromHigher = [];

        if (blk.zone === 'board') {
            blk.higher.forEach(function (below) {
                var idx = below.lower.indexOf(blk);
                if (idx >= 0) {
                    below.lower.splice(idx, 1);
                    removedFromHigher.push(below);
                }
            });
        } else if (blk.zone === 'random') {
            state.randomPiles[blk.pileIdx].pop();
        } else if (blk.zone === 'hold') {
            var hi = state.holdBlocks.indexOf(blk);
            if (hi >= 0) state.holdBlocks.splice(hi, 1);
        }

        blk.status = 1;
        // 相同类型靠拢插入槽位
        var insertAt = state.slots.length;
        for (var i = state.slots.length - 1; i >= 0; i--) {
            if (state.slots[i].typeIdx === blk.typeIdx) {
                insertAt = i + 1;
                break;
            }
        }
        state.slots.splice(insertAt, 0, blk);
        MiniSound.beep(520, 0.08, 'sine', 0.12);

        // 检查三消
        var same = state.slots.filter(function (s) { return s.typeIdx === blk.typeIdx; });
        if (same.length >= state.cfg.composeNum) {
            var toClear = same.slice(0, state.cfg.composeNum);
            toClear.forEach(function (c) {
                c.status = 2;
                var si = state.slots.indexOf(c);
                if (si >= 0) state.slots.splice(si, 1);
            });
            state.cleared += toClear.length;
            state.history = []; // 已消除后清空撤回历史避免状态错乱
            MiniSound.beep(780, 0.14, 'sine', 0.12);
        } else {
            state.history.push({ blk: blk, prevZone: prevZone, prevPile: prevPile, removedFromHigher: removedFromHigher, usedHoly: usedHoly });
        }

        if (state.cleared >= state.total) {
            state.finished = true;
            elEndTitle.textContent = '🎉 通关成功！';
            elEndDesc.textContent = '恭喜清空全部 ' + state.total + ' 张卡片！';
            elEndModal.hidden = false;
            if (window.MiniCelebrate) {
                MiniCelebrate.play({ tone: 'milestone', title: '鱼了个鱼通关！', note: '头脑超清晰！' });
            }
        } else if (state.slots.length >= state.cfg.slotNum) {
            state.finished = true;
            elEndTitle.textContent = '槽位满啦';
            elEndDesc.textContent = '已消除 ' + state.cleared + ' / ' + state.total + ' 张，换个思路再战！';
            elEndModal.hidden = false;
        }
        render();
    }

    function createCardEl(blk, extraCls) {
        var el = document.createElement('button');
        el.type = 'button';
        el.className = 'tile-card ' + state.theme.cls + (extraCls ? ' ' + extraCls : '');
        el.textContent = state.theme.items[blk.typeIdx % state.theme.items.length];
        return el;
    }

    function render() {
        elProgress.textContent = state.cleared + ' / ' + state.total;

        // 1. 棋盘层级块
        elBoard.innerHTML = '';
        state.levelBlocks.forEach(function (blk) {
            if (blk.status !== 0) return;
            var blocked = blk.lower.length > 0;
            var card = createCardEl(blk, blocked ? (state.holyActive ? 'holy-active' : 'disabled') : '');
            card.style.left = (blk.x * UNIT) + 'px';
            card.style.top = (blk.y * UNIT) + 'px';
            card.style.zIndex = String(10 + blk.level);
            card.addEventListener('click', function () { pickBlock(blk); });
            elBoard.appendChild(card);
        });

        // 2. 盲盒随机区
        elRandomRow.innerHTML = '';
        state.randomPiles.forEach(function (pile) {
            var wrap = document.createElement('div');
            wrap.className = 'random-pile';
            if (!pile.length) {
                wrap.textContent = '盲盒已空';
                wrap.style.fontSize = '12px';
                wrap.style.color = '#3b6e52';
            } else {
                var visible = pile.slice(-4);
                visible.forEach(function (blk, idx) {
                    var isTop = idx === visible.length - 1;
                    var card;
                    if (isTop || state.peekActive) {
                        card = createCardEl(blk, 'random-card' + (isTop ? '' : ' disabled'));
                    } else {
                        card = document.createElement('button');
                        card.type = 'button';
                        card.className = 'tile-card random-card back disabled';
                        card.textContent = '?';
                    }
                    if (isTop) card.addEventListener('click', function () { pickBlock(blk); });
                    wrap.appendChild(card);
                });
            }
            elRandomRow.appendChild(wrap);
        });

        // 3. 暂存区（移出 3 格道具）
        elHoldRow.hidden = state.holdBlocks.length === 0;
        elHoldCards.innerHTML = '';
        state.holdBlocks.forEach(function (blk) {
            var card = createCardEl(blk, '');
            card.addEventListener('click', function () { pickBlock(blk); });
            elHoldCards.appendChild(card);
        });

        // 4. 底部 7 格槽位
        elSlotArea.innerHTML = '';
        for (var s = 0; s < state.cfg.slotNum; s++) {
            var cell = document.createElement('div');
            cell.className = 'slot-cell';
            if (state.slots[s]) {
                cell.appendChild(createCardEl(state.slots[s], ''));
            }
            elSlotArea.appendChild(cell);
        }

        // 5. 道具按钮计数
        document.getElementById('cntUndo').textContent = state.skills.undo;
        document.getElementById('cntRemove').textContent = state.skills.remove;
        document.getElementById('cntShuffle').textContent = state.skills.shuffle;
        document.getElementById('cntHoly').textContent = state.skills.holy;
        document.getElementById('cntPeek').textContent = state.skills.peek;

        document.getElementById('btnUndo').disabled = state.finished || state.skills.undo <= 0 || state.history.length === 0;
        document.getElementById('btnRemove').disabled = state.finished || state.skills.remove <= 0 || state.slots.length === 0;
        document.getElementById('btnShuffle').disabled = state.finished || state.skills.shuffle <= 0;
        document.getElementById('btnHoly').disabled = state.finished || state.skills.holy <= 0 || state.holyActive;
        document.getElementById('btnPeek').disabled = state.finished || state.skills.peek <= 0 || state.peekActive;
    }

    document.getElementById('btnUndo').addEventListener('click', function () {
        if (state.skills.undo <= 0 || !state.history.length || state.finished) return;
        var last = state.history.pop();
        var idx = state.slots.indexOf(last.blk);
        if (idx < 0) return;
        state.slots.splice(idx, 1);
        last.blk.status = last.prevZone === 'hold' ? 3 : 0;
        last.blk.zone = last.prevZone;
        if (last.prevZone === 'board') {
            last.removedFromHigher.forEach(function (below) { below.lower.push(last.blk); });
        } else if (last.prevZone === 'random') {
            state.randomPiles[last.prevPile].push(last.blk);
        } else if (last.prevZone === 'hold') {
            state.holdBlocks.push(last.blk);
        }
        state.skills.undo--;
        render();
    });

    document.getElementById('btnRemove').addEventListener('click', function () {
        if (state.skills.remove <= 0 || !state.slots.length || state.finished) return;
        var moved = state.slots.splice(0, Math.min(3, state.slots.length));
        moved.forEach(function (b) {
            b.status = 3;
            b.zone = 'hold';
            state.holdBlocks.push(b);
        });
        state.history = [];
        state.skills.remove--;
        render();
    });

    document.getElementById('btnShuffle').addEventListener('click', function () {
        if (state.skills.shuffle <= 0 || state.finished) return;
        var active = state.levelBlocks.filter(function (b) { return b.status === 0; });
        var types = MiniKit.shuffle(active.map(function (b) { return b.typeIdx; }));
        active.forEach(function (b, idx) { b.typeIdx = types[idx]; });
        state.skills.shuffle--;
        MiniSound.beep(640, 0.12, 'sine', 0.12);
        render();
    });

    document.getElementById('btnHoly').addEventListener('click', function () {
        if (state.skills.holy <= 0 || state.holyActive || state.finished) return;
        state.skills.holy--;
        state.holyActive = true;
        elStatusTag.textContent = '✨ 圣光开启：可点击任意一层卡片 1 次';
        render();
    });

    document.getElementById('btnPeek').addEventListener('click', function () {
        if (state.skills.peek <= 0 || state.peekActive || state.finished) return;
        state.skills.peek--;
        state.peekActive = true;
        elStatusTag.textContent = '👁️ 透视开启：已揭开盲盒牌面';
        render();
    });

    elDiff.addEventListener('change', initGame);
    elTheme.addEventListener('change', function () {
        state.theme = THEMES[elTheme.value] || THEMES.animals;
        render();
    });
    document.getElementById('btnRestart').addEventListener('click', initGame);
    document.getElementById('btnPlayAgain').addEventListener('click', initGame);

    initGame();
})();
