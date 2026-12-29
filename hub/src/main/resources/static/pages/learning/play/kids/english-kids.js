/**
 * 启蒙英语磨耳朵主控
 * 职责：按需加载 kids/english.json（10 大生活主题共 160 词），切换看图跟读闪卡与听音选图闯关
 */
(function () {
    'use strict';

    LearnKit.initPage('kids');

    /** DOM 快捷查询函数 */
    var getEl = LearnKit.el;
    /** 10 大生活主题数组 [{id, name, items}] */
    var themeList = [];
    /** 当前激活的子标签（'flash' 闪卡 / 'quiz' 听音闯关） */
    var currentTab = 'flash';

    /**
     * 按当前选中的主题与标签重新渲染跟读闪卡或听音选图题
     */
    function refreshView() {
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

    // 加载 10 主题 160 词离线数据并填充主题下拉框
    LearnKit.loadData('kids/english.json').then(function (data) {
        themeList = data.themes || [];
        var themeSelect = getEl('themeSel');
        themeSelect.innerHTML = '';
        themeList.forEach(function (theme) {
            var optNode = document.createElement('option');
            optNode.value = theme.id;
            optNode.textContent = theme.name + ' (' + theme.items.length + '词)';
            themeSelect.appendChild(optNode);
        });
        refreshView();
    });
})();
