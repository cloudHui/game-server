/**
 * 德州扑克 4 人桌主控（你 + 3 位 AI：盲注、翻牌/转牌/河牌/摊牌、弃牌/跟注/加注/全下）
 * 规则参考 ostigter/texasholdem-java。
 */
(function () {
    'use strict';

    MiniKit.back('backLink');

    var STAGES = ['翻牌前', '翻牌圈', '转牌圈', '河牌圈', '摊牌'];
    var elStage = document.getElementById('stageText');
    var elPot = document.getElementById('potText');
    var elNeed = document.getElementById('needText');
    var elAiSeats = document.getElementById('aiSeats');
    var elBoard = document.getElementById('boardCards');
    var elMsg = document.getElementById('msgLine');
    var elMyChips = document.getElementById('myChips');
    var elMyRank = document.getElementById('myRank');
    var elMyCards = document.getElementById('myCards');
    var btnFold = document.getElementById('btnFold');
    var btnCall = document.getElementById('btnCall');
    var btnRaise = document.getElementById('btnRaise');
    var btnAllin = document.getElementById('btnAllin');
    var btnDeal = document.getElementById('btnDeal');

    var savedChips = parseInt(MiniKit.get('texas_chips') || '1000', 10);
    var players = [
        { name: '你', chips: Math.max(200, savedChips), cards: [], bet: 0, folded: false, allin: false, acted: false },
        { name: '稳健汤姆', chips: 1000, cards: [], bet: 0, folded: false, allin: false, acted: false, style: 0.45 },
        { name: '激进露西', chips: 1000, cards: [], bet: 0, folded: false, allin: false, acted: false, style: 0.72 },
        { name: '老练杰克', chips: 1000, cards: [], bet: 0, folded: false, allin: false, acted: false, style: 0.58 }
    ];

    var deck = [], board = [], pot = 0, curBet = 0, stage = -1, dealer = 0, turn = 0, inHand = false;

    function makeDeck() {
        var d = [];
        for (var i = 0; i < 52; i++) d.push(i);
        return MiniKit.shuffle(d);
    }

    function commitBet(p, amt) {
        var real = Math.min(p.chips, Math.max(0, amt));
        p.chips -= real;
        p.bet += real;
        pot += real;
        if (p.chips === 0) p.allin = true;
        if (p.bet > curBet) curBet = p.bet;
    }

    function dealNewHand() {
        if (players[0].chips < 20) players[0].chips = 1000;
        for (var i = 1; i < 4; i++) if (players[i].chips < 20) players[i].chips = 1000;

        deck = makeDeck();
        board = [];
        pot = 0;
        curBet = 0;
        stage = 0;
        inHand = true;
        dealer = (dealer + 1) % 4;

        players.forEach(function (p) {
            p.cards = [deck.pop(), deck.pop()];
            p.bet = 0; p.folded = false; p.allin = false; p.acted = false;
        });

        commitBet(players[(dealer + 1) % 4], 10);
        commitBet(players[(dealer + 2) % 4], 20);
        turn = (dealer + 3) % 4;
        elMsg.textContent = '新一手发牌完成！请做出决策';
        MiniSound.beep(480, 0.06);
        render();
        if (turn !== 0) setTimeout(aiAct, 620);
    }

    function activePlayers() {
        return players.filter(function (p) { return !p.folded; });
    }

    function roundComplete() {
        var act = activePlayers();
        if (act.length <= 1) return true;
        return act.every(function (p) { return p.allin || (p.acted && p.bet === curBet); });
    }

    function advanceTurnOrStage() {
        var act = activePlayers();
        if (act.length === 1) {
            finishHand(act);
            return;
        }
        if (roundComplete()) {
            players.forEach(function (p) { p.bet = 0; p.acted = false; });
            curBet = 0;
            stage++;
            if (stage === 1) board.push(deck.pop(), deck.pop(), deck.pop());
            else if (stage === 2 || stage === 3) board.push(deck.pop());
            else { finishHand(act); return; }

            var canAct = act.filter(function (p) { return !p.allin; });
            if (canAct.length <= 1) {
                render();
                setTimeout(advanceTurnOrStage, 520);
                return;
            }
            turn = (dealer + 1) % 4;
            while (players[turn].folded || players[turn].allin) turn = (turn + 1) % 4;
            render();
            if (turn !== 0) setTimeout(aiAct, 620);
            return;
        }
        do { turn = (turn + 1) % 4; } while (players[turn].folded || players[turn].allin);
        render();
        if (turn !== 0) setTimeout(aiAct, 620);
    }

    function finishHand(survivors) {
        inHand = false;
        stage = 4;
        while (board.length < 5) board.push(deck.pop());

        var bestScore = -1;
        var winners = [];
        var rankName = '';
        if (survivors.length === 1) {
            winners = [survivors[0]];
            rankName = '其余玩家弃牌';
        } else {
            survivors.forEach(function (p) {
                var ev = TexasEval.evaluate(p.cards.concat(board));
                p.lastRank = ev.name;
                if (ev.score > bestScore) { bestScore = ev.score; winners = [p]; rankName = ev.name; }
                else if (ev.score === bestScore) { winners.push(p); }
            });
        }
        var share = Math.floor(pot / winners.length);
        winners.forEach(function (w) { w.chips += share; });
        MiniKit.set('texas_chips', String(players[0].chips));

        var wNames = winners.map(function (w) { return w.name; }).join(' & ');
        elMsg.textContent = '🏆 ' + wNames + ' 赢得底池 ' + pot + '（' + rankName + '）！';
        if (winners.indexOf(players[0]) >= 0) {
            MiniSound.win();
            if (window.MiniCelebrate) MiniCelebrate.play({ tone: 'milestone', title: '拿下底池！', note: rankName + ' · +' + share });
        }
        render();
    }

    function aiAct() {
        if (!inHand || turn === 0) return;
        var p = players[turn];
        var need = curBet - p.bet;
        // 简单而拟真的牌力评估
        var strength = 0.35;
        if (board.length >= 3) {
            var ev = TexasEval.evaluate(p.cards.concat(board));
            strength = Math.min(0.98, 0.25 + ev.tier * 0.16);
        } else {
            var r1 = (p.cards[0] % 13) + 2, r2 = (p.cards[1] % 13) + 2;
            strength = (r1 === r2 ? 0.72 : 0.3) + (Math.max(r1, r2) / 28);
        }
        var roll = Math.random();
        if (need > 0 && strength < 0.42 && need > 40 && roll > p.style) {
            p.folded = true;
            elMsg.textContent = p.name + ' 选择弃牌';
        } else if (strength > 0.72 && curBet < 120 && p.chips > need + 40 && roll < p.style) {
            commitBet(p, need + 40);
            players.forEach(function (o) { if (o !== p) o.acted = false; });
            elMsg.textContent = p.name + ' 加注到 ' + curBet;
        } else {
            commitBet(p, need);
            elMsg.textContent = p.name + (need === 0 ? ' 过牌' : (' 跟注 ' + need));
        }
        p.acted = true;
        MiniSound.beep(380, 0.04);
        advanceTurnOrStage();
    }

    function myAct(type) {
        if (!inHand || turn !== 0) return;
        var p = players[0], need = curBet - p.bet;
        if (type === 'fold') {
            p.folded = true;
            elMsg.textContent = '你选择了弃牌';
        } else if (type === 'call') {
            commitBet(p, need);
            elMsg.textContent = need === 0 ? '你选择过牌' : ('你跟注 ' + need);
        } else if (type === 'raise') {
            commitBet(p, need + 40);
            players.forEach(function (o) { if (o !== p) o.acted = false; });
            elMsg.textContent = '你加注到 ' + curBet;
        } else if (type === 'allin') {
            var before = curBet;
            commitBet(p, p.chips);
            if (curBet > before) players.forEach(function (o) { if (o !== p) o.acted = false; });
            elMsg.textContent = '🔥 你选择了全下 All-in！';
        }
        p.acted = true;
        MiniSound.pop();
        advanceTurnOrStage();
    }

    function cardNode(code, hidden, small) {
        var el = document.createElement('div');
        if (hidden) {
            el.className = 'pcard back' + (small ? ' sm' : '');
            return el;
        }
        var info = TexasEval.cardText(code);
        el.className = 'pcard ' + (info.red ? 'red' : 'black') + (small ? ' sm' : '');
        el.textContent = info.text;
        return el;
    }

    function render() {
        elStage.textContent = stage < 0 ? '等待开局' : STAGES[stage];
        elPot.textContent = String(pot);
        var need = Math.max(0, curBet - players[0].bet);
        elNeed.textContent = String(need);
        elMyChips.textContent = String(players[0].chips);

        var myTurn = inHand && turn === 0;
        btnFold.disabled = !myTurn;
        btnCall.disabled = !myTurn;
        btnCall.textContent = need === 0 ? '过牌' : ('跟注 ' + Math.min(need, players[0].chips));
        btnRaise.disabled = !myTurn || players[0].chips <= need;
        btnAllin.disabled = !myTurn || players[0].chips <= 0;
        btnDeal.disabled = inHand;

        // 公共牌
        elBoard.innerHTML = '';
        board.forEach(function (c) { elBoard.appendChild(cardNode(c, false, false)); });

        // 自己手牌与牌型提示
        elMyCards.innerHTML = '';
        players[0].cards.forEach(function (c) { elMyCards.appendChild(cardNode(c, false, false)); });
        if (players[0].cards.length && board.length >= 3) {
            elMyRank.textContent = '当前成牌：' + TexasEval.evaluate(players[0].cards.concat(board)).name;
        } else {
            elMyRank.textContent = '';
        }

        // 3 个 AI 座位
        elAiSeats.innerHTML = '';
        for (var i = 1; i <= 3; i++) {
            var p = players[i];
            var box = document.createElement('div');
            box.className = 'seat' + (inHand && turn === i ? ' active' : '') + (p.folded ? ' folded' : '');
            box.innerHTML = '<strong>' + p.name + '</strong><br>筹码 ' + p.chips + (p.bet > 0 ? (' · 注 ' + p.bet) : '') + (p.folded ? ' (弃)' : '');
            var cRow = document.createElement('div');
            cRow.className = 'seat-cards';
            var reveal = !inHand && stage === 4 && !p.folded;
            p.cards.forEach(function (c) { cRow.appendChild(cardNode(c, !reveal, true)); });
            box.appendChild(cRow);
            elAiSeats.appendChild(box);
        }
    }

    btnFold.addEventListener('click', function () { myAct('fold'); });
    btnCall.addEventListener('click', function () { myAct('call'); });
    btnRaise.addEventListener('click', function () { myAct('raise'); });
    btnAllin.addEventListener('click', function () { myAct('allin'); });
    btnDeal.addEventListener('click', dealNewHand);
    document.getElementById('btnRebuy').addEventListener('click', function () {
        if (inHand) return;
        players[0].chips = Math.max(players[0].chips, 1000);
        MiniKit.set('texas_chips', String(players[0].chips));
        elMsg.textContent = '已补足筹码至 1000！';
        render();
    });

    render();
})();
