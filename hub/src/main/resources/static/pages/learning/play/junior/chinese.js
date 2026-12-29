/**
 * 初中语文主控
 * 职责：加载 junior/poems.json，提供部编版 7–9 年级 128 篇古诗文滚动翻卡、221 组名句默写与 60 条文言实虚词
 */
(function () {
    'use strict';

    LearnKit.initPage('junior');

    /** DOM 快捷查询函数 */
    var getEl = LearnKit.el;
    /** 初中语文总数据包 {poems, quotes, classical} */
    var chineseData = null;

    /**
     * 按当前下拉框选中的年级刷新古诗文翻卡与名句默写题
     */
    function renderByGrade() {
        var selectedGrade = getEl('cnGrade').value;
        var poemList = selectedGrade === 'all'
            ? chineseData.poems
            : chineseData.poems.filter(function (poem) { return String(poem.grade) === selectedGrade; });
        var quoteList = selectedGrade === 'all'
            ? chineseData.quotes
            : chineseData.quotes.filter(function (quote) { return String(quote.g) === selectedGrade; });

        if (!poemList.length) poemList = chineseData.poems;
        if (quoteList.length < 4) quoteList = chineseData.quotes;

        LearnKit.flash(getEl('poemFlash'), poemList.map(function (poem) {
            var fullBodyHtml = poem.lines.join('<br>');
            var transHtml = poem.trans
                ? '<hr style="margin:8px 0;border:none;border-top:1px solid #e2e8f0;"><small style="color:#475569;">译文：' + poem.trans + '</small>'
                : '';
            return {
                main: poem.title,
                sub: poem.author + ' · ' + poem.grade + '年级',
                back: '<div class="fl-scroll">' + fullBodyHtml + transHtml + '</div>',
                // 语音朗读截取前 8 句，避免长文朗读耗时过长
                speak: poem.title + '，' + poem.author + '。' + poem.lines.slice(0, 8).join('')
            };
        }));

        LearnKit.quiz(getEl('quoteQuiz'), {
            stage: 'junior',
            subject: '初中名句默写',
            cols: 2,
            autoSpeak: false,
            makeQ: function () {
                var quizData = LearnKit.pickQuiz(quoteList, function (quote) {
                    return { val: quote.down, label: quote.down };
                });
                return {
                    prompt: '「' + quizData.ans.up + '」的下一句是？',
                    sub: '出处：' + quizData.ans.src,
                    speak: quizData.ans.up,
                    answer: quizData.ans.down,
                    explain: quizData.ans.up + '，' + quizData.ans.down + '。（' + quizData.ans.src + '）',
                    options: quizData.options
                };
            }
        });
    }

    /**
     * 初始化 60 个中考高频文言实词/虚词的闪卡与释义选择闯关
     * @param {Array<{word: string, sent: string, mean: string}>} classicalWords 文言词列表
     */
    function initClassicalPanel(classicalWords) {
        LearnKit.flash(getEl('clsFlash'), classicalWords.map(function (item) {
            return {
                main: item.word,
                sub: '例句：' + item.sent,
                back: '释义：' + item.mean,
                speak: item.word + '，' + item.sent + '，意思是' + item.mean
            };
        }));

        LearnKit.quiz(getEl('clsQuiz'), {
            stage: 'junior',
            subject: '文言实词虚词',
            cols: 2,
            autoSpeak: false,
            makeQ: function () {
                var quizData = LearnKit.pickQuiz(classicalWords, function (item) {
                    return { val: item.mean, label: item.mean };
                });
                return {
                    prompt: '「' + quizData.ans.sent + '」中，【' + quizData.ans.word + '】的意思是？',
                    answer: quizData.ans.mean,
                    explain: quizData.ans.word + '：' + quizData.ans.mean,
                    options: quizData.options
                };
            }
        });
    }

    getEl('cnGrade').onchange = renderByGrade;
    LearnKit.bindTabs('.mc-tabs .mc-tab');

    LearnKit.loadData('junior/poems.json').then(function (data) {
        chineseData = data;
        renderByGrade();
        initClassicalPanel(data.classical || []);
    });
})();
