/**
 * 启蒙宝宝趣味数学 3 合 1 主控
 * 职责：实物逐个点数(1-15)、10 以内水果实物加减、彩色珍珠串珠找规律（ABAB / AABB / ABC）
 */
(function () {
    'use strict';

    LearnKit.initPage('kids');

    /** 数数与加减题中用于实物展示的水果与点心图标 */
    var FOOD_ICONS = ['🍓', '🍎', '🍒', '🍊', '🧁', '🍪', '🥕', '🍌'];

    /** 串珠找规律可用的五种彩色珍珠样式配置 */
    var BEAD_LIST = [
        { id: 'pink',   color: '#ec4899', icon: '🌸', name: '粉色花珠' },
        { id: 'sky',    color: '#38bdf8', icon: '⭐', name: '蓝色星珠' },
        { id: 'gold',   color: '#f59e0b', icon: '☀️', name: '黄色太阳珠' },
        { id: 'mint',   color: '#22c55e', icon: '🍀', name: '绿色草珠' },
        { id: 'violet', color: '#a855f7', icon: '💎', name: '紫色宝石珠' }
    ];

    /** 趣味数学问答区挂载容器 */
    var mathContainer = LearnKit.el('mathArea');

    /**
     * 为数数题中的每个实物绑定点击报数事件（帮学龄前宝宝练手口一致点数）
     */
    function bindTapCounting() {
        var countRow = LearnKit.el('countRow');
        if (!countRow) return;
        var tappedTotal = 0;
        countRow.querySelectorAll('[data-cnt]').forEach(function (itemBtn) {
            itemBtn.onclick = function () {
                if (itemBtn.dataset.done) return;
                itemBtn.dataset.done = '1';
                tappedTotal++;
                itemBtn.style.background = '#fef08a';
                itemBtn.style.borderColor = '#f59e0b';
                itemBtn.innerHTML = '<span style="font-size:18px;color:#b45309;">' + tappedTotal + '</span>';
                LearnKit.say(String(tappedTotal));
                if (window.MiniSound) MiniSound.beep(420 + tappedTotal * 25, 0.08);
            };
        });
    }

    /**
     * 构造一道 2~12 个实物的逐个点选数数题
     * @returns {Object} 符合 LearnUi.quiz 格式的题目对象
     */
    function makeCountQuestion() {
        var targetCount = 2 + Math.floor(Math.random() * 11);
        var foodIcon = MiniKit.pick(FOOD_ICONS);
        var itemsHtml = '<div class="bead-row" id="countRow">';
        for (var i = 0; i < targetCount; i++) {
            itemsHtml += '<button type="button" class="qz-opt" data-cnt="1" style="min-height:54px;width:54px;font-size:30px;padding:4px;">' + foodIcon + '</button>';
        }
        // 等 LearnUi.quiz 把题干 HTML 写入 DOM 后再绑定点击报数事件
        setTimeout(bindTapCounting, 0);
        return {
            html: itemsHtml + '</div>',
            prompt: '数一数，一共有几个？',
            sub: '可以一个一个点它们帮忙报数哦',
            speak: '请你点一点，数一数一共有几个',
            answer: targetCount,
            options: LearnKit.numOpts(targetCount, 1, Math.max(12, targetCount + 2))
        };
    }

    /**
     * 构造一道 10 以内水果实物加法或减法题（减法用划掉半透明图标直观演示）
     * @returns {Object} 符合 LearnUi.quiz 格式的题目对象
     */
    function makeAddSubQuestion() {
        var foodIcon = MiniKit.pick(FOOD_ICONS);
        var isAddition = Math.random() < 0.6;
        var leftNum, rightNum, answer, visualHtml, promptText, speakText;

        if (isAddition) {
            leftNum = 1 + Math.floor(Math.random() * 5);
            rightNum = 1 + Math.floor(Math.random() * 5);
            answer = leftNum + rightNum;
            visualHtml = '<div class="bead-row" style="font-size:32px;"><span>' + foodIcon.repeat(leftNum) + '</span><strong>＋</strong><span>' + foodIcon.repeat(rightNum) + '</span></div>';
            promptText = leftNum + ' + ' + rightNum + ' = ?';
            speakText = leftNum + '加' + rightNum + '等于几？';
        } else {
            leftNum = 3 + Math.floor(Math.random() * 7);
            rightNum = 1 + Math.floor(Math.random() * (leftNum - 1));
            answer = leftNum - rightNum;
            visualHtml = '<div class="bead-row" style="font-size:32px;">' + foodIcon.repeat(answer) + '<span style="opacity:.32;text-decoration:line-through;">' + foodIcon.repeat(rightNum) + '</span></div>';
            promptText = leftNum + ' - ' + rightNum + ' = ?';
            speakText = '原来有' + leftNum + '个，吃掉了' + rightNum + '个，还剩几个？';
        }
        return {
            html: visualHtml,
            prompt: promptText,
            speak: speakText,
            answer: answer,
            options: LearnKit.numOpts(answer, 0, 10)
        };
    }

    /**
     * 构造一道彩色串珠规律推理题（随机使用 ABAB / AABB / ABC 三种周期规律）
     * @returns {Object} 符合 LearnUi.quiz 格式的题目对象
     */
    function makeBeadPatternQuestion() {
        var fourBeads = MiniKit.pick(BEAD_LIST, 4);
        var patternType = Math.floor(Math.random() * 3);
        var sequence = patternType === 0
            ? [fourBeads[0], fourBeads[1], fourBeads[0], fourBeads[1], fourBeads[0], fourBeads[1]]
            : (patternType === 1
                ? [fourBeads[0], fourBeads[0], fourBeads[1], fourBeads[1], fourBeads[0], fourBeads[0]]
                : [fourBeads[0], fourBeads[1], fourBeads[2], fourBeads[0], fourBeads[1], fourBeads[2]]);

        var answerBead = sequence[sequence.length - 1];
        var beadRowHtml = '<div class="bead-row">' + sequence.slice(0, -1).map(function (bead) {
            return '<span class="bead" style="background:' + bead.color + ';">' + bead.icon + '</span>';
        }).join('') + '<span class="bead ask">?</span></div>';

        return {
            html: beadRowHtml,
            prompt: '下一颗应该穿哪颗彩珠？',
            speak: '看一看规律，下一颗应该穿哪颗彩珠呢？',
            answer: answerBead.id,
            answerText: answerBead.name,
            options: MiniKit.shuffle(fourBeads).map(function (bead) {
                return {
                    val: bead.id,
                    html: '<span class="bead" style="background:' + bead.color + ';width:46px;height:46px;font-size:20px;">' + bead.icon + '</span><span>' + bead.name + '</span>'
                };
            })
        };
    }

    /**
     * 切换趣味数学子标签并启动对应题型
     * @param {string} tabKey 标签键值：'count' | 'addsub' | 'bead'
     */
    function startTab(tabKey) {
        var tabConfigs = {
            count:  { subject: '数一数',   makeQ: makeCountQuestion },
            addsub: { subject: '实物加减', makeQ: makeAddSubQuestion },
            bead:   { subject: '串珠规律', makeQ: makeBeadPatternQuestion }
        };
        var activeConfig = tabConfigs[tabKey] || tabConfigs.count;
        LearnKit.quiz(mathContainer, {
            stage: 'kids',
            subject: activeConfig.subject,
            cols: 2,
            sayOk: '答对啦',
            makeQ: activeConfig.makeQ
        });
    }

    LearnKit.bindTabs('.mc-tabs .mc-tab', startTab);
    startTab('count');
})();
