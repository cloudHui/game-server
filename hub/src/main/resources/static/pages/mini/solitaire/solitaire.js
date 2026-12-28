/** 单人纸牌合集入口调度（经典接龙 / 蜘蛛纸牌 / 空当接龙） */
(function () {
    'use strict';

    MiniKit.back();

    var elMove = document.getElementById('moveCnt');
    var elStatus = document.getElementById('statusText');
    var elFelt = document.getElementById('felt');
    var mode = 'klondike';
    var moves = 0;

    var ui = {
        felt: elFelt,
        addMove: function () { moves++; elMove.textContent = String(moves); },
        onWin: function (title) {
            elStatus.textContent = '🎉 ' + title + '（共 ' + moves + ' 步）';
            MiniSound.win();
            if (window.MiniCelebrate) MiniCelebrate.play({ tone: 'milestone', title: title, note: '共用 ' + moves + ' 步' });
        }
    };

    function start() {
        moves = 0;
        elMove.textContent = '0';
        elStatus.textContent = '点击选中牌面再点目标位移动 · 双击顶牌可快速收牌';
        if (mode === 'klondike') SolKlondike.init(ui);
        else if (mode === 'spider') SolSpider.init(ui);
        else SolFreecell.init(ui);
    }

    document.querySelectorAll('#modeTabs .mc-tab').forEach(function (tab) {
        tab.addEventListener('click', function () {
            document.querySelectorAll('#modeTabs .mc-tab').forEach(function (t) { t.classList.remove('active'); });
            tab.classList.add('active');
            mode = tab.getAttribute('data-mode');
            start();
        });
    });
    document.getElementById('btnNew').addEventListener('click', start);

    start();
})();
