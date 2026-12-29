/**
 * 启蒙认知与好习惯 4 合 1 主控
 * 职责：加载 kids/cognition.json，按标签切换颜色形状、找不同比大小、垃圾分类与安全好习惯问答
 */
(function () {
    'use strict';

    LearnKit.initPage('kids');

    /** 认知题库数据包（含 colors / shapes / groups / trash / safety） */
    var cognitionData = null;
    /** 情绪与自然百科扩展题库（emotions + nature 共 60 题） */
    var wikiItems = [];

    /** 通用问答挂载容器 */
    var quizContainer = LearnKit.el('quizArea');

    /** 比大小题型随机使用的可爱图标池 */
    var SIZE_ICONS = ['🍎', '🍓', '⭐', '🌸', '🐻', '🎈', '🦋'];

    /**
     * 生成指定颜色和尺寸的 SVG 图形字符串
     * @param {{id: string, name: string, svg: string}} shape 形状配置对象
     * @param {string} fillHex 填充十六进制颜色值
     * @param {number} [sizePx=66] 图标宽高像素值
     * @returns {string} 可直接插入按钮的 SVG HTML 片段
     */
    function buildShapeSvg(shape, fillHex, sizePx) {
        var size = sizePx || 66;
        return '<svg width="' + size + '" height="' + size + '" viewBox="0 0 80 80">' +
            shape.svg.replace('#COLOR#', fillHex) + '</svg>';
    }

    /**
     * 构造一道「颜色配对」或「形状配对」随机题目
     * @returns {Object} 符合 LearnUi.quiz 格式的题目对象
     */
    function makeShapeQuestion() {
        if (Math.random() < 0.5) {
            var targetShape = MiniKit.pick(cognitionData.shapes);
            var colorQuiz = LearnKit.pickQuiz(cognitionData.colors, function (colorItem) {
                return { val: colorItem.name, html: buildShapeSvg(targetShape, colorItem.hex) + '<span>' + colorItem.name + '</span>' };
            });
            return {
                prompt: '请找出 ' + colorQuiz.ans.name + ' 的' + targetShape.name,
                speak: '请找出' + colorQuiz.ans.name + '的' + targetShape.name,
                answer: colorQuiz.ans.name,
                options: colorQuiz.options
            };
        }
        var targetColor = MiniKit.pick(cognitionData.colors);
        var shapeQuiz = LearnKit.pickQuiz(cognitionData.shapes, function (shapeItem) {
            return { val: shapeItem.id, html: buildShapeSvg(shapeItem, targetColor.hex) + '<span>' + shapeItem.name + '</span>' };
        });
        return {
            prompt: '哪一个是 ' + shapeQuiz.ans.name + ' 呢？',
            speak: '请点一点' + shapeQuiz.ans.name,
            answer: shapeQuiz.ans.id,
            answerText: shapeQuiz.ans.name,
            options: shapeQuiz.options
        };
    }

    /**
     * 构造一道「找不同类」或「比大小」观察力题目
     * @returns {Object} 符合 LearnUi.quiz 格式的题目对象
     */
    function makeOddOrSizeQuestion() {
        if (Math.random() < 0.5) {
            // 随机抽 2 个不同分类：第 1 类取 3 个常规项，第 2 类取 1 个异类作为正确答案
            var twoGroups = MiniKit.pick(cognitionData.groups, 2);
            var oddItem = MiniKit.pick(twoGroups[1].items);
            var mixedItems = MiniKit.shuffle(MiniKit.pick(twoGroups[0].items, 3).concat([oddItem]));
            return {
                prompt: '哪一个和大家不是同一类？',
                sub: '仔细看一看，找出特别的那一个',
                speak: '哪一个和大家不是同一类呀？',
                answer: oddItem,
                explain: oddItem + '属于' + twoGroups[1].name + '！',
                options: mixedItems.map(function (entry) {
                    var parts = entry.split(' ');
                    return { val: entry, html: '<span style="font-size:38px;">' + parts[0] + '</span><span>' + parts[1] + '</span>' };
                })
            };
        }
        var icon = MiniKit.pick(SIZE_ICONS);
        var askBiggest = Math.random() < 0.5;
        return {
            prompt: '请找出最' + (askBiggest ? '大' : '小') + '的图案！',
            speak: '请找出最' + (askBiggest ? '大' : '小') + '的图案',
            answer: askBiggest ? 68 : 26,
            answerText: askBiggest ? '最大的' : '最小的',
            options: MiniKit.shuffle([26, 38, 52, 68]).map(function (fontSize) {
                return { val: fontSize, html: '<span style="font-size:' + fontSize + 'px;line-height:1;">' + icon + '</span>' };
            })
        };
    }

    /**
     * 构造一道「四色垃圾分类」环保常识题目
     * @returns {Object} 符合 LearnUi.quiz 格式的题目对象
     */
    function makeTrashQuestion() {
        var item = MiniKit.pick(cognitionData.trash);
        return {
            prompt: item.item + ' 应该放进哪个垃圾桶？',
            speak: item.item.replace(/^.\s*/, '') + '应该放进哪个垃圾桶？',
            answer: item.bin,
            explain: item.tip,
            options: [
                { val: '可回收物', html: '♻️ 蓝色<br>可回收物' },
                { val: '厨余垃圾', html: '🍏 绿色<br>厨余垃圾' },
                { val: '有害垃圾', html: '☣️ 红色<br>有害垃圾' },
                { val: '其他垃圾', html: '🗑️ 灰色<br>其他垃圾' }
            ]
        };
    }

    /**
     * 构造一道「生活安全与礼貌好习惯」情景问答
     * @returns {Object} 符合 LearnUi.quiz 格式的题目对象
     */
    function makeSafetyQuestion() {
        var item = MiniKit.pick(cognitionData.safety);
        return {
            prompt: item.q,
            speak: item.q.replace(/^.\s*/, ''),
            answer: item.ans,
            explain: item.exp,
            options: MiniKit.shuffle(item.opts).map(function (choice) {
                return { val: choice, label: choice };
            })
        };
    }

    /**
     * 按顶部激活标签启动对应的认知闯关模式
     * @param {string} tabKey 标签键值：'shape' | 'odd' | 'sort' | 'safety' | 'wiki'
     */
    function startTab(tabKey) {
        if (!cognitionData) return;
        if (tabKey === 'wiki') {
            BankRunner.mountChoiceBank(quizContainer, {
                stage: 'kids',
                subject: '情绪与百科',
                items: wikiItems,
                cols: 3,
                autoSpeak: true,
                allLabel: '全部情绪与自然百科 (' + wikiItems.length + '题)'
            });
            return;
        }
        var tabConfigs = {
            shape:  { subject: '颜色形状',     makeQ: makeShapeQuestion,     cols: 2 },
            odd:    { subject: '找不同比大小', makeQ: makeOddOrSizeQuestion, cols: 2 },
            sort:   { subject: '垃圾分类',     makeQ: makeTrashQuestion,     cols: 2 },
            safety: { subject: '安全好习惯',   makeQ: makeSafetyQuestion,    cols: 3 }
        };
        var activeConfig = tabConfigs[tabKey] || tabConfigs.shape;
        LearnKit.quiz(quizContainer, {
            stage: 'kids',
            subject: activeConfig.subject,
            cols: activeConfig.cols,
            sayOk: '真棒',
            makeQ: activeConfig.makeQ
        });
    }

    LearnKit.bindTabs('.mc-tabs .mc-tab', startTab);
    Promise.all([
        LearnKit.loadData('kids/cognition.json'),
        LearnKit.loadData('kids/life-wiki.json')
    ]).then(function (res) {
        cognitionData = res[0];
        var wiki = res[1] || {};
        wikiItems = (wiki.emotions || []).concat(wiki.nature || []);
        startTab('shape');
    });
})();
