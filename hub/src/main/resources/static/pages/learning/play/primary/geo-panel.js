/**
 * 小学地理探索模块（中国 34 省级行政区 + 世界 24 个主要国家与首都）
 * 挂载在 window.PrimaryGeoPanel，供 china-science.js 传入数据后初始化
 */
window.PrimaryGeoPanel = (function () {
    'use strict';

    /**
     * 初始化中国 34 省市闪卡与省会/简称闯关问答
     * @param {Array<{name: string, abbr: string, cap: string, area: string, note: string}>} provinces 省份数据列表
     */
    function initChina(provinces) {
        LearnKit.flash(LearnKit.el('chinaFlash'), provinces.map(function (province) {
            return {
                main: province.name + '（' + province.abbr + '）',
                sub: '行政中心：' + province.cap + ' · ' + province.area,
                back: province.note,
                speak: province.name + '，简称' + province.abbr + '，行政中心' + province.cap + '。' + province.note
            };
        }));

        LearnKit.quiz(LearnKit.el('chinaQuiz'), {
            stage: 'primary',
            subject: '中国地理',
            cols: 2,
            autoSpeak: false,
            makeQ: function () {
                // 随机交替考查「省会」或「车牌简称」两种题型
                var askCapital = Math.random() < 0.5;
                var quizData = LearnKit.pickQuiz(provinces, function (province) {
                    var value = askCapital ? province.cap : province.name;
                    return { val: value, label: value };
                });
                return {
                    prompt: askCapital
                        ? (quizData.ans.name + '的行政中心（省会）是？')
                        : ('车牌简称「' + quizData.ans.abbr + '」代表哪个省市？'),
                    sub: '分区提示：' + quizData.ans.area,
                    answer: askCapital ? quizData.ans.cap : quizData.ans.name,
                    explain: quizData.ans.name + '（' + quizData.ans.abbr + '），行政中心 ' + quizData.ans.cap,
                    options: quizData.options
                };
            }
        });
    }

    /**
     * 初始化世界 24 个主要国家与首都闪卡及首都问答
     * @param {Array<{name: string, cap: string, cont: string, note: string}>} countries 世界国家数据列表
     */
    function initWorld(countries) {
        LearnKit.flash(LearnKit.el('worldFlash'), countries.map(function (country) {
            return {
                main: country.name,
                sub: '首都：' + country.cap + ' · ' + country.cont,
                back: country.note,
                speak: country.name + '，首都' + country.cap + '，' + country.note
            };
        }));

        LearnKit.quiz(LearnKit.el('worldQuiz'), {
            stage: 'primary',
            subject: '世界国家首都',
            cols: 2,
            autoSpeak: false,
            makeQ: function () {
                var quizData = LearnKit.pickQuiz(countries, function (country) {
                    return { val: country.cap, label: country.cap };
                });
                return {
                    prompt: quizData.ans.name + '的首都是哪座城市？',
                    sub: '所在大洲：' + quizData.ans.cont,
                    answer: quizData.ans.cap,
                    explain: quizData.ans.name + '的首都为' + quizData.ans.cap + '（' + quizData.ans.note + '）',
                    options: quizData.options
                };
            }
        });
    }

    /**
     * 统一初始化中国地理与世界地理两个面板
     * @param {Array<Object>} provinces 中国 34 省市数组
     * @param {Array<Object>} countries 世界 24 国数组
     */
    function init(provinces, countries) {
        initChina(provinces || []);
        initWorld(countries || []);
    }

    return { init: init };
})();
