/**
 * Hub 管理后台「数据备份」面板模块
 * 职责：展示全站 SQLite 备份策略与历史归档列表，支持一键在线快照、下载 ZIP 与删除旧份
 */
(function (w) {
    'use strict';

    /**
     * 格式化字节大小为易读单位（B / KB / MB / GB）
     * @param {number} bytes 字节数
     * @returns {string} 格式化后的体积文本
     */
    function formatBytes(bytes) {
        if (!bytes) return '0 B';
        var units = ['B', 'KB', 'MB', 'GB'];
        var idx = Math.min(units.length - 1, Math.floor(Math.log(bytes) / Math.log(1024)));
        return (bytes / Math.pow(1024, idx)).toFixed(idx ? 1 : 0) + ' ' + units[idx];
    }

    /**
     * 转义 HTML 特殊字符，避免文件名或路径渲染出非法标签
     * @param {string} val 原始文本
     * @returns {string} 安全文本
     */
    function escapeHtml(val) {
        var box = document.createElement('div');
        box.textContent = val == null ? '' : String(val);
        return box.innerHTML;
    }

    /**
     * 统一向备份管理接口发起带管理员会话头的请求
     * @param {string} path 相对 /api/admin/backups 的路径
     * @param {RequestInit} [options] fetch 配置项
     * @returns {Promise<Object>} 解析后的 JSON 响应
     */
    function requestBackup(path, options) {
        options = options || {};
        options.headers = Object.assign({ 'X-Session-Token': Admin.sessionId }, options.headers || {});
        var sep = path.indexOf('?') >= 0 ? '&' : '?';
        var url = appUrl('/api/admin/backups' + path + sep + 'sessionId=' + encodeURIComponent(Admin.sessionId));
        return fetch(url, options).then(function (resp) {
            return resp.json().catch(function () { return { code: resp.status, msg: '请求失败' }; }).then(function (data) {
                if (!resp.ok || (data.code != null && data.code !== 0)) {
                    throw new Error(data.msg || '备份接口请求失败');
                }
                return data;
            });
        });
    }

    /**
     * 渲染顶部备份配置统计卡片
     * @param {Object} overview 服务端返回的备份概览对象
     */
    function renderStats(overview) {
        var statsEl = document.getElementById('backupStats');
        if (!statsEl) return;
        var items = overview.items || [];
        var cards = [
            ['定时自动备份', overview.enabled ? '已开启' : '已关闭'],
            ['执行计划', overview.cron || '-'],
            ['滚动保留', items.length + ' / ' + (overview.retainCount || 7) + ' 份'],
            ['归档总占用', formatBytes(overview.totalBytes || 0)]
        ];
        statsEl.innerHTML = cards.map(function (c) {
            return '<div class="photo-stat">' + escapeHtml(c[0]) + '<strong>' + escapeHtml(c[1]) + '</strong></div>';
        }).join('');

        var dirEl = document.getElementById('backupDirText');
        if (dirEl) dirEl.textContent = overview.dir || '';
    }

    /**
     * 渲染历史备份归档列表表格
     * @param {Array<Object>} items 备份文件数组
     */
    function renderTable(items) {
        var body = document.getElementById('backupListBody');
        if (!body) return;
        if (!items || !items.length) {
            body.innerHTML = '<tr><td colspan="4">暂无备份归档，点击上方「立即在线备份」即可生成全站快照。</td></tr>';
            return;
        }
        var sid = encodeURIComponent(Admin.sessionId);
        body.innerHTML = items.map(function (item) {
            var safeName = escapeHtml(item.name);
            var dlUrl = appUrl('/api/admin/backups/' + encodeURIComponent(item.name) + '/download?sessionId=' + sid);
            var timeStr = item.modifiedAt ? new Date(item.modifiedAt).toLocaleString('zh-CN') : '-';
            return '<tr>' +
                '<td class="token">' + safeName + '</td>' +
                '<td>' + formatBytes(item.size) + '</td>' +
                '<td>' + escapeHtml(timeStr) + '</td>' +
                '<td class="actions">' +
                    '<a class="btn btn-ghost" href="' + dlUrl + '">下载 ZIP</a>' +
                    '<button type="button" class="btn btn-danger" onclick="deleteBackupFile(\'' + safeName + '\')">删除</button>' +
                '</td>' +
                '</tr>';
        }).join('');
    }

    /**
     * 加载备份策略与最新归档列表
     */
    w.loadBackupAdmin = function () {
        requestBackup('')
            .then(function (res) {
                var data = res.data || {};
                renderStats(data);
                renderTable(data.items || []);
            })
            .catch(function (err) {
                Admin.msg('backupAdminMsg', err.message, false);
            });
    };

    /**
     * 手动触发一次全站 SQLite 在线快照备份
     */
    w.runBackupNow = function () {
        var btn = document.getElementById('runBackupBtn');
        if (btn) btn.disabled = true;
        Admin.msg('backupAdminMsg', '正在执行 SQLite 在线快照打包，请稍候…');
        requestBackup('/run', { method: 'POST' })
            .then(function (res) {
                var bk = res.backup || {};
                Admin.msg('backupAdminMsg', '备份完成：' + (bk.name || '') + '（含 ' + (bk.dbCount || 0) + ' 个数据库）', true);
                w.loadBackupAdmin();
            })
            .catch(function (err) {
                Admin.msg('backupAdminMsg', err.message, false);
            })
            .then(function () {
                if (btn) btn.disabled = false;
            });
    };

    /**
     * 确认并删除指定历史备份压缩包
     * @param {string} name 备份文件名
     */
    w.deleteBackupFile = function (name) {
        AppDialog.confirm('确定删除备份归档 ' + name + ' 吗？删除后无法找回。', '删除备份').then(function (ok) {
            if (!ok) return;
            requestBackup('/' + encodeURIComponent(name), { method: 'DELETE' })
                .then(function (res) {
                    Admin.msg('backupAdminMsg', res.msg || '已删除', true);
                    w.loadBackupAdmin();
                })
                .catch(function (err) {
                    Admin.msg('backupAdminMsg', err.message, false);
                });
        });
    };
})(window);
