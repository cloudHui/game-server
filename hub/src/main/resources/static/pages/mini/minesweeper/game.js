/**
 * 经典扫雷 · Minesweeper
 * 参考 aymanbagabas/jsminesweeper 与 BrandonDusseau/minesweeper-classic (MIT License)。
 */
(function () {
    'use strict';

    var PRESETS = {
        easy:   { rows: 9,  cols: 9,  mines: 10 },
        medium: { rows: 16, cols: 16, mines: 40 },
        hard:   { rows: 16, cols: 30, mines: 99 }
    };

    var elGrid = document.getElementById('mineGrid');
    var elMineCounter = document.getElementById('mineCounter');
    var elTimer = document.getElementById('timer');
    var elFace = document.getElementById('faceBtn');
    var elStatus = document.getElementById('statusText');
    var elDiff = document.getElementById('diffSelect');
    var elBtnDig = document.getElementById('btnDig');
    var elBtnFlag = document.getElementById('btnFlag');

    MiniKit.back();

    var rows, cols, mines, board, firstClick, finished, flags, opened, flagMode, seconds, timerId;

    function pad3(n) {
        var clamped = Math.max(-99, Math.min(999, n));
        if (clamped < 0) return '-' + String(Math.abs(clamped)).padStart(2, '0');
        return String(clamped).padStart(3, '0');
    }

    function stopTimer() {
        if (timerId) { clearInterval(timerId); timerId = null; }
    }

    function initGame() {
        stopTimer();
        var cfg = PRESETS[elDiff.value] || PRESETS.easy;
        rows = cfg.rows;
        cols = cfg.cols;
        mines = cfg.mines;
        firstClick = true;
        finished = false;
        flags = 0;
        opened = 0;
        seconds = 0;
        elMineCounter.textContent = pad3(mines);
        elTimer.textContent = '000';
        elFace.textContent = '🙂';
        elStatus.textContent = '首击绝对安全 · 电脑可右键插旗，点击数字可一键扫开周边';

        board = [];
        for (var r = 0; r < rows; r++) {
            board[r] = [];
            for (var c = 0; c < cols; c++) {
                board[r][c] = { mine: false, open: false, flag: false, adj: 0, boom: false };
            }
        }
        renderBoard();
    }

    function neighbors(r, c) {
        var list = [];
        for (var dr = -1; dr <= 1; dr++) {
            for (var dc = -1; dc <= 1; dc++) {
                if (dr === 0 && dc === 0) continue;
                var nr = r + dr, nc = c + dc;
                if (nr >= 0 && nr < rows && nc >= 0 && nc < cols) list.push([nr, nc]);
            }
        }
        return list;
    }

    /** 首次点击后布雷，避开点击格及其 3x3 邻域 */
    function placeMines(safeR, safeC) {
        var placed = 0;
        while (placed < mines) {
            var r = Math.floor(Math.random() * rows);
            var c = Math.floor(Math.random() * cols);
            if (board[r][c].mine) continue;
            if (Math.abs(r - safeR) <= 1 && Math.abs(c - safeC) <= 1) continue;
            board[r][c].mine = true;
            placed++;
        }
        for (var rr = 0; rr < rows; rr++) {
            for (var cc = 0; cc < cols; cc++) {
                if (board[rr][cc].mine) continue;
                var cnt = 0;
                neighbors(rr, cc).forEach(function (n) { if (board[n[0]][n[1]].mine) cnt++; });
                board[rr][cc].adj = cnt;
            }
        }
        timerId = setInterval(function () {
            seconds++;
            elTimer.textContent = pad3(seconds);
        }, 1000);
    }

    function revealCell(r, c) {
        if (finished) return;
        var cell = board[r][c];
        if (cell.flag) return;
        if (cell.open) {
            // 数字格 Chording：周围旗数 == 数字时一键翻开其余未插旗邻居
            if (cell.adj > 0) {
                var nbs = neighbors(r, c);
                var fCnt = nbs.filter(function (n) { return board[n[0]][n[1]].flag; }).length;
                if (fCnt === cell.adj) {
                    nbs.forEach(function (n) {
                        var nb = board[n[0]][n[1]];
                        if (!nb.open && !nb.flag) revealCell(n[0], n[1]);
                    });
                }
            }
            return;
        }

        if (firstClick) {
            firstClick = false;
            placeMines(r, c);
        }

        if (cell.mine) {
            cell.open = true;
            cell.boom = true;
            finished = true;
            stopTimer();
            elFace.textContent = '😵';
            elStatus.textContent = '踩到地雷啦！点笑脸重新挑战';
            for (var rr = 0; rr < rows; rr++) {
                for (var cc = 0; cc < cols; cc++) {
                    if (board[rr][cc].mine) board[rr][cc].open = true;
                }
            }
            renderBoard();
            return;
        }

        // BFS 洪泛展开空白区
        var q = [[r, c]];
        while (q.length) {
            var cur = q.shift();
            var cr = cur[0], cc2 = cur[1];
            var curCell = board[cr][cc2];
            if (curCell.open || curCell.flag || curCell.mine) continue;
            curCell.open = true;
            opened++;
            if (curCell.adj === 0) {
                neighbors(cr, cc2).forEach(function (n) {
                    if (!board[n[0]][n[1]].open) q.push(n);
                });
            }
        }

        checkWin();
        renderBoard();
    }

    function toggleFlag(r, c) {
        if (finished) return;
        var cell = board[r][c];
        if (cell.open) return;
        cell.flag = !cell.flag;
        flags += cell.flag ? 1 : -1;
        elMineCounter.textContent = pad3(mines - flags);
        renderBoard();
    }

    function checkWin() {
        if (opened === rows * cols - mines) {
            finished = true;
            stopTimer();
            elFace.textContent = '😎';
            elStatus.textContent = '🎉 排雷成功！耗时 ' + seconds + ' 秒';
            for (var r = 0; r < rows; r++) {
                for (var c = 0; c < cols; c++) {
                    if (board[r][c].mine) board[r][c].flag = true;
                }
            }
            elMineCounter.textContent = '000';
            if (window.MiniCelebrate) {
                MiniCelebrate.play({ tone: 'milestone', title: '扫雷通关！', note: '用时 ' + seconds + ' 秒！' });
            }
        }
    }

    function renderBoard() {
        elGrid.style.gridTemplateColumns = 'repeat(' + cols + ', auto)';
        elGrid.innerHTML = '';
        for (var r = 0; r < rows; r++) {
            for (var c = 0; c < cols; c++) {
                (function (rr, cc) {
                    var cell = board[rr][cc];
                    var el = document.createElement('button');
                    el.type = 'button';
                    el.className = 'cell';
                    if (cell.open) {
                        el.classList.add('open');
                        if (cell.boom) el.classList.add('boom');
                        if (cell.mine) {
                            el.textContent = '💣';
                        } else if (cell.adj > 0) {
                            el.textContent = String(cell.adj);
                            el.classList.add('n' + cell.adj);
                        }
                    } else if (cell.flag) {
                        el.textContent = '🚩';
                    }

                    var pressTimer = null;
                    var longPressed = false;
                    el.addEventListener('pointerdown', function (e) {
                        if (e.button === 2) return;
                        longPressed = false;
                        pressTimer = setTimeout(function () {
                            longPressed = true;
                            toggleFlag(rr, cc);
                        }, 420);
                    });
                    el.addEventListener('pointerup', function () {
                        if (pressTimer) { clearTimeout(pressTimer); pressTimer = null; }
                    });
                    el.addEventListener('pointerleave', function () {
                        if (pressTimer) { clearTimeout(pressTimer); pressTimer = null; }
                    });
                    el.addEventListener('click', function () {
                        if (longPressed) { longPressed = false; return; }
                        if (flagMode && !cell.open) toggleFlag(rr, cc);
                        else revealCell(rr, cc);
                    });
                    el.addEventListener('contextmenu', function (e) {
                        e.preventDefault();
                        toggleFlag(rr, cc);
                    });
                    elGrid.appendChild(el);
                })(r, c);
            }
        }
    }

    flagMode = false;
    elBtnDig.addEventListener('click', function () {
        flagMode = false;
        elBtnDig.classList.add('active');
        elBtnFlag.classList.remove('active');
    });
    elBtnFlag.addEventListener('click', function () {
        flagMode = true;
        elBtnFlag.classList.add('active');
        elBtnDig.classList.remove('active');
    });
    elFace.addEventListener('click', initGame);
    elDiff.addEventListener('change', initGame);

    initGame();
})();
