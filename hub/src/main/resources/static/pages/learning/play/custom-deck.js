/**
 * 家长自定义题单管理与云同步主控
 * 职责：
 * 1. 维护家长自定义题单的新建、编辑、删除与批量粘贴解析；
 * 2. 提供宝宝识字/亲子英语一键示例导入，并与 LearnSync 云端双向同步；
 * 3. 联动 CustomDictate 刷新听写与闪卡闯关面板。
 */
(function () {
    'use strict';

    LearnKit.initPage('primary');

    /** DOM 快捷查询函数 */
    var getEl = LearnKit.el;
    /** 当前正在编辑的题单 ID（null 表示新建） */
    var editingId = null;

    /**
     * 解析家长文本框中按行粘贴的词条内容（支持 = / ： / Tab 分隔）
     * @param {string} rawText 原始多行文本
     * @returns {Array<{q: string, a: string}>} 规范化词条数组
     */
    function parseLines(rawText) {
        var rows = [];
        String(rawText || '').split(/\r?\n/).forEach(function (line) {
            var trimmed = line.trim();
            if (!trimmed || rows.length >= 80) return;
            var parts = trimmed.split(/\s*[=＝:：\t]\s*/);
            var q = (parts[0] || '').trim();
            if (q) rows.push({ q: q, a: parts.slice(1).join(' ').trim() });
        });
        return rows;
    }

    /**
     * 渲染左侧已保存题单列表并同步刷新听写/练习两个下拉框
     */
    function refreshAllDecks() {
        var decks = LearnStore.getDecks();
        var listBox = getEl('deckList');
        listBox.innerHTML = '';

        if (!decks.length) {
            listBox.innerHTML = '<p class="mc-tip">还没有自定义题单，点右上角导入示例或直接在右侧新建吧！</p>';
        } else {
            decks.forEach(function (deck) {
                var row = document.createElement('div');
                row.className = 'lk-list-row';
                var langTag = deck.lang === 'en-US' ? '英语' : '中文';
                row.innerHTML = '<div><strong>' + LearnKit.esc(deck.title) + '</strong><br><span class="mc-tip">' +
                    langTag + ' · 共 ' + deck.items.length + ' 条</span></div>';

                var ops = document.createElement('div');
                ops.className = 'mc-row';
                ops.appendChild(LearnKit.btn('听写', 'mc-primary', function () {
                    getEl('dictDeckSel').value = deck.id;
                    CustomDictate.openDeck(deck.id);
                    document.querySelector('.mc-tab[data-tab="dictate"]').click();
                }));
                ops.appendChild(LearnKit.btn('编辑', 'mc-soft', function () { fillFormForEdit(deck); }));
                ops.appendChild(LearnKit.btn('删除', 'mc-soft', function () { deleteDeck(deck.id); }));
                row.appendChild(ops);
                listBox.appendChild(row);
            });
        }

        var deckVal = function (d) { return d.id; };
        var deckText = function (d) { return d.title + ' (' + d.items.length + '条)'; };
        LearnKit.fillSelect(getEl('dictDeckSel'), decks, deckVal, deckText, { keepPrev: true });
        LearnKit.fillSelect(getEl('pracDeckSel'), decks, deckVal, deckText, { keepPrev: true });
        CustomDictate.openDeck(getEl('dictDeckSel').value);
        CustomDictate.renderPractice(getEl('pracDeckSel').value);
    }

    /**
     * 将某套题单载入右侧编辑表单
     * @param {Object} deck 题单对象
     */
    function fillFormForEdit(deck) {
        editingId = deck.id;
        getEl('formHeading').textContent = '✏️ 正在编辑：' + deck.title;
        getEl('deckTitle').value = deck.title;
        getEl('deckLang').value = deck.lang || 'zh-CN';
        getEl('deckInput').value = deck.items.map(function (it) {
            return it.a ? (it.q + '=' + it.a) : it.q;
        }).join('\n');
        LearnKit.tip(getEl('formMsg'), '修改完成后点「保存并云同步」即可生效');
    }

    /**
     * 重置右侧表单为新建状态
     */
    function resetForm() {
        editingId = null;
        getEl('formHeading').textContent = '➕ 新建自定义题单（自动云同步）';
        getEl('deckTitle').value = '';
        getEl('deckLang').value = 'zh-CN';
        getEl('deckInput').value = '';
        LearnKit.tip(getEl('formMsg'), '支持用 = 或 ： 分隔词条与提示，最多 80 条');
    }

    /**
     * 保存新建或编辑后的题单并触发云端同步
     */
    function saveCurrentForm() {
        var title = getEl('deckTitle').value.trim();
        var items = parseLines(getEl('deckInput').value);
        if (!title) return LearnKit.tip(getEl('formMsg'), '请先填写题单名称', 'warn');
        if (!items.length) return LearnKit.tip(getEl('formMsg'), '请至少输入 1 条学习内容', 'warn');

        var decks = LearnStore.getDecks();
        var nextDeck = {
            id: editingId || ('d_' + Date.now()),
            title: title,
            lang: getEl('deckLang').value,
            updatedAt: Date.now(),
            items: items
        };
        var idx = decks.findIndex(function (d) { return d.id === nextDeck.id; });
        if (idx >= 0) decks[idx] = nextDeck;
        else decks.unshift(nextDeck);

        LearnStore.saveDecks(decks);
        LearnKit.tip(getEl('formMsg'), '✅ 已保存「' + title + '」（' + items.length + '条）并触发云同步！', 'ok');
        resetForm();
        refreshAllDecks();
    }

    /**
     * 删除指定题单并同步云端
     * @param {string} deckId 待删除题单 ID
     */
    function deleteDeck(deckId) {
        LearnStore.saveDecks(LearnStore.getDecks().filter(function (d) { return d.id !== deckId; }));
        if (editingId === deckId) resetForm();
        refreshAllDecks();
    }

    /**
     * 一键导入内置示例题单（4岁生字或英语词）方便零门槛体验
     * @param {string} title 示例标题
     * @param {string} lang 语音语言
     * @param {Array<{q: string, a: string}>} items 词条数组
     */
    function importSample(title, lang, items) {
        var decks = LearnStore.getDecks();
        decks.unshift({ id: 'd_' + Date.now(), title: title, lang: lang, updatedAt: Date.now(), items: items });
        LearnStore.saveDecks(decks);
        refreshAllDecks();
    }

    getEl('btnSaveDeck').onclick = saveCurrentForm;
    getEl('btnResetForm').onclick = resetForm;
    getEl('btnSampleCn').onclick = function () {
        importSample('宝宝每日识字听写', 'zh-CN', [
            { q: '太阳', a: '每天从东方升起' }, { q: '月亮', a: '晚上挂在天空' },
            { q: '高山', a: '高高的山峰' }, { q: '小河', a: '清清的流水' },
            { q: '花朵', a: '春天开放真美丽' }, { q: '小鸟', a: '长着翅膀天上飞' },
            { q: '苹果', a: '红彤彤的脆水果' }, { q: '开心', a: '笑眯眯的好心情' }
        ]);
    };
    getEl('btnSampleEn').onclick = function () {
        importSample('亲子英语高频 8 词', 'en-US', [
            { q: 'Apple', a: '苹果' }, { q: 'Banana', a: '香蕉' },
            { q: 'Rabbit', a: '小兔子' }, { q: 'Rainbow', a: '彩虹' },
            { q: 'Morning', a: '早上' }, { q: 'Happy', a: '开心的' },
            { q: 'Friend', a: '好朋友' }, { q: 'Family', a: '温馨家庭' }
        ]);
    };

    if (window.LearnSync) {
        LearnSync.onChange(function (st) {
            var hint = getEl('deckSyncHint');
            if (hint) hint.textContent = st.label;
            refreshAllDecks();
        });
    }

    CustomDictate.bindControls();
    LearnKit.bindTabs('.mc-tabs .mc-tab', function (tabKey) {
        if (tabKey !== 'dictate') CustomDictate.stopAuto();
    });
    refreshAllDecks();
})();
