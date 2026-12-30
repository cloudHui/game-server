/**
 * CVC 自然拼读小火车子模块（供 phonics-park.js 调用）
 * 职责：
 * 1. 按短元音 a/e/i/o/u 筛选 30 组经典三字母拼读词（如 c-a-t -> cat）；
 * 2. 宝宝点选字母车厢完成拼装，自动语音示范逐音拼读并撒花表扬。
 */
(function (global) {
    'use strict';

    /** DOM 快捷查询函数 */
    var getEl = LearnKit.el;
    /** 全部 CVC 拼读词列表 */
    var allWords = [];
    /** 当前题目词条对象 */
    var current = null;
    /** 宝宝已拼入车厢的字母数组 */
    var built = [];
    /** 当前备选字母池（含 3 个正确字母 + 2 个干扰字母） */
    var poolLetters = [];
    /** 已使用按钮下标集合 */
    var usedIdx = [];
    /** 累计拼对词数 */
    var okCount = 0;

    /**
     * 读取当前元音筛选后的词库子集
     * @returns {Array<Object>} 过滤后的 CVC 词库
     */
    function filteredWords() {
        var v = getEl('cvcVowel').value;
        return v === 'all' ? allWords : allWords.filter(function (w) { return w.vowel === v; });
    }

    /**
     * 朗读当前单词的自然拼读拆分与整词读音
     */
    function speakBlend() {
        if (!current) return;
        LearnKit.say(current.parts.join(' ') + ', ' + current.word, 'en-US');
    }

    /**
     * 抽出下一列 CVC 拼读小火车并生成打乱的字母车厢池
     */
    function nextTrain() {
        var list = filteredWords();
        if (!list.length) return;
        current = MiniKit.pick(list);
        built = [];
        usedIdx = [];
        var extra = MiniKit.pick(['b', 'm', 's', 't', 'n', 'p', 'd', 'l', 'r', 'g'].filter(function (ch) {
            return current.parts.indexOf(ch) < 0;
        }), 2);
        poolLetters = MiniKit.shuffle(current.parts.concat(extra));

        getEl('trainPrompt').innerHTML =
            '<div class="qz-big">' + LearnKit.esc(current.icon) + ' ' + LearnKit.esc(current.cn) + '</div>' +
            '<div class="qz-sub">听发音，按顺序点 3 节字母车厢拼出这个词！</div>';
        LearnKit.tip(getEl('trainMsg'), '提示：中间粉红色车厢是短元音 ' + current.vowel + ' 哦！');
        renderTrain();
        speakBlend();
    }

    /**
     * 绘制上方 3 节火车车厢槽与下方可点击字母块
     */
    function renderTrain() {
        var slotsBox = getEl('trainSlots');
        slotsBox.innerHTML = '';
        for (var i = 0; i < 3; i++) {
            var car = document.createElement('div');
            car.className = 'kf-car slot' + (i === 1 ? ' vowel' : '') + (built[i] ? ' filled' : '');
            car.textContent = built[i] || '?';
            slotsBox.appendChild(car);
        }

        var poolBox = getEl('trainPool');
        poolBox.innerHTML = '';
        poolLetters.forEach(function (letter, idx) {
            var btn = LearnKit.btn(letter, 'kf-alpha-btn', function () {
                built.push(letter);
                usedIdx.push(idx);
                if (window.MiniSound) MiniSound.beep(520 + built.length * 90, 0.06);
                renderTrain();
                verifyTrain();
            });
            btn.disabled = usedIdx.indexOf(idx) >= 0;
            poolBox.appendChild(btn);
        });
    }

    /**
     * 拼满 3 节车厢后校验是否正确，答对播放拼读并自动发下一列火车
     */
    function verifyTrain() {
        if (built.length < 3) return;
        var userWord = built.join('');
        if (userWord === current.word) {
            okCount++;
            LearnKit.tip(getEl('trainMsg'), '🎉 太棒啦！' + current.parts.join(' - ') + ' → ' + current.word + '（' + current.cn + '）！', 'ok');
            LearnKit.addDone('kids', 'CVC自然拼读');
            LearnKit.cheer(okCount, '拼读小火车长！');
            speakBlend();
            setTimeout(nextTrain, 1400);
        } else {
            LearnKit.tip(getEl('trainMsg'), '拼成了 ' + userWord + '，我们再试一次吧！', 'warn');
            setTimeout(function () {
                built = [];
                usedIdx = [];
                renderTrain();
            }, 800);
        }
    }

    /**
     * 初始化 CVC 拼读小火车模块
     * @param {Array<Object>} cvcList 30 组 CVC 拼读数据
     */
    function init(cvcList) {
        allWords = cvcList || [];
        getEl('cvcVowel').onchange = nextTrain;
        getEl('btnTrainBlend').onclick = speakBlend;
        getEl('btnTrainNext').onclick = nextTrain;
        nextTrain();
    }

    global.PhonicsTrain = { init: init };
})(window);
