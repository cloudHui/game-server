/**
 * 成长学习乐园跨端云同步模块（对接 /api/learning/v2/progress/sync）
 * 职责：
 * 1. 页面打开时拉取云端快照并与本机练习/错题/每日打卡无损合并；
 * 2. 孩子完成练习或标记错题已掌握后，自动防抖推送至 Hub 服务端保存；
 * 3. 未登录或断网时静默降级为本机模式，绝不阻塞学习体验。
 */
(function (win) {
    'use strict';

    /** 防抖延迟毫秒数，避免连续答题触发频繁网络请求 */
    var PUSH_DEBOUNCE_MS = 800;

    /** 当前云同步状态：idle / syncing / synced / local */
    var syncStatus = 'idle';
    /** 服务端返回的最近一次家长摘要 {totalDone, todayCount, weekCount, activeDays7d, wrongCount} */
    var lastSummary = null;
    /** 防抖定时器句柄 */
    var pushTimer = null;
    /** 是否待推送「覆盖错题本」标记（用户点击已掌握删除错题时置 true） */
    var pendingReplaceWrongs = false;
    /** 是否待推送「覆盖家长题单」标记（家长编辑或删除自定义题单时置 true） */
    var pendingReplaceDecks = false;
    /** 是否待推送「覆盖贴纸墙布局」标记（宝宝抽贴纸/贴墙/切场景时置 true） */
    var pendingReplaceStickers = false;
    /** 是否正在执行同步请求，避免并发重入 */
    var inFlight = false;
    /** 状态或数据变化后的订阅者回调列表 */
    var listeners = [];

    /**
     * 通知所有订阅页面刷新顶栏计数与同步状态徽章
     */
    function notifyListeners() {
        var state = getState();
        listeners.forEach(function (fn) {
            try { fn(state); } catch (err) {}
        });
    }

    /**
     * 读取当前登录的 Hub 会话令牌（未登录返回空串）
     * @returns {string} sessionId
     */
    function readSessionId() {
        try { return localStorage.getItem('sessionId') || ''; } catch (err) { return ''; }
    }

    /**
     * 生成云同步接口请求地址（自动兼容反向代理前缀）
     * @param {string} apiPath 接口路径
     * @returns {string} 完整 URL
     */
    function resolveApiUrl(apiPath) {
        return typeof win.appUrl === 'function' ? win.appUrl(apiPath) : apiPath;
    }

    /**
     * 立即与云端执行一次双端快照合并与同步
     * @param {boolean} [replaceWrongs=false] 是否用本机错题本覆盖云端
     * @param {boolean} [replaceDecks=false] 是否用本机家长题单覆盖云端
     * @param {boolean} [replaceStickers=false] 是否用本机贴纸墙摆放覆盖云端
     * @returns {Promise<Object|null>} 成功返回服务端合并视图，离线或未登录返回 null
     */
    function syncNow(replaceWrongs, replaceDecks, replaceStickers) {
        if (!win.LearnStore || typeof win.fetch !== 'function') return Promise.resolve(null);
        var sessionId = readSessionId();
        if (!sessionId) {
            syncStatus = 'local';
            notifyListeners();
            return Promise.resolve(null);
        }
        if (inFlight) {
            if (replaceWrongs) pendingReplaceWrongs = true;
            if (replaceDecks) pendingReplaceDecks = true;
            if (replaceStickers) pendingReplaceStickers = true;
            return Promise.resolve(null);
        }

        inFlight = true;
        syncStatus = 'syncing';
        var useReplaceWrongs = !!(replaceWrongs || pendingReplaceWrongs);
        var useReplaceDecks = !!(replaceDecks || pendingReplaceDecks);
        var useReplaceStickers = !!(replaceStickers || pendingReplaceStickers);
        pendingReplaceWrongs = false;
        pendingReplaceDecks = false;
        pendingReplaceStickers = false;
        notifyListeners();

        var snap = win.LearnStore.getSnapshot();
        var body = {
            done: snap.done,
            wrongs: snap.wrongs,
            daily: snap.daily,
            decks: snap.decks || [],
            stickers: snap.stickers || { scene: 'castle', owned: [], placed: [] },
            replaceWrongs: useReplaceWrongs,
            replaceDecks: useReplaceDecks,
            replaceStickers: useReplaceStickers
        };

        return fetch(resolveApiUrl('/api/learning/v2/progress/sync'), {
            method: 'POST',
            credentials: 'include',
            headers: {
                'Content-Type': 'application/json',
                'X-Session-Token': sessionId
            },
            body: JSON.stringify(body)
        })
            .then(function (resp) {
                if (!resp.ok) throw new Error('HTTP ' + resp.status);
                return resp.json();
            })
            .then(function (data) {
                if (data && data.done) {
                    win.LearnStore.applyCloudSnapshot(data);
                    lastSummary = data.summary || null;
                    syncStatus = 'synced';
                } else {
                    syncStatus = 'local';
                }
                return data;
            })
            .catch(function () {
                syncStatus = 'local';
                return null;
            })
            .then(function (res) {
                inFlight = false;
                notifyListeners();
                return res;
            });
    }

    /**
     * 触发防抖云端推送，适合每次答题或增删错题/题单/贴纸墙后调用
     * @param {boolean} [replaceWrongs=false] 本次变更是否包含错题删除
     * @param {boolean} [replaceDecks=false] 本次变更是否包含家长题单改动
     * @param {boolean} [replaceStickers=false] 本次变更是否包含贴纸墙改动
     */
    function schedulePush(replaceWrongs, replaceDecks, replaceStickers) {
        if (replaceWrongs) pendingReplaceWrongs = true;
        if (replaceDecks) pendingReplaceDecks = true;
        if (replaceStickers) pendingReplaceStickers = true;
        clearTimeout(pushTimer);
        pushTimer = setTimeout(function () {
            syncNow(pendingReplaceWrongs, pendingReplaceDecks, pendingReplaceStickers);
        }, PUSH_DEBOUNCE_MS);
    }

    /**
     * 获取当前同步状态与家长统计摘要
     * @returns {{status: string, label: string, summary: Object|null}} 当前状态快照
     */
    function getState() {
        var labels = {
            synced: '☁ 已云同步',
            syncing: '☁ 同步中…',
            local: '📱 本机保存',
            idle: '📱 本机保存'
        };
        return {
            status: syncStatus,
            label: labels[syncStatus] || '📱 本机保存',
            summary: lastSummary
        };
    }

    /**
     * 订阅同步状态变化事件
     * @param {Function} callback 回调接收 getState() 返回值
     */
    function onChange(callback) {
        if (typeof callback === 'function') listeners.push(callback);
    }

    /** 挂载全局学习云同步接口 */
    win.LearnSync = {
        syncNow: syncNow,
        schedulePush: schedulePush,
        getState: getState,
        onChange: onChange
    };

    // 页面加载完成后自动拉取并合并云端学习进度
    if (document.readyState === 'loading') {
        document.addEventListener('DOMContentLoaded', function () { syncNow(false); });
    } else {
        syncNow(false);
    }
})(window);
