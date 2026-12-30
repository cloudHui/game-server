/**
 * 启蒙睡前绘本故事与儿歌国学磨耳朵主控
 * 职责：
 * 1. 按需加载 kids/stories.json（36 篇故事+互动问答）与 kids/rhymes.json（36 篇儿歌/国学）；
 * 2. 复用 LineReader 实现单句点读、逐句高亮连读以及故事末尾互动问答挂载。
 */
(function () {
    'use strict';

    LearnKit.initPage('kids');

    /** DOM 快捷查询函数 */
    var getEl = LearnKit.el;
    /** 公共逐句朗读控制器 */
    var reader = LineReader.create('linesBox');
    /** 当前激活模式：'story' 绘本故事 / 'rhyme' 儿歌国学 */
    var activeMode = 'story';
    /** 故事与儿歌数据包缓存 */
    var dataStore = { story: [], rhyme: [] };
    /** 当前筛选后的篇目列表 */
    var filteredList = [];

    /**
     * 构造当前故事或儿歌的逐句朗读计划数组
     * @param {Object} item 篇目对象
     * @returns {Array<Object>} 供 LineReader.playAll 使用的朗读计划
     */
    function buildSpecs(item) {
        return (item.lines || []).map(function (lineText) {
            return {
                text: lineText,
                lang: 'zh-CN',
                // 按句长动态估算朗读时间（每字约 260ms，最少 1.8 秒）
                delayMs: Math.max(1800, lineText.length * 260 + 500)
            };
        });
    }

    /**
     * 渲染当前选中的故事或儿歌正文及故事末尾问答
     * @param {Object} item 篇目对象
     */
    function renderCurrentItem(item) {
        reader.stop();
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
            row.onclick = function () {
                reader.stop();
                reader.speak({ text: lineText, lang: 'zh-CN' }, row);
            };
            linesBox.appendChild(row);
        });

        var moralBox = getEl('moralBox');
        moralBox.hidden = !item.moral;
        if (item.moral) moralBox.textContent = '💡 小道理：' + item.moral;

        LineReader.mountQa(getEl('qaBox'), item.qa, {
            subject: '绘本问答',
            lang: 'zh-CN',
            promptPrefix: '听完故事答一答：'
        });

        getEl('btnReadAll').onclick = function () {
            reader.playAll(buildSpecs(item), function () {
                LearnKit.addDone('kids', activeMode === 'story' ? '绘本故事' : '儿歌国学');
            });
        };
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
    getEl('btnStopRead').onclick = reader.stop;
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
