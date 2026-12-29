/**
 * 小学数学思维实验模块（6×6 网格轴对称画板 + 鸡兔同笼假设法直观演示）
 * 挂载在 window.PrimaryMathLab，供 primary/math.js 调用初始化
 */
window.PrimaryMathLab = (function () {
    'use strict';

    /** 对称网格行数 */
    var GRID_ROWS = 6;
    /** 单侧网格列数（左右合计 6 列） */
    var HALF_COLS = 3;

    /** 左侧随机生成的参考图案矩阵（6×3，0 熄灭 / 1 点亮） */
    var leftGrid = [];
    /** 右侧供孩子点击绘制的图案矩阵（6×3，0 熄灭 / 1 点亮） */
    var rightGrid = [];

    /**
     * 随机生成新的左侧对称原图并清空右侧待画区
     */
    function newSymmetryPuzzle() {
        leftGrid = [];
        rightGrid = [];
        for (var row = 0; row < GRID_ROWS; row++) {
            leftGrid[row] = [0, 0, 0];
            rightGrid[row] = [0, 0, 0];
            for (var col = 0; col < HALF_COLS; col++) {
                leftGrid[row][col] = Math.random() < 0.45 ? 1 : 0;
            }
        }
        // 固定点亮两处参考格，防止随机结果过于稀疏
        leftGrid[1][2] = 1;
        leftGrid[3][1] = 1;
        LearnKit.tip(LearnKit.el('symMsg'), '沿中间红线，点亮右侧与左侧完全对称的方格！');
        renderSymmetryGrid();
    }

    /**
     * 重绘 6×6 轴对称方格画板（中间画红线作为对称轴，右侧格子可点击翻转）
     */
    function renderSymmetryGrid() {
        var gridBox = LearnKit.el('symGrid');
        gridBox.innerHTML = '';
        for (var row = 0; row < GRID_ROWS; row++) {
            for (var col = 0; col < HALF_COLS * 2; col++) {
                (function (cellRow, cellCol) {
                    var isLeftHalf = cellCol < HALF_COLS;
                    var isActive = isLeftHalf ? leftGrid[cellRow][cellCol] : rightGrid[cellRow][cellCol - HALF_COLS];
                    var cellBtn = LearnKit.btn('', '', isLeftHalf ? null : function () {
                        rightGrid[cellRow][cellCol - HALF_COLS] ^= 1;
                        renderSymmetryGrid();
                        checkSymmetryMatch();
                    });
                    cellBtn.style.cssText = 'aspect-ratio:1/1;border:1px solid #cbd5e1;border-radius:6px;cursor:pointer;background:' +
                        (isActive ? (isLeftHalf ? '#2563eb' : '#10b981') : '#f8fafc') +
                        (cellCol === HALF_COLS - 1 ? ';border-right:3px solid #ef4444' : '');
                    gridBox.appendChild(cellBtn);
                })(row, col);
            }
        }
    }

    /**
     * 检查右侧每一格是否与左侧呈左右镜像对称
     */
    function checkSymmetryMatch() {
        for (var row = 0; row < GRID_ROWS; row++) {
            for (var col = 0; col < HALF_COLS; col++) {
                if (leftGrid[row][col] !== rightGrid[row][HALF_COLS - 1 - col]) return;
            }
        }
        LearnKit.tip(LearnKit.el('symMsg'), '🎉 完美轴对称！空间想象力满分！', 'ok');
        LearnKit.addDone('primary', '轴对称画板');
        LearnKit.cheer(5, '对称小能手！');
    }

    /**
     * 根据鸡兔数量滑块实时渲染头像、总头数、总脚数与假设法推理步骤
     */
    function renderChickenRabbit() {
        var chickenCount = Number(LearnKit.el('chRange').value);
        var rabbitCount = Number(LearnKit.el('rbRange').value);
        var totalHeads = chickenCount + rabbitCount;
        var totalLegs = chickenCount * 2 + rabbitCount * 4;

        LearnKit.el('crVisual').innerHTML =
            '<div class="bead-row" style="font-size:28px;">' + '🐔'.repeat(chickenCount) + '🐰'.repeat(rabbitCount) + '</div>' +
            '<p class="mt-sm" style="font-size:15px;">共 <strong>' + totalHeads + '</strong> 个头，<strong>' + totalLegs +
            '</strong> 只脚（🐔 ' + chickenCount + '×2 + 🐰 ' + rabbitCount + '×4）</p>' +
            '<p class="mc-tip mt-sm">💡 假设全是鸡应有 ' + (totalHeads * 2) + ' 只脚，多出 ' + (totalLegs - totalHeads * 2) +
            ' 只脚；每只兔多 2 只脚，所以兔 = <strong>' + rabbitCount + ' 只</strong>！</p>';
    }

    /**
     * 初始化轴对称与鸡兔同笼两个交互实验并绑定控件事件
     */
    function init() {
        LearnKit.el('btnNewSym').onclick = newSymmetryPuzzle;
        LearnKit.el('chRange').oninput = renderChickenRabbit;
        LearnKit.el('rbRange').oninput = renderChickenRabbit;
        newSymmetryPuzzle();
        renderChickenRabbit();
    }

    return { init: init };
})();
