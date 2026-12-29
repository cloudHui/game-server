/**
 * 小学语文馆主控
 * 职责：加载部编版 79 首必背古诗、218 个高频成语与 120 条歇后语，并调度拼音拼读工坊
 * 注：拼音拼读工坊拆分在 pinyin-lab.js 中
 */
(function () {
    'use strict';

    LearnKit.initPage('primary');

    /** DOM 快捷查询函数 */
    var getEl = LearnKit.el;
    /** 全部 79 首部编版小学必背古诗数据列表 */
    var allPoems = [];

    /**
     * 按所选年级段筛选并渲染古诗翻面闪卡与上下句接龙闯关
     */
    function renderPoems() {
        var selectedGrade = getEl('poemGrade').value;
        var filteredPoems = selectedGrade === 'all'
            ? allPoems
            : allPoems.filter(function (poem) { return poem.grade === selectedGrade; });
        if (!filteredPoems.length) filteredPoems = allPoems;

        LearnKit.flash(getEl('poemFlash'), filteredPoems.map(function (poem) {
            var poemBody = poem.lines.map(function (line) { return line.t; }).join('，') + '。';
            return {
                main: poem.title,
                sub: poem.author + (poem.tag ? ' · ' + poem.tag : ''),
                back: '<strong>' + poemBody + '</strong><br><small style="color:#475569;">' + (poem.trans || poem.note) + '</small>',
                speak: poem.title + '，' + poem.author + '。' + poemBody
            };
        }));

        LearnKit.quiz(getEl('poemQuiz'), {
            stage: 'primary',
            subject: '小学古诗接龙',
            cols: 2,
            autoSpeak: false,
            makeQ: function () {
                var poem = MiniKit.pick(filteredPoems);
                var lineIndex = Math.floor(Math.random() * Math.max(1, poem.lines.length - 1));
                var prevLine = poem.lines[lineIndex].t;
                var nextLine = (poem.lines[lineIndex + 1] || poem.lines[0]).t;

                // 优先挑选字数相同的诗句作干扰项，保证迷惑度一致
                var sameLenPool = [];
                var otherLenPool = [];
                allPoems.forEach(function (otherPoem) {
                    otherPoem.lines.forEach(function (lineObj) {
                        if (lineObj.t === nextLine) return;
                        if (lineObj.t.length === nextLine.length && sameLenPool.indexOf(lineObj.t) < 0) {
                            sameLenPool.push(lineObj.t);
                        } else if (otherLenPool.indexOf(lineObj.t) < 0) {
                            otherLenPool.push(lineObj.t);
                        }
                    });
                });
                // 若罕见句长不足 3 个干扰项，从其他诗句补齐，保证始终 4 选 1
                if (sameLenPool.length < 3) {
                    sameLenPool = sameLenPool.concat(MiniKit.pick(otherLenPool, 3 - sameLenPool.length));
                }

                var optionTexts = MiniKit.shuffle([nextLine].concat(MiniKit.pick(sameLenPool, 3)));
                return {
                    prompt: '「' + prevLine + '」的下一句是？',
                    sub: '出自《' + poem.title + '》（' + poem.author + '）',
                    speak: prevLine + '，下一句是什么？',
                    answer: nextLine,
                    explain: prevLine + '，' + nextLine + '。',
                    options: optionTexts.map(function (text) { return { val: text, label: text }; })
                };
            }
        });
    }

    /**
     * 加载 218 条高频成语闪卡与 120 条趣味歇后语问答
     */
    function initIdiomsAndRiddles() {
        LearnKit.loadData('primary/idioms.json').then(function (data) {
            LearnKit.flash(getEl('idiomFlash'), (data.idioms || []).map(function (idiom) {
                return {
                    main: idiom.word,
                    sub: idiom.py,
                    back: '释义：' + idiom.mean + (idiom.src ? '<br><small style="color:#64748b;">出处：' + idiom.src + '</small>' : ''),
                    speak: idiom.word + '，' + idiom.mean
                };
            }));

            LearnKit.quiz(getEl('riddleQuiz'), {
                stage: 'primary',
                subject: '趣味歇后语',
                cols: 2,
                autoSpeak: false,
                makeQ: function () {
                    var quizData = LearnKit.pickQuiz(data.riddles || [], function (riddle) {
                        return { val: riddle.a, label: riddle.a };
                    });
                    return {
                        prompt: '歇后语：' + quizData.ans.q + ' —— （？）',
                        answer: quizData.ans.a,
                        explain: quizData.ans.q + ' —— ' + quizData.ans.a,
                        options: quizData.options
                    };
                }
            });
        });
    }

    getEl('poemGrade').onchange = renderPoems;
    LearnKit.bindTabs('.mc-tabs .mc-tab');
    PinyinLab.init();

    LearnKit.loadData('primary/poems.json').then(function (poems) {
        allPoems = poems || [];
        renderPoems();
    });
    initIdiomsAndRiddles();

    // 挂载 120 题小学字词与病句专项题库（易错字/多音字/近反义词/修辞病句）
    LearnKit.loadData('primary/cn-words.json').then(function (items) {
        BankRunner.mountChoiceBank(getEl('cnWordsArea'), {
            stage: 'primary',
            subject: '小学字词语法',
            items: items || [],
            cols: 2,
            allLabel: '全部字词与病句 (' + (items ? items.length : 0) + '题)'
        });
    });
})();
