/**
 * 启蒙「数字/字母连点成画」Canvas 互动模块
 * 职责：
 * 1. 支持 10 幅萌趣图案在「1→2→3 数字顺序」与「A→B→C 字母顺序」之间一键切换；
 * 2. 点击闪烁目标圆点即播放对应中/英文语音并连线，连完最后一笔自动绚丽上色与撒花庆祝。
 */
(function (global) {
    'use strict';

    /** DOM 快捷查询函数 */
    var getEl = LearnKit.el;
    /** 绘图画布与 2D 上下文 */
    var canvas = getEl('dotCanvas');
    var ctx = canvas.getContext('2d');

    /** 全部 10 幅图案配置数组 */
    var shapes = [];
    /** 当前选中的图案对象 */
    var current = null;
    /** 当前已成功点亮到的下标（0 表示待点第 1 个点） */
    var nextStep = 0;
    /** 是否已经闭合上色完成 */
    var finished = false;
    /** 累计完成画作数 */
    var doneCount = 0;

    /**
     * 将 0..100 归一化点位转换为画布实际像素坐标
     * @param {Array<number>} pt [nx, ny]
     * @returns {{x: number, y: number}} 画布像素坐标
     */
    function toPixel(pt) {
        return {
            x: 34 + (pt[0] / 100) * (canvas.width - 68),
            y: 26 + (pt[1] / 100) * (canvas.height - 52)
        };
    }

    /**
     * 根据标号模式返回第 idx 个点对应的显示标签（'1'..'15' 或 'A'..'O'）
     * @param {number} idx 点位下标
     * @returns {string} 显示标签
     */
    function labelOf(idx) {
        return getEl('dotLabelMode').value === 'abc'
            ? String.fromCharCode(65 + idx)
            : String(idx + 1);
    }

    /**
     * 重绘连点画布：已连线条、闭合上色及所有编号圆点
     */
    function render() {
        if (!current) return;
        ctx.clearRect(0, 0, canvas.width, canvas.height);

        var pts = current.pts.map(toPixel);
        // 绘制连线或完成后的彩色填充
        if (nextStep > 0) {
            ctx.beginPath();
            ctx.moveTo(pts[0].x, pts[0].y);
            for (var i = 1; i < nextStep; i++) {
                ctx.lineTo(pts[i].x, pts[i].y);
            }
            if (finished) {
                ctx.closePath();
                ctx.fillStyle = current.color + '55';
                ctx.fill();
            }
            ctx.strokeStyle = finished ? current.color : '#3b82f6';
            ctx.lineWidth = finished ? 6 : 4;
            ctx.lineJoin = 'round';
            ctx.lineCap = 'round';
            ctx.stroke();
        }

        // 绘制所有圆点与标签
        pts.forEach(function (p, idx) {
            var isDone = idx < nextStep;
            var isTarget = !finished && idx === nextStep;
            ctx.beginPath();
            ctx.arc(p.x, p.y, isTarget ? 21 : 16, 0, Math.PI * 2);
            ctx.fillStyle = isDone ? '#22c55e' : (isTarget ? '#ec4899' : '#e2e8f0');
            ctx.fill();
            ctx.lineWidth = isTarget ? 4 : 2;
            ctx.strokeStyle = isTarget ? '#fbcfe8' : '#ffffff';
            ctx.stroke();

            ctx.font = 'bold 15px Arial, sans-serif';
            ctx.textAlign = 'center';
            ctx.textBaseline = 'middle';
            ctx.fillStyle = (isDone || isTarget) ? '#ffffff' : '#334155';
            ctx.fillText(labelOf(idx), p.x, p.y);
        });

        if (finished) {
            ctx.font = '56px Arial, sans-serif';
            ctx.textAlign = 'center';
            ctx.textBaseline = 'middle';
            ctx.fillText(current.icon, canvas.width / 2, canvas.height / 2);
        }
    }

    /**
     * 加载指定下标图案并重置到第 1 个点
     * @param {number} idx 图案下标
     */
    function loadShape(idx) {
        current = shapes[idx] || shapes[0];
        nextStep = 0;
        finished = false;
        LearnKit.tip(getEl('dotMsg'), '请先点亮闪烁的「' + labelOf(0) + '」开始连线吧！');
        render();
    }

    /**
     * 响应画布点击，判断宝宝是否点中当前闪烁的目标圆点
     * @param {PointerEvent} ev 指针事件
     */
    function onCanvasTap(ev) {
        if (!current || finished) return;
        var tap = LearnKit.canvasPt(canvas, ev);
        var target = toPixel(current.pts[nextStep]);
        var dist = Math.hypot(tap.x - target.x, tap.y - target.y);
        if (dist > 34) {
            if (window.MiniSound) MiniSound.beep(260, 0.06, 'sine', 0.06);
            return;
        }

        var isAbc = getEl('dotLabelMode').value === 'abc';
        var tag = labelOf(nextStep);
        if (window.MiniSound) MiniSound.beep(480 + nextStep * 35, 0.08);
        LearnKit.say(tag, isAbc ? 'en-US' : 'zh-CN');
        nextStep++;

        if (nextStep >= current.pts.length) {
            finished = true;
            doneCount++;
            LearnKit.tip(getEl('dotMsg'), '🎉 哇！连出了一幅「' + current.name + ' (' + current.en + ')」！', 'ok');
            LearnKit.addDone('kids', '连点成画');
            LearnKit.cheer(doneCount, '小画家真棒！');
            setTimeout(function () { LearnKit.say(current.en + '，' + current.name, 'zh-CN'); }, 350);
        } else {
            LearnKit.tip(getEl('dotMsg'), '太棒啦！接下来请找「' + labelOf(nextStep) + '」');
        }
        render();
    }

    /**
     * 初始化连点成画模块
     * @param {Array<Object>} dotList 10 幅连点图案数组
     */
    function init(dotList) {
        shapes = dotList || [];
        LearnKit.fillSelect(getEl('dotShapeSel'), shapes,
            function (_, idx) { return idx; },
            function (s) { return s.icon + ' ' + s.name + ' (' + s.pts.length + '点)'; });
        getEl('dotShapeSel').onchange = function () { loadShape(Number(getEl('dotShapeSel').value) || 0); };
        getEl('dotLabelMode').onchange = function () { loadShape(Number(getEl('dotShapeSel').value) || 0); };
        getEl('btnDotReset').onclick = function () { loadShape(Number(getEl('dotShapeSel').value) || 0); };
        getEl('btnDotNext').onclick = function () {
            var next = (Number(getEl('dotShapeSel').value) + 1) % shapes.length;
            getEl('dotShapeSel').value = String(next);
            loadShape(next);
        };
        canvas.onpointerdown = onCanvasTap;
        loadShape(0);
    }

    global.KidsDotDraw = { init: init };
})(window);
