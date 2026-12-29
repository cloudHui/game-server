/**
 * 初中数学函数图像实验室与方程/勾股定理自测主控
 * 职责：实时绘制一次/反比例/二次函数图像并解析顶点、对称轴与判别式；提供方程与勾股定理随机问答
 */
(function () {
    'use strict';

    LearnKit.initPage('junior');

    /** DOM 快捷查询函数 */
    var getEl = LearnKit.el;
    /** 函数图像绘图画布 */
    var canvas = getEl('fnCanvas');
    /** Canvas 2D 绘图上下文 */
    var ctx = canvas.getContext('2d');
    /** 坐标系每 1 个数学单位对应的画布像素长度 */
    var PIXELS_PER_UNIT = 32;
    /** 常见勾股数三元组列表 [直角边a, 直角边b, 斜边c] */
    var PYTHAGOREAN_TRIPLES = [[3, 4, 5], [5, 12, 13], [6, 8, 10], [8, 15, 17], [9, 12, 15]];

    /**
     * 在画布上绘制背景坐标网格与居中的 X / Y 坐标轴
     * @param {number} width 画布宽度
     * @param {number} height 画布高度
     * @param {number} originX 原点 X 像素坐标
     * @param {number} originY 原点 Y 像素坐标
     */
    function drawAxesAndGrid(width, height, originX, originY) {
        ctx.clearRect(0, 0, width, height);
        ctx.strokeStyle = '#e2e8f0';
        ctx.lineWidth = 1;
        for (var gx = originX % PIXELS_PER_UNIT; gx < width; gx += PIXELS_PER_UNIT) {
            ctx.beginPath(); ctx.moveTo(gx, 0); ctx.lineTo(gx, height); ctx.stroke();
        }
        for (var gy = originY % PIXELS_PER_UNIT; gy < height; gy += PIXELS_PER_UNIT) {
            ctx.beginPath(); ctx.moveTo(0, gy); ctx.lineTo(width, gy); ctx.stroke();
        }

        ctx.strokeStyle = '#475569';
        ctx.lineWidth = 2;
        ctx.beginPath();
        ctx.moveTo(0, originY); ctx.lineTo(width, originY);
        ctx.moveTo(originX, 0); ctx.lineTo(originX, height);
        ctx.stroke();
    }

    /**
     * 根据当前函数类型与滑块参数 (a, b, c) 重绘函数曲线并更新解析式与几何性质说明
     */
    function drawGraph() {
        var width = canvas.width;
        var height = canvas.height;
        var originX = width / 2;
        var originY = height / 2;
        var fnType = getEl('fnType').value;
        var paramA = Number(getEl('pA').value);
        var paramB = Number(getEl('pB').value);
        var paramC = Number(getEl('pC').value);

        getEl('vA').textContent = String(paramA);
        getEl('vB').textContent = String(paramB);
        getEl('vC').textContent = String(paramC);

        drawAxesAndGrid(width, height, originX, originY);

        // 逐 2 像素采样绘制平滑曲线，遇到反比例间断点或越界时自动抬笔
        ctx.strokeStyle = '#4f46e5';
        ctx.lineWidth = 3;
        ctx.beginPath();
        var isPenDown = false;
        for (var pixelX = 0; pixelX <= width; pixelX += 2) {
            var mathX = (pixelX - originX) / PIXELS_PER_UNIT;
            if (fnType === 'inv' && Math.abs(mathX) < 0.08) { isPenDown = false; continue; }
            var mathY = fnType === 'linear'
                ? (paramA * mathX + paramB)
                : (fnType === 'inv' ? (paramA / mathX) : (paramA * mathX * mathX + paramB * mathX + paramC));
            var pixelY = originY - mathY * PIXELS_PER_UNIT;
            if (pixelY < -200 || pixelY > height + 200) { isPenDown = false; continue; }
            if (!isPenDown) { ctx.moveTo(pixelX, pixelY); isPenDown = true; }
            else ctx.lineTo(pixelX, pixelY);
        }
        ctx.stroke();

        updateFormulaProps(fnType, paramA, paramB, paramC);
    }

    /**
     * 更新右侧解析式文案以及斜率、象限、对称轴、顶点与判别式分析
     * @param {string} fnType 函数类型：'linear' | 'inv' | 'quad'
     * @param {number} paramA 参数 a（或比例系数 k）
     * @param {number} paramB 参数 b
     * @param {number} paramC 参数 c
     */
    function updateFormulaProps(fnType, paramA, paramB, paramC) {
        var formulaNode = getEl('fnFormula');
        var propsNode = getEl('fnProps');

        if (fnType === 'linear') {
            formulaNode.textContent = 'y = ' + paramA + 'x + (' + paramB + ')';
            propsNode.textContent = paramA === 0
                ? '常函数：平行于 x 轴的水平直线，y 恒等于 ' + paramB
                : ('斜率 k=' + paramA + '（' + (paramA > 0 ? '单调递增' : '单调递减') + '），y 轴截距 (0, ' +
                    paramB + ')，x 轴交点 (' + (-paramB / paramA).toFixed(2) + ', 0)');
            return;
        }
        if (fnType === 'inv') {
            formulaNode.textContent = 'y = ' + paramA + ' / x';
            propsNode.textContent = paramA === 0
                ? 'k=0 时退化为 x 轴（x≠0）'
                : ('双曲线位于第 ' + (paramA > 0 ? '一、三' : '二、四') + ' 象限，关于原点对称，每象限内 ' +
                    (paramA > 0 ? 'y 随 x 增大而减小' : 'y 随 x 增大而增大'));
            return;
        }

        formulaNode.textContent = 'y = ' + paramA + 'x² + (' + paramB + ')x + (' + paramC + ')';
        if (Math.abs(paramA) < 1e-6) {
            propsNode.textContent = 'a=0 时退化为一次函数 y = ' + paramB + 'x + ' + paramC;
            return;
        }
        var vertexX = -paramB / (2 * paramA);
        var vertexY = paramA * vertexX * vertexX + paramB * vertexX + paramC;
        var delta = paramB * paramB - 4 * paramA * paramC;
        propsNode.textContent = '开口向' + (paramA > 0 ? '上' : '下') +
            ' · 对称轴 x=' + vertexX.toFixed(2) +
            ' · 顶点 (' + vertexX.toFixed(2) + ', ' + vertexY.toFixed(2) + ')' +
            ' · Δ=' + delta.toFixed(1) +
            (delta > 0 ? '（2个实根）' : (delta === 0 ? '（1个重根）' : '（无实根）'));
    }

    /**
     * 随机生成一道一元一次方程求解题或勾股定理求斜边题
     * @returns {Object} 符合 LearnUi.quiz 格式的题目对象
     */
    function makeEquationOrGeometryQ() {
        if (Math.random() < 0.5) {
            var coeff = 2 + Math.floor(Math.random() * 6);
            var rootX = -4 + Math.floor(Math.random() * 10);
            var constant = -6 + Math.floor(Math.random() * 13);
            var rightSide = coeff * rootX + constant;
            return {
                prompt: '解方程：' + coeff + 'x ' + (constant >= 0 ? '+ ' + constant : '- ' + (-constant)) + ' = ' + rightSide,
                answer: rootX,
                explain: coeff + 'x = ' + (rightSide - constant) + '，解得 x = ' + rootX,
                options: LearnKit.numOpts(rootX, undefined, undefined, 1).map(function (opt) {
                    return { val: opt.val, label: 'x = ' + opt.val };
                })
            };
        }
        var triple = MiniKit.pick(PYTHAGOREAN_TRIPLES);
        return {
            prompt: '直角三角形两条直角边分别为 ' + triple[0] + ' 和 ' + triple[1] + '，斜边长为？',
            sub: '勾股定理：a² + b² = c²',
            answer: triple[2],
            explain: triple[0] + '² + ' + triple[1] + '² = ' + (triple[2] * triple[2]) + '，故斜边 c = ' + triple[2],
            options: LearnKit.numOpts(triple[2], 3, undefined, 1)
        };
    }

    LearnKit.quiz(getEl('eqQuiz'), {
        stage: 'junior',
        subject: '初中方程与几何',
        cols: 2,
        autoSpeak: false,
        makeQ: makeEquationOrGeometryQ
    });

    getEl('fnType').onchange = getEl('pA').oninput = getEl('pB').oninput = getEl('pC').oninput = drawGraph;
    LearnKit.bindTabs('.mc-tabs .mc-tab');
    drawGraph();

    // 挂载初中数学核心公式闪卡与中考分类题库
    LearnKit.loadData('junior/math-bank.json').then(function (data) {
        var formulas = (data && data.formulas) || [];
        var quizItems = (data && data.quiz) || [];
        BankRunner.mountBankPair(getEl('mathFormFlash'), getEl('mathExamQuiz'), {
            stage: 'junior',
            subject: '初中数学专题',
            flashItems: formulas,
            quizItems: quizItems,
            flashLabel: '全部核心公式 (' + formulas.length + '条)',
            quizLabel: '全部中考专题 (' + quizItems.length + '题)'
        });
    });
})();
