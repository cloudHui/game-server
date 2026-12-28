/**
 * 汉兜 · 中文成语与拼音 Wordle
 * 玩法与核心声母/韵母/声调比对算法源自 antfu/handle (MIT License)。
 */
(function () {
    'use strict';

    var MAX_TRIES = 10;
    var INITIALS = ['zh', 'ch', 'sh', 'b', 'p', 'm', 'f', 'd', 't', 'n', 'l', 'g', 'k', 'h', 'j', 'q', 'x', 'r', 'z', 'c', 's', 'y', 'w'];
    var FINALS_DISPLAY = ['a', 'o', 'e', 'i', 'u', 'v', 'ai', 'ei', 'ui', 'ao', 'ou', 'iu', 'ie', 've', 'er', 'an', 'en', 'in', 'un', 'ang', 'eng', 'ing', 'ong', 'ia', 'iao', 'ian', 'iang', 'iong', 'ua', 'uo', 'uai', 'uan', 'uang'];
    var TONE_MAP = {
        a: ['ā', 'á', 'ǎ', 'à'],
        o: ['ō', 'ó', 'ǒ', 'ò'],
        e: ['ē', 'é', 'ě', 'è'],
        i: ['ī', 'í', 'ǐ', 'ì'],
        u: ['ū', 'ú', 'ǔ', 'ù'],
        v: ['ǖ', 'ǘ', 'ǚ', 'ǜ']
    };
    var TONE_LABELS = ['', 'ˉ', 'ˊ', 'ˇ', 'ˋ'];

    var data = window.HANDLE_DATA || { answers: [['天南海北']], polyphones: {}, charPinyin: {} };
    var answers = data.answers;
    var polyphones = data.polyphones;
    var charPinyin = data.charPinyin;

    var state = {
        mode: 'daily', // daily | endless
        strict: false,
        puzzleIndex: 0,
        answerWord: '',
        answerHintChar: '',
        answerParsed: [],
        guesses: [],
        hintLevel: 0,
        finished: false,
        won: false,
        streak: parseInt(MiniKit.get('handle_streak') || '0', 10)
    };

    var elBoard = document.getElementById('board');
    var elInput = document.getElementById('idiomInput');
    var elToast = document.getElementById('toast');
    var elModeBadge = document.getElementById('modeBadge');
    var elBtnMode = document.getElementById('btnMode');
    var elPuzzleLabel = document.getElementById('puzzleLabel');
    var elTriesLabel = document.getElementById('triesLabel');
    var elStreakLabel = document.getElementById('streakLabel');
    var elBtnNext = document.getElementById('btnNext');
    var elBtnSubmit = document.getElementById('btnSubmit');
    var elBtnStrict = document.getElementById('btnStrict');
    var elPyInitials = document.getElementById('pyInitials');
    var elPyFinals = document.getElementById('pyFinals');

    MiniKit.back();

    /** 计算每日确定性题号 */
    function getDailyIndex() {
        var now = new Date();
        var start = new Date(2024, 0, 1);
        var days = Math.floor((now - start) / 86400000);
        return ((days % answers.length) + answers.length) % answers.length;
    }

    /** 将带声调数字的拼音转换为韵母带调号展示 */
    function formatToneSyllable(rawFinal, tone) {
        if (!rawFinal) return '';
        var display = rawFinal.replace(/v/g, 'ü');
        if (!tone || tone < 1 || tone > 4) return display;
        var priority = ['a', 'o', 'e'];
        for (var i = 0; i < priority.length; i++) {
            var idx = rawFinal.indexOf(priority[i]);
            if (idx >= 0) {
                return (rawFinal.slice(0, idx) + TONE_MAP[priority[i]][tone - 1] + rawFinal.slice(idx + 1)).replace(/v/g, 'ü');
            }
        }
        // i/u/v 标在靠后的元音上
        for (var j = rawFinal.length - 1; j >= 0; j--) {
            var ch = rawFinal[j];
            if (TONE_MAP[ch]) {
                return (rawFinal.slice(0, j) + TONE_MAP[ch][tone - 1] + rawFinal.slice(j + 1)).replace(/v/g, 'ü');
            }
        }
        return display;
    }

    /** 拆分单字拼音为声母、韵母与声调 */
    function parseChar(ch, py) {
        var raw = (py || charPinyin[ch] || '').toLowerCase().trim();
        var toneMatch = raw.match(/([0-5])$/);
        var tone = toneMatch ? parseInt(toneMatch[1], 10) : 0;
        if (toneMatch) raw = raw.slice(0, -1);
        // 统一 j/q/x/y + u 规范化，兼容原版 handle 规则
        var initial = '';
        for (var i = 0; i < INITIALS.length; i++) {
            if (raw.indexOf(INITIALS[i]) === 0) {
                initial = INITIALS[i];
                break;
            }
        }
        var rest = initial ? raw.slice(initial.length) : raw;
        if (initial && !rest) {
            rest = initial;
            initial = '';
        }
        var parts = [];
        if (initial) parts.push(initial);
        if (rest) parts.push(rest);
        return {
            char: ch,
            initial: initial,
            final: rest,
            tone: tone === 5 ? 0 : tone,
            parts: parts
        };
    }

    /** 获取四字成语拼音数组 */
    function getWordPinyin(word, answerWord) {
        if (polyphones[word]) {
            return polyphones[word].trim().split(/\s+/);
        }
        var ansPy = answerWord && polyphones[answerWord] ? polyphones[answerWord].trim().split(/\s+/) : null;
        return Array.from(word).map(function (ch) {
            if (ansPy && answerWord.indexOf(ch) >= 0) {
                return ansPy[answerWord.indexOf(ch)] || charPinyin[ch] || '';
            }
            return charPinyin[ch] || '';
        });
    }

    function parseWord(word, answerWord) {
        var pys = getWordPinyin(word, answerWord);
        return Array.from(word).map(function (ch, idx) {
            return parseChar(ch, pys[idx]);
        });
    }

    /** 复刻 antfu/handle 的四维比对逻辑（汉字、声母、韵母、声调） */
    function evaluateGuess(inputParsed, answerParsed) {
        var unmatchedChars = [];
        var unmatchedTones = [];
        var unmatchedParts = [];

        for (var i = 0; i < 4; i++) {
            if (inputParsed[i].char !== answerParsed[i].char) {
                unmatchedChars.push(answerParsed[i].char);
            }
            if (inputParsed[i].tone !== answerParsed[i].tone) {
                unmatchedTones.push(answerParsed[i].tone);
            }
            answerParsed[i].parts.forEach(function (p) {
                if (inputParsed[i].parts.indexOf(p) < 0) {
                    unmatchedParts.push(p);
                }
            });
        }

        function take(arr, val) {
            var idx = arr.indexOf(val);
            if (idx >= 0) {
                arr.splice(idx, 1);
                return true;
            }
            return false;
        }

        return inputParsed.map(function (item, idx) {
            var ans = answerParsed[idx];
            return {
                item: item,
                char: item.char === ans.char ? 'exact' : (take(unmatchedChars, item.char) ? 'misplaced' : 'none'),
                tone: item.tone === ans.tone ? 'exact' : (take(unmatchedTones, item.tone) ? 'misplaced' : 'none'),
                initial: !item.initial ? 'exact' : (ans.parts.indexOf(item.initial) >= 0 ? 'exact' : (take(unmatchedParts, item.initial) ? 'misplaced' : 'none')),
                final: !item.final ? 'exact' : (ans.parts.indexOf(item.final) >= 0 ? 'exact' : (take(unmatchedParts, item.final) ? 'misplaced' : 'none'))
            };
        });
    }

    function startPuzzle(index) {
        state.puzzleIndex = index;
        var entry = answers[index % answers.length];
        state.answerWord = entry[0];
        state.answerHintChar = entry[1] || entry[0][Math.floor(Math.random() * 4)];
        state.answerParsed = parseWord(state.answerWord);
        state.guesses = [];
        state.hintLevel = 0;
        state.finished = false;
        state.won = false;

        // 每日模式尝试恢复当天进度
        if (state.mode === 'daily') {
            var saved = loadDailyProgress();
            if (saved && saved.answerWord === state.answerWord) {
                state.guesses = saved.guesses || [];
                state.finished = !!saved.finished;
                state.won = !!saved.won;
            }
        }
        elInput.value = '';
        elInput.disabled = state.finished;
        elBtnSubmit.disabled = state.finished;
        elBtnNext.hidden = !(state.mode === 'endless' && state.finished);
        setToast('');
        render();
    }

    function dailyKey() {
        var d = new Date();
        return 'handle_daily_' + d.getFullYear() + '_' + (d.getMonth() + 1) + '_' + d.getDate();
    }

    function saveDailyProgress() {
        if (state.mode !== 'daily') return;
        try {
            MiniKit.set(dailyKey(), JSON.stringify({
                answerWord: state.answerWord,
                guesses: state.guesses,
                finished: state.finished,
                won: state.won
            }));
        } catch (e) {}
    }

    function loadDailyProgress() {
        try {
            return JSON.parse(MiniKit.get(dailyKey()) || 'null');
        } catch (e) {
            return null;
        }
    }

    function setToast(msg) {
        elToast.textContent = msg;
    }

    function submitGuess() {
        if (state.finished) return;
        var word = elInput.value.trim();
        if (!/^[\u4e00-\u9fa5]{4}$/.test(word)) {
            setToast('请输入 4 个简体汉字成语');
            return;
        }
        if (state.strict && !polyphones[word] && !answers.some(function (a) { return a[0] === word; })) {
            setToast('严格模式下仅接受内置常见成语，可点下方切换宽松模式');
            return;
        }
        state.guesses.push(word);
        elInput.value = '';
        setToast('');

        var parsed = parseWord(word, state.answerWord);
        var res = evaluateGuess(parsed, state.answerParsed);
        var isWin = res.every(function (r) { return r.char === 'exact'; });

        if (isWin) {
            state.finished = true;
            state.won = true;
            state.streak++;
            MiniKit.set('handle_streak', String(state.streak));
            setToast('🎉 恭喜猜中：「' + state.answerWord + '」！');
            if (window.MiniCelebrate) {
                MiniCelebrate.play({ tone: 'milestone', title: '猜中啦！', note: state.answerWord + ' · 共用 ' + state.guesses.length + ' 次' });
            }
        } else if (state.guesses.length >= MAX_TRIES) {
            state.finished = true;
            state.won = false;
            state.streak = 0;
            MiniKit.set('handle_streak', '0');
            setToast('次数用完啦！正确答案是：「' + state.answerWord + '」');
        }

        elInput.disabled = state.finished;
        elBtnSubmit.disabled = state.finished;
        elBtnNext.hidden = !(state.mode === 'endless' && state.finished);
        saveDailyProgress();
        render();
    }

    function render() {
        elModeBadge.textContent = state.mode === 'daily' ? '每日成语' : '无限畅玩';
        elBtnMode.textContent = state.mode === 'daily' ? '切无限模式' : '回每日挑战';
        elPuzzleLabel.textContent = state.mode === 'daily' ? ('今日第 #' + (state.puzzleIndex + 1) + ' 题') : ('随机第 #' + (state.puzzleIndex + 1) + ' 题');
        elTriesLabel.textContent = '剩余 ' + Math.max(0, MAX_TRIES - state.guesses.length) + ' 次';
        elStreakLabel.textContent = '连胜 ' + state.streak;

        var pyStatus = {}; // key -> exact > misplaced > none
        var rank = { none: 1, misplaced: 2, exact: 3 };
        function markPy(k, st) {
            if (!k) return;
            if (!pyStatus[k] || rank[st] > rank[pyStatus[k]]) {
                pyStatus[k] = st;
            }
        }

        elBoard.innerHTML = '';
        var rowsToShow = Math.min(MAX_TRIES, Math.max(5, state.guesses.length + (state.finished ? 0 : 1)));
        for (var r = 0; r < rowsToShow; r++) {
            var rowEl = document.createElement('div');
            rowEl.className = 'row';
            var guess = state.guesses[r];
            if (guess) {
                var parsed = parseWord(guess, state.answerWord);
                var result = evaluateGuess(parsed, state.answerParsed);
                result.forEach(function (cell) {
                    markPy(cell.item.initial, cell.initial);
                    markPy(cell.item.final, cell.final);

                    var tile = document.createElement('div');
                    tile.className = 'tile ' + cell.char;
                    var pyLine = document.createElement('div');
                    pyLine.className = 'py-line';
                    if (cell.item.initial) {
                        var s1 = document.createElement('span');
                        s1.className = 'py-part ' + cell.initial;
                        s1.textContent = cell.item.initial;
                        pyLine.appendChild(s1);
                    }
                    if (cell.item.final) {
                        var s2 = document.createElement('span');
                        s2.className = 'py-part ' + cell.final;
                        s2.textContent = formatToneSyllable(cell.item.final, cell.item.tone);
                        pyLine.appendChild(s2);
                    }
                    if (cell.item.tone > 0) {
                        var st = document.createElement('span');
                        st.className = 'tone-mark py-part ' + cell.tone;
                        st.textContent = cell.item.tone + '声';
                        pyLine.appendChild(st);
                    }
                    var hz = document.createElement('div');
                    hz.className = 'hanzi';
                    hz.textContent = cell.item.char;
                    tile.appendChild(pyLine);
                    tile.appendChild(hz);
                    rowEl.appendChild(tile);
                });
            } else {
                for (var c = 0; c < 4; c++) {
                    var emptyTile = document.createElement('div');
                    emptyTile.className = 'tile';
                    rowEl.appendChild(emptyTile);
                }
            }
            elBoard.appendChild(rowEl);
        }

        // 渲染拼音线索追踪板
        elPyInitials.innerHTML = '';
        INITIALS.forEach(function (ini) {
            var k = document.createElement('span');
            k.className = 'py-key ' + (pyStatus[ini] || '');
            k.textContent = ini;
            elPyInitials.appendChild(k);
        });
        elPyFinals.innerHTML = '';
        FINALS_DISPLAY.forEach(function (fin) {
            var k = document.createElement('span');
            k.className = 'py-key ' + (pyStatus[fin] || '');
            k.textContent = fin.replace(/v/g, 'ü');
            elPyFinals.appendChild(k);
        });
    }

    elBtnSubmit.addEventListener('click', submitGuess);
    elInput.addEventListener('keydown', function (e) {
        if (e.key === 'Enter') submitGuess();
    });
    elBtnMode.addEventListener('click', function () {
        if (state.mode === 'daily') {
            state.mode = 'endless';
            startPuzzle(Math.floor(Math.random() * answers.length));
        } else {
            state.mode = 'daily';
            startPuzzle(getDailyIndex());
        }
    });
    elBtnNext.addEventListener('click', function () {
        startPuzzle(Math.floor(Math.random() * answers.length));
    });
    elBtnStrict.addEventListener('click', function () {
        state.strict = !state.strict;
        elBtnStrict.textContent = '词库校验：' + (state.strict ? '严格' : '宽松');
    });
    document.getElementById('btnHint').addEventListener('click', function () {
        if (state.finished) return;
        state.hintLevel++;
        var idx = state.answerWord.indexOf(state.answerHintChar);
        if (idx < 0) idx = 0;
        var p = state.answerParsed[idx];
        if (state.hintLevel === 1) {
            setToast('💡 提示：第 ' + (idx + 1) + ' 个字的拼音是 「' + p.initial + formatToneSyllable(p.final, p.tone) + '」');
        } else {
            setToast('💡 提示：答案包含汉字 「' + p.char + '」（位于第 ' + (idx + 1) + ' 位）');
        }
    });
    document.getElementById('btnGiveUp').addEventListener('click', function () {
        if (state.finished) return;
        state.finished = true;
        state.won = false;
        state.streak = 0;
        MiniKit.set('handle_streak', '0');
        elInput.disabled = true;
        elBtnSubmit.disabled = true;
        elBtnNext.hidden = state.mode !== 'endless';
        var pyStr = state.answerParsed.map(function (p) {
            return p.initial + formatToneSyllable(p.final, p.tone);
        }).join(' ');
        setToast('答案：「' + state.answerWord + '」（' + pyStr + '）');
        saveDailyProgress();
    });

    var helpModal = document.getElementById('helpModal');
    document.getElementById('btnHelp').addEventListener('click', function () { helpModal.hidden = false; });
    document.getElementById('btnCloseHelp').addEventListener('click', function () { helpModal.hidden = true; });
    helpModal.addEventListener('click', function (e) { if (e.target === helpModal) helpModal.hidden = true; });

    startPuzzle(getDailyIndex());
})();
