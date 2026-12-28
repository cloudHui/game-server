/**
 * 三国华容道 · Klotski
 * 经典 18 古局数据与 BFS 最优求解器源自 jeantimex/klotski (MIT License)。
 */
(function () {
    'use strict';

    var ROWS = 5;
    var COLS = 4;
    var CELL = 76;
    var GAP = 4;
    var V_NAMES = ['张飞', '赵云', '马超', '黄忠', '魏延', '典韦'];

    var LEVELS = window.KLOTSKI_LEVELS || [];
    var elBoard = document.getElementById('board');
    var elSelect = document.getElementById('levelSelect');
    var elLvName = document.getElementById('lvName');
    var elSteps = document.getElementById('steps');
    var elBest = document.getElementById('best');
    var elStatus = document.getElementById('status');

    MiniKit.back();

    var curIdx = 0;
    var blocks = [];
    var history = [];
    var steps = 0;
    var won = false;
    var hintIdx = -1;
    var bestMap = {};
    try { bestMap = JSON.parse(MiniKit.get('klotski_best') || '{}'); } catch (e) {}

    function rebuildSelect() {
        elSelect.innerHTML = '';
        LEVELS.forEach(function (lv, idx) {
            var opt = document.createElement('option');
            opt.value = String(idx);
            opt.textContent = (idx + 1) + '. ' + lv.name + (bestMap[lv.name] ? ' (' + bestMap[lv.name] + '步)' : '');
            if (idx === curIdx) opt.selected = true;
            elSelect.appendChild(opt);
        });
    }

    function loadLevel(idx) {
        if (!LEVELS.length) return;
        curIdx = ((idx % LEVELS.length) + LEVELS.length) % LEVELS.length;
        var lv = LEVELS[curIdx];
        var vCnt = 0;
        blocks = lv.blocks.map(function (b, i) {
            var h = b.shape[0], w = b.shape[1];
            var label = '卒';
            var cls = 'soldier';
            if (h === 2 && w === 2) { label = '曹操'; cls = 'caocao'; }
            else if (h === 1 && w === 2) { label = '关羽'; cls = 'general-h'; }
            else if (h === 2 && w === 1) { label = V_NAMES[vCnt++ % V_NAMES.length]; cls = 'general-v'; }
            return {
                id: i,
                h: h,
                w: w,
                r: b.position[0],
                c: b.position[1],
                label: label,
                cls: cls
            };
        });
        history = [];
        steps = 0;
        won = false;
        hintIdx = -1;
        elLvName.textContent = lv.name;
        elSteps.textContent = '0';
        elBest.textContent = bestMap[lv.name] ? (bestMap[lv.name] + '步') : '-';
        elStatus.textContent = '拖动木块滑动，护送「曹操」从底部中央逃出华容道';
        rebuildSelect();
        render();
    }

    function buildOccupancy(skipId) {
        var occ = [];
        for (var r = 0; r < ROWS; r++) occ.push([-1, -1, -1, -1]);
        blocks.forEach(function (b) {
            if (b.id === skipId) return;
            for (var dr = 0; dr < b.h; dr++) {
                for (var dc = 0; dc < b.w; dc++) {
                    occ[b.r + dr][b.c + dc] = b.id;
                }
            }
        });
        return occ;
    }

    function canSlide(blk, dr, dc) {
        var nr = blk.r + dr, nc = blk.c + dc;
        if (nr < 0 || nr + blk.h > ROWS || nc < 0 || nc + blk.w > COLS) return false;
        var occ = buildOccupancy(blk.id);
        for (var r = nr; r < nr + blk.h; r++) {
            for (var c = nc; c < nc + blk.w; c++) {
                if (occ[r][c] !== -1) return false;
            }
        }
        return true;
    }

    function moveBlock(blk, dr, dc, recordStep) {
        if (!canSlide(blk, dr, dc)) return false;
        if (recordStep) {
            history.push({ id: blk.id, prevR: blk.r, prevC: blk.c });
            steps++;
            elSteps.textContent = String(steps);
        }
        blk.r += dr;
        blk.c += dc;
        hintIdx = -1;
        render();
        checkWin();
        return true;
    }

    function checkWin() {
        var caocao = blocks[0];
        if (caocao && caocao.h === 2 && caocao.w === 2 && caocao.r === 3 && caocao.c === 1) {
            won = true;
            var name = LEVELS[curIdx].name;
            if (!bestMap[name] || steps < bestMap[name]) {
                bestMap[name] = steps;
                MiniKit.set('klotski_best', JSON.stringify(bestMap));
                elBest.textContent = steps + '步';
                rebuildSelect();
            }
            elStatus.textContent = '🎉 曹操成功脱险！「' + name + '」共用 ' + steps + ' 步！';
            if (window.MiniCelebrate) {
                MiniCelebrate.play({ tone: 'milestone', title: '华容道通关！', note: name + ' · ' + steps + ' 步' });
            }
        }
    }

    function render() {
        elBoard.innerHTML = '';
        blocks.forEach(function (blk) {
            var el = document.createElement('div');
            el.className = 'piece ' + blk.cls + (blk.id === hintIdx ? ' hint-glow' : '');
            el.style.left = (blk.c * CELL + GAP) + 'px';
            el.style.top = (blk.r * CELL + GAP) + 'px';
            el.style.width = (blk.w * CELL - GAP * 2) + 'px';
            el.style.height = (blk.h * CELL - GAP * 2) + 'px';
            el.textContent = blk.label;

            var startX = 0, startY = 0, movedInDrag = false;
            el.addEventListener('pointerdown', function (e) {
                if (won) return;
                e.preventDefault();
                startX = e.clientX;
                startY = e.clientY;
                movedInDrag = false;
                if (el.setPointerCapture) el.setPointerCapture(e.pointerId);
            });
            el.addEventListener('pointermove', function (e) {
                if (won || (!startX && !startY)) return;
                var dx = e.clientX - startX;
                var dy = e.clientY - startY;
                if (Math.abs(dx) < 28 && Math.abs(dy) < 28) return;
                var dr = 0, dc = 0;
                if (Math.abs(dx) > Math.abs(dy)) dc = dx > 0 ? 1 : -1;
                else dr = dy > 0 ? 1 : -1;
                if (moveBlock(blk, dr, dc, !movedInDrag)) {
                    movedInDrag = true;
                    startX = e.clientX;
                    startY = e.clientY;
                }
            });
            el.addEventListener('pointerup', function () {
                if (!movedInDrag && !won) {
                    // 单击若只有唯一可滑方向则自动帮滑一步
                    var dirs = [[1, 0], [-1, 0], [0, 1], [0, -1]];
                    var valid = dirs.filter(function (d) { return canSlide(blk, d[0], d[1]); });
                    if (valid.length === 1) moveBlock(blk, valid[0][0], valid[0][1], true);
                }
                startX = startY = 0;
            });
            elBoard.appendChild(el);
        });
    }

    document.getElementById('btnUndo').addEventListener('click', function () {
        if (!history.length || won) return;
        var last = history.pop();
        var blk = blocks[last.id];
        blk.r = last.prevR;
        blk.c = last.prevC;
        steps = Math.max(0, steps - 1);
        elSteps.textContent = String(steps);
        render();
    });

    document.getElementById('btnHint').addEventListener('click', function () {
        if (won || typeof window.Klotski !== 'function') return;
        elStatus.textContent = '正在计算最优解，请稍候…';
        setTimeout(function () {
            try {
                var solver = new window.Klotski();
                var gameObj = {
                    boardSize: [ROWS, COLS],
                    escapePoint: [3, 1],
                    blocks: blocks.map(function (b) { return { shape: [b.h, b.w], position: [b.r, b.c] }; })
                };
                var res = solver.solve(gameObj);
                if (res && res.length > 0) {
                    var step = res[0];
                    var dirMap = { 0: [-1, 0], 1: [0, 1], 2: [1, 0], 3: [0, -1] };
                    var d = dirMap[step.dir];
                    var blk = blocks[step.blockIdx];
                    if (blk && d && canSlide(blk, d[0], d[1])) {
                        hintIdx = blk.id;
                        moveBlock(blk, d[0], d[1], true);
                        elStatus.textContent = '💡 已按最优路径移动「' + blk.label + '」（约剩余 ' + (res.length - 1) + ' 步）';
                        return;
                    }
                }
                elStatus.textContent = '当前局面暂无自动提示，试着撤回几步吧';
            } catch (e) {
                elStatus.textContent = '提示计算失败，请手动尝试滑动';
            }
        }, 30);
    });

    elSelect.addEventListener('change', function () { loadLevel(parseInt(elSelect.value, 10)); });
    document.getElementById('btnRestart').addEventListener('click', function () { loadLevel(curIdx); });
    document.getElementById('btnNext').addEventListener('click', function () { loadLevel(curIdx + 1); });

    loadLevel(0);
})();
