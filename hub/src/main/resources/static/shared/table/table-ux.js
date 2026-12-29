/**
 * 棋牌牌桌公共手势与快捷键增强层（麻将 / 斗地主 / 跑得快 / 牛牛 / 拖拉机共用）
 * 职责：
 * 1. 启动 TableSound 顶栏控制与交互音效；
 * 2. 为麻将牌桌补充「向上轻滑直接出牌」与「点桌面空白取消选中」手势；
 * 3. 为桌面端补充通用键盘快捷键（Enter 出牌/准备、Space 过牌、Esc 取消选牌、H 提示）。
 */
(function (win) {
    'use strict';

    /** 麻将牌向上轻滑直接打出的最小垂直位移（像素） */
    var SWIPE_DISCARD_PX = 36;
    /** 麻将上滑手势起始坐标状态 {tileEl, startX, startY} */
    var swipeState = null;

    /**
     * 统一读取鼠标或触控事件的屏幕坐标
     * @param {Event} ev 鼠标或触控事件对象
     * @returns {{x: number, y: number}} 屏幕坐标
     */
    function readClientPos(ev) {
        var pt = (ev.touches && ev.touches[0]) || (ev.changedTouches && ev.changedTouches[0]) || ev;
        return { x: pt.clientX || 0, y: pt.clientY || 0 };
    }

    /**
     * 放下当前已选中的麻将手牌并重绘手牌区
     */
    function clearMahjongSelection() {
        if (!win.gameState || win.gameState.selectedTile == null || win.gameState.selectedTile < 0) return;
        win.gameState.selectedTile = -1;
        if (typeof win.renderMyTiles === 'function') win.renderMyTiles();
    }

    /**
     * 为麻将牌桌补充「向上轻滑直接打出」与「点桌面空白取消选中」手势
     */
    function bindMahjongGestures() {
        var myTilesBox = document.getElementById('myTiles');
        if (!myTilesBox) return;

        /** 记录麻将手牌滑动起点 */
        function onSwipeStart(ev) {
            var tileEl = ev.target && ev.target.closest ? ev.target.closest('#myTiles .tile') : null;
            if (!tileEl) return;
            var pos = readClientPos(ev);
            swipeState = { tileEl: tileEl, startX: pos.x, startY: pos.y };
        }

        /** 松手时若垂直向上滑动超过阈值，直接打出该张麻将牌 */
        function onSwipeEnd(ev) {
            if (!swipeState) return;
            var state = swipeState;
            swipeState = null;
            var pos = readClientPos(ev);
            var deltaY = state.startY - pos.y;
            var deltaX = Math.abs(pos.x - state.startX);
            if (deltaY < SWIPE_DISCARD_PX || deltaY < deltaX) return;

            var tileList = Array.prototype.slice.call(myTilesBox.children);
            var tileIndex = tileList.indexOf(state.tileEl);
            if (tileIndex < 0 || !win.gameState || !win.OP || typeof win.doOp !== 'function') return;
            win.gameState.selectedTile = tileIndex;
            if (win.TableSound) win.TableSound.playTone(540, 0.06, 'triangle', 0.1);
            win.doOp(win.OP.DISCARD);
        }

        myTilesBox.addEventListener('touchstart', onSwipeStart, { passive: true });
        myTilesBox.addEventListener('touchend', onSwipeEnd, { passive: true });
        myTilesBox.addEventListener('mousedown', onSwipeStart);
        document.addEventListener('mouseup', onSwipeEnd);

        // 点击牌桌空白处自动放下已选中的麻将牌
        document.addEventListener('click', function (ev) {
            if (!ev.target || !ev.target.closest) return;
            if (ev.target.closest('#myTiles') || ev.target.closest('#actionBar') ||
                ev.target.closest('.top-bar') || ev.target.closest('.settle-overlay')) {
                return;
            }
            clearMahjongSelection();
        });
    }

    /**
     * 为桌面端玩家绑定通用键盘快捷键（Enter 出牌/准备、Space 过牌、Esc 放下选牌、H 提示）
     */
    function bindKeyboardShortcuts() {
        document.addEventListener('keydown', function (event) {
            if (event.ctrlKey || event.metaKey || event.altKey) return;
            var tag = event.target && event.target.tagName;
            if (tag === 'INPUT' || tag === 'TEXTAREA' || tag === 'SELECT') return;

            var settleOverlay = document.getElementById('settleOverlay');
            if (settleOverlay && settleOverlay.classList.contains('show')) {
                if (event.key === 'Enter' || event.key === 'Escape') {
                    event.preventDefault();
                    if (typeof win.closeSettle === 'function') win.closeSettle();
                }
                return;
            }

            if (event.key === 'Escape') {
                if (typeof win.clearPokerSelection === 'function') win.clearPokerSelection();
                else clearMahjongSelection();
                return;
            }

            var bar = document.getElementById('actionBar');
            var barVisible = bar && bar.style.display !== 'none';

            if (event.key === 'Enter') {
                // 麻将已选牌时回车直接打出
                if (document.getElementById('myTiles') && win.gameState && win.gameState.selectedTile >= 0 &&
                    win.OP && typeof win.doOp === 'function') {
                    event.preventDefault();
                    win.doOp(win.OP.DISCARD);
                    return;
                }
                if (!barVisible) return;
                var primaryBtn = bar.querySelector('.btn-hu:not(:disabled), .btn-play:not(:disabled), .btn-discard:not(:disabled), .btn-prepare:not(:disabled), .btn-call:not(:disabled)');
                if (primaryBtn) {
                    event.preventDefault();
                    primaryBtn.click();
                }
                return;
            }

            if (!barVisible) return;
            if (event.code === 'Space') {
                var passBtn = bar.querySelector('.btn-pass:not(:disabled)');
                if (passBtn) {
                    event.preventDefault();
                    passBtn.click();
                }
            } else if (event.key === 'h' || event.key === 'H') {
                var hintBtn = bar.querySelector('.btn-hint:not(:disabled)');
                if (hintBtn) {
                    event.preventDefault();
                    hintBtn.click();
                }
            }
        });
    }

    /**
     * 页面就绪后启动全部牌桌体验增强模块
     */
    function init() {
        if (win.TableSound) win.TableSound.init();
        bindMahjongGestures();
        bindKeyboardShortcuts();
    }

    if (document.readyState === 'loading') {
        document.addEventListener('DOMContentLoaded', init);
    } else {
        init();
    }

    /** 兼容暴露轻量控制接口，委托给 TableSound */
    win.TableUx = {
        toggleSound: function () {
            return win.TableSound ? win.TableSound.toggleSound() : false;
        }
    };
})(window);
