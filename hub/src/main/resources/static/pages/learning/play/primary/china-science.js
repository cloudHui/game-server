/**
 * 小学地理与科学实验馆总入口
 * 职责：加载基础包 primary/geo-sci.json 与扩展分片 primary/geo-sci-ext.json，合并后分发给地理与科学模块
 * 注：地理模块在 geo-panel.js，科学实验模块在 science-lab.js
 */
(function () {
    'use strict';

    LearnKit.initPage('primary');
    LearnKit.bindTabs('.mc-tabs .mc-tab');

    Promise.all([
        LearnKit.loadData('primary/geo-sci.json'),
        LearnKit.loadData('primary/geo-sci-ext.json')
    ]).then(function (res) {
        var base = res[0] || {};
        var ext = res[1] || {};
        var allCountries = (base.worldCountries || []).concat(ext.extraCountries || []);
        var allScience = (base.scienceQuiz || []).concat(ext.extraScience || []);
        PrimaryGeoPanel.init(base.provinces || [], allCountries);
        PrimaryScienceLab.init(base.planets || [], allScience);
    });
})();
