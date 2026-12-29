/**
 * 全站休闲小游戏与学习乐园公共工具库
 * 职责：统一提供返回链接绑定、一键全屏、离线语音朗读、数组洗牌抽样、计时格式化、本地存档与 1v1 联机封装
 */
(function (win) {
    'use strict';

    /**
     * 切换当前页面的浏览器全屏状态（兼容标准 API 与 WebKit 前缀）
     */
    function toggleFullscreen() {
        var doc = document;
        var rootEl = doc.documentElement;
        var activeEl = doc.fullscreenElement || doc.webkitFullscreenElement;
        if (activeEl) {
            var exitFn = doc.exitFullscreen || doc.webkitExitFullscreen;
            if (exitFn) exitFn.call(doc);
        } else {
            var enterFn = rootEl.requestFullscreen || rootEl.webkitRequestFullscreen;
            if (enterFn) enterFn.call(rootEl);
        }
    }

    /**
     * 在页面顶栏右侧自动挂载「全屏 / 退出全屏」切换按钮（若页面已手动放置则跳过）
     */
    function mountFullscreenBtn() {
        if (document.querySelector('[data-fs-btn]')) return;
        var toolbarRight = document.querySelector('.mc-bar-right, .top-right, .top-actions');
        if (!toolbarRight) return;

        var fsBtn = document.createElement('button');
        fsBtn.type = 'button';
        fsBtn.className = toolbarRight.classList.contains('mc-bar-right') ? 'mc-btn mc-fs-btn' : 'btn mc-fs-btn';
        fsBtn.setAttribute('data-fs-btn', '1');
        fsBtn.setAttribute('data-local', '1');
        fsBtn.title = '切换全屏模式';

        /** 根据当前是否全屏刷新按钮文字 */
        function syncButtonText() {
            var isFullscreen = !!(document.fullscreenElement || document.webkitFullscreenElement);
            fsBtn.textContent = isFullscreen ? '🗗 退出全屏' : '⛶ 全屏';
        }

        fsBtn.onclick = toggleFullscreen;
        document.addEventListener('fullscreenchange', syncButtonText);
        document.addEventListener('webkitfullscreenchange', syncButtonText);
        syncButtonText();
        toolbarRight.insertBefore(fsBtn, toolbarRight.firstChild);
    }

    /**
     * 绑定返回按钮跳转路径（自动兼容 Nginx 随机子路径），并顺带挂载全屏按钮
     * @param {string} [linkId='backLink'] 返回链接 DOM 元素的 ID
     * @param {string} [targetPath='/pages/mini/index.html'] 返回目标站内路径
     */
    function back(linkId, targetPath) {
        var backLink = document.getElementById(linkId || 'backLink');
        if (backLink && typeof win.appUrl === 'function') {
            backLink.href = win.appUrl(targetPath || '/pages/mini/index.html');
        }
        mountFullscreenBtn();
    }

    /**
     * 使用浏览器内置离线语音合成朗读中/英文内容（每次朗读自动打断上一句防止排队堆积）
     * @param {string} text 待朗读的文字
     * @param {string} [lang='zh-CN'] 语音语言代码，如 'zh-CN' 或 'en-US'
     */
    function speak(text, lang) {
        if (!text || !win.speechSynthesis) return;
        try {
            win.speechSynthesis.cancel();
            var utterance = new SpeechSynthesisUtterance(String(text));
            utterance.lang = lang || 'zh-CN';
            // 英语语速略放慢，方便小朋友听清单词发音
            utterance.rate = lang && lang.indexOf('en') === 0 ? 0.88 : 0.92;
            win.speechSynthesis.speak(utterance);
        } catch (err) {}
    }

    /**
     * 通用 Fisher-Yates 随机洗牌（不修改原数组，返回打乱后的新数组）
     * @param {Array<any>} list 原始数组
     * @returns {Array<any>} 打乱顺序后的新数组
     */
    function shuffle(list) {
        var copy = list.slice();
        for (var i = copy.length - 1; i > 0; i--) {
            var swapIndex = Math.floor(Math.random() * (i + 1));
            var temp = copy[i];
            copy[i] = copy[swapIndex];
            copy[swapIndex] = temp;
        }
        return copy;
    }

    /**
     * 从数组随机抽取 1 个元素（不传 count）或 count 个不重复元素
     * @param {Array<any>} list 源数组
     * @param {number} [count] 抽取个数；省略时返回单个元素
     * @returns {any|Array<any>} 抽取结果
     */
    function pick(list, count) {
        if (!list || !list.length) return count ? [] : null;
        if (!count) return list[Math.floor(Math.random() * list.length)];
        return shuffle(list).slice(0, Math.min(count, list.length));
    }

    /**
     * 将秒数格式化为 MM:SS 字符串（如 75 -> "01:15"）
     * @param {number} totalSeconds 总秒数
     * @returns {string} 格式化后的分秒字符串
     */
    function fmtTime(totalSeconds) {
        var safeSeconds = Math.max(0, Math.floor(totalSeconds || 0));
        var mins = String(Math.floor(safeSeconds / 60)).padStart(2, '0');
        var secs = String(safeSeconds % 60).padStart(2, '0');
        return mins + ':' + secs;
    }

    /**
     * 安全读取 localStorage 中的字符串值（禁用存储时回退默认值）
     * @param {string} key 缓存键名
     * @param {string} [defaultValue=''] 未命中时的默认值
     * @returns {string} 读取到的字符串或默认值
     */
    function get(key, defaultValue) {
        try {
            var stored = localStorage.getItem(key);
            return stored === null ? (defaultValue !== undefined ? defaultValue : '') : stored;
        } catch (err) {
            return defaultValue !== undefined ? defaultValue : '';
        }
    }

    /**
     * 安全写入字符串到 localStorage
     * @param {string} key 缓存键名
     * @param {any} value 待写入的值（自动转字符串）
     */
    function set(key, value) {
        try {
            localStorage.setItem(key, String(value));
        } catch (err) {}
    }

    /**
     * 读取并按需刷新本地最高分纪录（越大越好）
     * @param {string} key 纪录键名
     * @param {number} [currentScore] 本局新得分；传入且大于旧纪录时自动覆盖保存
     * @returns {number} 最新最高分
     */
    function best(key, currentScore) {
        var bestScore = parseInt(get(key, '0'), 10) || 0;
        if (typeof currentScore === 'number' && currentScore > bestScore) {
            bestScore = currentScore;
            set(key, bestScore);
        }
        return bestScore;
    }

    /**
     * 读取并按需刷新本地最小纪录（越小越好，如最少步数、最快用时）
     * @param {string} key 纪录键名
     * @param {number} [currentValue] 本局新成绩；大于 0 且优于旧纪录时自动保存
     * @returns {number} 最新最佳纪录，无纪录返回 0
     */
    function bestMin(key, currentValue) {
        var bestValue = parseInt(get(key, '0'), 10) || 0;
        if (typeof currentValue === 'number' && currentValue > 0 && (!bestValue || currentValue < bestValue)) {
            bestValue = currentValue;
            set(key, bestValue);
        }
        return bestValue;
    }

    /**
     * 创建 1v1 联机棋类通用客户端，统一封装匹配、落子、认输、取消与离开流程
     * @param {string} gameName 联机游戏标识名
     * @param {Object} handlers 生命周期回调集合 {onStatus, onMatched, onMove, onOver, onClosed, onError}
     * @returns {{start: Function, move: Function, resign: Function, cancel: Function, close: Function}} 联机控制接口
     */
    function createOnline(gameName, handlers) {
        /** 当前活跃的联机 WebSocket 实例 */
        var socket = null;

        /** 主动通知离开并关闭联机连接 */
        function close() {
            if (!socket) return;
            try { socket.send('leave', {}); } catch (err) {}
            try { socket.close(); } catch (err) {}
            socket = null;
        }

        /**
         * 校验登录后连接大厅并发起匹配请求
         * @returns {boolean} 是否成功发起连接流程
         */
        function start() {
            var user = win.MiniGames && win.MiniGames.requireLogin ? win.MiniGames.requireLogin() : null;
            if (!user) return false;
            close();
            if (handlers.onStatus) handlers.onStatus('正在连接联机大厅…');
            socket = new win.MiniGames.MiniSocket(function (msg) {
                if (!msg) return;
                if (msg.action === 'matched' && msg.data && handlers.onMatched) handlers.onMatched(msg.data);
                else if (msg.action === 'move' && msg.data && handlers.onMove) handlers.onMove(msg.data);
                else if (msg.action === 'gameOver' && msg.data && handlers.onOver) handlers.onOver(msg.data);
                else if (msg.action === 'closed' && handlers.onClosed) handlers.onClosed();
            });
            socket.connect(user.sessionId).then(function () {
                if (handlers.onStatus) handlers.onStatus('排队等待对手…');
                return socket.send('match', { game: gameName });
            }).catch(function (err) {
                if (handlers.onError) handlers.onError(err.message || '连接失败');
            });
            return true;
        }

        /**
         * 发送一步落子或操作指令
         * @param {Object} payload 落子坐标或操作负载
         */
        function sendMove(payload) {
            if (!socket) return;
            socket.send('move', payload).catch(function (err) {
                if (handlers.onError) handlers.onError(err.message || '操作失败');
            });
        }

        /** 主动向服务器发送认输指令 */
        function resign() {
            if (socket) socket.send('resign', {}).catch(function () {});
        }

        /** 取消当前排队匹配并关闭连接 */
        function cancel() {
            if (socket) socket.send('cancelMatch', {}).catch(function () {});
            close();
        }

        return { start: start, move: sendMove, resign: resign, cancel: cancel, close: close };
    }

    /** 暴露全站公共工具命名空间 */
    win.MiniKit = {
        back: back,
        fullscreen: toggleFullscreen,
        mountFullscreen: mountFullscreenBtn,
        speak: speak,
        shuffle: shuffle,
        pick: pick,
        fmtTime: fmtTime,
        get: get,
        set: set,
        best: best,
        bestMin: bestMin,
        createOnline: createOnline
    };
})(window);
