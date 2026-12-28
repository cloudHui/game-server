/** 经典纸牌接龙（Klondike） */
window.SolKlondike = (function () {
    'use strict';

    var stock, waste, found, cols, sel, ctxUi;

    function init(ui) {
        ctxUi = ui;
        var deck = CardKit.makeDeck(4);
        cols = [[],[],[],[],[],[],[]];
        for (var c = 0; c < 7; c++) {
            for (var k = 0; k <= c; k++) {
                var card = deck.pop();
                card.up = (k === c);
                cols[c].push(card);
            }
        }
        stock = deck;
        waste = [];
        found = [[],[],[],[]];
        sel = null;
        render();
    }

    function autoFound(card, removeFn) {
        for (var f = 0; f < 4; f++) {
            var pile = found[f];
            var needRank = pile.length + 1;
            if (card.rank === needRank && (pile.length === 0 || pile[pile.length - 1].suit === card.suit)) {
                removeFn();
                pile.push(card);
                MiniSound.pop();
                ctxUi.addMove();
                checkWin();
                render();
                return true;
            }
        }
        return false;
    }

    function checkWin() {
        var total = found.reduce(function (s, p) { return s + p.length; }, 0);
        if (total === 52) ctxUi.onWin('经典接龙通关！');
    }

    function canPlaceCol(card, col) {
        if (!col.length) return card.rank === 13;
        var top = col[col.length - 1];
        return top.up && CardKit.isRed(card.suit) !== CardKit.isRed(top.suit) && card.rank === top.rank - 1;
    }

    function flipTop(col) {
        if (col.length && !col[col.length - 1].up) col[col.length - 1].up = true;
    }

    function render() {
        var felt = ctxUi.felt;
        felt.innerHTML = '';
        var topRow = document.createElement('div');
        topRow.className = 'top-row';

        // 左侧牌库 + 翻牌区
        var left = document.createElement('div');
        left.className = 'pile-group';
        var stSlot = document.createElement('div');
        stSlot.className = 'slot';
        stSlot.textContent = stock.length ? '🂠 ' + stock.length : '↻';
        stSlot.onclick = function () {
            sel = null;
            if (stock.length) {
                var c = stock.pop(); c.up = true; waste.push(c);
            } else {
                while (waste.length) { var b = waste.pop(); b.up = false; stock.push(b); }
            }
            MiniSound.beep(420, 0.04);
            ctxUi.addMove();
            render();
        };
        left.appendChild(stSlot);

        var wSlot = document.createElement('div');
        wSlot.className = 'slot';
        if (waste.length) {
            var wc = waste[waste.length - 1];
            var wel = CardKit.cardEl(wc, sel && sel.from === 'waste');
            wel.onclick = function (e) {
                e.stopPropagation();
                sel = (sel && sel.from === 'waste') ? null : { from: 'waste' };
                render();
            };
            wel.ondblclick = function (e) {
                e.stopPropagation();
                autoFound(wc, function () { waste.pop(); sel = null; });
            };
            wSlot.appendChild(wel);
        }
        left.appendChild(wSlot);
        topRow.appendChild(left);

        // 右侧 4 个收牌区
        var right = document.createElement('div');
        right.className = 'pile-group';
        found.forEach(function (pile, fIdx) {
            var fSlot = document.createElement('div');
            fSlot.className = 'slot';
            fSlot.textContent = pile.length ? '' : 'A';
            if (pile.length) fSlot.appendChild(CardKit.cardEl(pile[pile.length - 1], false));
            fSlot.onclick = function () {
                if (!sel) return;
                var card = sel.from === 'waste' ? waste[waste.length - 1]
                    : (sel.idx === cols[sel.col].length - 1 ? cols[sel.col][sel.idx] : null);
                if (!card) return;
                var need = pile.length + 1;
                if (card.rank === need && (pile.length === 0 || pile[pile.length - 1].suit === card.suit)) {
                    if (sel.from === 'waste') waste.pop();
                    else { cols[sel.col].pop(); flipTop(cols[sel.col]); }
                    pile.push(card);
                    sel = null;
                    MiniSound.pop();
                    ctxUi.addMove();
                    checkWin();
                    render();
                }
            };
            right.appendChild(fSlot);
        });
        topRow.appendChild(right);
        felt.appendChild(topRow);

        // 7 列牌阵
        var colsEl = document.createElement('div');
        colsEl.className = 'cols';
        cols.forEach(function (col, cIdx) {
            var colEl = document.createElement('div');
            colEl.className = 'col';
            colEl.style.minHeight = Math.max(220, col.length * 24 + 110) + 'px';
            if (!col.length) {
                var empty = document.createElement('div');
                empty.className = 'slot';
                empty.textContent = 'K';
                empty.onclick = function () { moveToCol(cIdx); };
                colEl.appendChild(empty);
            }
            col.forEach(function (card, idx) {
                var isSel = sel && sel.from === 'col' && sel.col === cIdx && idx >= sel.idx;
                var cel = CardKit.cardEl(card, isSel);
                cel.style.top = (idx * 24) + 'px';
                cel.onclick = function (e) {
                    e.stopPropagation();
                    if (!card.up) return;
                    if (sel) {
                        if (sel.from === 'col' && sel.col === cIdx && sel.idx === idx) { sel = null; render(); return; }
                        if (moveToCol(cIdx)) return;
                    }
                    sel = { from: 'col', col: cIdx, idx: idx };
                    render();
                };
                cel.ondblclick = function (e) {
                    e.stopPropagation();
                    if (card.up && idx === col.length - 1) {
                        autoFound(card, function () { col.pop(); flipTop(col); sel = null; });
                    }
                };
                colEl.appendChild(cel);
            });
            colsEl.appendChild(colEl);
        });
        felt.appendChild(colsEl);
    }

    function moveToCol(targetCol) {
        if (!sel) return false;
        var moving = sel.from === 'waste' ? [waste[waste.length - 1]] : cols[sel.col].slice(sel.idx);
        if (!moving.length || !canPlaceCol(moving[0], cols[targetCol])) return false;
        if (sel.from === 'waste') waste.pop();
        else { cols[sel.col].splice(sel.idx); flipTop(cols[sel.col]); }
        cols[targetCol] = cols[targetCol].concat(moving);
        sel = null;
        MiniSound.pop();
        ctxUi.addMove();
        render();
        return true;
    }

    return { init: init };
})();
