/**
 * 小学地理与科学实验馆总入口
 * 职责：初始化小学页面主题、绑定标签切换、加载 primary/geo-sci.json 并分发给地理与科学两个独立模块
 * 注：地理模块在 geo-panel.js，科学实验模块在 science-lab.js
 */
(function () {
    'use strict';

    LearnKit.initPage('primary');
    LearnKit.bindTabs('.mc-tabs .mc-tab');

    LearnKit.loadData('primary/geo-sci.json').then(function (data) {
        PrimaryGeoPanel.init(data.provinces, data.worldCountries);
        PrimaryScienceLab.init(data.planets, data.scienceQuiz);
    });
})();
