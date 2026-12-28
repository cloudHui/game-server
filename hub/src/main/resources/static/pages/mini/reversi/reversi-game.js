/**
 * 黑白棋主控制器：支持本地双人、4 档人机与 /ws/mini 1v1 联机匹配
 * 参考 fchavonet/web-othello_game (MIT License)。
 */
(function () {
    'use strict';

    MiniKit.back();
    var user = (window.MiniGames && MiniGames.getUser) ? MiniGames.getUser() : null;
    if (user && user.nickname) document.getElementById('userName').textContent = user.nickname;

    var canvas = document.getElementById('canvas');
    var ctx = canvas.getContext('2d');
    var elB = document.getElementById('bCnt');
    var elW = document.getElementById('wCnt');
    var elStatus = document.getElementById('statusText');
    var elDiff = document.getElementById('aiDiff');
    var elCancel = document.getElementById('btnCancel');
    var elResign = document.getElementById('btnResign');

    var board = [], turn = 1, mode = null, myColor = 1, finished = true, lastMove = null;
    var online = MiniKit.createOnline('reversi', {
        onStatus: function (t) { elStatus.textContent = t; },
        onError: function (t) { elStatus.textContent = t; },
        onMatched: function (d) {
            myColor = d.side === 'black' ? 1 : 2;
            board = d.board || board; turn = d.turn || 1; finished = false;
            elCancel.hidden = true; elResign.disabled = false;
            elStatus.textContent = '对阵 ' + d.opponent + ' · 你执' + (myColor === 1 ? '黑' : '白') + (turn === myColor ? ' · 轮到你' : ' · 等待对手');
            draw();
        },
        onMove: function (d) {
            board = d.board || board; turn = d.turn; lastMove = [d.x, d.y]; finished = !!d.finished;
            MiniSound.pop(); draw();
            if (!finished) elStatus.textContent = turn === myColor ? '轮到你落子' : '等待对手落子';
        },
        onOver: function (d) {
            finished = true; elResign.disabled = true;
            var w = d.winner;
            elStatus.textContent = (w === 0 ? '和棋' : (w === myColor ? '你赢了！' : '你输了')) + '（' + (d.reason || '') + '）';
            if (w === myColor && window.MiniCelebrate) MiniCelebrate.play({ tone: 'milestone', title: '黑白棋获胜！', note: d.reason || '' });
        }
    });

    function initBoard() {
        board = [];
        for (var r = 0; r < 8; r++) board.push([0,0,0,0,0,0,0,0]);
        board[3][3] = 2; board[3][4] = 1; board[4][3] = 1; board[4][4] = 2;
        turn = 1; lastMove = null;
    }

    function countScore() {
        var b = 0, w = 0;
        for (var r = 0; r < 8; r++) for (var c = 0; c < 8; c++) {
            if (board[r][c] === 1) b++; else if (board[r][c] === 2) w++;
        }
        elB.textContent = String(b);
        elW.textContent = String(w);
        return [b, w];
    }

    function draw() {
        countScore();
        var showHints = !finished && (mode === 'local' || turn === myColor);
        var hints = showHints ? ReversiAi.listMoves(board, turn) : [];
        ReversiDraw.render(ctx, board, hints, lastMove);
    }

    function startLocal(vsAi) {
        online.close();
        mode = vsAi ? 'ai' : 'local';
        myColor = 1;
        finished = false;
        initBoard();
        elCancel.hidden = true;
        elResign.disabled = false;
        elStatus.textContent = vsAi ? '你执黑先手，请落子' : '黑棋先手';
        draw();
    }

    function applyLocal(x, y) {
        if (finished || !ReversiAi.apply(board, x, y, turn)) return;
        lastMove = [x, y];
        MiniSound.pop();
        var nxt = turn === 1 ? 2 : 1;
        if (ReversiAi.listMoves(board, nxt).length > 0) {
            turn = nxt;
            elStatus.textContent = mode === 'ai' ? (turn === myColor ? '轮到你落子' : '电脑思考中…') : (turn === 1 ? '黑棋落子' : '白棋落子');
        } else if (ReversiAi.listMoves(board, turn).length > 0) {
            elStatus.textContent = (nxt === 1 ? '黑棋' : '白棋') + '无子可下，跳过回合！';
        } else {
            finished = true;
            elResign.disabled = true;
            var sc = countScore();
            var winText = sc[0] === sc[1] ? '平局！' : (sc[0] > sc[1] ? '黑棋获胜！' : '白棋获胜！');
            elStatus.textContent = '终局 ' + sc[0] + ':' + sc[1] + ' · ' + winText;
            if ((mode === 'local' || (sc[0] > sc[1] && myColor === 1)) && window.MiniCelebrate) {
                MiniCelebrate.play({ tone: 'milestone', title: winText, note: '黑 ' + sc[0] + ' : 白 ' + sc[1] });
            }
        }
        draw();
        if (!finished && mode === 'ai' && turn !== myColor) {
            setTimeout(function () {
                var mv = ReversiAi.pickMove(board, turn, parseInt(elDiff.value, 10) || 2);
                if (mv) applyLocal(mv[0], mv[1]);
            }, 320);
        }
    }

    function startOnline() {
        mode = 'online'; finished = true; initBoard(); draw();
        elCancel.hidden = false; elResign.disabled = true;
        if (!online.start()) { elCancel.hidden = true; mode = null; }
    }

    canvas.addEventListener('click', function (e) {
        if (finished || !mode) return;
        if ((mode === 'ai' || mode === 'online') && turn !== myColor) return;
        var rect = canvas.getBoundingClientRect();
        var x = Math.floor((((e.clientX - rect.left) / rect.width) * 8));
        var y = Math.floor((((e.clientY - rect.top) / rect.height) * 8));
        if (mode === 'online') {
            if (ReversiAi.canMove(board, x, y, myColor)) online.move({ x: x, y: y });
        } else {
            applyLocal(x, y);
        }
    });

    document.getElementById('btnLocal').addEventListener('click', function () { startLocal(false); });
    document.getElementById('btnAi').addEventListener('click', function () { startLocal(true); });
    document.getElementById('btnOnline').addEventListener('click', startOnline);
    elCancel.addEventListener('click', function () { online.cancel(); elCancel.hidden = true; elStatus.textContent = '已取消匹配'; });
    elResign.addEventListener('click', function () {
        if (finished) return;
        if (mode === 'online') { online.resign(); return; }
        finished = true; elResign.disabled = true;
        elStatus.textContent = (turn === 1 ? '黑棋' : '白棋') + '认输，对方获胜';
    });
    document.getElementById('btnReset').addEventListener('click', function () {
        online.close(); mode = null; finished = true; initBoard(); elResign.disabled = true; elCancel.hidden = true;
        elStatus.textContent = '请选择对战模式'; draw();
    });

    initBoard();
    draw();
})();
