/**
 * UNO 纸牌主控（你 + 3 位 AI 完整规则：+2/+4/跳过/反转/变色/喊 UNO）
 * 参考 craigwduckett/uno-game (MIT License)。
 */
(function () {
    'use strict';

    MiniKit.back();

    var NAMES = ['你', '小明 AI', '小红 AI', '大壮 AI'];
    var elOpps = document.getElementById('oppsRow');
    var elTop = document.getElementById('topCardWrap');
    var elColorDot = document.getElementById('colorDot');
    var elHand = document.getElementById('myHand');
    var elDir = document.getElementById('dirText');
    var elTurn = document.getElementById('turnText');
    var elDeck = document.getElementById('deckCnt');
    var elLog = document.getElementById('logText');
    var elUno = document.getElementById('btnUno');
    var elModal = document.getElementById('colorModal');

    var deck, discard, hands, turn, dir, activeColor, over, pendingWild, saidUno;

    function drawOne() {
        if (!deck.length) {
            if (discard.length <= 1) return null;
            var top = discard.pop();
            deck = UnoRule.shuffle(discard);
            discard = [top];
        }
        return deck.pop();
    }

    function start() {
        deck = UnoRule.makeDeck();
        hands = [[], [], [], []];
        for (var k = 0; k < 7; k++) {
            for (var p = 0; p < 4; p++) hands[p].push(deck.pop());
        }
        var first = deck.pop();
        while (first.color === 'wild') { deck.unshift(first); first = deck.pop(); }
        discard = [first];
        activeColor = first.color;
        turn = 0;
        dir = 1;
        over = false;
        pendingWild = -1;
        saidUno = false;
        elModal.hidden = true;
        elLog.textContent = '新局开始！点击高亮手牌出牌';
        render();
    }

    function nextSeat(step) {
        return (turn + dir * (step || 1) + 40) % 4;
    }

    function playCard(seat, cardIdx, chosenColor) {
        var card = hands[seat].splice(cardIdx, 1)[0];
        discard.push(card);
        activeColor = card.color === 'wild' ? (chosenColor || 'red') : card.color;
        MiniSound.pop();

        // 检查未喊 UNO 罚摸 2 张（仅玩家）
        if (seat === 0 && hands[0].length === 1 && !saidUno) {
            elLog.textContent = '忘记先点「喊 UNO」啦！罚摸 2 张';
            for (var u = 0; u < 2; u++) { var c = drawOne(); if (c) hands[0].push(c); }
        }
        if (seat === 0) saidUno = false;

        if (hands[seat].length === 0) {
            over = true;
            elTurn.textContent = '🏆 ' + NAMES[seat] + ' 获胜！';
            elLog.textContent = NAMES[seat] + ' 清空全部手牌！';
            render();
            if (seat === 0) {
                MiniSound.win();
                if (window.MiniCelebrate) MiniCelebrate.play({ tone: 'milestone', title: 'UNO 获胜！', note: '出牌行云流水！' });
            }
            return;
        }

        var step = 1;
        var note = NAMES[seat] + ' 打出 ' + (card.color === 'wild' ? ('变' + UnoRule.CN[activeColor] + '色 ') : UnoRule.CN[card.color]) + card.val;
        if (card.val === '⇄') {
            dir *= -1;
            note += '（反转方向）';
        } else if (card.val === '⊘') {
            step = 2;
            note += '（跳过下家）';
        } else if (card.val === '+2' || card.val === '+4') {
            var target = nextSeat(1);
            var n = card.val === '+4' ? 4 : 2;
            for (var i = 0; i < n; i++) { var dc = drawOne(); if (dc) hands[target].push(dc); }
            step = 2;
            note += '（' + NAMES[target] + ' 罚摸 ' + n + ' 张并跳过）';
            MiniSound.hit();
        }
        elLog.textContent = note;
        turn = nextSeat(step);
        render();
        if (!over && turn !== 0) setTimeout(aiTurn, 720);
    }

    function aiTurn() {
        if (over || turn === 0) return;
        var top = discard[discard.length - 1];
        var hand = hands[turn];
        var idx = -1;
        for (var i = 0; i < hand.length; i++) {
            if (UnoRule.canPlay(hand[i], top, activeColor)) { idx = i; break; }
        }
        if (idx >= 0) {
            var pickColor = UnoRule.COLORS[Math.floor(Math.random() * 4)];
            if (hand[idx].color === 'wild') {
                // 优先选自己手里最多的颜色
                var cnt = { red: 0, yellow: 0, green: 0, blue: 0 };
                hand.forEach(function (c) { if (cnt[c.color] !== undefined) cnt[c.color]++; });
                pickColor = UnoRule.COLORS.slice().sort(function (a, b) { return cnt[b] - cnt[a]; })[0];
            }
            playCard(turn, idx, pickColor);
        } else {
            var drawn = drawOne();
            if (drawn) hand.push(drawn);
            elLog.textContent = NAMES[turn] + ' 摸了一张牌';
            turn = nextSeat(1);
            render();
            if (!over && turn !== 0) setTimeout(aiTurn, 720);
        }
    }

    function makeCardNode(card, playable) {
        var el = document.createElement('div');
        el.className = 'uno-card ' + card.color + (playable ? ' playable' : (turn === 0 ? ' dim' : ''));
        el.textContent = card.val;
        return el;
    }

    function render() {
        var top = discard[discard.length - 1];
        elDir.textContent = '方向：' + (dir === 1 ? '顺时针 ↻' : '逆时针 ↺');
        if (!over) elTurn.textContent = '轮到：' + NAMES[turn];
        elDeck.textContent = String(deck.length);
        elColorDot.style.background = UnoRule.HEX[activeColor];
        elUno.disabled = over || turn !== 0 || hands[0].length !== 2 || saidUno;

        elOpps.innerHTML = '';
        for (var p = 1; p <= 3; p++) {
            var box = document.createElement('div');
            box.className = 'opp-box' + (turn === p && !over ? ' turn' : '');
            box.innerHTML = '<strong>' + NAMES[p] + '</strong><br>剩余 ' + hands[p].length + ' 张' + (hands[p].length === 1 ? ' 🔥UNO!' : '');
            elOpps.appendChild(box);
        }

        elTop.innerHTML = '';
        var topNode = document.createElement('div');
        topNode.className = 'uno-card ' + top.color;
        topNode.textContent = top.val;
        elTop.appendChild(topNode);

        elHand.innerHTML = '';
        hands[0].forEach(function (card, idx) {
            var ok = !over && turn === 0 && UnoRule.canPlay(card, top, activeColor);
            var el = makeCardNode(card, ok);
            if (ok) {
                el.addEventListener('click', function () {
                    if (card.color === 'wild') {
                        pendingWild = idx;
                        elModal.hidden = false;
                    } else {
                        playCard(0, idx);
                    }
                });
            }
            elHand.appendChild(el);
        });
    }

    document.querySelectorAll('.pcol').forEach(function (btn) {
        btn.addEventListener('click', function () {
            if (pendingWild < 0) return;
            var col = btn.getAttribute('data-c');
            var idx = pendingWild;
            pendingWild = -1;
            elModal.hidden = true;
            playCard(0, idx, col);
        });
    });

    document.getElementById('btnDraw').addEventListener('click', function () {
        if (over || turn !== 0) return;
        var c = drawOne();
        if (c) hands[0].push(c);
        saidUno = false;
        MiniSound.beep(360, 0.05);
        elLog.textContent = '你摸了一张牌';
        turn = nextSeat(1);
        render();
        setTimeout(aiTurn, 720);
    });

    elUno.addEventListener('click', function () {
        saidUno = true;
        elUno.disabled = true;
        MiniSound.beep(880, 0.12);
        elLog.textContent = '📣 你大喊一声 UNO！快打出倒数第二张牌吧！';
    });

    document.getElementById('btnRestart').addEventListener('click', start);

    start();
})();
