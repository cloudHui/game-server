/**
 * 幼小衔接拼音乐园主控（23 声母 + 24 韵母 + 16 整体认读 = 63 标准拼音）
 * 职责：
 * 1. 点读卡片墙：点击任意拼音即用标准汉字读音播报，并展示配图示例词与象形顺口溜；
 * 2. 听音找拼音闯关：复用 LearnKit.quiz，帮助 4–6 岁宝宝建立音形对应。
 */
(function () {
    'use strict';

    LearnKit.initPage('kids');

    /** DOM 快捷查询函数 */
    var getEl = LearnKit.el;
    /** 63 拼音数据包 {initials, finals, whole} */
    var pinyinData = null;
    /** 当前激活页签：'board' 点读墙 / 'quiz' 闯关 */
    var currentTab = 'board';

    /**
     * 按顶部下拉分组获取当前拼音数组
     * @returns {Array<Object>} 拼音条目数组
     */
    function getActiveList() {
        if (!pinyinData) return [];
        var group = getEl('pyGroup').value;
        return group === 'all'
            ? pinyinData.initials.concat(pinyinData.finals, pinyinData.whole)
            : (pinyinData[group] || pinyinData.initials);
    }

    /**
     * 展示指定拼音的大号卡片详情并语音播报
     * @param {Object} item 拼音对象 {py, say, icon, word, tip}
     * @param {boolean} [autoSay=true] 是否立即播报读音与口诀
     */
    function showDetail(item, autoSay) {
        if (!item) return;
        var detail = getEl('pyDetail');
        detail.innerHTML =
            '<div class="qz-big lk-pinyin-big">' + LearnKit.esc(item.py) + ' &nbsp; ' + LearnKit.esc(item.icon) + '</div>' +
            '<div class="qz-sub lk-pinyin-sub">示例词：<strong>' + LearnKit.esc(item.word) +
            '</strong> · 口诀：' + LearnKit.esc(item.tip) + '</div>';
        detail.appendChild(LearnKit.btn('🔊 再听一遍', 'lk-speak mt-sm', function () {
            LearnKit.say(item.say + '，' + item.word + '，' + item.tip, 'zh-CN');
        }));
        if (autoSay !== false) LearnKit.say(item.say + '，' + item.word, 'zh-CN');
    }

    /**
     * 渲染点读拼音按钮网格
     * @param {Array<Object>} list 当前分组的拼音数组
     */
    function renderBoard(list) {
        var grid = getEl('pyGrid');
        grid.innerHTML = '';
        list.forEach(function (item) {
            var tile = document.createElement('button');
            tile.type = 'button';
            tile.className = 'qz-opt lk-pinyin-tile';
            tile.innerHTML = '<strong>' + LearnKit.esc(item.py) + '</strong><span>' +
                LearnKit.esc(item.icon + ' ' + item.word) + '</span>';
            tile.onclick = function () {
                showDetail(item, true);
                LearnKit.addDone('kids', '启蒙拼音');
            };
            grid.appendChild(tile);
        });
        showDetail(list[0], false);
    }

    /**
     * 启动听音找拼音 4 选 1 闯关
     * @param {Array<Object>} list 当前分组拼音数组
     */
    function startQuiz(list) {
        LearnKit.quiz(getEl('pyQuiz'), {
            stage: 'kids',
            subject: '启蒙拼音',
            cols: 2,
            sayOk: '真棒',
            makeQ: function () {
                var picked = LearnKit.pickQuiz(list, function (it) {
                    return {
                        val: it.py,
                        html: '<strong class="lk-pinyin-opt">' + LearnKit.esc(it.py) + '</strong><span>' +
                            LearnKit.esc(it.icon + ' ' + it.word) + '</span>'
                    };
                });
                return {
                    prompt: '🔊 听一听，哪一个是「' + picked.ans.word + '」的拼音？',
                    sub: '口诀提示：' + picked.ans.tip,
                    speak: picked.ans.say + '，' + picked.ans.word,
                    answer: picked.ans.py,
                    answerText: picked.ans.py + ' (' + picked.ans.word + ')',
                    explain: picked.ans.py + '：' + picked.ans.tip,
                    options: picked.options
                };
            }
        });
    }

    /**
     * 按当前分组与标签刷新视图
     */
    function refreshView() {
        var list = getActiveList();
        if (!list.length) return;
        if (currentTab === 'board') renderBoard(list);
        else startQuiz(list);
    }

    getEl('pyGroup').onchange = refreshView;
    LearnKit.bindTabs('.mc-tabs .mc-tab', function (tabKey) {
        currentTab = tabKey;
        refreshView();
    });
    LearnKit.loadData('kids/pinyin-kids.json').then(function (data) {
        pinyinData = data;
        refreshView();
    });
})();
