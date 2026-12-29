/**
 * 成长学习乐园通用分片题库与闪卡挂载引擎（启蒙 / 小学 / 初中全学段共用）
 * 职责：
 * 1. 统一承载「按分类筛选 + 选择题自测」与「按分类筛选 + 翻面闪卡」两种高频模式；
 * 2. 彻底消除各学段页面重复编写下拉框筛选、抽题与 LearnKit.quiz/flash 胶水代码。
 */
window.BankRunner = (function () {
    'use strict';

    /**
     * 从条目列表中提取去重后的分类名称列表（保持原有出现顺序）
     * @param {Array<Object>} items 题库条目数组
     * @returns {Array<string>} 去重分类名数组
     */
    function collectCategories(items) {
        var list = [];
        items.forEach(function (item) {
            if (item && item.cat && list.indexOf(item.cat) < 0) {
                list.push(item.cat);
            }
        });
        return list;
    }

    /**
     * 按选定分类筛选条目，选 'all' 时返回全部
     * @param {Array<Object>} items 全量条目
     * @param {string} cat 当前选中的分类名
     * @returns {Array<Object>} 过滤后的条目列表
     */
    function filterByCat(items, cat) {
        if (!cat || cat === 'all') return items;
        var matched = items.filter(function (it) { return it.cat === cat; });
        return matched.length ? matched : items;
    }

    /**
     * 在容器顶部挂载可选的分类筛选条并返回一个独立内容子容器
     * @param {HTMLElement} host 外部挂载容器
     * @param {Array<string>} cats 分类名称数组
     * @param {string} allLabel 「全部」选项文案
     * @param {Function} onChange 切换分类后的回调
     * @returns {HTMLElement} 下方内容区容器
     */
    function buildFilterLayout(host, cats, allLabel, onChange) {
        host.innerHTML = '';
        if (cats.length > 1) {
            var bar = document.createElement('div');
            bar.className = 'mc-row mb-sm';
            var label = document.createElement('span');
            label.className = 'mc-tip';
            label.textContent = '专题筛选：';
            var select = document.createElement('select');
            select.className = 'mc-soft';
            select.setAttribute('aria-label', '专题筛选');
            LearnKit.fillSelect(select, cats, function (c) { return c; }, function (c) { return c; }, {
                allText: allLabel || ('全部专题 (' + cats.length + '类)')
            });
            select.onchange = function () { onChange(select.value); };
            bar.appendChild(label);
            bar.appendChild(select);
            host.appendChild(bar);
        }
        var body = document.createElement('div');
        host.appendChild(body);
        return body;
    }

    /**
     * 挂载标准选择题题库（数据项结构：{cat?, q, opts[], ans, exp?, speak?, lang?}）
     * @param {HTMLElement} container 挂载容器
     * @param {Object} cfg 配置项 {stage, subject, items, cols?, autoSpeak?, allLabel?, lang?}
     */
    function mountChoiceBank(container, cfg) {
        if (!container || !cfg || !Array.isArray(cfg.items) || !cfg.items.length) return;
        var cats = collectCategories(cfg.items);
        var activePool = cfg.items;
        var quizHost = null;

        /** 按当前分类启动或重启选择题引擎 */
        function startQuiz(cat) {
            activePool = filterByCat(cfg.items, cat);
            LearnKit.quiz(quizHost, {
                stage: cfg.stage,
                subject: cfg.subject,
                cols: cfg.cols || 2,
                autoSpeak: cfg.autoSpeak === true,
                makeQ: function () {
                    var item = MiniKit.pick(activePool);
                    return {
                        prompt: item.q,
                        sub: item.cat ? ('专题：' + item.cat) : (item.sub || ''),
                        speak: item.speak || (cfg.autoSpeak ? item.q : ''),
                        lang: item.lang || cfg.lang || 'zh-CN',
                        answer: item.ans,
                        explain: item.exp || '',
                        options: MiniKit.shuffle(item.opts.slice()).map(function (optText) {
                            return { val: optText, label: optText };
                        })
                    };
                }
            });
        }

        quizHost = buildFilterLayout(container, cats, cfg.allLabel || ('全部 (' + cfg.items.length + '题)'), startQuiz);
        startQuiz('all');
    }

    /**
     * 挂载标准翻面闪卡库（数据项结构：{cat?, main, sub?, back, speak?, lang?}）
     * @param {HTMLElement} container 挂载容器
     * @param {Object} cfg 配置项 {items, lang?, allLabel?}
     */
    function mountFlashBank(container, cfg) {
        if (!container || !cfg || !Array.isArray(cfg.items) || !cfg.items.length) return;
        var cats = collectCategories(cfg.items);
        var flashHost = null;
        var flashCtrl = null;

        /** 按当前分类刷新闪卡列表 */
        function applyCat(cat) {
            var filtered = filterByCat(cfg.items, cat);
            if (flashCtrl) {
                flashCtrl.setItems(filtered);
            } else {
                flashCtrl = LearnKit.flash(flashHost, filtered, { lang: cfg.lang || 'zh-CN' });
            }
        }

        flashHost = buildFilterLayout(container, cats, cfg.allLabel || ('全部 (' + cfg.items.length + '张)'), applyCat);
        applyCat('all');
    }

    /**
     * 将标准英文口语/句型/短语列表 ({cat, en, cn}) 挂载为带分类筛选的英文朗读闪卡
     * @param {HTMLElement} container 挂载容器
     * @param {Array<{cat: string, en: string, cn: string}>} list 英文句型或短语数组
     * @param {string} allLabel 「全部」下拉项文案
     * @param {string} [subPrefix='场景'] 副标题前缀（如 '场景' / '专题'）
     */
    function mountEnPhrases(container, list, allLabel, subPrefix) {
        var prefix = subPrefix || '场景';
        mountFlashBank(container, {
            lang: 'en-US',
            allLabel: allLabel,
            items: (list || []).map(function (item) {
                return {
                    cat: item.cat,
                    main: item.en,
                    sub: prefix + '：' + item.cat,
                    back: item.cn,
                    speak: item.en,
                    lang: 'en-US'
                };
            })
        });
    }

    /**
     * 一键挂载「闪卡库 + 专题选择题」双栏组合（复用于数理公式、英语语法等模块）
     * @param {HTMLElement} flashEl 左侧闪卡挂载容器
     * @param {HTMLElement} quizEl 右侧选择题挂载容器
     * @param {Object} cfg 配置项 {stage, subject, flashItems, quizItems, flashLabel, quizLabel, cols?, lang?}
     */
    function mountBankPair(flashEl, quizEl, cfg) {
        if (!cfg) return;
        mountFlashBank(flashEl, {
            lang: cfg.lang || 'zh-CN',
            allLabel: cfg.flashLabel,
            items: cfg.flashItems || []
        });
        mountChoiceBank(quizEl, {
            stage: cfg.stage,
            subject: cfg.subject,
            items: cfg.quizItems || [],
            cols: cfg.cols || 2,
            allLabel: cfg.quizLabel
        });
    }

    return {
        mountChoiceBank: mountChoiceBank,
        mountFlashBank: mountFlashBank,
        mountEnPhrases: mountEnPhrases,
        mountBankPair: mountBankPair
    };
})();
