/**
 * 初中理化生史地互动馆总入口
 * 职责：初始化初中主题、绑定 4 科标签，加载离线 JSON 后分别启动化学、物理、史地生三个独立模块
 * 注：化学在 chem-lab.js，物理在 physics-lab.js，历史与生地在 history-lab.js
 */
(function () {
    'use strict';

    LearnKit.initPage('junior');
    LearnKit.bindTabs('.mc-tabs .mc-tab');

    // 物理实验纯公式实时计算，无需等待 JSON 立即初始化
    JuniorPhysicsLab.init();

    // 按需加载化学与史地生题库并启动对应互动面板
    LearnKit.loadData('junior/chem.json').then(JuniorChemLab.init);
    LearnKit.loadData('junior/hist-geo.json').then(JuniorHistoryLab.init);
})();
