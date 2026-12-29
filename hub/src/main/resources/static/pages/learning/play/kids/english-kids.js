/**
 * 启蒙英语磨耳朵主控
 * 职责：加载 kids/english.json（16 大主题 256 词 + 80 句日常亲子口语），支持闪卡跟读、听音点图与亲子对话
 */
(function () {
    'use strict';

    LearnKit.initPage('kids');

    /** DOM 快捷查询函数 */
    var getEl = LearnKit.el;
    /** 16 大生活主题词库数组 */
    var themeList = [];
    /** 80 句日常亲子口语数组 */
    var phraseList = [];
    /** 当前激活子标签：'flash' | 'quiz' | 'phrase' */
    var currentTab = 'flash';
    /** 亲子口语闪卡是否已初始化挂载 */
    var phraseMounted = false;

    /**
     * 按当前选中的主题与标签刷新跟读闪卡、听音闯关或亲子口语
     */
    function refreshView() {
        if (currentTab === 'phrase') {
            if (!phraseMounted && phraseList.length) {
                phraseMounted = true;
                BankRunner.mountEnPhrases(getEl('phraseArea'), phraseList, '全部亲子口语 (' + phraseList.length + '句)', '场景');
            }
            return;
        }

        var selectedTheme = themeList.find(function (theme) {
            return theme.id === getEl('themeSel').value;
        }) || themeList[0];
        if (!selectedTheme) return;

        var wordList = selectedTheme.items;
        if (currentTab === 'flash') {
            LearnKit.flash(getEl('flashArea'), wordList.map(function (wordItem) {
                return {
                    main: wordItem.icon + ' ' + wordItem.en,
                    sub: wordItem.cn,
                    back: '点「读一遍」跟着读：' + wordItem.en + '（' + wordItem.cn + '）',
                    speak: wordItem.en,
                    lang: 'en-US'
                };
            }), { lang: 'en-US' });
            return;
        }

        LearnKit.quiz(getEl('quizArea'), {
            stage: 'kids',
            subject: '英语磨耳朵',
            cols: 2,
            makeQ: function () {
                var quizData = LearnKit.pickQuiz(wordList, function (wordItem) {
                    return {
                        val: wordItem.en,
                        html: '<span style="font-size:44px;">' + wordItem.icon + '</span><span>' + wordItem.cn + '</span>'
                    };
                });
                return {
                    prompt: '🔊 ' + quizData.ans.en,
                    sub: '听声音，点出正确的图画！',
                    speak: quizData.ans.en,
                    lang: 'en-US',
                    answer: quizData.ans.en,
                    answerText: quizData.ans.en + ' (' + quizData.ans.cn + ')',
                    explain: quizData.ans.en + ' 就是 ' + quizData.ans.cn + '！',
                    options: quizData.options
                };
            }
        });
    }

    getEl('themeSel').onchange = refreshView;
    LearnKit.bindTabs('.mc-tabs .mc-tab', function (tabKey) {
        currentTab = tabKey;
        refreshView();
    });

    LearnKit.loadData('kids/english.json').then(function (data) {
        themeList = data.themes || [];
        phraseList = data.phrases || [];
        LearnKit.fillSelect(getEl('themeSel'), themeList,
            function (t) { return t.id; },
            function (t) { return t.name + ' (' + t.items.length + '词)'; });
        refreshView();
    });
})();
