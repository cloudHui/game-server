/** 趣味分数涂色与天平比较模块 */
window.CfFraction = (function () {
    'use strict';

    var elMode, elPrompt, elStage, elScore, elFeedback, elActions;
    var score = 0, target = { num: 3, den: 4 }, slices = [];

    function pizzaSvg(den, selected, canClick, size) {
        size = size || 220;
        var r = size * 0.44, cx = size / 2, cy = size / 2, ns = 'http://www.w3.org/2000/svg';
        var svg = document.createElementNS(ns, 'svg');
        svg.setAttribute('width', size); svg.setAttribute('height', size); svg.setAttribute('viewBox', '0 0 ' + size + ' ' + size);
        for (var i = 0; i < den; i++) {
            var a1 = (i * 2 * Math.PI) / den - Math.PI / 2, a2 = ((i + 1) * 2 * Math.PI) / den - Math.PI / 2;
            var p = document.createElementNS(ns, 'path');
            p.setAttribute('d', 'M ' + cx + ' ' + cy + ' L ' + (cx + r * Math.cos(a1)) + ' ' + (cy + r * Math.sin(a1)) + ' A ' + r + ' ' + r + ' 0 ' + (a2 - a1 > Math.PI ? 1 : 0) + ' 1 ' + (cx + r * Math.cos(a2)) + ' ' + (cy + r * Math.sin(a2)) + ' Z');
            p.setAttribute('fill', selected[i] ? '#fb923c' : '#fef3c7');
            p.setAttribute('stroke', '#9a3412'); p.setAttribute('stroke-width', '3');
            if (canClick) {
                p.style.cursor = 'pointer';
                (function (idx) { p.onclick = function () { slices[idx] = !slices[idx]; renderPaint(); }; })(i);
            }
            svg.appendChild(p);
        }
        return svg;
    }

    function renderPaint() {
        elStage.innerHTML = '';
        elStage.appendChild(pizzaSvg(target.den, slices, true, 230));
        var info = document.createElement('div');
        info.className = 'frac-num';
        info.textContent = '已涂：' + slices.filter(Boolean).length + ' / ' + target.den;
        elStage.appendChild(info);
    }

    function nextQ() {
        elFeedback.textContent = '';
        if (elMode.value === 'paint') {
            elActions.hidden = false;
            var dens = [2, 3, 4, 5, 6, 8], den = dens[Math.floor(Math.random() * dens.length)];
            target = { num: 1 + Math.floor(Math.random() * (den - 1)), den: den };
            slices = new Array(den).fill(false);
            elPrompt.textContent = '请点击披萨块，涂出 ' + target.num + ' / ' + den;
            renderPaint();
        } else {
            elActions.hidden = true;
            var ds = [2, 3, 4, 6, 8], d1 = ds[Math.floor(Math.random() * ds.length)], d2 = ds[Math.floor(Math.random() * ds.length)];
            var n1 = 1 + Math.floor(Math.random() * (d1 - 1)), n2 = 1 + Math.floor(Math.random() * (d2 - 1));
            elPrompt.textContent = '观察两块披萨，比较左右分数大小！';
            elStage.innerHTML = '';
            var row = document.createElement('div'); row.className = 'compare-row';
            [[n1, d1], [n2, d2]].forEach(function (pair) {
                var card = document.createElement('div'); card.className = 'frac-card';
                card.appendChild(pizzaSvg(pair[1], Array.from({ length: pair[1] }, function (_, i) { return i < pair[0]; }), false, 150));
                card.innerHTML += '<div class="frac-num">' + pair[0] + ' / ' + pair[1] + '</div>';
                row.appendChild(card);
            });
            elStage.appendChild(row);
            var btns = document.createElement('div'); btns.className = 'cmp-btns';
            ['>', '=', '<'].forEach(function (sym) {
                var b = document.createElement('button'); b.type = 'button'; b.className = 'cmp-btn'; b.textContent = sym;
                b.onclick = function () {
                    var diff = n1 * d2 - n2 * d1, expect = diff > 0 ? '>' : (diff < 0 ? '<' : '=');
                    if (sym === expect) {
                        score++; elScore.textContent = String(score); elFeedback.textContent = '🎉 正确！' + n1 + '/' + d1 + ' ' + expect + ' ' + n2 + '/' + d2;
                        MiniSound.pop(); setTimeout(nextQ, 900);
                    } else elFeedback.textContent = '再对比一下橙色涂满的面积大小哦！';
                };
                btns.appendChild(b);
            });
            elStage.appendChild(btns);
        }
    }

    function init() {
        elMode = document.getElementById('fracMode'); elPrompt = document.getElementById('fracPrompt');
        elStage = document.getElementById('fracStage'); elScore = document.getElementById('fracScore');
        elFeedback = document.getElementById('fracFeedback'); elActions = document.getElementById('fracActions');
        document.getElementById('fracCheck').onclick = function () {
            var cnt = slices.filter(Boolean).length;
            if (cnt === target.num) {
                score++; elScore.textContent = String(score); elFeedback.textContent = '🎉 正好是 ' + target.num + '/' + target.den + '！'; MiniSound.pop();
                if (score % 5 === 0 && window.MiniCelebrate) MiniCelebrate.play({ tone: 'success', title: '分数小达人！', note: '已答对 ' + score + ' 题' });
                setTimeout(nextQ, 900);
            } else elFeedback.textContent = '当前涂了 ' + cnt + ' 份，需要涂 ' + target.num + ' 份哦！';
        };
        document.getElementById('fracNext').onclick = nextQ;
        elMode.onchange = nextQ;
        nextQ();
    }

    return { init: init };
})();
