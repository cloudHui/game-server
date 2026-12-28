/**
 * 0h h1 & 0h n0 极简逻辑双作主控（统一棋盘渲染、撤回与提示）
 */
(function () {
    'use strict';

    MiniKit.back();

    var elTabH1 = document.getElementById('tabH1');
    var elTabN0 = document.getElementById('tabN0');
    var elSize = document.getElementById('sizeSelect');
    var elRule = document.getElementById('ruleBox');
    var elBoard = document.getElementById('board');
    var elStatus = document.getElementById('status');

    var mode = 'h1';
    var N = 6;
    var puzzle = null;
    var history = [];
    var hintCell = -1;
    var finished = false;

    function curRule() { return mode === 'h1' ? OhH1 : OhN0; }

    function setupSizes() {
        var r = curRule();
        elSize.innerHTML = '';
        r.sizes.forEach(function (sz) {
            var opt = document.createElement('option');
            opt.value = String(sz);
            opt.textContent = sz + ' × ' + sz;
            if (sz === r.defSize) opt.selected = true;
            elSize.appendChild(opt);
        });
        N = parseInt(elSize.value, 10);
        elRule.textContent = r.rule;
    }

    function startNew() {
        N = parseInt(elSize.value, 10);
        puzzle = curRule().make(N);
        history = [];
        hintCell = -1;
        finished = false;
        elStatus.textContent = curRule().tip;
        render();
    }

    function checkAfterEdit() {
        var msg = curRule().check(puzzle.grid, N, puzzle.clues);
        if (msg === 'WIN') {
            finished = true;
            elStatus.textContent = '🎉 逻辑完美！通关成功！';
            if (window.MiniCelebrate) {
                MiniCelebrate.play({ tone: 'milestone', title: curRule().name + ' 通关！', note: '推理严密！' });
            }
        } else {
            elStatus.textContent = msg ? ('⚠️ ' + msg) : '继续推理…';
        }
    }

    function cycleCell(idx) {
        if (finished || puzzle.locked[idx]) return;
        hintCell = -1;
        history.push({ idx: idx, prev: puzzle.grid[idx] });
        puzzle.grid[idx] = curRule().nextVal(puzzle.grid[idx]);
        checkAfterEdit();
        render();
    }

    function render() {
        elBoard.style.gridTemplateColumns = 'repeat(' + N + ', 1fr)';
        elBoard.innerHTML = '';
        for (var i = 0; i < N * N; i++) {
            (function (idx) {
                var btn = document.createElement('button');
                btn.type = 'button';
                btn.className = 'tile' + (mode === 'n0' ? ' round' : '');
                if (puzzle.grid[idx] === 1) btn.classList.add('red');
                else if (puzzle.grid[idx] === 2) btn.classList.add('blue');
                if (puzzle.locked[idx]) btn.classList.add('locked');
                if (idx === hintCell) btn.classList.add('hint-ring');
                if (puzzle.clues[idx] > 0) btn.textContent = String(puzzle.clues[idx]);
                btn.addEventListener('click', function () { cycleCell(idx); });
                elBoard.appendChild(btn);
            })(i);
        }
    }

    function switchMode(next) {
        if (mode === next) return;
        mode = next;
        elTabH1.classList.toggle('active', mode === 'h1');
        elTabN0.classList.toggle('active', mode === 'n0');
        setupSizes();
        startNew();
    }

    elTabH1.addEventListener('click', function () { switchMode('h1'); });
    elTabN0.addEventListener('click', function () { switchMode('n0'); });
    elSize.addEventListener('change', startNew);
    document.getElementById('btnNew').addEventListener('click', startNew);
    document.getElementById('btnUndo').addEventListener('click', function () {
        if (!history.length || finished) return;
        var last = history.pop();
        puzzle.grid[last.idx] = last.prev;
        elStatus.textContent = '已撤回一步';
        render();
    });
    document.getElementById('btnHint').addEventListener('click', function () {
        if (finished) return;
        for (var i = 0; i < N * N; i++) {
            if (!puzzle.locked[i] && puzzle.grid[i] !== puzzle.solution[i]) {
                hintCell = i;
                puzzle.grid[i] = puzzle.solution[i];
                elStatus.textContent = '💡 已为你填入高亮格的正确颜色';
                if (curRule().check(puzzle.grid, N, puzzle.clues) === 'WIN') {
                    finished = true;
                    elStatus.textContent = '🎉 逻辑完美！通关成功！';
                }
                render();
                return;
            }
        }
    });

    setupSizes();
    startNew();
})();
