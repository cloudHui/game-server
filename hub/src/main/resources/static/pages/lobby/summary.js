/**
 * 大厅首页实时概况卡片摘要加载器
 * 职责：并行轻查询学习云同步摘要与云相册总张数，在对应大厅入口卡片展示实时徽章
 */
(function (win) {
    'use strict';

    /**
     * 读取当前登录用户的会话令牌
     * @returns {string} sessionId
     */
    function getSessionId() {
        try { return localStorage.getItem('sessionId') || ''; } catch (err) { return ''; }
    }

    /**
     * 发起带会话头的 JSON GET 请求，失败时返回 null 静默降级
     * @param {string} apiPath 接口路径
     * @returns {Promise<Object|null>} JSON 数据或 null
     */
    function fetchJsonQuietly(apiPath) {
        var sessionId = getSessionId();
        if (!sessionId || typeof win.fetch !== 'function') return Promise.resolve(null);
        var url = typeof win.appUrl === 'function' ? win.appUrl(apiPath) : apiPath;
        return fetch(url, {
            credentials: 'include',
            headers: { 'X-Session-Token': sessionId }
        })
            .then(function (resp) { return resp.ok ? resp.json() : null; })
            .catch(function () { return null; });
    }

    /**
     * 更新大厅卡片上的单条摘要胶囊文案
     * @param {string} id 目标 DOM ID
     * @param {string} text 展示文案
     */
    function setStatText(id, text) {
        var el = document.getElementById(id);
        if (!el || !text) return;
        el.textContent = text;
        el.hidden = false;
    }

    /**
     * 页面就绪后并行加载学习进度概况与家庭相册张数
     */
    function initLobbySummary() {
        fetchJsonQuietly('/api/learning/v2/progress').then(function (data) {
            var summary = data && data.summary;
            if (!summary) return;
            var msg = '今日练习 ' + summary.todayCount + ' 次 · 近7天 ' + summary.weekCount + ' 次 · 累计 ' + summary.totalDone + ' 次';
            if (summary.wrongCount > 0) msg += ' · 错题 ' + summary.wrongCount;
            setStatText('lobbyLearnStat', msg);
        });

        fetchJsonQuietly('/api/photos?page=1&pageSize=1').then(function (data) {
            if (!data || typeof data.total !== 'number') return;
            setStatText('lobbyPhotoStat', '已珍藏 ' + data.total + ' 张家庭照片 · 支持秒传与时间线浏览');
        });
    }

    if (document.readyState === 'loading') {
        document.addEventListener('DOMContentLoaded', initLobbySummary);
    } else {
        initLobbySummary();
    }
})(window);
