/**
 * 启蒙英文分级绘本（RAZ AA–B 24 篇）与经典英文童谣（16 首）主控
 * 职责：
 * 1. 支持纯英朗读+中英字幕、中英双语连读、纯英磨耳朵隐藏中文三种模式；
 * 2. 复用 LineReader 实现单句点读、双语跟随连读以及绘本末尾互动小问答。
 */
(function () {
    'use strict';

    LearnKit.initPage('kids');

    /** DOM 快捷查询函数 */
    var getEl = LearnKit.el;
    /** 公共逐句朗读控制器 */
    var reader = LineReader.create('enLinesBox');
    /** 绘本与童谣数据缓存 */
    var store = { book: [], song: [] };
    /** 当前页签模式：'book' | 'song' */
    var mode = 'book';
    /** 当前筛选后的列表 */
    var currentList = [];

    /**
     * 按当前朗读模式构造单句双语朗读配置
     * @param {{en: string, cn: string}} line 句子对象
     * @returns {Object} 供 LineReader 使用的单句朗读配置
     */
    function buildLineSpec(line) {
        var isBi = getEl('enReadMode').value === 'bilingual';
        var enMs = Math.max(2000, line.en.length * 95 + 600);
        var cnMs = isBi && line.cn ? Math.max(1500, line.cn.length * 240 + 400) : 0;
        return {
            text: line.en,
            lang: 'en-US',
            afterText: isBi ? line.cn : '',
            afterLang: 'zh-CN',
            afterDelayMs: Math.max(1500, line.en.length * 75),
            delayMs: enMs + cnMs
        };
    }

    /**
     * 渲染当前选中的绘本或童谣正文及绘本互动问答
     * @param {Object} item 绘本或童谣对象
     */
    function renderItem(item) {
        reader.stop();
        if (!item) return;
        var hideCn = getEl('enReadMode').value === 'en-only';

        getEl('enTitleBox').innerHTML =
            '<div class="qz-big">' + LearnKit.esc(item.icon + ' ' + item.title) + '</div>' +
            '<div class="qz-sub">' + (hideCn
                ? '点击任意英文句子跟读'
                : (LearnKit.esc(item.cnTitle) + (item.level ? ' · ' + LearnKit.esc(item.level) : '') + ' · 点句子可跟读')) + '</div>';

        var box = getEl('enLinesBox');
        box.innerHTML = '';
        item.lines.forEach(function (line, i) {
            var row = document.createElement('div');
            row.className = 'lk-list-row lk-story-line';
            row.innerHTML = '<div><span class="kf-en-text">' + (i + 1) + '. ' + LearnKit.esc(line.en) + '</span>' +
                (hideCn ? '' : '<span class="kf-cn-text">' + LearnKit.esc(line.cn) + '</span>') +
                '</div><span>🔊</span>';
            row.onclick = function () {
                reader.stop();
                reader.speak(buildLineSpec(line), row);
            };
            box.appendChild(row);
        });

        LineReader.mountQa(getEl('enQaBox'), item.qa, {
            subject: '英文绘本问答',
            lang: 'en-US',
            stripParen: true
        });

        getEl('btnEnReadAll').onclick = function () {
            var specs = (item.lines || []).map(buildLineSpec);
            reader.playAll(specs, function () {
                LearnKit.addDone('kids', mode === 'book' ? '英文绘本' : '英文童谣');
            });
        };
    }

    /**
     * 按级别筛选当前绘本/童谣列表并刷新下拉框
     */
    function applyFilter() {
        var list = store[mode] || [];
        var lvl = getEl('enLevelSel').value;
        currentList = (mode === 'book' && lvl !== 'all')
            ? list.filter(function (x) { return x.level === lvl; })
            : list;
        LearnKit.fillSelect(getEl('enItemSel'), currentList,
            function (_, idx) { return idx; },
            function (it) { return it.icon + ' ' + it.title + ' · ' + it.cnTitle; });
        renderItem(currentList[0]);
    }

    /**
     * 切换绘本或童谣页签并重置级别筛选框
     * @param {string} nextMode 'book' | 'song'
     */
    function switchMode(nextMode) {
        mode = nextMode;
        var levelSel = getEl('enLevelSel');
        if (mode === 'book') {
            levelSel.hidden = false;
            LearnKit.fillSelect(levelSel, ['AA 级', 'A 级', 'B 级'],
                function (v) { return v; },
                function (v) { return v + ' 绘本'; },
                { allText: '全部绘本 (24篇)' });
        } else {
            levelSel.hidden = true;
        }
        applyFilter();
    }

    getEl('enLevelSel').onchange = applyFilter;
    getEl('enItemSel').onchange = getEl('enReadMode').onchange = function () {
        renderItem(currentList[Number(getEl('enItemSel').value)] || currentList[0]);
    };
    getEl('btnEnStop').onclick = reader.stop;
    getEl('btnEnNext').onclick = function () {
        if (!currentList.length) return;
        var next = (Number(getEl('enItemSel').value) + 1) % currentList.length;
        getEl('enItemSel').value = String(next);
        renderItem(currentList[next]);
    };

    LearnKit.bindTabs('.mc-tabs .mc-tab', switchMode);
    LearnKit.loadData('kids/en-stories.json').then(function (data) {
        store.book = (data && data.books) || [];
        store.song = (data && data.songs) || [];
        switchMode('book');
    });
})();
