/**
 * 四子棋主控制器：本地双人 + 4 档 AI + /ws/mini 1v1 联机匹配
 */
(function () {
    'use strict';

    MiniKit.back();

    var canvas = document.getElementById('canvas');
    var ctx = canvas.getContext('2d');
    var elStatus = document.getElementById('statusText');
    var elDiff = document.getElementById('aiDiff');
    var elCancel = document.getElementById('btnCancel');
    var elResign = document.getElementById('btnResign');

    var board = [], turn = 1, mode = null, myColor = 1, finished = true, last = null, moves = 0;
    var online = MiniKit.createOnline('connect4', {
        onStatus: function (t) { elStatus.textContent = t; },
        onError: function (t) { elStatus.textContent = t; },
        onMatched: function (d) {
            myColor = d.side === 'red' ? 1 : 2;
            board = d.board || board; turn = d.turn || 1; finished = false;
            elCancel.hidden = true; elResign.disabled = false;
            elStatus.textContent = '对阵 ' + d.opponent + ' · 你执' + (myColor === 1 ? '红' : '黄') + (turn === myColor ? ' · 轮到你' : ' · 等待对手');
            C4Draw.render(ctx, board, last);
        },
        onMove: function (d) {
            board[d.row][d.col] = d.color; last = [d.row, d.col]; turn = d.turn; finished = !!d.finished;
            MiniSound.pop(); C4Draw.render(ctx, board, last);
            if (!finished) elStatus.textContent = turn === myColor ? '轮到你落子' : '等待对手落子';
        },
        onOver: function (d) {
            finished = true; elResign.disabled = true;
            var w = d.winner;
            elStatus.textContent = (w === 0 ? '和棋' : (w === myColor ? '你赢了！' : '你输了')) + '（' + (d.reason || '') + '）';
            if (w === myColor && window.MiniCelebrate) MiniCelebrate.play({ tone: 'milestone', title: '四子棋获胜！', note: d.reason || '' });
        }
    });

    function resetBoard() {
        board = [];
        for (var r = 0; r < 6; r++) board.push([0,0,0,0,0,0,0]);
        turn = 1; last = null; moves = 0;
    }

    function startLocal(vsAi) {
        online.close();
        mode = vsAi ? 'ai' : 'local';
        myColor = 1;
        finished = false;
        resetBoard();
        elCancel.hidden = true;
        elResign.disabled = false;
        elStatus.textContent = vsAi ? '你执红先手，请点击列落子' : '红方先手';
        C4Draw.render(ctx, board, last);
    }

    function dropLocal(col) {
        if (finished) return;
        var row = C4Ai.findRow(board, col);
        if (row < 0) return;
        board[row][col] = turn;
        last = [row, col];
        moves++;
        MiniSound.pop();

        if (C4Ai.isWin(board, row, col, turn)) {
            finished = true;
            elResign.disabled = true;
            var name = turn === 1 ? '红方' : '黄方';
            elStatus.textContent = '🎉 ' + name + '四子连线获胜！';
            if ((mode === 'local' || turn === myColor) && window.MiniCelebrate) {
                MiniCelebrate.play({ tone: 'milestone', title: name + '获胜！', note: '四子连线！' });
            }
        } else if (moves >= 42) {
            finished = true;
            elResign.disabled = true;
            elStatus.textContent = '棋盘已满，和棋！';
        } else {
            turn = turn === 1 ? 2 : 1;
            elStatus.textContent = mode === 'ai' ? (turn === myColor ? '轮到你落子' : '电脑思考中…') : (turn === 1 ? '红方落子' : '黄方落子');
        }
        C4Draw.render(ctx, board, last);

        if (!finished && mode === 'ai' && turn !== myColor) {
            setTimeout(function () {
                var colAi = C4Ai.bestCol(board, turn, parseInt(elDiff.value, 10) || 4);
                if (colAi >= 0) dropLocal(colAi);
            }, 260);
        }
    }

    function startOnline() {
        mode = 'online'; finished = true; resetBoard(); C4Draw.render(ctx, board, last);
        elCancel.hidden = false; elResign.disabled = true;
        if (!online.start()) { elCancel.hidden = true; mode = null; }
    }

    canvas.addEventListener('click', function (e) {
        if (finished || !mode) return;
        if ((mode === 'ai' || mode === 'online') && turn !== myColor) return;
        var rect = canvas.getBoundingClientRect();
        var col = Math.floor(((e.clientX - rect.left) / rect.width) * 7);
        if (mode === 'online') online.move({ col: col });
        else dropLocal(col);
    });

    document.getElementById('btnLocal').addEventListener('click', function () { startLocal(false); });
    document.getElementById('btnAi').addEventListener('click', function () { startLocal(true); });
    document.getElementById('btnOnline').addEventListener('click', startOnline);
    elCancel.addEventListener('click', function () { online.cancel(); elCancel.hidden = true; elStatus.textContent = '已取消匹配'; });
    elResign.addEventListener('click', function () {
        if (finished) return;
        if (mode === 'online') { online.resign(); return; }
        finished = true; elResign.disabled = true;
        elStatus.textContent = (turn === 1 ? '红方' : '黄方') + '认输，对方获胜';
    });
    document.getElementById('btnReset').addEventListener('click', function () {
        online.close(); mode = null; finished = true; resetBoard(); elResign.disabled = true; elCancel.hidden = true;
        elStatus.textContent = '请选择模式开始对弈'; C4Draw.render(ctx, board, last);
    });

    resetBoard();
    C4Draw.render(ctx, board, last);
})();
