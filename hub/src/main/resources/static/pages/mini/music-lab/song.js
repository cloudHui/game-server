/** 旋律积木（Song Maker）模块，复用 MiniSound.note / drum */
window.MlSong = (function () {
    'use strict';

    var COLS = 16, ROWS = 10;
    var mat = [], timer = null, step = -1, scale = [];
    var elGrid, elPlay, elInst, elBpm, elBpmVal;

    function init(sc) {
        scale = sc;
        elGrid = document.getElementById('songGrid');
        elPlay = document.getElementById('songPlay');
        elInst = document.getElementById('songInst');
        elBpm = document.getElementById('songBpm');
        elBpmVal = document.getElementById('songBpmVal');
        for (var r = 0; r < ROWS; r++) mat.push(new Array(COLS).fill(false));

        elPlay.onclick = function () { timer ? stop() : start(); };
        elBpm.oninput = function () { elBpmVal.textContent = elBpm.value; if (timer) start(); };
        document.getElementById('songDemo').onclick = loadDemo;
        document.getElementById('songClear').onclick = function () { mat.forEach(function (r) { r.fill(false); }); render(); };
        loadDemo();
    }

    function render() {
        elGrid.innerHTML = '';
        for (var r = 0; r < ROWS; r++) {
            for (var c = 0; c < COLS; c++) {
                (function (rr, cc) {
                    var btn = document.createElement('button');
                    btn.type = 'button';
                    btn.className = 'scell' + (Math.floor(cc / 4) % 2 ? ' beat-alt' : '') + (rr === 8 ? ' drum-row' : '') + (cc === step ? ' playing-col' : '');
                    if (mat[rr][cc]) {
                        btn.style.background = rr < 8 ? scale[rr].color : (rr === 8 ? '#0f172a' : '#f59e0b');
                        btn.style.color = '#fff';
                        btn.textContent = rr < 8 ? '♪' : (rr === 8 ? '●' : '▲');
                    }
                    btn.onclick = function () {
                        mat[rr][cc] = !mat[rr][cc];
                        if (mat[rr][cc]) {
                            if (rr < 8) MiniSound.note(scale[rr].freq, elInst.value, 0.28);
                            else MiniSound.drum(rr === 8 ? 'kick' : 'snare');
                        }
                        render();
                    };
                    elGrid.appendChild(btn);
                })(r, c);
            }
        }
    }

    function stop() {
        if (timer) { clearInterval(timer); timer = null; }
        step = -1;
        elPlay.textContent = '▶ 播放';
        elPlay.classList.remove('playing');
        render();
    }

    function start() {
        stop();
        var ms = Math.round(60000 / (parseInt(elBpm.value, 10) || 115) / 2);
        elPlay.textContent = '⏹ 停止';
        elPlay.classList.add('playing');
        step = 0;
        function tick() {
            for (var r = 0; r < 8; r++) if (mat[r][step]) MiniSound.note(scale[r].freq, elInst.value, 0.3);
            if (mat[8][step]) MiniSound.drum('kick');
            if (mat[9][step]) MiniSound.drum('snare');
            render();
            step = (step + 1) % COLS;
        }
        tick();
        timer = setInterval(tick, ms);
    }

    function loadDemo() {
        mat.forEach(function (r) { r.fill(false); });
        [[7,0],[7,2],[3,4],[3,6],[2,8],[2,10],[3,12],[4,14]].forEach(function (m) { mat[m[0]][m[1]] = true; });
        [0,4,8,12].forEach(function (c) { mat[8][c] = true; });
        [2,6,10,14].forEach(function (c) { mat[9][c] = true; });
        render();
    }

    return { init: init, stop: stop };
})();
