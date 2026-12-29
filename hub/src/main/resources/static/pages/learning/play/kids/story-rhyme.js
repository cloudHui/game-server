/**
 * 启蒙睡前绘本故事与儿歌国学磨耳朵主控
 * 职责：
 * 1. 按需加载 kids/stories.json（36 篇故事+互动问答）与 kids/rhymes.json（36 篇儿歌/国学）；
 * 2. 支持单句点击跟读与「一键连读」逐句高亮跟随朗读；
 * 3. 故事末尾自动挂载趣味互动问答，巩固宝宝理解力。
 */
(function () {
    'use strict';

    LearnKit.initPage('kids');

    /** DOM 快捷查询函数 */
    var getEl = LearnKit.el;
    /** 当前激活模式：'story' 绘本故事 / 'rhyme' 儿歌国学 */
    var activeMode = 'story';
    /** 故事与儿歌数据包缓存 */
    var dataStore = { story: [], rhyme: [] };
    /** 当前筛选后的篇目列表 */
    var filteredList = [];
    /** 连读定时句柄与防串扰版本号 */
    var readTimer = null;
    var readRunId = 0;

    /**
     * 清除正文所有句子的高亮样式
     */
    function clearHighlights() {
        document.querySelectorAll('#linesBox .lk-story-line.is-speaking').forEach(function (row) {
            row.classList.remove('is-speaking');
        });
    }

    /**
     * 停止正在进行的逐句连读并清除语音队列
     */
    function stopReading() {
        readRunId++;
        clearTimeout(readTimer);
        if (window.speechSynthesis) {
            try { window.speechSynthesis.cancel(); } catch (err) {}
        }
        clearHighlights();
    }

    /**
     * 朗读当前篇目的单句并高亮该行
     * @param {string} text 朗读内容
     * @param {HTMLElement} rowEl 对应的文本行节点
     */
    function speakLine(text, rowEl) {
        clearHighlights();
        if (rowEl) rowEl.classList.add('is-speaking');
        LearnKit.say(text, 'zh-CN');
    }

    /**
     * 顺序逐句连读整篇故事或儿歌
     * @param {Object} item 当前展示的故事或儿歌对象
     */
    function readAllLines(item) {
        stopReading();
        if (!item || !item.lines || !item.lines.length) return;
        var myRun = readRunId;
        var rows = document.querySelectorAll('#linesBox .lk-story-line');
        var idx = 0;

        /** 递归调度下一句朗读 */
        function step() {
            if (myRun !== readRunId || idx >= item.lines.length) {
                if (myRun === readRunId) {
                    LearnKit.addDone('kids', activeMode === 'story' ? '绘本故事' : '儿歌国学');
                }
                return;
            }
            var lineText = item.lines[idx];
            speakLine(lineText, rows[idx]);
            // 按句长动态估算朗读时间（每字约 260ms，最少 1.8 秒）
            readTimer = setTimeout(step, Math.max(1800, lineText.length * 260 + 500));
            idx++;
        }
        step();
    }

    /**
     * 渲染当前选中的故事或儿歌正文及故事末尾问答
     * @param {Object} item 篇目对象
     */
    function renderCurrentItem(item) {
        stopReading();
        if (!item) return;

        getEl('titleBox').innerHTML =
            '<div class="qz-big">' + LearnKit.esc(item.icon + ' ' + item.title) + '</div>' +
            '<div class="qz-sub">分类：' + LearnKit.esc(item.cat) + ' · 点击任意一句话即可跟读</div>';

        var linesBox = getEl('linesBox');
        linesBox.innerHTML = '';
        item.lines.forEach(function (lineText, i) {
            var row = document.createElement('div');
            row.className = 'lk-list-row lk-story-line';
            row.innerHTML = '<span>' + (i + 1) + '. ' + LearnKit.esc(lineText) + '</span><span>🔊</span>';
            row.onclick = function () { stopReading(); speakLine(lineText, row); };
            linesBox.appendChild(row);
        });

        var moralBox = getEl('moralBox');
        moralBox.hidden = !item.moral;
        if (item.moral) moralBox.textContent = '💡 小道理：' + item.moral;

        var qaBox = getEl('qaBox');
        if (item.qa && item.qa.length) {
            qaBox.hidden = false;
            var qaIdx = 0;
            LearnKit.quiz(qaBox, {
                stage: 'kids',
                subject: '绘本问答',
                cols: 3,
                autoSpeak: false,
                makeQ: function () {
                    var qItem = item.qa[qaIdx++ % item.qa.length];
                    return {
                        prompt: '听完故事答一答：' + qItem.q,
                        speak: qItem.q,
                        answer: qItem.ans,
                        options: MiniKit.shuffle(qItem.opts.slice()).map(function (c) { return { val: c, label: c }; })
                    };
                }
            });
        } else {
            qaBox.hidden = true;
            qaBox.innerHTML = '';
        }

        getEl('btnReadAll').onclick = function () { readAllLines(item); };
    }

    /**
     * 按当前分类刷新篇目下拉框并默认展示第 1 篇
     */
    function applyCategoryFilter() {
        var list = dataStore[activeMode] || [];
        var selectedCat = getEl('catSel').value;
        filteredList = selectedCat === 'all' ? list : list.filter(function (x) { return x.cat === selectedCat; });
        LearnKit.fillSelect(getEl('itemSel'), filteredList,
            function (_, idx) { return idx; },
            function (it) { return it.icon + ' ' + it.title; });
        renderCurrentItem(filteredList[0]);
    }

    /**
     * 切换故事或儿歌模式并重建分类选项
     * @param {string} mode 'story' | 'rhyme'
     */
    function switchMode(mode) {
        activeMode = mode;
        var list = dataStore[mode] || [];
        var cats = [];
        list.forEach(function (it) { if (cats.indexOf(it.cat) < 0) cats.push(it.cat); });
        LearnKit.fillSelect(getEl('catSel'), cats, function (c) { return c; }, function (c) { return c; }, {
            allText: '全部分类 (' + list.length + '篇)'
        });
        applyCategoryFilter();
    }

    getEl('catSel').onchange = applyCategoryFilter;
    getEl('itemSel').onchange = function () {
        renderCurrentItem(filteredList[Number(getEl('itemSel').value)] || filteredList[0]);
    };
    getEl('btnStopRead').onclick = stopReading;
    getEl('btnNextItem').onclick = function () {
        if (!filteredList.length) return;
        var nextIdx = (Number(getEl('itemSel').value) + 1) % filteredList.length;
        getEl('itemSel').value = String(nextIdx);
        renderCurrentItem(filteredList[nextIdx]);
    };

    LearnKit.bindTabs('.mc-tabs .mc-tab', switchMode);
    Promise.all([
        LearnKit.loadData('kids/stories.json'),
        LearnKit.loadData('kids/rhymes.json')
    ]).then(function (res) {
        dataStore.story = res[0] || [];
        dataStore.rhyme = res[1] || [];
        switchMode('story');
    });
})();
