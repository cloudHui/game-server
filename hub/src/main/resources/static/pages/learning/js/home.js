/**
 * 三学段学习乐园首页主控
 * 职责：学段标签切换、学习入口卡片渲染、顶部语音开关、近期打卡概况与云同步徽章刷新
 * 注：错题本与家庭资料柜弹窗逻辑拆分在 home-modals.js 中
 */
(function () {
    'use strict';

    /** DOM 快捷查询函数 */
    var getEl = LearnKit.el;
    /** 本地缓存键：记住家长/孩子上次停留的学段 */
    var STAGE_STORAGE_KEY = 'learn_stage_v2';

    /** 当前激活的学段标识（默认启蒙 kids） */
    var currentStage = MiniKit.get(STAGE_STORAGE_KEY, 'kids');
    if (!LEARN_CATALOG[currentStage]) currentStage = 'kids';

    /** 学习模块卡片网格容器 */
    var cardGrid = getEl('learnGrid');
    /** 当前学段副标题说明节点 */
    var stageDescNode = getEl('stageDesc');
    /** 顶栏累计完成练习与近 7 天打卡概况节点 */
    var doneCountNode = getEl('doneCount');
    /** 顶栏跨端云同步状态徽章节点 */
    var syncBadgeNode = getEl('syncBadge');
    /** 错题本按钮（带未掌握条数角标） */
    var wrongBtn = getEl('btnWrong');
    /** 语音开关按钮 */
    var voiceBtn = getEl('btnVoice');

    // 绑定返回主大厅链接并自动挂载全屏按钮
    MiniKit.back('backLink', '/pages/lobby/index.html');
    if (getEl('adminLink') && typeof appUrl === 'function') {
        getEl('adminLink').href = appUrl('/pages/learning/admin.html');
    }

    /**
     * 刷新顶栏练习总次数、近 7 天打卡概况、错题本待复习数和云同步状态
     */
    function refreshHeaderStats() {
        var total = LearnKit.getDoneCount();
        var recent = LearnKit.getRecentStats ? LearnKit.getRecentStats() : { todayCount: 0, weekCount: 0 };
        doneCountNode.textContent = '今日 ' + recent.todayCount + ' 次 · 近7天 ' + recent.weekCount + ' 次 · 累计 ' + total + ' 次';

        var wrongItems = LearnKit.getWrongs();
        wrongBtn.textContent = '📒 错题本' + (wrongItems.length ? ' (' + wrongItems.length + ')' : '');
        voiceBtn.textContent = LearnKit.isVoiceOn() ? '🔊 语音开' : '🔇 静音';

        if (syncBadgeNode && window.LearnSync) {
            syncBadgeNode.textContent = LearnSync.getState().label;
        }
    }

    /**
     * 切换到指定学段并重新渲染该学段下的所有学习模块卡片
     * @param {string} nextStage 目标学段标识（kids / primary / junior）
     */
    function switchStage(nextStage) {
        currentStage = LEARN_CATALOG[nextStage] ? nextStage : 'kids';
        MiniKit.set(STAGE_STORAGE_KEY, currentStage);
        document.body.className = 'learn-page stage-' + currentStage;

        document.querySelectorAll('.stage-tab').forEach(function (tabBtn) {
            tabBtn.classList.toggle('active', tabBtn.getAttribute('data-stage') === currentStage);
        });

        var stageConfig = LEARN_CATALOG[currentStage];
        stageDescNode.textContent = stageConfig.desc;
        cardGrid.innerHTML = '';

        stageConfig.items.forEach(function (moduleItem) {
            var cardLink = document.createElement('a');
            cardLink.className = 'lk-item';
            cardLink.href = moduleItem.href;
            cardLink.innerHTML =
                '<div>' +
                    '<div class="lk-item-top"><span class="lk-ico">' + moduleItem.icon + '</span><span class="lk-tag">' + moduleItem.tag + '</span></div>' +
                    '<h3>' + moduleItem.title + '</h3>' +
                    '<p>' + moduleItem.desc + '</p>' +
                '</div>' +
                '<span class="lk-go">开始学习</span>';
            cardGrid.appendChild(cardLink);
        });
        refreshHeaderStats();
    }

    // 绑定学段切换、语音开关与云同步回调
    document.querySelectorAll('.stage-tab').forEach(function (tabBtn) {
        tabBtn.onclick = function () { switchStage(tabBtn.getAttribute('data-stage')); };
    });
    voiceBtn.onclick = function () {
        var enabled = LearnKit.toggleVoice();
        refreshHeaderStats();
        if (enabled) LearnKit.say('语音播报已开启');
    };
    if (window.LearnSync) {
        LearnSync.onChange(refreshHeaderStats);
    }

    HomeModals.init(refreshHeaderStats);
    switchStage(currentStage);
})();
