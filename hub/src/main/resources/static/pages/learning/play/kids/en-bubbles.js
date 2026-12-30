/**
 * 启蒙英语「听音戳泡泡」游戏模块（直接复用 kids/english.json 16 大主题 256 词）
 * 职责：在泡泡舞台随机漂浮 6 个彩色单词泡泡，语音播报目标英文单词，点破正确泡泡爆音并计星。
 */
(function (global) {
    'use strict';

    /** DOM 快捷查询函数 */
    var getEl = LearnKit.el;
    /** 泡泡配色板 */
    var BUBBLE_COLORS = ['#fbcfe8', '#bae6fd', '#fde68a', '#bbf7d0', '#ddd6fe', '#fed7aa'];
    /** 预设 6 处互不遮挡的舞台坐标百分比 [left%, top%] */
    var POSITIONS = [[10, 12], [42, 8], [72, 16], [16, 56], [48, 52], [76, 58]];

    /** 全部 16 个主题词库数组 */
    var themes = [];
    /** 当前回合目标单词对象 */
    var targetWord = null;
    /** 累计戳对泡泡数 */
    var score = 0;

    /**
     * 读取当前下拉框选中的主题词汇数组
     * @returns {Array<{icon: string, en: string, cn: string}>} 词汇数组
     */
    function currentWords() {
        var id = getEl('bubThemeSel').value;
        var found = themes.find(function (t) { return t.id === id; }) || themes[0];
        return found ? found.items : [];
    }

    /**
     * 朗读当前目标泡泡单词
     */
    function speakTarget() {
        if (targetWord) LearnKit.say(targetWord.en, 'en-US');
    }

    /**
     * 刷新一轮 6 个漂浮彩色泡泡并指定其中一个作为听音目标
     */
    function nextRound() {
        var words = currentWords();
        if (words.length < 4) return;
        var picked = MiniKit.pick(words, Math.min(6, words.length));
        targetWord = picked[0];
        var shuffled = MiniKit.shuffle(picked);
        var slots = MiniKit.shuffle(POSITIONS.slice());

        getEl('bubPrompt').innerHTML =
            '<div class="qz-big">🔊 ' + LearnKit.esc(targetWord.en) + '</div>' +
            '<div class="qz-sub">听发音，戳破代表「' + LearnKit.esc(targetWord.en) + '」的彩色泡泡！</div>';

        var stage = getEl('bubStage');
        stage.innerHTML = '';
        shuffled.forEach(function (w, i) {
            var pos = slots[i % slots.length];
            var bub = document.createElement('button');
            bub.type = 'button';
            bub.className = 'kf-bubble';
            bub.style.left = pos[0] + '%';
            bub.style.top = pos[1] + '%';
            bub.style.background = BUBBLE_COLORS[i % BUBBLE_COLORS.length];
            bub.style.animationDelay = (i * 0.35) + 's';
            bub.innerHTML = '<span class="b-ico">' + LearnKit.esc(w.icon) + '</span><span class="b-txt">' + LearnKit.esc(w.cn) + '</span>';
            bub.onclick = function () { handlePop(bub, w); };
            stage.appendChild(bub);
        });
        speakTarget();
    }

    /**
     * 处理宝宝戳泡泡点击事件
     * @param {HTMLElement} bubEl 被点击泡泡节点
     * @param {Object} word 该泡泡对应词汇对象
     */
    function handlePop(bubEl, word) {
        if (!targetWord || bubEl.classList.contains('popped')) return;
        if (word.en === targetWord.en) {
            bubEl.classList.add('popped');
            score++;
            getEl('bubScore').textContent = '⭐ 已戳对 ' + score + ' 个';
            LearnKit.tip(getEl('bubMsg'), '🎉 啵！戳对啦：' + word.en + ' = ' + word.cn + '！', 'ok');
            LearnKit.addDone('kids', '听音戳泡泡');
            LearnKit.cheer(score, '泡泡小达人！');
            setTimeout(nextRound, 900);
        } else {
            if (window.MiniSound) MiniSound.beep(260, 0.09, 'sine', 0.08);
            LearnKit.tip(getEl('bubMsg'), '这个是 ' + word.en + '（' + word.cn + '），再听听找 ' + targetWord.en + ' 哦！', 'warn');
            LearnKit.say(word.en, 'en-US');
        }
    }

    /**
     * 初始化听音戳泡泡模块
     */
    function init() {
        getEl('bubThemeSel').onchange = nextRound;
        getEl('btnBubSpeak').onclick = speakTarget;
        getEl('btnBubNext').onclick = nextRound;
        LearnKit.loadData('kids/english.json').then(function (data) {
            themes = (data && data.themes) || [];
            LearnKit.fillSelect(getEl('bubThemeSel'), themes,
                function (t) { return t.id; },
                function (t) { return t.name + ' (' + t.items.length + '词)'; });
            nextRound();
        });
    }

    global.EnBubbles = { init: init, speakTarget: speakTarget };
})(window);
