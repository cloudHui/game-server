/** 蜘蛛纸牌（单花色畅玩版，8 组 K->A 凑齐即收） */
window.SolSpider = (function () {
    'use strict';

    var stock, cols, doneSets, sel, ctxUi;

    function init(ui) {
        ctxUi = ui;
        var deck = CardKit.makeDeck(1).concat(CardKit.makeDeck(1)); // 两副黑桃 104 张
        deck = CardKit.shuffle(deck);
        cols = [];
        for (var c = 0; c < 10; c++) {
            var n = c < 4 ? 6 : 5;
            var arr = [];
            for (var k = 0; k < n; k++) {
                var card = deck.pop();
                card.up = (k === n - 1);
                arr.push(card);
            }
            cols.push(arr);
        }
        stock = deck;
        doneSets = 0;
        sel = null;
        render();
    }

    function isRun(col, idx) {
        for (var i = idx; i < col.length - 1; i++) {
            if (!col[i].up || !col[i + 1].up || col[i].rank !== col[i + 1].rank + 1) return false;
        }
        return col[idx] && col[idx].up;
    }

    function checkComplete(col) {
        if (col.length < 13) return;
        var start = col.length - 13;
        if (col[start].rank === 13 && isRun(col, start)) {
            col.splice(start, 13);
            if (col.length) col[col.length - 1].up = true;
            doneSets++;
            MiniSound.win();
            if (doneSets >= 8) ctxUi.onWin('蜘蛛纸牌 8 组全收通关！');
        }
    }

    function render() {
        var felt = ctxUi.felt;
        felt.innerHTML = '';
        var topRow = document.createElement('div');
        topRow.className = 'top-row';
        var dealBtn = document.createElement('div');
        dealBtn.className = 'slot';
        dealBtn.style.width = '110px';
        dealBtn.style.height = '44px';
        dealBtn.style.fontSize = '13px';
        dealBtn.textContent = '发牌 (' + Math.floor(stock.length / 10) + '轮)';
        dealBtn.onclick = function () {
            if (stock.length < 10) return;
            cols.forEach(function (col) {
                var c = stock.pop(); c.up = true; col.push(c);
                checkComplete(col);
            });
            sel = null;
            MiniSound.beep(440, 0.05);
            ctxUi.addMove();
            render();
        };
        topRow.appendChild(dealBtn);

        var info = document.createElement('div');
        info.style.color = '#fef08a';
        info.style.fontWeight = '700';
        info.textContent = '已收牌组：' + doneSets + ' / 8';
        topRow.appendChild(info);
        felt.appendChild(topRow);

        var colsEl = document.createElement('div');
        colsEl.className = 'cols';
        cols.forEach(function (col, cIdx) {
            var colEl = document.createElement('div');
            colEl.className = 'col';
            colEl.style.minHeight = Math.max(240, col.length * 22 + 110) + 'px';
            if (!col.length) {
                var empty = document.createElement('div');
                empty.className = 'slot';
                empty.onclick = function () { moveTo(cIdx); };
                colEl.appendChild(empty);
            }
            col.forEach(function (card, idx) {
                var cel = CardKit.cardEl(card, sel && sel.col === cIdx && idx >= sel.idx);
                cel.style.top = (idx * 22) + 'px';
                cel.onclick = function (e) {
                    e.stopPropagation();
                    if (!card.up) return;
                    if (sel) {
                        if (sel.col === cIdx && sel.idx === idx) { sel = null; render(); return; }
                        if (moveTo(cIdx)) return;
                    }
                    if (isRun(col, idx)) { sel = { col: cIdx, idx: idx }; render(); }
                };
                colEl.appendChild(cel);
            });
            colsEl.appendChild(colEl);
        });
        felt.appendChild(colsEl);
    }

    function moveTo(targetCol) {
        if (!sel || sel.col === targetCol) return false;
        var moving = cols[sel.col].slice(sel.idx);
        var dst = cols[targetCol];
        if (dst.length && dst[dst.length - 1].rank !== moving[0].rank + 1) return false;
        cols[sel.col].splice(sel.idx);
        if (cols[sel.col].length) cols[sel.col][cols[sel.col].length - 1].up = true;
        cols[targetCol] = dst.concat(moving);
        checkComplete(cols[targetCol]);
        sel = null;
        MiniSound.pop();
        ctxUi.addMove();
        render();
        return true;
    }

    return { init: init };
})();
