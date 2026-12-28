/** 逻辑谜题馆入口调度（复用 nono / akari / flow-lights 子模块） */
(function () {
    'use strict';

    MiniKit.back();

    var elStage = document.getElementById('stage');
    var elSelect = document.getElementById('levelSelect');
    var elRule = document.getElementById('ruleText');
    var elStatus = document.getElementById('statusText');
    var elBtnMode = document.getElementById('btnMode');

    var curGame = 'nonogram';
    var curLv = 0;

    var ui = {
        setRule: function (t) { elRule.textContent = t; },
        setStatus: function (t) { elStatus.textContent = t; },
        setModeBtn: function (show, text) { elBtnMode.hidden = !show; if (text) elBtnMode.textContent = text; },
        mount: function (node) { elStage.innerHTML = ''; elStage.appendChild(node); },
        win: function (title, note) {
            elStatus.textContent = '🎉 ' + title + ' ' + note;
            MiniSound.win();
            if (window.MiniCelebrate) MiniCelebrate.play({ tone: 'success', title: title, note: note });
        }
    };

    function namesFor(game) {
        if (game === 'nonogram') return LpNono.names();
        if (game === 'akari') return LpAkari.names();
        if (game === 'flow') return LpFlowLights.flowNames();
        return LpFlowLights.lightNames();
    }

    function start() {
        var list = namesFor(curGame);
        elSelect.innerHTML = '';
        list.forEach(function (name, i) {
            var opt = document.createElement('option');
            opt.value = String(i); opt.textContent = name;
            if (i === curLv % list.length) opt.selected = true;
            elSelect.appendChild(opt);
        });
        if (curGame === 'nonogram') LpNono.init(curLv, ui);
        else if (curGame === 'akari') LpAkari.init(curLv, ui);
        else if (curGame === 'flow') LpFlowLights.initFlow(curLv, ui);
        else LpFlowLights.initLights(curLv, ui);
    }

    document.querySelectorAll('#gameTabs .tab').forEach(function (tab) {
        tab.onclick = function () {
            document.querySelectorAll('#gameTabs .tab').forEach(function (t) { t.classList.remove('active'); });
            tab.classList.add('active');
            curGame = tab.getAttribute('data-game');
            curLv = 0;
            start();
        };
    });
    elSelect.onchange = function () { curLv = parseInt(elSelect.value, 10) || 0; start(); };
    elBtnMode.onclick = function () { LpNono.toggleBrush(ui); };
    document.getElementById('btnReset').onclick = start;
    document.getElementById('btnNew').onclick = function () { curLv++; start(); };

    start();
})();
