/**
 * 启蒙汉字田字格手写画板与标准 SVG 逐笔笔顺演示器
 * 挂载在 window.TracePad，负责手指/鼠标描红、笔色切换、清屏与笔顺动画播放
 */
window.TracePad = (function () {
    'use strict';

    /** 逐笔演示相邻两笔之间的间隔时间（毫秒） */
    var STROKE_STEP_MS = 520;

    /**
     * 创建一个绑定到指定 Canvas 与 SVG 容器的田字格描红控制器
     * @param {HTMLCanvasElement} canvas 手写描红画布节点
     * @param {SVGElement} svgOverlay 标准笔顺动画叠加层节点
     * @returns {{clear: Function, stopAnim: Function, setColor: Function, playStrokes: Function}} 画板控制接口
     */
    function create(canvas, svgOverlay) {
        /** Canvas 2D 绘图上下文 */
        var ctx = canvas.getContext('2d');
        /** 当前选中的画笔颜色（默认蓝笔） */
        var penColor = '#2563eb';
        /** 指针是否正在按下书写 */
        var isDrawing = false;
        /** 上一个采样的画布坐标点（用于连线平滑绘制） */
        var lastPoint = null;
        /** 笔顺逐笔动画定时器句柄 */
        var animTimer = null;

        /** 清空画布上的手写笔迹 */
        function clear() {
            ctx.clearRect(0, 0, canvas.width, canvas.height);
        }

        /** 停止正在播放的笔顺动画并清空矢量叠加层 */
        function stopAnim() {
            if (animTimer) {
                clearInterval(animTimer);
                animTimer = null;
            }
            svgOverlay.innerHTML = '';
        }

        /**
         * 切换当前画笔颜色
         * @param {string} hexColor 颜色色值（如 '#ec4899'）
         */
        function setColor(hexColor) {
            penColor = hexColor || '#2563eb';
        }

        /**
         * 按给定 SVG 笔画路径数组逐笔高亮播放标准笔顺动画
         * @param {Array<string>} strokePaths 按笔顺排列的 SVG path d 字符串数组
         */
        function playStrokes(strokePaths) {
            if (!strokePaths || !strokePaths.length) return;
            stopAnim();
            var stepIndex = 0;

            /** 绘制截至当前 stepIndex 的笔画，最新一笔用醒目红色标出 */
            function renderStep() {
                // hanzi-writer-data 采用原点在左下角的字体坐标系，需沿 Y 轴翻转并平移对齐
                var markup = '<g transform="scale(1,-1) translate(0,-900)">';
                for (var i = 0; i <= stepIndex && i < strokePaths.length; i++) {
                    var isCurrent = i === stepIndex;
                    markup += '<path d="' + strokePaths[i] + '" fill="' + (isCurrent ? '#ef4444' : '#334155') +
                        '" opacity="' + (isCurrent ? '0.9' : '0.45') + '"/>';
                }
                svgOverlay.innerHTML = markup + '</g>';
                if (window.MiniSound) MiniSound.beep(480 + stepIndex * 28, 0.06);
                stepIndex++;
                if (stepIndex >= strokePaths.length) {
                    clearInterval(animTimer);
                    animTimer = null;
                }
            }

            renderStep();
            if (strokePaths.length > 1) animTimer = setInterval(renderStep, STROKE_STEP_MS);
        }

        // 绑定触控与鼠标统一起笔、移动、抬笔事件
        canvas.onpointerdown = function (event) {
            event.preventDefault();
            stopAnim();
            isDrawing = true;
            lastPoint = LearnKit.canvasPt(canvas, event);
            if (canvas.setPointerCapture) canvas.setPointerCapture(event.pointerId);
        };
        canvas.onpointermove = function (event) {
            if (!isDrawing) return;
            var currentPoint = LearnKit.canvasPt(canvas, event);
            ctx.strokeStyle = penColor;
            ctx.lineWidth = 18;
            ctx.lineCap = 'round';
            ctx.lineJoin = 'round';
            ctx.beginPath();
            ctx.moveTo(lastPoint.x, lastPoint.y);
            ctx.lineTo(currentPoint.x, currentPoint.y);
            ctx.stroke();
            lastPoint = currentPoint;
        };
        canvas.onpointerup = function () { isDrawing = false; };

        return { clear: clear, stopAnim: stopAnim, setColor: setColor, playStrokes: playStrokes };
    }

    return { create: create };
})();
