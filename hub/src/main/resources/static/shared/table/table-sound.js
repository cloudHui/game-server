/**
 * 棋牌牌桌顶栏控制与音效反馈模块（麻将 / 斗地主 / 跑得快 / 牛牛 / 拖拉机共用）
 * 职责：
 * 1. 自动向牌桌顶栏挂载「音效静音」与「全屏切换」按钮；
 * 2. 为选牌、操作按钮点击与结算弹窗展示补充轻量离线音效反馈；
 * 3. 对外暴露 TableSound 工具接口供牌桌手势与快捷键模块复用。
 */
(function (win) {
    'use strict';

    /** 本地缓存键：牌桌音效静音标记（'1' 表示静音，'0' 表示开启） */
    var MUTE_STORAGE_KEY = 'table_sound_mute_v1';
    /** 当前牌桌是否开启音效 */
    var isSoundOn = win.MiniKit ? MiniKit.get(MUTE_STORAGE_KEY, '0') !== '1' : true;

    /**
     * 播放指定频率与音色的轻量交互提示音（受静音开关控制）
     * @param {number} freq 声音频率（Hz）
     * @param {number} [duration=0.05] 持续时长（秒）
     * @param {string} [wave='triangle'] 波形类型
     * @param {number} [volume=0.09] 音量（0~1）
     */
    function playTone(freq, duration, wave, volume) {
        if (!isSoundOn || !win.MiniSound) return;
        MiniSound.beep(freq, duration || 0.05, wave || 'triangle', volume || 0.09);
    }

    /**
     * 播放胡牌、胜利或结算弹出时的清脆庆祝音效
     */
    function playCelebrate() {
        if (!isSoundOn || !win.MiniSound) return;
        MiniSound.pop();
    }

    /**
     * 切换牌桌音效静音状态并同步本地缓存
     * @returns {boolean} 切换后是否开启音效
     */
    function toggleSound() {
        isSoundOn = !isSoundOn;
        if (win.MiniKit) MiniKit.set(MUTE_STORAGE_KEY, isSoundOn ? '0' : '1');
        if (isSoundOn) playTone(660, 0.06);
        return isSoundOn;
    }

    /**
     * 创建统一的牌桌顶栏控制按钮
     * @param {string} ctrlType 控件类型标识（用于 CSS 对齐与防重复挂载）
     * @param {string} title 鼠标悬停提示文案
     * @returns {HTMLButtonElement} 构建好的顶栏按钮元素
     */
    function createTopButton(ctrlType, title) {
        var btn = document.createElement('button');
        btn.type = 'button';
        btn.className = 'back-btn';
        btn.setAttribute('data-table-ux-ctrl', ctrlType);
        // 标记为纯本地控制按钮，避免连点切换音效/全屏时触发 app-base.js 的 3 秒防连点提示
        btn.setAttribute('data-local', '1');
        btn.title = title;
        return btn;
    }

    /**
     * 在牌桌顶栏自动挂载「音效开关」与「全屏切换」按钮
     */
    function mountTopBarControls() {
        var topBar = document.querySelector('.top-bar');
        if (!topBar || topBar.querySelector('[data-table-ux-ctrl]')) return;

        var anchor = document.getElementById('refreshTableBtn');

        // 音效开关按钮
        var soundBtn = createTopButton('sound', '切换牌桌操作音效');
        /** 同步音效按钮图标与文案 */
        function syncSoundLabel() {
            soundBtn.textContent = isSoundOn ? '🔊 音效' : '🔇 静音';
        }
        soundBtn.onclick = function () {
            toggleSound();
            syncSoundLabel();
        };
        syncSoundLabel();

        // 全屏切换按钮
        var fsBtn = createTopButton('fs', '切换全屏对局');
        fsBtn.setAttribute('data-fs-btn', '1');
        /** 同步全屏按钮图标与文案 */
        function syncFullscreenLabel() {
            var inFs = !!(document.fullscreenElement || document.webkitFullscreenElement);
            fsBtn.textContent = inFs ? '🗗 退出全屏' : '⛶ 全屏';
        }
        fsBtn.onclick = function () {
            if (win.MiniKit && MiniKit.fullscreen) MiniKit.fullscreen();
        };
        document.addEventListener('fullscreenchange', syncFullscreenLabel);
        document.addEventListener('webkitfullscreenchange', syncFullscreenLabel);
        syncFullscreenLabel();

        if (anchor && anchor.parentNode === topBar) {
            topBar.insertBefore(soundBtn, anchor);
            topBar.insertBefore(fsBtn, anchor);
        } else {
            topBar.appendChild(soundBtn);
            topBar.appendChild(fsBtn);
        }
    }

    /**
     * 绑定选牌、操作按钮点击与结算弹窗显示的无侵入音效反馈
     */
    function bindSoundFeedback() {
        document.addEventListener('click', function (event) {
            var target = event.target;
            if (!target || !target.closest) return;

            var actionBtn = target.closest('#actionBar .action-btn');
            if (actionBtn && !actionBtn.disabled) {
                if (actionBtn.classList.contains('btn-hu')) playCelebrate();
                else if (actionBtn.classList.contains('btn-pass')) playTone(310, 0.06, 'sine', 0.08);
                else if (actionBtn.classList.contains('btn-hint')) playTone(740, 0.05, 'sine', 0.08);
                else playTone(560, 0.06, 'triangle', 0.1);
                return;
            }

            if (target.closest('#myTiles .tile') || target.closest('#myCards .card')) {
                playTone(680, 0.035, 'triangle', 0.07);
            }
        }, true);

        // 结算弹窗出现时自动播放轻量庆祝音
        var settleOverlay = document.getElementById('settleOverlay');
        if (settleOverlay && win.MutationObserver) {
            var observer = new MutationObserver(function () {
                if (settleOverlay.classList.contains('show')) playCelebrate();
            });
            observer.observe(settleOverlay, { attributes: true, attributeFilter: ['class'] });
        }
    }

    /**
     * 初始化顶栏控制与牌桌音效反馈
     */
    function init() {
        mountTopBarControls();
        bindSoundFeedback();
    }

    /** 暴露顶栏控制与音效模块接口 */
    win.TableSound = {
        init: init,
        playTone: playTone,
        playCelebrate: playCelebrate,
        toggleSound: toggleSound
    };
})(window);
