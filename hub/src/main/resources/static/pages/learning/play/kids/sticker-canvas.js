/**
 * 启蒙贴纸场景画画板模块（4 套渐变场景背景 + 贴纸摆放自由拖动 + PNG 导出）
 * 挂载在 window.KidsSticker，供 sticker-play.js 调用初始化
 */
window.KidsSticker = (function () {
    'use strict';

    /** 场景背景配色与顶部装饰图配置表 */
    var SCENE_THEMES = {
        garden: { top: '#bae6fd', bot: '#bbf7d0', deco: '☁️      ☀️      ☁️' },
        castle: { top: '#fbcfe8', bot: '#ddd6fe', deco: '🌈   ✨   🏰   ✨' },
        ocean:  { top: '#7dd3fc', bot: '#0284c7', deco: '🫧   🐠   🫧   🐙' },
        space:  { top: '#1e1b4b', bot: '#312e81', deco: '✨   🌙   🪐   ⭐' }
    };

    /** 可供挑选的萌宠/公主/水果卡通贴纸图标列表 */
    var STICKER_ICONS = ['👸','🦄','🐱','🐰','🦋','🌸','🌷','🌈','⭐','👑','🎀','🍓','🎂','🎈','🏰','🐬'];

    /** 点击命中已有贴纸的判定半径（逻辑像素） */
    var HIT_RADIUS = 34;

    /** 贴纸画布 DOM 节点 */
    var canvas = null;
    /** 2D 绘图上下文 */
    var ctx = null;
    /** 当前选中的场景背景键名 */
    var currentBgKey = 'garden';
    /** 当前选中准备摆放的贴纸图标 */
    var selectedIcon = '👸';
    /** 画布上已摆放的贴纸列表 [{icon, x, y}] */
    var placedStickers = [];
    /** 正在拖动的贴纸下标（-1 表示未拖动） */
    var draggingIndex = -1;

    /**
     * 清空并重绘场景渐变背景、装饰图案与全部已摆放的贴纸
     */
    function renderScene() {
        var theme = SCENE_THEMES[currentBgKey] || SCENE_THEMES.garden;
        var gradient = ctx.createLinearGradient(0, 0, 0, canvas.height);
        gradient.addColorStop(0, theme.top);
        gradient.addColorStop(1, theme.bot);
        ctx.fillStyle = gradient;
        ctx.fillRect(0, 0, canvas.width, canvas.height);

        ctx.font = '32px sans-serif';
        ctx.textAlign = 'center';
        ctx.textBaseline = 'middle';
        ctx.fillText(theme.deco, canvas.width / 2, 42);

        placedStickers.forEach(function (sticker) {
            ctx.font = '56px sans-serif';
            ctx.fillText(sticker.icon, sticker.x, sticker.y);
        });
    }

    /**
     * 查找点击位置命中的最上层贴纸索引（倒序遍历保证优先点中覆盖在最上面的贴纸）
     * @param {{x: number, y: number}} point 点击位置在画布内的坐标
     * @returns {number} 命中的贴纸下标，未命中返回 -1
     */
    function findHitSticker(point) {
        for (var i = placedStickers.length - 1; i >= 0; i--) {
            if (Math.hypot(point.x - placedStickers[i].x, point.y - placedStickers[i].y) < HIT_RADIUS) {
                return i;
            }
        }
        return -1;
    }

    /**
     * 初始化贴纸画板 DOM、贴纸选单栏以及撤回/清空/保存功能
     */
    function init() {
        var getEl = LearnKit.el;
        canvas = getEl('stCanvas');
        ctx = canvas.getContext('2d');

        // 动态生成底部贴纸选择按钮栏
        var stickerBar = getEl('stBar');
        STICKER_ICONS.forEach(function (icon) {
            var stickerBtn = LearnKit.btn(icon, 'mc-soft', function () {
                selectedIcon = icon;
                if (window.MiniSound) MiniSound.beep(620, 0.06);
            });
            stickerBtn.style.fontSize = '24px';
            stickerBar.appendChild(stickerBtn);
        });

        // 绑定画布点放与拖动事件
        canvas.onpointerdown = function (event) {
            event.preventDefault();
            var point = LearnKit.canvasPt(canvas, event);
            var hitIndex = findHitSticker(point);
            if (hitIndex >= 0) {
                draggingIndex = hitIndex;
            } else {
                placedStickers.push({ icon: selectedIcon, x: point.x, y: point.y });
                draggingIndex = placedStickers.length - 1;
                if (window.MiniSound) MiniSound.pop();
            }
            if (canvas.setPointerCapture) canvas.setPointerCapture(event.pointerId);
            renderScene();
        };
        canvas.onpointermove = function (event) {
            if (draggingIndex < 0) return;
            var point = LearnKit.canvasPt(canvas, event);
            placedStickers[draggingIndex].x = point.x;
            placedStickers[draggingIndex].y = point.y;
            renderScene();
        };
        canvas.onpointerup = function () { draggingIndex = -1; };

        // 绑定场景切换与顶部工具按钮
        getEl('stBg').onchange = function (event) { currentBgKey = event.target.value; renderScene(); };
        getEl('stUndo').onclick = function () { placedStickers.pop(); renderScene(); };
        getEl('stClear').onclick = function () { placedStickers = []; renderScene(); };
        getEl('stSave').onclick = function () {
            var downloadLink = document.createElement('a');
            downloadLink.download = 'baby-sticker-' + Date.now() + '.png';
            downloadLink.href = canvas.toDataURL('image/png');
            downloadLink.click();
        };
        renderScene();
    }

    return { init: init };
})();
