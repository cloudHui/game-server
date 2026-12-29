/**
 * 启蒙美育与专注力页面总入口
 * 职责：初始化启蒙页面主题、绑定顶部三标签切换，并启动贴纸画、翻牌、迷宫三个独立子模块
 */
(function () {
    'use strict';

    LearnKit.initPage('kids');
    LearnKit.bindTabs('.mc-tabs .mc-tab');

    // 分别初始化 3 个独立子游戏模块
    KidsSticker.init();
    KidsMemory.init();
    KidsMaze.init();
})();
