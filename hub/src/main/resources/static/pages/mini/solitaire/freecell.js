/** 空当接龙（FreeCell：4 个中转空当 + 4 个收牌区 + 8 列全明牌） */
window.SolFreecell = (function () {
    'use strict';

    var free, found, cols, sel, ctxUi;

    function init(ui) {
        ctxUi = ui;
        var deck = CardKit.makeDeck(4);
        deck.forEach(function (c) { c.up = true; });
        cols = [[],[],[],[],[],[],[],[]];
        deck.forEach(function (c, i) { cols[i % 8].push(c); });
        free = [null, null, null, null];
        found = [[],[],[],[]];
        sel = null;
        render();
    }

    function autoFound(card, removeFn) {
        for (var f = 0; f < 4; f++) {
            var p = found[f];
            if (card.rank === p.length + 1 && (p.length === 0 || p[p.length - 1].suit === card.suit)) {
                removeFn();
                p.push(card);
                MiniSound.pop();
                ctxUi.addMove();
                if (found.reduce(function (s, a) { return s + a.length; }, 0) === 52) ctxUi.onWin('空当接龙通关！');
                render();
                return true;
            }
        }
        return false;
    }

    function getSelectedCard() {
        if (!sel) return null;
        if (sel.from === 'free') return free[sel.slot];
        var col = cols[sel.col];
        return col.length ? col[col.length - 1] : null;
    }

    function popSelected() {
        if (sel.from === 'free') { var c = free[sel.slot]; free[sel.slot] = null; return c; }
        return cols[sel.col].pop();
    }

    function render() {
        var felt = ctxUi.felt;
        felt.innerHTML = '';
        var topRow = document.createElement('div');
        topRow.className = 'top-row';

        var left = document.createElement('div');
        left.className = 'pile-group';
        free.forEach(function (fc, idx) {
            var slot = document.createElement('div');
            slot.className = 'slot';
            slot.textContent = fc ? '' : '空';
            if (fc) {
                var cel = CardKit.cardEl(fc, sel && sel.from === 'free' && sel.slot === idx);
                cel.ondblclick = function (e) { e.stopPropagation(); autoFound(fc, function () { free[idx] = null; sel = null; }); };
                slot.appendChild(cel);
            }
            slot.onclick = function () {
                if (!fc && sel) {
                    free[idx] = popSelected(); sel = null; MiniSound.pop(); ctxUi.addMove(); render();
                } else if (fc) {
                    sel = (sel && sel.from === 'free' && sel.slot === idx) ? null : { from: 'free', slot: idx };
                    render();
                }
            };
            left.appendChild(slot);
        });
        topRow.appendChild(left);

        var right = document.createElement('div');
        right.className = 'pile-group';
        found.forEach(function (pile) {
            var slot = document.createElement('div');
            slot.className = 'slot';
            slot.textContent = pile.length ? '' : 'A';
            if (pile.length) slot.appendChild(CardKit.cardEl(pile[pile.length - 1], false));
            slot.onclick = function () {
                var card = getSelectedCard();
                if (!card) return;
                if (card.rank === pile.length + 1 && (pile.length === 0 || pile[pile.length - 1].suit === card.suit)) {
                    pile.push(popSelected()); sel = null; MiniSound.pop(); ctxUi.addMove();
                    if (found.reduce(function (s, a) { return s + a.length; }, 0) === 52) ctxUi.onWin('空当接龙通关！');
                    render();
                }
            };
            right.appendChild(slot);
        });
        topRow.appendChild(right);
        felt.appendChild(topRow);

        var colsEl = document.createElement('div');
        colsEl.className = 'cols';
        cols.forEach(function (col, cIdx) {
            var colEl = document.createElement('div');
            colEl.className = 'col';
            colEl.style.minHeight = Math.max(240, col.length * 24 + 110) + 'px';
            if (!col.length) {
                var emp = document.createElement('div');
                emp.className = 'slot';
                emp.onclick = function () { moveToCol(cIdx); };
                colEl.appendChild(emp);
            }
            col.forEach(function (card, idx) {
                var isTop = idx === col.length - 1;
                var cel = CardKit.cardEl(card, isTop && sel && sel.from === 'col' && sel.col === cIdx);
                cel.style.top = (idx * 24) + 'px';
                cel.onclick = function (e) {
                    e.stopPropagation();
                    if (!isTop) return;
                    if (sel) {
                        if (sel.from === 'col' && sel.col === cIdx) { sel = null; render(); return; }
                        if (moveToCol(cIdx)) return;
                    }
                    sel = { from: 'col', col: cIdx };
                    render();
                };
                cel.ondblclick = function (e) {
                    e.stopPropagation();
                    if (isTop) autoFound(card, function () { col.pop(); sel = null; });
                };
                colEl.appendChild(cel);
            });
            colsEl.appendChild(colEl);
        });
        felt.appendChild(colsEl);
    }

    function moveToCol(targetCol) {
        var card = getSelectedCard();
        if (!card) return false;
        var dst = cols[targetCol];
        if (dst.length) {
            var top = dst[dst.length - 1];
            if (CardKit.isRed(card.suit) === CardKit.isRed(top.suit) || card.rank !== top.rank - 1) return false;
        }
        dst.push(popSelected());
        sel = null;
        MiniSound.pop();
        ctxUi.addMove();
        render();
        return true;
    }

    return { init: init };
})();
