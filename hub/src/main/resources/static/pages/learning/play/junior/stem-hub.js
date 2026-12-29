/**
 * 初中理化生史地互动馆总入口
 * 职责：加载基础与扩展离线分片 JSON，统一驱动化学、物理、历史时间轴与生物地理四大专题模块
 * 注：化学在 chem-lab.js，物理交互在 physics-lab.js，历史与生地在 history-lab.js
 */
(function () {
    'use strict';

    LearnKit.initPage('junior');
    LearnKit.bindTabs('.mc-tabs .mc-tab');
    JuniorPhysicsLab.init();

    // 1. 加载物理核心公式闪卡与力热光电专题题库
    LearnKit.loadData('junior/phy-bank.json').then(function (phyData) {
        var formulas = (phyData && phyData.formulas) || [];
        var quizItems = (phyData && phyData.quiz) || [];
        BankRunner.mountBankPair(LearnKit.el('phyFormFlash'), LearnKit.el('phyExamQuiz'), {
            stage: 'junior',
            subject: '初中物理专题',
            flashItems: formulas,
            quizItems: quizItems,
            flashLabel: '物理核心公式 (' + formulas.length + '条)',
            quizLabel: '物理专题题库 (' + quizItems.length + '题)'
        });
    });

    // 2. 并行加载化学、史地生基础包与扩展分片，合并挂载全部专题
    Promise.all([
        LearnKit.loadData('junior/chem.json'),
        LearnKit.loadData('junior/hist-geo.json'),
        LearnKit.loadData('junior/stem-ext.json')
    ]).then(function (res) {
        var chem = res[0] || {};
        var histGeo = res[1] || {};
        var ext = res[2] || {};

        JuniorChemLab.init(chem);

        // 挂载化学必背方程式速查 + 物质颜色/沉淀/气体检验闪卡
        var eqCards = (ext.extraEquations || []).map(function (eq) {
            return {
                cat: '必背化学方程式',
                main: eq.eq,
                sub: eq.react + ' → ' + eq.prod + (eq.cond ? '（' + eq.cond + '）' : ''),
                back: eq.note
            };
        });
        var subCards = (ext.substances || []);
        var chemGuide = eqCards.concat(subCards);
        BankRunner.mountFlashBank(LearnKit.el('chemGuideFlash'), {
            allLabel: '化学必背方程式与物质检验速查 (' + chemGuide.length + '条)',
            items: chemGuide
        });

        // 合并中外历史大事件（按年份+范围双重去重）与初中生物地理题库
        var mergedHistory = (histGeo.historyEvents || []).slice();
        var seenKey = {};
        mergedHistory.forEach(function (ev) { seenKey[ev.year + ':' + ev.scope] = true; });
        (ext.extraHistory || []).forEach(function (ev) {
            var key = ev.y + ':' + ev.s;
            if (!seenKey[key]) {
                seenKey[key] = true;
                mergedHistory.push({ year: ev.y, text: ev.t, scope: ev.s });
            }
        });

        var baseBioGeo = (histGeo.bioGeoQuiz || []).map(function (q) {
            return Object.assign({ cat: '综合基础' }, q);
        });
        var allBioGeo = baseBioGeo.concat(ext.extraBioGeo || []);

        JuniorHistoryLab.init({ historyEvents: mergedHistory, bioGeoQuiz: allBioGeo });
        BankRunner.mountChoiceBank(LearnKit.el('bioGeoQuiz'), {
            stage: 'junior',
            subject: '生物与地理',
            items: allBioGeo,
            cols: 2,
            allLabel: '全部生物与地理 (' + allBioGeo.length + '题)'
        });
    });
})();
