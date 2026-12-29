/**
 * 家长自定义题单听写与练习播放模块（供 custom-deck.js 调用）
 * 职责：
 * 1. 「语音报词听写」舞台渲染（防偷看遮罩、定时连报、核对与记入错题本）；
 * 2. 复用 LearnKit.flash 与 LearnKit.quiz 将任意题单转为翻面闪卡和 4 选 1 闯关。
 */
(function (global) {
    'use strict';

    /** DOM 快捷查询函数 */
    var getEl = LearnKit.el;
    /** 当前听写选中的题单对象 */
    var dictDeck = null;
    /** 当前听写词条下标 */
    var dictIndex = 0;
    /** 当前词条是否已展开答案 */
    var dictRevealed = false;
    /** 自动连报定时器句柄 */
    var autoTimer = null;

    /**
     * 停止语音听写自动连报定时任务
     */
    function stopAuto() {
        clearTimeout(autoTimer);
        autoTimer = null;
    }

    /**
     * 按 ID 加载听写题单并定位到第 1 条
     * @param {string} deckId 题单 ID
     */
    function openDeck(deckId) {
        stopAuto();
        dictDeck = LearnStore.getDecks().find(function (d) { return d.id === deckId; }) || null;
        dictIndex = 0;
        dictRevealed = false;
        renderStage();
    }

    /**
     * 渲染语音听写舞台卡片（未核对时隐藏答案，防止宝宝偷看）
     */
    function renderStage() {
        var stage = getEl('dictStage');
        if (!dictDeck || !dictDeck.items.length) {
            stage.innerHTML = '<div class="qz-sub">请先在「我的题单与创建」添加题单</div>';
            return;
        }
        var item = dictDeck.items[dictIndex];
        var hintHtml = item.a ? ('提示：' + LearnKit.esc(item.a)) : '认真听语音，在纸上写下来吧';
        stage.innerHTML =
            '<div class="lk-tag">第 ' + (dictIndex + 1) + ' / ' + dictDeck.items.length + ' 个 · ' + LearnKit.esc(dictDeck.title) + '</div>' +
            '<div class="qz-big lk-dict-word">' + (dictRevealed ? LearnKit.esc(item.q) : '🎧 听音书写中…') + '</div>' +
            '<div class="qz-sub">' + hintHtml + '</div>';
    }

    /**
     * 朗读当前听写词条
     */
    function speakCurrent() {
        if (!dictDeck || !dictDeck.items.length) return;
        LearnKit.say(dictDeck.items[dictIndex].q, dictDeck.lang || 'zh-CN');
    }

    /**
     * 步进切换听写词条（支持上一个/下一个复用）
     * @param {number} delta 步进增量（-1 或 +1）
     * @param {boolean} autoSpeak 切换后是否立即朗读
     */
    function stepDictate(delta, autoSpeak) {
        if (!dictDeck || !dictDeck.items.length) return;
        stopAuto();
        var len = dictDeck.items.length;
        dictIndex = (dictIndex + delta + len) % len;
        dictRevealed = false;
        renderStage();
        if (autoSpeak) speakCurrent();
    }

    /**
     * 按设定间隔自动逐条播报整份听写单
     */
    function startAuto() {
        stopAuto();
        if (!dictDeck || !dictDeck.items.length) return;
        var gapMs = Number(getEl('dictGap').value) || 6500;
        dictRevealed = false;

        /** 逐条播报调度函数 */
        function tick() {
            renderStage();
            speakCurrent();
            if (dictIndex >= dictDeck.items.length - 1) {
                LearnKit.addDone('primary', '家长听写');
                autoTimer = null;
                return;
            }
            autoTimer = setTimeout(function () {
                dictIndex++;
                dictRevealed = false;
                tick();
            }, gapMs);
        }
        tick();
    }

    /**
     * 将选定题单同时挂载为翻面闪卡和 4 选 1 闯关题
     * @param {string} deckId 题单 ID
     */
    function renderPractice(deckId) {
        var deck = LearnStore.getDecks().find(function (d) { return d.id === deckId; });
        var flashBox = getEl('pracFlash');
        var quizBox = getEl('pracQuiz');
        if (!deck || !deck.items.length) {
            flashBox.innerHTML = '<p class="mc-tip">请先创建自定义题单</p>';
            quizBox.innerHTML = '';
            return;
        }
        var lang = deck.lang || 'zh-CN';
        LearnKit.flash(flashBox, deck.items.map(function (it) {
            return { main: it.q, sub: deck.title, back: it.a || '点「读一遍」反复跟读记忆', speak: it.q, lang: lang };
        }), { lang: lang });

        if (deck.items.length < 2) {
            quizBox.innerHTML = '<p class="mc-tip">题单满 2 条及以上即可自动生成选择题闯关</p>';
            return;
        }
        LearnKit.quiz(quizBox, {
            stage: 'primary',
            subject: deck.title,
            cols: 2,
            makeQ: function () {
                var pool = MiniKit.pick(deck.items, Math.min(4, deck.items.length));
                var target = pool[0];
                return {
                    prompt: target.a || '🔊 听读音，选出正确词条',
                    sub: target.a ? '选出对应的词条' : '点击上方「再听一遍」重听',
                    speak: target.q,
                    lang: lang,
                    answer: target.q,
                    explain: target.q + (target.a ? (' — ' + target.a) : ''),
                    options: MiniKit.shuffle(pool).map(function (it) { return { val: it.q, label: it.q }; })
                };
            }
        });
    }

    /**
     * 绑定听写与练习区域的全部按钮与下拉切换事件
     */
    function bindControls() {
        getEl('dictDeckSel').onchange = function () { openDeck(getEl('dictDeckSel').value); };
        getEl('pracDeckSel').onchange = function () { renderPractice(getEl('pracDeckSel').value); };
        getEl('btnDictSpeak').onclick = speakCurrent;
        getEl('btnDictAuto').onclick = startAuto;
        getEl('btnDictStop').onclick = stopAuto;
        getEl('btnDictReveal').onclick = function () { dictRevealed = !dictRevealed; renderStage(); };
        getEl('btnDictPrev').onclick = function () { stepDictate(-1, false); };
        getEl('btnDictNext').onclick = function () { stepDictate(1, true); };
        getEl('btnDictWrong').onclick = function () {
            if (!dictDeck || !dictDeck.items.length) return;
            var it = dictDeck.items[dictIndex];
            LearnKit.addWrong('primary', dictDeck.title, it.a || ('听写：' + it.q), it.q);
            LearnKit.say('已加入错题本');
        };
    }

    global.CustomDictate = {
        stopAuto: stopAuto,
        openDeck: openDeck,
        renderPractice: renderPractice,
        bindControls: bindControls
    };
})(window);
