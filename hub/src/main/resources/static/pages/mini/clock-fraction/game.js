/** 认时钟与分数天平入口调度 */
(function () {
    'use strict';

    MiniKit.back();
    CfClock.init();
    CfFraction.init();

    document.querySelectorAll('.tabs .tab').forEach(function (tab) {
        tab.onclick = function () {
            var t = tab.getAttribute('data-tab');
            document.querySelectorAll('.tabs .tab').forEach(function (x) { x.classList.toggle('active', x === tab); });
            document.getElementById('panel-clock').hidden = t !== 'clock';
            document.getElementById('panel-fraction').hidden = t !== 'fraction';
        };
    });
})();
