/**
 * 国际象棋主控制器：本地双人 + 3 档 AI + /ws/mini 1v1 联机（参考 99fk/chess-html）
 */
(function () {
    'use strict';

    MiniKit.back();

    var elBoard = document.getElementById('board');
    var elStatus = document.getElementById('statusText');
    var elDiff = document.getElementById('aiDiff');
    var elCancel = document.getElementById('btnCancel');
    var elResign = document.getElementById('btnResign');

    var grid = IcRule.initGrid();
    var flags = { wk: false, wra: false, wrh: false, bk: false, bra: false, brh: false };
    var whiteTurn = true, mode = null, myWhite = true, finished = true, sel = null, lastMove = null;
    var online = MiniKit.createOnline('intlchess', {
        onStatus: function (t) { elStatus.textContent = t; },
        onError: function (t) { elStatus.textContent = t; },
        onMatched: function (d) {
            myWhite = d.side === 'white';
            grid = IcRule.fromText(d.board); whiteTurn = !!d.whiteTurn; finished = false;
            elCancel.hidden = true; elResign.disabled = false;
            elStatus.textContent = '对阵 ' + d.opponent + ' · 你执' + (myWhite ? '白' : '黑') + (whiteTurn === myWhite ? ' · 轮到你' : ' · 等待对手');
            render();
        },
        onMove: function (d) {
            grid = IcRule.fromText(d.board); whiteTurn = !!d.whiteTurn;
            lastMove = [d.fr, d.fc, d.tr, d.tc]; finished = !!d.finished;
            MiniSound.pop(); render();
            if (!finished) elStatus.textContent = whiteTurn === myWhite ? '轮到你走棋' : '等待对手走棋';
        },
        onOver: function (d) {
            finished = true; elResign.disabled = true;
            var w = d.winner, meWin = (myWhite && w === 'white') || (!myWhite && w === 'black');
            elStatus.textContent = (w === 'draw' ? '和棋' : (meWin ? '你赢了！' : '你输了')) + '（' + (d.reason || '') + '）';
            if (meWin && window.MiniCelebrate) MiniCelebrate.play({ tone: 'milestone', title: '国际象棋获胜！', note: d.reason || '' });
        }
    });

    function resetState() {
        grid = IcRule.initGrid();
        flags = { wk: false, wra: false, wrh: false, bk: false, bra: false, brh: false };
        whiteTurn = true; sel = null; lastMove = null;
    }

    function updateFlags(p, fr, fc, tr, tc) {
        if (p === 'K') flags.wk = true;
        if (p === 'k') flags.bk = true;
        if ((fr === 7 && fc === 0) || (tr === 7 && tc === 0)) flags.wra = true;
        if ((fr === 7 && fc === 7) || (tr === 7 && tc === 7)) flags.wrh = true;
        if ((fr === 0 && fc === 0) || (tr === 0 && tc === 0)) flags.bra = true;
        if ((fr === 0 && fc === 7) || (tr === 0 && tc === 7)) flags.brh = true;
    }

    function render() {
        elBoard.innerHTML = '';
        var moves = (!finished && sel) ? IcRule.legalMoves(grid, whiteTurn, flags).filter(function (m) {
            return m[0] === sel[0] && m[1] === sel[1];
        }) : [];

        for (var vr = 0; vr < 8; vr++) {
            for (var vc = 0; vc < 8; vc++) {
                // 执黑联机时翻转视角
                var r = (mode === 'online' && !myWhite) ? (7 - vr) : vr;
                var c = (mode === 'online' && !myWhite) ? (7 - vc) : vc;
                (function (rr, cc) {
                    var sq = document.createElement('div');
                    sq.className = 'sq ' + ((rr + cc) % 2 === 0 ? 'light' : 'dark');
                    if (sel && sel[0] === rr && sel[1] === cc) sq.classList.add('sel');
                    if (lastMove && ((lastMove[0] === rr && lastMove[1] === cc) || (lastMove[2] === rr && lastMove[3] === cc))) sq.classList.add('last');
                    var mv = moves.find(function (m) { return m[2] === rr && m[3] === cc; });
                    if (mv) sq.classList.add(grid[rr][cc] === '.' ? 'hint' : 'cap');

                    var p = grid[rr][cc];
                    if (p !== '.') {
                        var sp = document.createElement('span');
                        sp.className = IcRule.isWhite(p) ? 'piece-w' : 'piece-b';
                        sp.textContent = IcRule.GLYPH[p];
                        sq.appendChild(sp);
                    }
                    sq.addEventListener('click', function () { clickSquare(rr, cc); });
                    elBoard.appendChild(sq);
                })(r, c);
            }
        }
    }

    function clickSquare(r, c) {
        if (finished || !mode) return;
        if ((mode === 'ai' || mode === 'online') && whiteTurn !== myWhite) return;

        var p = grid[r][c];
        if (sel) {
            var legal = IcRule.legalMoves(grid, whiteTurn, flags).some(function (m) {
                return m[0] === sel[0] && m[1] === sel[1] && m[2] === r && m[3] === c;
            });
            if (legal) {
                var mv = [sel[0], sel[1], r, c];
                sel = null;
                if (mode === 'online') online.move({ fr: mv[0], fc: mv[1], tr: mv[2], tc: mv[3] });
                else applyLocal(mv);
                return;
            }
        }
        if (p !== '.' && IcRule.isWhite(p) === whiteTurn) {
            sel = [r, c];
        } else {
            sel = null;
        }
        render();
    }

    function applyLocal(mv) {
        var p = grid[mv[0]][mv[1]];
        IcRule.applyRaw(grid, mv[0], mv[1], mv[2], mv[3]);
        updateFlags(p, mv[0], mv[1], mv[2], mv[3]);
        lastMove = mv;
        whiteTurn = !whiteTurn;
        MiniSound.pop();

        var nextMoves = IcRule.legalMoves(grid, whiteTurn, flags);
        if (!nextMoves.length) {
            finished = true;
            elResign.disabled = true;
            if (IcRule.inCheck(grid, whiteTurn)) {
                var wName = whiteTurn ? '黑方' : '白方';
                elStatus.textContent = '🎉 ' + wName + '将死获胜！';
                if ((mode === 'local' || !whiteTurn === myWhite) && window.MiniCelebrate) {
                    MiniCelebrate.play({ tone: 'milestone', title: wName + '将死！', note: '精彩对局！' });
                }
            } else {
                elStatus.textContent = '逼和 · 平局！';
            }
        } else {
            var chk = IcRule.inCheck(grid, whiteTurn) ? '（将军！）' : '';
            elStatus.textContent = (mode === 'ai' ? (whiteTurn === myWhite ? '轮到你走棋' : '电脑思考中…') : (whiteTurn ? '白方走棋' : '黑方走棋')) + chk;
        }
        render();

        if (!finished && mode === 'ai' && whiteTurn !== myWhite) {
            setTimeout(function () {
                var aiMv = IcAi.pickMove(grid, whiteTurn, parseInt(elDiff.value, 10) || 2, flags);
                if (aiMv) applyLocal(aiMv);
            }, 300);
        }
    }

    function startLocal(vsAi) {
        online.close();
        mode = vsAi ? 'ai' : 'local';
        myWhite = true; finished = false; resetState();
        elCancel.hidden = true; elResign.disabled = false;
        elStatus.textContent = vsAi ? '你执白先行' : '白方先手';
        render();
    }

    function startOnline() {
        mode = 'online'; finished = true; resetState(); render();
        elCancel.hidden = false; elResign.disabled = true;
        if (!online.start()) { elCancel.hidden = true; mode = null; }
    }

    document.getElementById('btnLocal').addEventListener('click', function () { startLocal(false); });
    document.getElementById('btnAi').addEventListener('click', function () { startLocal(true); });
    document.getElementById('btnOnline').addEventListener('click', startOnline);
    elCancel.addEventListener('click', function () { online.cancel(); elCancel.hidden = true; elStatus.textContent = '已取消匹配'; });
    elResign.addEventListener('click', function () {
        if (finished) return;
        if (mode === 'online') { online.resign(); return; }
        finished = true; elResign.disabled = true;
        elStatus.textContent = (whiteTurn ? '白方' : '黑方') + '认输，对方获胜';
    });
    document.getElementById('btnReset').addEventListener('click', function () {
        online.close(); mode = null; finished = true; resetState(); elResign.disabled = true; elCancel.hidden = true;
        elStatus.textContent = '请选择模式开始对弈'; render();
    });

    render();
})();
