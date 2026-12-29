/**
 * 初中英语主控
 * 职责：按需加载人教版 PEP 初中 7–9 年级全 5 册共 2,642 词，并提供 96 个不规则动词三态闯关
 */
(function () {
    'use strict';

    LearnKit.initPage('junior');

    /** DOM 快捷查询函数 */
    var getEl = LearnKit.el;

    /**
     * 按分册编号加载初中英语词库并渲染音标闪卡与听音选义快测
     * @param {string} bookId 分册标识（'g7-s1' / 'g7-s2' / 'g8-s1' / 'g8-s2' / 'g9'）
     */
    function loadBook(bookId) {
        LearnKit.loadData('junior/en-' + bookId + '.json').then(function (wordList) {
            LearnKit.flash(getEl('enFlash'), wordList.map(function (wordItem) {
                return {
                    main: wordItem.en,
                    sub: (wordItem.ph ? wordItem.ph + ' · ' : '') + wordItem.u,
                    back: '中文释义：' + wordItem.cn,
                    speak: wordItem.en,
                    lang: 'en-US'
                };
            }), { lang: 'en-US' });

            LearnKit.quiz(getEl('enQuiz'), {
                stage: 'junior',
                subject: '初中PEP核心词',
                cols: 2,
                makeQ: function () {
                    var quizData = LearnKit.pickQuiz(wordList, function (wordItem) {
                        return { val: wordItem.cn, label: wordItem.cn };
                    });
                    return {
                        prompt: quizData.ans.en,
                        sub: (quizData.ans.ph || '') + ' · 听读音选释义',
                        speak: quizData.ans.en,
                        lang: 'en-US',
                        answer: quizData.ans.cn,
                        explain: quizData.ans.en + ' = ' + quizData.ans.cn,
                        options: quizData.options
                    };
                }
            });
        });
    }

    /**
     * 启动 96 个中考高频不规则动词「过去式 / 过去分词」三态闯关
     * @param {Array<[string, string, string, string]>} verbList 不规则动词四元组 [原形, 过去式, 过去分词, 中文]
     */
    function initIrregularVerbs(verbList) {
        LearnKit.quiz(getEl('verbQuiz'), {
            stage: 'junior',
            subject: '不规则动词三态',
            cols: 2,
            makeQ: function () {
                // 随机交替考查过去式（下标 1）与过去分词（下标 2）
                var askPastParticiple = Math.random() < 0.5;
                var quizData = LearnKit.pickQuiz(verbList, function (verbTuple) {
                    var targetForm = askPastParticiple ? verbTuple[2] : verbTuple[1];
                    return { val: targetForm, label: targetForm };
                });
                return {
                    prompt: quizData.ans[0] + '（' + quizData.ans[3] + '）的' + (askPastParticiple ? '过去分词' : '过去式') + '是？',
                    speak: quizData.ans[0],
                    lang: 'en-US',
                    answer: askPastParticiple ? quizData.ans[2] : quizData.ans[1],
                    explain: quizData.ans[0] + ' → ' + quizData.ans[1] + ' → ' + quizData.ans[2],
                    options: quizData.options
                };
            }
        });
    }

    getEl('enBook').onchange = function (event) { loadBook(event.target.value); };
    LearnKit.bindTabs('.mc-tabs .mc-tab');

    // 加载 5 册索引与不规则动词表
    LearnKit.loadData('junior/en-index.json').then(function (bookIndex) {
        LearnKit.fillSelect(getEl('enBook'), bookIndex,
            function (b) { return b.id; },
            function (b) { return 'PEP ' + b.name + ' (' + b.count + '词)'; });
        if (bookIndex.length) loadBook(bookIndex[0].id);
    });

    LearnKit.loadData('junior/en-verbs.json').then(initIrregularVerbs);

    // 挂载初中高频短语闪卡与中考语法单选
    LearnKit.loadData('junior/en-grammar.json').then(function (data) {
        var phrases = (data && data.phrases) || [];
        var grammar = (data && data.grammar) || [];
        BankRunner.mountEnPhrases(getEl('enPhraseFlash'), phrases, '全部高频短语 (' + phrases.length + '条)', '专题');
        BankRunner.mountChoiceBank(getEl('enGramQuiz'), {
            stage: 'junior',
            subject: '初中英语语法',
            items: grammar,
            cols: 2,
            allLabel: '全部中考语法 (' + grammar.length + '题)'
        });
    });
})();
