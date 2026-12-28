/**
 * 自由钢琴 · AutoPiano 离线版
 * 简谱曲库改编自 WarpPrism/AutoPiano (MIT License)，音色使用 Web Audio API 多谐波泛音合成。
 */
(function () {
    'use strict';

    MiniKit.back();

    var WHITE_W = 44;
    var NAMES = ['C', 'C#', 'D', 'D#', 'E', 'F', 'F#', 'G', 'G#', 'A', 'A#', 'B'];
    var SOLFEGE = { 'C': '1', 'D': '2', 'E': '3', 'F': '4', 'G': '5', 'A': '6', 'B': '7' };
    var KEY_BINDS = {
        // C3 ~ B3 (低音)
        48: 'Z', 50: 'X', 52: 'C', 53: 'V', 55: 'B', 57: 'N', 59: 'M',
        // C4 ~ B4 (中音)
        60: 'A', 61: 'W', 62: 'S', 63: 'E', 64: 'D', 65: 'F', 66: 'T', 67: 'G', 68: 'Y', 69: 'H', 70: 'U', 71: 'J',
        // C5 ~ B5 (高音)
        72: 'K', 73: 'O', 74: 'L', 75: 'P', 76: 'Q', 77: 'R', 79: 'I', 81: '1', 83: '2'
    };

    var elPiano = document.getElementById('piano');
    var elSongSelect = document.getElementById('songSelect');
    var elSheetTitle = document.getElementById('sheetTitle');
    var elSheetNotes = document.getElementById('sheetNotes');
    var elChkLabels = document.getElementById('chkLabels');

    var keyEls = {};
    var bindToMidi = {};

    function playPiano(midi, vel) { MiniSound.piano(midi, vel); }

    function flashKey(midi, dur) {
        var el = keyEls[midi];
        if (!el) return;
        el.classList.add('active');
        setTimeout(function () { el.classList.remove('active'); }, dur || 220);
    }

    function buildKeyboard() {
        elPiano.innerHTML = '';
        var whiteIndex = 0;
        for (var midi = 48; midi <= 83; midi++) {
            var note = NAMES[midi % 12];
            var oct = Math.floor(midi / 12) - 1;
            var isBlack = note.indexOf('#') >= 0;
            var btn = document.createElement('button');
            btn.type = 'button';
            btn.className = isBlack ? 'bkey' : 'wkey';

            if (!isBlack) {
                btn.style.left = (whiteIndex * WHITE_W) + 'px';
                whiteIndex++;
            } else {
                btn.style.left = (whiteIndex * WHITE_W - 14) + 'px';
            }

            var sol = SOLFEGE[note] || note;
            var dotMark = oct === 5 ? '̇' : (oct === 3 ? '̣' : '');
            var bind = KEY_BINDS[midi] || '';
            if (bind) bindToMidi[bind.toLowerCase()] = midi;

            btn.innerHTML = '<span class="k-solfege">' + sol + dotMark + '</span><span class="k-bind">' + bind + '</span>';
            (function (m) {
                btn.addEventListener('pointerdown', function (e) {
                    e.preventDefault();
                    triggerUserKey(m);
                });
            })(midi);

            keyEls[midi] = btn;
            elPiano.appendChild(btn);
        }
        elPiano.style.width = (whiteIndex * WHITE_W) + 'px';
    }

    /** 解析 AutoPiano 简谱记号如 '1<(0.5)' / '5>(1)' / '0(0.5)' */
    var MAJOR_OFFSETS = { 1: 0, 2: 2, 3: 4, 4: 5, 5: 7, 6: 9, 7: 11 };
    var STEP_SHIFT = { C: 0, D: 2, E: 4, F: 5, G: 7, A: 9, B: 11 };

    function parseToken(raw, stepKey) {
        var m = String(raw).trim().match(/^([0-7])([<>]*)\(([\d.]+)\)/);
        if (!m) return null;
        var deg = parseInt(m[1], 10);
        var mods = m[2] || '';
        var beats = parseFloat(m[3]) || 1;
        if (deg === 0) return { rest: true, beats: beats, label: '0' };
        var oct = 4;
        for (var i = 0; i < mods.length; i++) {
            if (mods[i] === '<') oct++;
            else if (mods[i] === '>') oct--;
        }
        var shift = STEP_SHIFT[stepKey] || 0;
        var midi = (oct + 1) * 12 + MAJOR_OFFSETS[deg] + shift;
        while (midi < 48) midi += 12;
        while (midi > 83) midi -= 12;
        var label = String(deg) + (oct > 4 ? '⁺' : (oct < 4 ? '₋' : ''));
        return { rest: false, midi: midi, beats: beats, label: label };
    }

    var songs = window.PIANO_SONGS || [];
    songs.forEach(function (s, idx) {
        var opt = document.createElement('option');
        opt.value = String(idx);
        opt.textContent = s.name + ' (' + (s.step || 'C') + '调)';
        elSongSelect.appendChild(opt);
    });

    var autoTimers = [];
    var teachActive = false;
    var teachNotes = [];
    var teachIdx = 0;

    function clearGuides() {
        Object.keys(keyEls).forEach(function (m) { keyEls[m].classList.remove('guide'); });
    }

    function stopAll() {
        autoTimers.forEach(clearTimeout);
        autoTimers = [];
        teachActive = false;
        clearGuides();
        elSheetTitle.textContent = '已停止 · 点击琴键自由弹奏或重新开始';
    }

    function renderSheet(parsedList, activeIdx) {
        elSheetNotes.innerHTML = '';
        var start = Math.max(0, activeIdx - 8);
        var end = Math.min(parsedList.length, start + 36);
        for (var i = start; i < end; i++) {
            var sp = document.createElement('span');
            sp.className = 'snote' + (i < activeIdx ? ' done' : (i === activeIdx ? ' active' : ''));
            sp.textContent = parsedList[i].label;
            elSheetNotes.appendChild(sp);
        }
    }

    function startAutoPlay() {
        stopAll();
        var song = songs[parseInt(elSongSelect.value, 10) || 0];
        if (!song) return;
        var beatMs = 60000 / (song.speed || 95);
        var main = song.mainTrack.map(function (t) { return parseToken(t, song.step); }).filter(Boolean);
        var back = (song.backingTrack || []).map(function (t) { return parseToken(t, song.step); }).filter(Boolean);

        elSheetTitle.textContent = '🎶 正在自动演奏：《' + song.name + '》';
        var tMain = 0;
        main.forEach(function (n, idx) {
            var id = setTimeout(function () {
                if (!n.rest) {
                    playPiano(n.midi, 1);
                    flashKey(n.midi, Math.max(150, n.beats * beatMs * 0.8));
                }
                renderSheet(main, idx);
            }, tMain);
            autoTimers.push(id);
            tMain += n.beats * beatMs;
        });

        var tBack = 0;
        back.forEach(function (n) {
            var id2 = setTimeout(function () {
                if (!n.rest) playPiano(n.midi, 0.55);
            }, tBack);
            autoTimers.push(id2);
            tBack += n.beats * beatMs;
        });

        autoTimers.push(setTimeout(function () {
            elSheetTitle.textContent = '✨ 《' + song.name + '》演奏完成！';
        }, tMain + 400));
    }

    function highlightTeachTarget() {
        clearGuides();
        if (!teachActive || teachIdx >= teachNotes.length) {
            teachActive = false;
            elSheetTitle.textContent = '🎉 太棒了！你已完整弹完这首曲子！';
            return;
        }
        var cur = teachNotes[teachIdx];
        if (keyEls[cur.midi]) {
            keyEls[cur.midi].classList.add('guide');
            keyEls[cur.midi].scrollIntoView({ behavior: 'smooth', inline: 'center', block: 'nearest' });
        }
        renderSheet(teachNotes, teachIdx);
    }

    function startTeachMode() {
        stopAll();
        var song = songs[parseInt(elSongSelect.value, 10) || 0];
        if (!song) return;
        teachNotes = song.mainTrack
            .map(function (t) { return parseToken(t, song.step); })
            .filter(function (n) { return n && !n.rest; });
        teachIdx = 0;
        teachActive = true;
        elSheetTitle.textContent = '🎓 跟弹模式：《' + song.name + '》— 请按下金色高亮琴键！';
        highlightTeachTarget();
    }

    function triggerUserKey(midi) {
        playPiano(midi, 1);
        flashKey(midi, 200);
        if (teachActive && teachIdx < teachNotes.length && teachNotes[teachIdx].midi === midi) {
            teachIdx++;
            highlightTeachTarget();
        }
    }

    document.addEventListener('keydown', function (e) {
        if (e.repeat) return;
        var m = bindToMidi[e.key.toLowerCase()];
        if (m !== undefined) triggerUserKey(m);
    });

    elChkLabels.addEventListener('change', function () {
        elPiano.classList.toggle('hide-labels', !elChkLabels.checked);
    });
    document.getElementById('btnAuto').addEventListener('click', startAutoPlay);
    document.getElementById('btnTeach').addEventListener('click', startTeachMode);
    document.getElementById('btnStop').addEventListener('click', stopAll);

    buildKeyboard();
})();
