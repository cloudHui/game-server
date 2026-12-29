/**
 * 启蒙小兔找萝卜迷宫模块（7×7 随机必有通路儿童迷宫，支持点击相邻格子、方向按钮和键盘操作）
 * 挂载在 window.KidsMaze，供 sticker-play.js 调用初始化
 */
window.KidsMaze = (function () {
    'use strict';

    /** 迷宫边长（奇数便于递归挖通墙体与通道） */
    var MAZE_SIZE = 7;

    /** 迷宫二维地图：1 表示树林墙，0 表示可走草地 */
    var mazeMap = [];
    /** 小白兔当前所在行列坐标 */
    var rabbitPos = { row: 1, col: 1 };
    /** 大胡萝卜终点行列坐标 */
    var goalPos = { row: 5, col: 5 };
    /** 本局是否已经成功吃到胡萝卜 */
    var isWon = false;

    /**
     * 使用深度优先随机回溯算法生成一张新的 7×7 必有通路迷宫
     */
    function generateMaze() {
        mazeMap = [];
        for (var row = 0; row < MAZE_SIZE; row++) {
            mazeMap[row] = new Array(MAZE_SIZE).fill(1);
        }

        /**
         * 从指定坐标出发向四周随机打通两格外的未访问通道
         * @param {number} curRow 当前行号
         * @param {number} curCol 当前列号
         */
        function carvePath(curRow, curCol) {
            mazeMap[curRow][curCol] = 0;
            MiniKit.shuffle([[-2, 0], [2, 0], [0, -2], [0, 2]]).forEach(function (step) {
                var nextRow = curRow + step[0];
                var nextCol = curCol + step[1];
                if (nextRow > 0 && nextRow < MAZE_SIZE - 1 && nextCol > 0 && nextCol < MAZE_SIZE - 1 && mazeMap[nextRow][nextCol] === 1) {
                    // 同时打通中间隔墙，保证路径连续
                    mazeMap[curRow + step[0] / 2][curCol + step[1] / 2] = 0;
                    carvePath(nextRow, nextCol);
                }
            });
        }

        carvePath(1, 1);
        rabbitPos = { row: 1, col: 1 };
        goalPos = { row: MAZE_SIZE - 2, col: MAZE_SIZE - 2 };
        mazeMap[goalPos.row][goalPos.col] = 0;
        isWon = false;
        LearnKit.tip(LearnKit.el('mazeMsg'), '帮小白兔沿着草地走到大胡萝卜身边吧！');
        renderMaze();
    }

    /**
     * 绘制 7×7 迷宫方格，点击小兔相邻的草地即可迈步前进
     */
    function renderMaze() {
        var gridBox = LearnKit.el('mazeGrid');
        gridBox.style.gridTemplateColumns = 'repeat(' + MAZE_SIZE + ', 1fr)';
        gridBox.innerHTML = '';

        for (var row = 0; row < MAZE_SIZE; row++) {
            for (var col = 0; col < MAZE_SIZE; col++) {
                (function (cellRow, cellCol) {
                    var isWall = mazeMap[cellRow][cellCol] === 1;
                    var isRabbit = cellRow === rabbitPos.row && cellCol === rabbitPos.col;
                    var isGoal = cellRow === goalPos.row && cellCol === goalPos.col;
                    var cellIcon = isWall ? '🌲' : (isRabbit ? '🐰' : (isGoal ? '🥕' : ''));

                    var cellBtn = LearnKit.btn(cellIcon, '', function () {
                        var dist = Math.abs(cellRow - rabbitPos.row) + Math.abs(cellCol - rabbitPos.col);
                        if (dist === 1) moveRabbit(cellRow - rabbitPos.row, cellCol - rabbitPos.col);
                    });
                    cellBtn.style.cssText = 'aspect-ratio:1/1;border:none;border-radius:10px;font-size:26px;cursor:pointer;background:' +
                        (isWall ? '#4ade80' : '#fef9c3');
                    gridBox.appendChild(cellBtn);
                })(row, col);
            }
        }
    }

    /**
     * 按方向偏移量移动小兔一步，并在到达胡萝卜时触发庆祝鼓励
     * @param {number} deltaRow 行位移（-1 上 / 1 下 / 0 不变）
     * @param {number} deltaCol 列位移（-1 左 / 1 右 / 0 不变）
     */
    function moveRabbit(deltaRow, deltaCol) {
        if (isWon) return;
        var nextRow = rabbitPos.row + deltaRow;
        var nextCol = rabbitPos.col + deltaCol;
        if (nextRow < 0 || nextRow >= MAZE_SIZE || nextCol < 0 || nextCol >= MAZE_SIZE || mazeMap[nextRow][nextCol] === 1) {
            return;
        }
        rabbitPos.row = nextRow;
        rabbitPos.col = nextCol;
        if (window.MiniSound) MiniSound.beep(500, 0.05);

        if (nextRow === goalPos.row && nextCol === goalPos.col) {
            isWon = true;
            LearnKit.tip(LearnKit.el('mazeMsg'), '🎉 小兔吃到胡萝卜啦！真厉害！', 'ok');
            LearnKit.addDone('kids', '趣味迷宫');
            LearnKit.cheer(5, '走出迷宫啦！');
            LearnKit.say('太棒了，小兔找到胡萝卜啦！');
        }
        renderMaze();
    }

    /**
     * 初始化迷宫模块，绑定「换张新迷宫」、方向按钮与键盘方向键/WASD
     */
    function init() {
        LearnKit.el('mazeNew').onclick = generateMaze;
        document.querySelectorAll('[data-md]').forEach(function (dirBtn) {
            dirBtn.onclick = function () {
                var parts = dirBtn.getAttribute('data-md').split(',');
                moveRabbit(Number(parts[0]), Number(parts[1]));
            };
        });
        window.addEventListener('keydown', function (event) {
            if (document.querySelector('[data-panel="maze"]').hidden) return;
            var keySteps = {
                ArrowUp: [-1, 0], w: [-1, 0],
                ArrowDown: [1, 0], s: [1, 0],
                ArrowLeft: [0, -1], a: [0, -1],
                ArrowRight: [0, 1], d: [0, 1]
            };
            if (keySteps[event.key]) moveRabbit(keySteps[event.key][0], keySteps[event.key][1]);
        });
        generateMaze();
    }

    return { init: init };
})();
