/**
 * 经典数独 · 支持 4x4 儿童启蒙与 9x9 多档难度
 * 9x9 生成与求解引擎源自 robatron/sudoku.js (MIT License)。
 */
(function () {
    'use strict';

    var elBoard = document.getElementById('board');
    var elNumpad = document.getElementById('numpad');
    var elDiff = document.getElementById('diffSelect');
    var elTimer = document.getElementById('timer');
    var elMistakes = document.getElementById('mistakes');
    var elStatus = document.getElementById('status');
    var elBtnNote = document.getElementById('btnNote');

    MiniKit.back();

    var size = 9;
    var box = 3;
    var given = [];
    var values = [];
    var solution = [];
    var notes = [];
    var selected = -1;
    var noteMode = false;
    var mistakes = 0;
    var history = [];
    var finished = false;
    var seconds = 0;
    var timerId = null;

    /** 4x4 儿童数独快速生成器（保证标准完整解） */
    function generate4x4() {
        var base = [
            1, 2, 3, 4,
            3, 4, 1, 2,
            2, 1, 4, 3,
            4, 3, 2, 1
        ];
        // 随机数字置换 + 同宫行列交换，保证合法
        var perm = [1, 2, 3, 4].sort(function () { return Math.random() - 0.5; });
        var sol = base.map(function (v) { return perm[v - 1]; });
        if (Math.random() > 0.5) {
            for (var c = 0; c < 4; c++) { var t = sol[c]; sol[c] = sol[4 + c]; sol[4 + c] = t; }
        }
        if (Math.random() > 0.5) {
            for (var c2 = 0; c2 < 4; c2++) { var t2 = sol[8 + c2]; sol[8 + c2] = sol[12 + c2]; sol[12 + c2] = t2; }
        }
        var giv = sol.slice();
        var indices = [];
        for (var i = 0; i < 16; i++) indices.push(i);
        indices.sort(function () { return Math.random() - 0.5; });
        for (var k = 0; k < 8; k++) giv[indices[k]] = 0;
        return { given: giv, solution: sol };
    }

    function startNew() {
        if (timerId) clearInterval(timerId);
        var mode = elDiff.value;
        if (mode === 'kid4') {
            size = 4;
            box = 2;
            var g4 = generate4x4();
            given = g4.given;
            solution = g4.solution;
        } else {
            size = 9;
            box = 3;
            var puz = window.sudoku.generate(mode);
            var sol = window.sudoku.solve(puz);
            given = Array.from(puz).map(function (ch) { return ch === '.' ? 0 : parseInt(ch, 10); });
            solution = Array.from(sol).map(function (ch) { return parseInt(ch, 10); });
        }
        values = given.slice();
        notes = [];
        for (var i = 0; i < size * size; i++) notes.push([]);
        selected = -1;
        mistakes = 0;
        history = [];
        finished = false;
        seconds = 0;
        elMistakes.textContent = '0';
        elTimer.textContent = '00:00';
        elStatus.textContent = size === 4 ? '儿童 4×4 数独：每行、每列、每个 2×2 宫格内 1~4 不重复' : '每行、每列、每宫内 1~9 不重复';

        timerId = setInterval(function () {
            if (!finished) {
                seconds++;
                elTimer.textContent = MiniKit.fmtTime(seconds);
            }
        }, 1000);

        buildNumpad();
        render();
    }

    function hasConflict(idx) {
        var v = values[idx];
        if (!v) return false;
        var r = Math.floor(idx / size), c = idx % size;
        var br = Math.floor(r / box) * box, bc = Math.floor(c / box) * box;
        for (var i = 0; i < size; i++) {
            if (i !== c && values[r * size + i] === v) return true;
            if (i !== r && values[i * size + c] === v) return true;
        }
        for (var dr = 0; dr < box; dr++) {
            for (var dc = 0; dc < box; dc++) {
                var p = (br + dr) * size + (bc + dc);
                if (p !== idx && values[p] === v) return true;
            }
        }
        return false;
    }

    function inputNumber(num) {
        if (finished || selected < 0 || given[selected] !== 0) return;
        history.push({ idx: selected, prevVal: values[selected], prevNotes: notes[selected].slice() });
        if (noteMode) {
            if (values[selected] !== 0) return;
            var pos = notes[selected].indexOf(num);
            if (pos >= 0) notes[selected].splice(pos, 1);
            else { notes[selected].push(num); notes[selected].sort(); }
        } else {
            values[selected] = num;
            notes[selected] = [];
            if (num !== 0 && num !== solution[selected]) {
                mistakes++;
                elMistakes.textContent = String(mistakes);
            } else if (num !== 0) {
                // 自动清除同行/列/宫的同数字笔记
                var r = Math.floor(selected / size), c = selected % size;
                var br = Math.floor(r / box) * box, bc = Math.floor(c / box) * box;
                for (var i = 0; i < size; i++) {
                    removeNote(r * size + i, num);
                    removeNote(i * size + c, num);
                }
                for (var dr = 0; dr < box; dr++) {
                    for (var dc = 0; dc < box; dc++) removeNote((br + dr) * size + (bc + dc), num);
                }
            }
        }
        checkComplete();
        render();
    }

    function removeNote(idx, num) {
        var p = notes[idx].indexOf(num);
        if (p >= 0) notes[idx].splice(p, 1);
    }

    function checkComplete() {
        for (var i = 0; i < size * size; i++) {
            if (values[i] === 0 || hasConflict(i)) return;
        }
        finished = true;
        if (timerId) clearInterval(timerId);
        elStatus.textContent = '🎉 恭喜通关！用时 ' + MiniKit.fmtTime(seconds) + '，错误 ' + mistakes + ' 次';
        if (window.MiniCelebrate) {
            MiniCelebrate.play({ tone: 'milestone', title: '数独通关！', note: '耗时 ' + MiniKit.fmtTime(seconds) });
        }
    }

    function buildNumpad() {
        elNumpad.style.gridTemplateColumns = 'repeat(' + size + ', 1fr)';
        elNumpad.innerHTML = '';
        for (var n = 1; n <= size; n++) {
            (function (num) {
                var btn = document.createElement('button');
                btn.type = 'button';
                btn.className = 'num-btn';
                btn.textContent = String(num);
                btn.setAttribute('data-num', String(num));
                btn.addEventListener('click', function () { inputNumber(num); });
                elNumpad.appendChild(btn);
            })(n);
        }
    }

    function render() {
        elBoard.style.gridTemplateColumns = 'repeat(' + size + ', 1fr)';
        elBoard.innerHTML = '';

        var selR = selected >= 0 ? Math.floor(selected / size) : -1;
        var selC = selected >= 0 ? selected % size : -1;
        var selVal = selected >= 0 ? values[selected] : 0;

        var counts = {};
        for (var i = 0; i < size * size; i++) {
            if (values[i] > 0) counts[values[i]] = (counts[values[i]] || 0) + 1;
            var r = Math.floor(i / size), c = i % size;
            var cell = document.createElement('div');
            cell.className = 'cell';
            if ((c + 1) % box === 0 && c < size - 1) cell.classList.add('box-right');
            if ((r + 1) % box === 0 && r < size - 1) cell.classList.add('box-bottom');
            if (given[i] !== 0) cell.classList.add('given');
            else if (values[i] !== 0) cell.classList.add('user');

            if (selected >= 0) {
                var sameBox = Math.floor(r / box) === Math.floor(selR / box) && Math.floor(c / box) === Math.floor(selC / box);
                if (i === selected) cell.classList.add('selected');
                else if (selVal > 0 && values[i] === selVal) cell.classList.add('same');
                else if (r === selR || c === selC || sameBox) cell.classList.add('peer');
            }
            if (values[i] !== 0 && (hasConflict(i) || (given[i] === 0 && values[i] !== solution[i]))) {
                cell.classList.add('conflict');
            }

            if (values[i] !== 0) {
                cell.textContent = String(values[i]);
            } else if (notes[i].length > 0) {
                var ng = document.createElement('div');
                ng.className = 'notes' + (size === 4 ? ' n4' : '');
                for (var k = 1; k <= size; k++) {
                    var sp = document.createElement('span');
                    sp.textContent = notes[i].indexOf(k) >= 0 ? String(k) : '';
                    ng.appendChild(sp);
                }
                cell.appendChild(ng);
            }

            (function (idx) {
                cell.addEventListener('click', function () { selected = idx; render(); });
            })(i);
            elBoard.appendChild(cell);
        }

        elNumpad.querySelectorAll('.num-btn').forEach(function (btn) {
            var n = parseInt(btn.getAttribute('data-num'), 10);
            btn.classList.toggle('done', (counts[n] || 0) >= size);
        });
    }

    document.getElementById('btnUndo').addEventListener('click', function () {
        if (!history.length || finished) return;
        var last = history.pop();
        values[last.idx] = last.prevVal;
        notes[last.idx] = last.prevNotes;
        selected = last.idx;
        render();
    });
    document.getElementById('btnErase').addEventListener('click', function () {
        if (selected < 0 || given[selected] !== 0 || finished) return;
        history.push({ idx: selected, prevVal: values[selected], prevNotes: notes[selected].slice() });
        values[selected] = 0;
        notes[selected] = [];
        render();
    });
    elBtnNote.addEventListener('click', function () {
        noteMode = !noteMode;
        elBtnNote.textContent = '✏️ 笔记：' + (noteMode ? '开' : '关');
        elBtnNote.classList.toggle('active', noteMode);
    });
    document.getElementById('btnHint').addEventListener('click', function () {
        if (finished) return;
        var target = (selected >= 0 && given[selected] === 0 && values[selected] !== solution[selected]) ? selected : -1;
        if (target < 0) {
            for (var i = 0; i < size * size; i++) {
                if (values[i] !== solution[i]) { target = i; break; }
            }
        }
        if (target < 0) return;
        selected = target;
        values[target] = solution[target];
        notes[target] = [];
        checkComplete();
        render();
    });

    document.addEventListener('keydown', function (e) {
        if (finished) return;
        if (e.key >= '1' && e.key <= String(size)) {
            inputNumber(parseInt(e.key, 10));
        } else if (e.key === 'Backspace' || e.key === 'Delete' || e.key === '0') {
            if (selected >= 0 && given[selected] === 0) {
                values[selected] = 0;
                notes[selected] = [];
                render();
            }
        } else if (selected >= 0) {
            var r = Math.floor(selected / size), c = selected % size;
            if (e.key === 'ArrowUp') { e.preventDefault(); r = (r + size - 1) % size; }
            else if (e.key === 'ArrowDown') { e.preventDefault(); r = (r + 1) % size; }
            else if (e.key === 'ArrowLeft') { e.preventDefault(); c = (c + size - 1) % size; }
            else if (e.key === 'ArrowRight') { e.preventDefault(); c = (c + 1) % size; }
            else return;
            selected = r * size + c;
            render();
        }
    });

    elDiff.addEventListener('change', startNew);
    document.getElementById('btnNew').addEventListener('click', startNew);

    startNew();
})();
