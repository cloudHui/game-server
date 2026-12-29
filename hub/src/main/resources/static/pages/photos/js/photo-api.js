/**
 * 家庭云相册公共工具与接口请求层
 * 职责：会话校验、REST API 统一调用、原图安全下载、时间/年月分组/字节数格式化与轻提示气泡
 */
window.PhotoApi = (function () {
    'use strict';

    /** 当前登录用户的会话令牌 */
    var sessionToken = localStorage.getItem('sessionId') || '';

    /** 底部浮窗提示定时关闭句柄 */
    var toastTimer = null;

    /**
     * 按 ID 获取页面 DOM 节点
     * @param {string} elementId DOM 元素 ID
     * @returns {HTMLElement|null} 对应 DOM 节点
     */
    function el(elementId) {
        return document.getElementById(elementId);
    }

    /**
     * 校验登录状态；若未登录则自动跳转回登录页
     * @returns {string|null} 当前有效会话令牌，未登录返回 null
     */
    function requireToken() {
        if (!sessionToken) {
            location.href = appUrl('/');
            return null;
        }
        return sessionToken;
    }

    /**
     * 构造带会话令牌的请求头字典
     * @param {boolean} [isJson=false] 是否附带 JSON Content-Type
     * @returns {Object} HTTP 请求头对象
     */
    function headers(isJson) {
        var result = { 'X-Session-Token': sessionToken };
        if (isJson) result['Content-Type'] = 'application/json';
        return result;
    }

    /**
     * 统一发起 /api/photos 子接口请求并处理 401 失效与错误消息
     * @param {string} path 相对 /api/photos 的接口路径
     * @param {Object} [options] fetch 配置对象
     * @returns {Promise<any>} 解析后的 JSON 响应
     */
    function request(path, options) {
        var reqOpts = options || {};
        var isJsonBody = reqOpts.body && !(reqOpts.body instanceof FormData);
        reqOpts.headers = Object.assign(headers(isJsonBody), reqOpts.headers || {});
        return fetch(appUrl('/api/photos' + path), reqOpts).then(async function (response) {
            if (response.status === 401) {
                location.href = appUrl('/');
                throw new Error('登录已失效，请重新登录');
            }
            if (!response.ok) {
                var body = await response.json().catch(function () { return { msg: '请求失败' }; });
                throw new Error(body.msg || '请求失败');
            }
            return response.json();
        });
    }

    /**
     * 生成带会话参数的缩略图直链地址
     * @param {Object} photo 照片数据对象
     * @returns {string} 可直接赋给 img.src 的缩略图地址
     */
    function thumbUrl(photo) {
        return appUrl(photo.thumbnailUrl) + '?sessionId=' + encodeURIComponent(sessionToken);
    }

    /**
     * 通过带令牌的 fetch 拉取原图 Blob 并触发浏览器本地保存
     * @param {Object} photo 照片数据对象
     * @returns {Promise<void>} 下载触发完成后的 Promise
     */
    function downloadOriginal(photo) {
        return fetch(appUrl(photo.originalUrl), { headers: headers(false) })
            .then(function (response) {
                if (!response.ok) throw new Error('原图下载失败');
                return response.blob();
            })
            .then(function (blob) {
                var blobUrl = URL.createObjectURL(blob);
                var link = document.createElement('a');
                link.href = blobUrl;
                link.download = photo.originalName || (photo.displayName + '.jpg');
                link.click();
                setTimeout(function () { URL.revokeObjectURL(blobUrl); }, 2000);
            });
    }

    /**
     * 对展示文本执行 HTML 转义，防御 XSS 注入
     * @param {any} value 原始值
     * @returns {string} 安全 HTML 字符串
     */
    function escapeHtml(value) {
        var node = document.createElement('div');
        node.textContent = value == null ? '' : value;
        return node.innerHTML;
    }

    /**
     * 将毫秒时间戳格式化为年月分组标题（如 "2026年12月"）
     * @param {number} timestampMs 毫秒时间戳
     * @returns {string} 年月标题文本
     */
    function formatMonthGroup(timestampMs) {
        var dateObj = new Date(timestampMs);
        return dateObj.getFullYear() + '年' + String(dateObj.getMonth() + 1).padStart(2, '0') + '月';
    }

    /**
     * 将毫秒时间戳格式化为简洁月日时间（如 "12-29 10:30"）
     * @param {number} timestampMs 毫秒时间戳
     * @returns {string} 简短日期时间字符串
     */
    function formatShortTime(timestampMs) {
        var d = new Date(timestampMs);
        return String(d.getMonth() + 1).padStart(2, '0') + '-' +
            String(d.getDate()).padStart(2, '0') + ' ' +
            String(d.getHours()).padStart(2, '0') + ':' +
            String(d.getMinutes()).padStart(2, '0');
    }

    /**
     * 将字节数格式化为易读大小字符串（B / KB / MB / GB）
     * @param {number} byteSize 字节数
     * @returns {string} 格式化后的文件大小
     */
    function formatBytes(byteSize) {
        if (!byteSize) return '0 B';
        var units = ['B', 'KB', 'MB', 'GB'];
        var idx = Math.min(units.length - 1, Math.floor(Math.log(byteSize) / Math.log(1024)));
        return (byteSize / Math.pow(1024, idx)).toFixed(idx > 1 ? 1 : 0) + ' ' + units[idx];
    }

    /**
     * 在页面底部弹出轻量操作提示气泡，2.6 秒后自动淡出
     * @param {string} message 提示文字
     * @param {boolean} [isError=false] 是否使用错误红底
     */
    function toast(message, isError) {
        var node = el('photoToast');
        if (!node) return;
        clearTimeout(toastTimer);
        node.textContent = message;
        node.className = 'ph-toast' + (isError ? ' error' : '');
        node.hidden = false;
        toastTimer = setTimeout(function () { node.hidden = true; }, 2600);
    }

    /**
     * 生成随机 UUID v4 字符串（复用作上传任务幂等编号）
     * @returns {string} UUID 字符串
     */
    function createUuid() {
        return 'xxxxxxxx-xxxx-4xxx-yxxx-xxxxxxxxxxxx'.replace(/[xy]/g, function (ch) {
            var rand = Math.random() * 16 | 0;
            return (ch === 'x' ? rand : (rand & 3 | 8)).toString(16);
        });
    }

    return {
        el: el,
        requireToken: requireToken,
        headers: headers,
        request: request,
        thumbUrl: thumbUrl,
        downloadOriginal: downloadOriginal,
        escapeHtml: escapeHtml,
        createUuid: createUuid,
        formatMonthGroup: formatMonthGroup,
        formatShortTime: formatShortTime,
        formatBytes: formatBytes,
        toast: toast
    };
})();
