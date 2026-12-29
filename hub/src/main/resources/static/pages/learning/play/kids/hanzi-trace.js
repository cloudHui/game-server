/**
 * 启蒙象形识字与描红主控
 * 职责：加载 15 主题 299 个启蒙高频字、按需拉取分组标准笔顺数据、驱动听音找字闯关
 * 注：田字格手写画板与 SVG 笔顺动画拆分在 trace-pad.js 中
 */
(function () {
    'use strict';

    LearnKit.initPage('kids');

    /** DOM 快捷查询函数 */
    var getEl = LearnKit.el;
    /** 田字格描红与笔顺动画控制器 */
    var tracePad = TracePad.create(getEl('traceCanvas'), getEl('traceSvg'));
    /** 全部 15 个识字主题分组 */
    var groupList = [];
    /** 当前选中的识字分组对象 */
    var currentGroup = null;
    /** 当前分组下的汉字数组 */
    var charList = [];
    /** 当前正在练习的汉字下标 */
    var currentIndex = 0;

    /**
     * 刷新页面展示当前汉字的拼音、部首、笔画、组词与象形口诀
     * @param {boolean} autoSpeak 是否自动朗读该字与首个组词
     */
    function showCurrentChar(autoSpeak) {
        var charItem = charList[currentIndex];
        if (!charItem) return;
        tracePad.stopAnim();
        getEl('hzChar').textContent = charItem.icon + ' ' + charItem.ch;
        getEl('hzPy').textContent = charItem.py + (charItem.rad ? (' · 部首「' + charItem.rad + '」· ' + charItem.st + '画') : '');
        getEl('hzWord').textContent = charItem.word;
        getEl('hzTip').textContent = charItem.tip;
        getEl('traceGhost').textContent = charItem.ch;
        getEl('hzIdx').textContent = (currentIndex + 1) + ' / ' + charList.length;
        tracePad.clear();
        if (autoSpeak) LearnKit.say(charItem.ch + '，' + charItem.word.split(' · ')[0]);
    }

    /**
     * 按需加载当前分组的标准笔顺 JSON 并触发逐笔动画播放
     */
    function playCurrentStrokes() {
        var charItem = charList[currentIndex];
        if (!charItem || !currentGroup) return;
        LearnKit.loadData('kids/strokes-' + currentGroup.id + '.json').then(function (strokeMap) {
            tracePad.playStrokes(strokeMap[charItem.ch]);
        });
    }

    /**
     * 汇总全部 299 个启蒙字并启动「听音找字」趣味选择题闯关
     */
    function startCharQuiz() {
        var allChars = [];
        groupList.forEach(function (group) { allChars = allChars.concat(group.items); });
        LearnKit.quiz(getEl('hzQuiz'), {
            stage: 'kids',
            subject: '听音找字',
            cols: 2,
            sayOk: '认得真准',
            makeQ: function () {
                var quizData = LearnKit.pickQuiz(allChars, function (charItem) {
                    return { val: charItem.ch, html: '<span style="font-size:42px;">' + charItem.ch + '</span>' };
                });
                return {
                    prompt: quizData.ans.icon + ' 请找出汉字「' + quizData.ans.py + '」',
                    sub: '提示：' + quizData.ans.word,
                    speak: '请找出' + quizData.ans.word.split(' · ')[0] + '的' + quizData.ans.ch,
                    answer: quizData.ans.ch,
                    explain: quizData.ans.ch + '（' + quizData.ans.py + '），' + quizData.ans.word,
                    options: quizData.options
                };
            }
        });
    }

    // 绑定画笔颜色、主题切换、朗读、笔顺演示与翻字按钮
    document.querySelectorAll('[data-pen]').forEach(function (penBtn) {
        penBtn.onclick = function () { tracePad.setColor(penBtn.getAttribute('data-pen')); };
    });
    getEl('groupSel').onchange = function (event) {
        currentGroup = groupList.find(function (group) { return group.id === event.target.value; }) || groupList[0];
        charList = currentGroup.items;
        currentIndex = 0;
        showCurrentChar(true);
    };
    getEl('btnSpeak').onclick = function () {
        var charItem = charList[currentIndex];
        if (charItem) LearnKit.say(charItem.ch + '，' + charItem.word + '。' + charItem.tip);
    };
    getEl('btnStroke').onclick = playCurrentStrokes;
    getEl('btnClear').onclick = function () { tracePad.stopAnim(); tracePad.clear(); };
    getEl('btnDone').onclick = function () {
        var charItem = charList[currentIndex];
        if (!charItem) return;
        LearnKit.addDone('kids', '汉字描红');
        LearnKit.cheer(5, '写得真工整！');
        LearnKit.say('太棒了，宝宝学会写' + charItem.ch + '字啦！');
    };
    getEl('btnPrev').onclick = function () {
        if (!charList.length) return;
        currentIndex = (currentIndex - 1 + charList.length) % charList.length;
        showCurrentChar(true);
    };
    getEl('btnNext').onclick = function () {
        if (!charList.length) return;
        currentIndex = (currentIndex + 1) % charList.length;
        showCurrentChar(true);
    };

    LearnKit.bindTabs('.mc-tabs .mc-tab', function (activeTab) {
        if (activeTab === 'quiz') startCharQuiz();
    });

    // 加载 299 字分片 JSON 并初始化 15 组主题下拉选项
    LearnKit.loadData('kids/hanzi.json').then(function (data) {
        groupList = data.groups || [];
        var groupSelect = getEl('groupSel');
        groupSelect.innerHTML = '';
        groupList.forEach(function (group) {
            var optNode = document.createElement('option');
            optNode.value = group.id;
            optNode.textContent = group.name + ' (' + group.items.length + '字)';
            groupSelect.appendChild(optNode);
        });
        currentGroup = groupList[0];
        charList = currentGroup ? currentGroup.items : [];
        showCurrentChar(false);
    });
})();
