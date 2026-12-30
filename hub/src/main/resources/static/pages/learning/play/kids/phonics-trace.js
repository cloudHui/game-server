/**
 * 26 字母四线三格描红画板子模块（供 phonics-park.js 调用）
 * 职责：
 * 1. 绘制标准英语四线三格与浅灰虚影描红字母（支持大小写对照/单独练习）；
 * 2. 响应触控与鼠标指针书写，并提供听发音、重写、切换下一个字母交互。
 */
(function (global) {
    'use strict';

    /** DOM 快捷查询函数 */
    var getEl = LearnKit.el;
    /** 描红画布与 2D 绘图上下文 */
    var canvas = getEl('trCanvas');
    var ctx = canvas.getContext('2d');
    /** 26 字母数据包引用 */
    var letters = [];
    /** 当前指针是否处于按下书写状态 */
    var drawing = false;

    /**
     * 在描红画布重绘四线三格参考线与浅灰虚影描红模板
     */
    function drawGuide() {
        var idx = Number(getEl('trLetterSel').value) || 0;
        var item = letters[idx] || letters[0];
        if (!item) return;
        var mode = getEl('trCaseSel').value;
        var text = mode === 'upper' ? item.u : (mode === 'lower' ? item.l : (item.u + ' ' + item.l));

        ctx.clearRect(0, 0, canvas.width, canvas.height);
        // 绘制标准英语四线三格参考线，第 3 条为基线高亮
        [56, 118, 198, 246].forEach(function (y, i) {
            ctx.strokeStyle = i === 2 ? '#fda4af' : '#cbd5e1';
            ctx.lineWidth = i === 2 ? 2 : 1.5;
            ctx.setLineDash(i === 1 ? [6, 6] : []);
            ctx.beginPath();
            ctx.moveTo(20, y);
            ctx.lineTo(canvas.width - 20, y);
            ctx.stroke();
        });
        ctx.setLineDash([]);
        ctx.font = 'bold 148px "Comic Sans MS", Arial, sans-serif';
        ctx.textAlign = 'center';
        ctx.textBaseline = 'alphabetic';
        ctx.fillStyle = '#e2e8f0';
        ctx.fillText(text, canvas.width / 2, 198);
    }

    /**
     * 绑定描红画布的指针按下、移动与抬起书写事件
     */
    function bindPad() {
        canvas.onpointerdown = function (ev) {
            drawing = true;
            var pt = LearnKit.canvasPt(canvas, ev);
            ctx.strokeStyle = '#ec4899';
            ctx.lineWidth = 10;
            ctx.lineCap = 'round';
            ctx.lineJoin = 'round';
            ctx.beginPath();
            ctx.moveTo(pt.x, pt.y);
        };
        canvas.onpointermove = function (ev) {
            if (!drawing) return;
            var pt = LearnKit.canvasPt(canvas, ev);
            ctx.lineTo(pt.x, pt.y);
            ctx.stroke();
        };
        canvas.onpointerup = canvas.onpointerleave = function () { drawing = false; };
    }

    /**
     * 初始化字母描红画板并填充 26 字母下拉选项
     * @param {Array<Object>} letterList 26 字母自然拼读数组
     */
    function init(letterList) {
        letters = letterList || [];
        LearnKit.fillSelect(getEl('trLetterSel'), letters,
            function (_, idx) { return idx; },
            function (it) { return it.u + ' ' + it.l + ' (' + it.words[0].icon + ' ' + it.words[0].en + ')'; });

        getEl('trLetterSel').onchange = getEl('trCaseSel').onchange = drawGuide;
        getEl('btnTrClear').onclick = drawGuide;
        getEl('btnTrSpeak').onclick = function () {
            var item = letters[Number(getEl('trLetterSel').value) || 0];
            if (item) LearnKit.say(item.u + ', ' + item.words[0].en, 'en-US');
        };
        getEl('btnTrNext').onclick = function () {
            if (!letters.length) return;
            var next = (Number(getEl('trLetterSel').value) + 1) % letters.length;
            getEl('trLetterSel').value = String(next);
            drawGuide();
            LearnKit.addDone('kids', '字母描红');
            LearnKit.say(letters[next].u, 'en-US');
        };

        bindPad();
        drawGuide();
    }

    global.PhonicsTrace = { init: init, redraw: drawGuide };
})(window);
