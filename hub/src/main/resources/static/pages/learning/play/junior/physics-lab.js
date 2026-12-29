/**
 * 初中物理公式交互实验模块（欧姆定律 I = U / R 与杠杆平衡 F₁L₁ = F₂L₂）
 * 挂载在 window.JuniorPhysicsLab，供 stem-hub.js 调用初始化
 */
window.JuniorPhysicsLab = (function () {
    'use strict';

    /**
     * 根据电压与电阻滑块实时计算电流与电功率并刷新展示
     */
    function updateOhmLaw() {
        var voltage = Number(LearnKit.el('phyU').value);
        var resistance = Number(LearnKit.el('phyR').value);
        var current = voltage / resistance;
        var power = voltage * current;

        LearnKit.el('phyOhmOut').innerHTML =
            '<div class="qz-big">I = ' + current.toFixed(2) + ' A</div>' +
            '<div class="qz-sub">U=' + voltage + 'V · R=' + resistance + 'Ω · 电功率 P = <strong>' + power.toFixed(2) + ' W</strong></div>';
    }

    /**
     * 根据动力、动力臂与阻力臂滑块实时计算平衡阻力并判定省力/费力/等臂杠杆
     */
    function updateLeverBalance() {
        var force1 = Number(LearnKit.el('levF1').value);
        var arm1 = Number(LearnKit.el('levL1').value);
        var arm2 = Number(LearnKit.el('levL2').value);
        var force2 = (force1 * arm1) / arm2;
        var leverType = arm1 > arm2 ? '省力杠杆' : (arm1 < arm2 ? '费力杠杆' : '等臂杠杆');

        LearnKit.el('levOut').innerHTML =
            '<div class="qz-big">平衡阻力 F₂ = ' + force2.toFixed(1) + ' N</div>' +
            '<div class="qz-sub">F₁×L₁ = ' + (force1 * arm1) + ' N·cm · 当前为 <strong>' + leverType + '</strong></div>';
    }

    /**
     * 绑定物理实验滑块监听并渲染初始计算结果
     */
    function init() {
        var getEl = LearnKit.el;
        getEl('phyU').oninput = getEl('phyR').oninput = updateOhmLaw;
        getEl('levF1').oninput = getEl('levL1').oninput = getEl('levL2').oninput = updateLeverBalance;
        updateOhmLaw();
        updateLeverBalance();
    }

    return { init: init };
})();
