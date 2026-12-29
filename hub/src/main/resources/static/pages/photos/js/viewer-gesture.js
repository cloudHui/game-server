/**
 * 大图查看器手势与缩放控制器
 * 职责：处理单指/鼠标拖动平移、双指捏合缩放、滚轮缩放、双击放大与左右轻滑切图，
 * 使 photo-viewer.js 专注原图加载与工具栏编排
 */
window.ViewerGesture = (function () {
    'use strict';

    /** 允许的最小与最大缩放倍率 */
    var MIN_SCALE = 1;
    var MAX_SCALE = 5;
    /** 水平轻滑切换上下张的最小触发位移（像素） */
    var SWIPE_SWITCH_PX = 60;

    /**
     * 将缩放与平移手势绑定到查看器舞台和图片节点
     * @param {HTMLElement} stageEl 手势舞台节点
     * @param {HTMLImageElement} imgEl 图片节点
     * @param {Object} hooks 外部回调 {onScaleChange(pct), onSwipePrev(), onSwipeNext()}
     * @returns {{reset: Function, stepScale: Function, clamp: Function, clearPointers: Function}} 手势控制接口
     */
    function attach(stageEl, imgEl, hooks) {
        /** 当前缩放和平移状态 */
        var view = { scale: 1, x: 0, y: 0 };
        /** 当前按下的触控/鼠标指针映射表 <pointerId, {x, y}> */
        var pointers = new Map();
        /** 本次手势初始快照 */
        var gesture = null;
        /** 上次轻触时间戳（判定移动端双击） */
        var lastTap = 0;

        /** 计算两点间欧式距离 */
        function dist(p1, p2) { return Math.hypot(p1.x - p2.x, p1.y - p2.y); }

        /** 计算两点中点坐标 */
        function mid(p1, p2) { return { x: (p1.x + p2.x) / 2, y: (p1.y + p2.y) / 2 }; }

        /** 限制平移位移不超出图片可视边界 */
        function clamp() {
            if (!imgEl.naturalWidth) return;
            var maxX = Math.max(0, (imgEl.clientWidth * view.scale - stageEl.clientWidth) / 2);
            var maxY = Math.max(0, (imgEl.clientHeight * view.scale - stageEl.clientHeight) / 2);
            view.x = Math.max(-maxX, Math.min(maxX, view.x));
            view.y = Math.max(-maxY, Math.min(maxY, view.y));
        }

        /**
         * 将变换矩阵写入图片并通知外部更新缩放百分比文字
         * @param {boolean} [shouldClamp=true] 是否先做边界限制
         */
        function apply(shouldClamp) {
            if (shouldClamp !== false) clamp();
            imgEl.style.transform = 'translate3d(' + view.x + 'px,' + view.y + 'px,0) scale(' + view.scale + ')';
            if (hooks && hooks.onScaleChange) hooks.onScaleChange(Math.round(view.scale * 100));
        }

        /** 还原 100% 原始居中比例 */
        function reset() {
            view = { scale: 1, x: 0, y: 0 };
            apply(false);
        }

        /**
         * 按给定增量调整缩放倍率（供工具条按钮、滚轮与快捷键复用）
         * @param {number} delta 倍率变化量（如 +0.5 / -0.5）
         */
        function stepScale(delta) {
            var next = Math.max(MIN_SCALE, Math.min(MAX_SCALE, view.scale + delta));
            if (next <= 1.02) { reset(); return; }
            view.scale = next;
            apply(true);
        }

        /**
         * 在指定坐标处切换双击放大（2.4x）或还原（1x）
         * @param {number} clientX 横坐标
         * @param {number} clientY 纵坐标
         */
        function toggleZoomAt(clientX, clientY) {
            if (view.scale > 1.05) { reset(); return; }
            var rect = stageEl.getBoundingClientRect();
            var next = 2.4;
            view.x = (rect.width / 2 - (clientX - rect.left)) * (next - 1);
            view.y = (rect.height / 2 - (clientY - rect.top)) * (next - 1);
            view.scale = next;
            apply(true);
        }

        /** 按当前活跃指针数记录拖动或双指捏合起点 */
        function beginGesture() {
            var pts = Array.from(pointers.values());
            if (pts.length === 1) {
                gesture = { type: 'drag', sx: pts[0].x, sy: pts[0].y, ox: view.x, oy: view.y };
            } else if (pts.length >= 2) {
                var center = mid(pts[0], pts[1]);
                gesture = {
                    type: 'pinch',
                    sd: Math.max(1, dist(pts[0], pts[1])),
                    ss: view.scale, ox: view.x, oy: view.y, mx: center.x, my: center.y
                };
            }
        }

        /** 结束指针交互并在未放大时判定左右滑动切图 */
        function endPointer(event) {
            var last = pointers.get(event.pointerId);
            if (pointers.size === 1 && gesture && gesture.type === 'drag' && view.scale <= 1.02 && last) {
                var dx = last.x - gesture.sx;
                if (dx > SWIPE_SWITCH_PX && hooks && hooks.onSwipePrev) hooks.onSwipePrev();
                else if (dx < -SWIPE_SWITCH_PX && hooks && hooks.onSwipeNext) hooks.onSwipeNext();
            }
            pointers.delete(event.pointerId);
            if (pointers.size) beginGesture();
            else { stageEl.classList.remove('is-gesturing'); gesture = null; apply(true); }
        }

        stageEl.onpointerdown = function (event) {
            event.preventDefault();
            pointers.set(event.pointerId, { x: event.clientX, y: event.clientY });
            if (stageEl.setPointerCapture) stageEl.setPointerCapture(event.pointerId);
            stageEl.classList.add('is-gesturing');
            beginGesture();
        };
        stageEl.onpointermove = function (event) {
            if (!pointers.has(event.pointerId)) return;
            event.preventDefault();
            pointers.set(event.pointerId, { x: event.clientX, y: event.clientY });
            var pts = Array.from(pointers.values());
            if (pts.length === 1 && gesture && gesture.type === 'drag' && view.scale > 1.02) {
                view.x = gesture.ox + pts[0].x - gesture.sx;
                view.y = gesture.oy + pts[0].y - gesture.sy;
                apply(true);
            } else if (pts.length >= 2 && gesture && gesture.type === 'pinch') {
                var center = mid(pts[0], pts[1]);
                var next = Math.max(MIN_SCALE, Math.min(MAX_SCALE, gesture.ss * dist(pts[0], pts[1]) / gesture.sd));
                var ratio = next / gesture.ss;
                view.scale = next;
                view.x = gesture.ox * ratio + center.x - gesture.mx;
                view.y = gesture.oy * ratio + center.y - gesture.my;
                apply(true);
            }
        };
        stageEl.onpointerup = endPointer;
        stageEl.onpointercancel = endPointer;
        stageEl.ondblclick = function (ev) { ev.preventDefault(); toggleZoomAt(ev.clientX, ev.clientY); };
        stageEl.onwheel = function (ev) { ev.preventDefault(); stepScale(ev.deltaY < 0 ? 0.35 : -0.35); };
        stageEl.ontouchend = function (ev) {
            if (ev.changedTouches.length !== 1) return;
            var now = Date.now();
            if (now - lastTap < 300) { toggleZoomAt(ev.changedTouches[0].clientX, ev.changedTouches[0].clientY); lastTap = 0; }
            else lastTap = now;
        };

        return {
            reset: reset,
            stepScale: stepScale,
            clamp: function () { apply(true); },
            clearPointers: function () { pointers.clear(); }
        };
    }

    return { attach: attach };
})();
