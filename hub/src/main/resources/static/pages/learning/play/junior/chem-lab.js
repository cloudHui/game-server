/**
 * 初中化学互动模块（完整 118 号元素周期表 + 30 道中考化学方程式配平）
 * 挂载在 window.JuniorChemLab，供 stem-hub.js 加载 junior/chem.json 后初始化
 */
window.JuniorChemLab = (function () {
    'use strict';

    /** 除 1~36 号外中考常见的重点高号位元素原子序数集合（银/锡/碘/钡/钨/铂/金/汞/铅/铀） */
    var EXTRA_EXAM_ATOMIC_NUMS = [47, 50, 53, 56, 74, 78, 79, 80, 82, 92];

    /** 全部 118 号化学元素数据数组 [{z, sym, name, mass, kind, use}] */
    var allElements = [];

    /**
     * 按下拉框范围渲染元素周期表网格（支持 46 种中考重点元素与 118 号全表切换）
     */
    function renderPeriodicTable() {
        var gridBox = LearnKit.el('ptGrid');
        var infoBox = LearnKit.el('ptInfo');
        var scope = LearnKit.el('ptScope').value;

        var visibleList = scope === 'all'
            ? allElements
            : allElements.filter(function (elem) {
                return elem.z <= 36 || EXTRA_EXAM_ATOMIC_NUMS.indexOf(elem.z) >= 0;
            });

        /**
         * 高亮选中元素并在顶部详情卡片展示相对原子质量与常见用途
         * @param {Object} elem 元素数据对象
         * @param {HTMLButtonElement} cellBtn 被点击的元素卡片按钮
         */
        function showElementDetail(elem, cellBtn) {
            gridBox.querySelectorAll('.pt-cell').forEach(function (cell) { cell.classList.remove('active'); });
            if (cellBtn) cellBtn.classList.add('active');
            infoBox.innerHTML =
                '<div class="qz-big">' + elem.z + ' 号 · ' + elem.sym + '（' + elem.name + '）</div>' +
                '<div class="qz-sub" style="font-size:15px;color:#334155;">相对原子质量：' + elem.mass + ' · ' + elem.use + '</div>';
        }

        gridBox.innerHTML = '';
        visibleList.forEach(function (elem, index) {
            var cellBtn = LearnKit.btn('', 'pt-cell ' + elem.kind, function () {
                showElementDetail(elem, cellBtn);
                LearnKit.say(elem.z + '号元素' + elem.name + '，' + elem.use);
            });
            cellBtn.innerHTML = '<small>' + elem.z + '</small><b>' + elem.sym + '</b><small>' + elem.name + '</small>';
            gridBox.appendChild(cellBtn);
            if (index === 0) showElementDetail(elem, cellBtn);
        });
    }

    /**
     * 初始化元素周期表与 30 道质量守恒方程式配平选择题
     * @param {{elements: Array<Object>, equations: Array<Object>}} chemData 化学题库数据包
     */
    function init(chemData) {
        allElements = (chemData && chemData.elements) || [];
        LearnKit.el('ptScope').onchange = renderPeriodicTable;
        renderPeriodicTable();

        LearnKit.quiz(LearnKit.el('chemQuiz'), {
            stage: 'junior',
            subject: '化学方程式配平',
            cols: 4,
            autoSpeak: false,
            makeQ: function () {
                var item = MiniKit.pick((chemData && chemData.equations) || []);
                return {
                    prompt: item.q,
                    sub: '依据质量守恒定律，选出【 ? 】处最小整数系数',
                    answer: item.ans,
                    explain: item.exp,
                    options: item.opts.map(function (coeff) { return { val: coeff, label: coeff }; })
                };
            }
        });
    }

    return { init: init };
})();
