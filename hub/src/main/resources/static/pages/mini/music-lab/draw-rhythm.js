/** 画画作曲（Kandinsky）与节拍鼓机（Rhythm）合并轻量模块 */
window.MlDrawRhythm = (function () {
    'use strict';

    var INSTS = [
        { color: '#ef4444', inst: 'marimba' },
        { color: '#3b82f6', inst: 'piano' },
        { color: '#22c55e', inst: 'synth' },
        { color: '#f59e0b', inst: 'bell' }
    ];
    var DRUMS = [
        { key: 'kick', label: '🥁 底鼓' },
        { key: 'snare', label: '🪘 军鼓' },
        { key: 'hihat', label: '🔔 踩镲' },
        { key: 'clap', label: '👏 拍手' }
    ];

    var scale = [], canvas, ctx, instIdx = 0, strokes = [], cur = null, scanX = -1, playing = false, raf = 0, elPlay;
    var rMat = [], rTimer = null, rStep = -1, elRBoard, elRPlay;

    function pt(e) {
        var r = canvas.getBoundingClientRect();
        return { x: ((e.clientX - r.left) / r.width) * canvas.width, y: ((e.clientY - r.top) / r.height) * canvas.height };
    }

    function redraw() {
        ctx.clearRect(0, 0, canvas.width, canvas.height);
        ctx.strokeStyle = 'rgba(245,158,11,0.16)'; ctx.lineWidth = 1;
        for (var y = 60; y < canvas.height; y += 60) { ctx.beginPath(); ctx.moveTo(0, y); ctx.lineTo(canvas.width, y); ctx.stroke(); }
        strokes.forEach(function (st) {
            if (!st.pts.length) return;
            ctx.strokeStyle = INSTS[st.instIdx].color; ctx.lineWidth = 7; ctx.lineCap = 'round'; ctx.lineJoin = 'round';
            ctx.beginPath();
            st.pts.forEach(function (p, i) { i === 0 ? ctx.moveTo(p.x, p.y) : ctx.lineTo(p.x, p.y); });
            ctx.stroke();
        });
        if (scanX >= 0) {
            ctx.strokeStyle = '#8b5cf6'; ctx.lineWidth = 3;
            ctx.beginPath(); ctx.moveTo(scanX, 0); ctx.lineTo(scanX, canvas.height); ctx.stroke();
        }
    }

    function stopDraw() {
        playing = false; if (raf) cancelAnimationFrame(raf); scanX = -1;
        elPlay.textContent = '▶ 演奏画作'; elPlay.classList.remove('playing');
        redraw();
    }

    function stopRhythm() {
        if (rTimer) { clearInterval(rTimer); rTimer = null; }
        rStep = -1; elRPlay.textContent = '▶ 播放节奏'; elRPlay.classList.remove('playing');
        renderRhythm();
    }

    function applyPreset(name) {
        rMat.forEach(function (row) { row.fill(false); });
        if (name === 'pop') { [0,4].forEach(function(c){rMat[0][c]=true;}); [2,6].forEach(function(c){rMat[1][c]=true;}); [0,1,2,3,4,5,6,7].forEach(function(c){rMat[2][c]=true;}); rMat[3][6]=true; }
        else if (name === 'march') { [0,2,4,6].forEach(function(c){rMat[0][c]=true;}); [1,3,5,6,7].forEach(function(c){rMat[1][c]=true;}); }
        else if (name === 'waltz') { [0,3,6].forEach(function(c){rMat[0][c]=true;}); [1,2,4,5,7].forEach(function(c){rMat[2][c]=true;}); [2,5].forEach(function(c){rMat[3][c]=true;}); }
        renderRhythm();
    }

    function renderRhythm() {
        elRBoard.innerHTML = '';
        DRUMS.forEach(function (d, rIdx) {
            var row = document.createElement('div'); row.className = 'r-row';
            var lbl = document.createElement('div'); lbl.className = 'r-label'; lbl.textContent = d.label;
            row.appendChild(lbl);
            for (var c = 0; c < 8; c++) {
                (function (rr, cc) {
                    var btn = document.createElement('button');
                    btn.type = 'button';
                    btn.className = 'rdot' + (rMat[rr][cc] ? ' on' : '') + (cc === rStep ? ' cur' : '');
                    btn.textContent = rMat[rr][cc] ? '★' : String(cc + 1);
                    btn.onclick = function () { rMat[rr][cc] = !rMat[rr][cc]; if (rMat[rr][cc]) MiniSound.drum(DRUMS[rr].key); renderRhythm(); };
                    row.appendChild(btn);
                })(rIdx, c);
            }
            elRBoard.appendChild(row);
        });
    }

    function init(sc) {
        scale = sc;
        canvas = document.getElementById('drawCanvas'); ctx = canvas.getContext('2d');
        elPlay = document.getElementById('drawPlay');
        elRBoard = document.getElementById('rhythmBoard'); elRPlay = document.getElementById('rhythmPlay');
        rMat = DRUMS.map(function () { return new Array(8).fill(false); });

        canvas.onpointerdown = function (e) {
            e.preventDefault(); var p = pt(e);
            cur = { instIdx: instIdx, pts: [p] }; strokes.push(cur);
            MiniSound.note(scale[Math.min(7, Math.max(0, Math.floor((p.y / canvas.height) * 8)))].freq, INSTS[instIdx].inst, 0.22);
            redraw();
        };
        canvas.onpointermove = function (e) { if (cur) { cur.pts.push(pt(e)); redraw(); } };
        window.addEventListener('pointerup', function () { cur = null; });

        document.querySelectorAll('#drawColors .cdot').forEach(function (dot) {
            dot.onclick = function () {
                document.querySelectorAll('#drawColors .cdot').forEach(function (d) { d.classList.remove('active'); });
                dot.classList.add('active'); instIdx = parseInt(dot.getAttribute('data-inst'), 10);
            };
        });
        elPlay.onclick = function () {
            if (playing) { stopDraw(); return; }
            playing = true; scanX = 0; var hit = {};
            elPlay.textContent = '⏹ 停止'; elPlay.classList.add('playing');
            (function step() {
                if (!playing) return;
                var prev = scanX; scanX += 3.5;
                strokes.forEach(function (st, si) {
                    st.pts.forEach(function (p) {
                        var k = si + ':' + Math.floor(p.x / 26);
                        if (!hit[k] && p.x >= prev && p.x <= scanX) {
                            hit[k] = true;
                            MiniSound.note(scale[Math.min(7, Math.max(0, Math.floor((p.y / canvas.height) * 8)))].freq, INSTS[st.instIdx].inst, 0.28);
                        }
                    });
                });
                redraw();
                if (scanX >= canvas.width) stopDraw(); else raf = requestAnimationFrame(step);
            })();
        };
        document.getElementById('drawUndo').onclick = function () { strokes.pop(); redraw(); };
        document.getElementById('drawClear').onclick = function () { strokes = []; redraw(); };

        elRPlay.onclick = function () {
            if (rTimer) { stopRhythm(); return; }
            elRPlay.textContent = '⏹ 停止'; elRPlay.classList.add('playing'); rStep = 0;
            function tick() { DRUMS.forEach(function (d, i) { if (rMat[i][rStep]) MiniSound.drum(d.key); }); renderRhythm(); rStep = (rStep + 1) % 8; }
            tick(); rTimer = setInterval(tick, 240);
        };
        document.getElementById('rhythmPreset').onchange = function (e) { applyPreset(e.target.value); };
        document.getElementById('rhythmClear').onclick = function () { applyPreset('empty'); };

        applyPreset('pop'); redraw();
    }

    return { init: init, stopAll: function () { stopDraw(); stopRhythm(); }, redraw: redraw };
})();
