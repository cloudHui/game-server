/**
 * 休闲小游戏通用小工具（通俗简短，避免各游戏重复写返回链接/洗牌/计时/存档/1v1联机样板）
 */
(function (w) {
    'use strict';

    /** 绑定返回小游戏大厅链接 */
    function back(id) {
        var el = document.getElementById(id || 'backLink');
        if (el && typeof w.appUrl === 'function') {
            el.href = w.appUrl('/pages/mini/index.html');
        }
    }

    /** 通用 Fisher-Yates 洗牌（返回新数组） */
    function shuffle(arr) {
        var a = arr.slice();
        for (var i = a.length - 1; i > 0; i--) {
            var j = Math.floor(Math.random() * (i + 1));
            var t = a[i]; a[i] = a[j]; a[j] = t;
        }
        return a;
    }

    /** 秒数转 MM:SS */
    function fmtTime(sec) {
        var s = Math.max(0, Math.floor(sec || 0));
        return String(Math.floor(s / 60)).padStart(2, '0') + ':' + String(s % 60).padStart(2, '0');
    }

    /** 安全读取本地缓存字符串 */
    function get(key, defVal) {
        try {
            var v = localStorage.getItem(key);
            return v === null ? (defVal !== undefined ? defVal : '') : v;
        } catch (e) {
            return defVal !== undefined ? defVal : '';
        }
    }

    /** 安全写入本地缓存 */
    function set(key, val) {
        try { localStorage.setItem(key, String(val)); } catch (e) {}
    }

    /** 读取或刷新本地最高分 */
    function best(key, curScore) {
        var old = parseInt(get(key, '0'), 10) || 0;
        if (typeof curScore === 'number' && curScore > old) {
            old = curScore;
            set(key, old);
        }
        return old;
    }

    /** 读取或刷新本地最小纪录（如最少步数、最快用时），无纪录返回 0 */
    function bestMin(key, curVal) {
        var old = parseInt(get(key, '0'), 10) || 0;
        if (typeof curVal === 'number' && curVal > 0 && (!old || curVal < old)) {
            old = curVal;
            set(key, old);
        }
        return old;
    }

    /** 1v1 联机棋类通用客户端（封装匹配、落子、认输、取消与离开） */
    function createOnline(gameName, handlers) {
        var sock = null;

        function close() {
            if (!sock) return;
            try { sock.send('leave', {}); } catch (e) {}
            try { sock.close(); } catch (e) {}
            sock = null;
        }

        function start() {
            var user = w.MiniGames && w.MiniGames.requireLogin ? w.MiniGames.requireLogin() : null;
            if (!user) return false;
            close();
            if (handlers.onStatus) handlers.onStatus('正在连接联机大厅…');
            sock = new w.MiniGames.MiniSocket(function (msg) {
                if (!msg) return;
                if (msg.action === 'matched' && msg.data && handlers.onMatched) handlers.onMatched(msg.data);
                else if (msg.action === 'move' && msg.data && handlers.onMove) handlers.onMove(msg.data);
                else if (msg.action === 'gameOver' && msg.data && handlers.onOver) handlers.onOver(msg.data);
                else if (msg.action === 'closed' && handlers.onClosed) handlers.onClosed();
            });
            sock.connect(user.sessionId).then(function () {
                if (handlers.onStatus) handlers.onStatus('排队等待对手…');
                return sock.send('match', { game: gameName });
            }).catch(function (e) {
                if (handlers.onError) handlers.onError(e.message || '连接失败');
            });
            return true;
        }

        function sendMove(data) {
            if (!sock) return;
            sock.send('move', data).catch(function (e) {
                if (handlers.onError) handlers.onError(e.message || '操作失败');
            });
        }

        function resign() {
            if (sock) sock.send('resign', {}).catch(function () {});
        }

        function cancel() {
            if (sock) sock.send('cancelMatch', {}).catch(function () {});
            close();
        }

        return { start: start, move: sendMove, resign: resign, cancel: cancel, close: close };
    }

    w.MiniKit = {
        back: back,
        shuffle: shuffle,
        fmtTime: fmtTime,
        get: get,
        set: set,
        best: best,
        bestMin: bestMin,
        createOnline: createOnline
    };
})(window);
