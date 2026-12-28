/** 音乐启蒙实验室入口（音阶定义 + 三模式 Tab 切换） */
(function () {
    'use strict';

    MiniKit.back();

    var SCALE = [
        { name: 'C5', freq: 523.25, color: '#ef4444' },
        { name: 'B4', freq: 493.88, color: '#f97316' },
        { name: 'A4', freq: 440.00, color: '#f59e0b' },
        { name: 'G4', freq: 392.00, color: '#84cc16' },
        { name: 'F4', freq: 349.23, color: '#10b981' },
        { name: 'E4', freq: 329.63, color: '#06b6d4' },
        { name: 'D4', freq: 293.66, color: '#3b82f6' },
        { name: 'C4', freq: 261.63, color: '#8b5cf6' }
    ];

    MlSong.init(SCALE);
    MlDrawRhythm.init(SCALE);

    document.querySelectorAll('.tabs .tab').forEach(function (tab) {
        tab.onclick = function () {
            MlSong.stop();
            MlDrawRhythm.stopAll();
            var target = tab.getAttribute('data-tab');
            document.querySelectorAll('.tabs .tab').forEach(function (t) { t.classList.toggle('active', t === tab); });
            ['song', 'draw', 'rhythm'].forEach(function (name) {
                document.getElementById('panel-' + name).hidden = name !== target;
            });
            if (target === 'draw') MlDrawRhythm.redraw();
        };
    });
})();
