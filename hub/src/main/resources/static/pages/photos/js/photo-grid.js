/**
 * 家庭云相册时间线与照片墙视图渲染器
 * 职责：按拍摄年月分组绘制照片卡片、更新总数/分页条以及同步批量多选操作条状态
 */
window.PhotoGrid = (function () {
    'use strict';

    /**
     * 将照片数组按「YYYY年MM月」归组，保持原有倒序排列
     * @param {Array<Object>} photos 过滤后的照片列表
     * @returns {Array<{title: string, entries: Array<{photo: Object, index: number}>}>} 年月分组数组
     */
    function groupByMonth(photos) {
        var groups = [];
        var map = {};
        photos.forEach(function (photo, idx) {
            var title = PhotoApi.formatMonthGroup(photo.capturedAt);
            if (!map[title]) {
                map[title] = { title: title, entries: [] };
                groups.push(map[title]);
            }
            map[title].entries.push({ photo: photo, index: idx });
        });
        return groups;
    }

    /**
     * 渲染单张照片卡片 HTML（含悬浮快捷操作与批量勾选徽章）
     * @param {Object} photo 照片对象
     * @param {number} filteredIndex 在当前过滤列表中的下标
     * @param {boolean} isSelected 是否已被批量勾选
     * @returns {string} 卡片 HTML 字符串
     */
    function buildCardHtml(photo, filteredIndex, isSelected) {
        var esc = PhotoApi.escapeHtml;
        return '<article class="ph-card' + (isSelected ? ' selected' : '') + '" data-index="' + filteredIndex + '" data-id="' + photo.id + '">' +
            '<div class="ph-thumb-wrap">' +
                '<img loading="lazy" decoding="async" src="' + PhotoApi.thumbUrl(photo) + '" alt="' + esc(photo.displayName) + '">' +
                '<span class="ph-check">' + (isSelected ? '✓' : '') + '</span>' +
                '<div class="ph-card-ops">' +
                    '<button type="button" class="ph-icon-btn" data-op="download" data-id="' + photo.id + '" title="下载原图">⬇</button>' +
                    '<button type="button" class="ph-icon-btn" data-op="rename" data-id="' + photo.id + '" title="重命名">✏️</button>' +
                    '<button type="button" class="ph-icon-btn danger" data-op="delete" data-id="' + photo.id + '" title="删除">🗑️</button>' +
                '</div>' +
            '</div>' +
            '<div class="ph-caption">' +
                '<p class="ph-caption-name" title="' + esc(photo.displayName) + '">' + esc(photo.displayName) + '</p>' +
                '<div class="ph-caption-meta"><span>' + PhotoApi.formatShortTime(photo.capturedAt) + '</span><span>' + esc(photo.ownerUsername) + '</span></div>' +
            '</div>' +
            '</article>';
    }

    /**
     * 渲染按月分组的照片墙与空相册提示
     * @param {Object} state 相册主状态对象
     */
    function renderTimeline(state) {
        var el = PhotoApi.el;
        var container = el('gallery');
        container.className = 'ph-timeline density-' + state.density + (state.batchMode ? ' batch-mode' : '');

        if (!state.filtered.length) {
            container.innerHTML = '';
            el('empty').hidden = false;
            return;
        }
        el('empty').hidden = true;

        var esc = PhotoApi.escapeHtml;
        container.innerHTML = groupByMonth(state.filtered).map(function (group) {
            var cards = group.entries.map(function (entry) {
                return buildCardHtml(entry.photo, entry.index, state.selectedIds.has(entry.photo.id));
            }).join('');
            return '<section class="ph-month-group">' +
                '<div class="ph-group-head"><h2>' + esc(group.title) + '</h2><span>' + group.entries.length + ' 张</span></div>' +
                '<div class="ph-grid">' + cards + '</div>' +
                '</section>';
        }).join('');
    }

    /**
     * 刷新顶栏总数摘要、分页状态与批量管理条
     * @param {Object} state 相册主状态对象
     */
    function syncChrome(state) {
        var el = PhotoApi.el;
        var kwHint = state.keyword.trim() ? (' · 筛选命中 ' + state.filtered.length + ' 张') : '';
        el('summary').textContent = '共 ' + state.total + ' 张珍藏照片' + kwHint;

        var totalPages = Math.max(1, Math.ceil(state.total / state.size));
        el('pagerBar').hidden = totalPages <= 1;
        el('pageLabel').textContent = state.page + ' / ' + totalPages;
        el('prevButton').disabled = state.page <= 1;
        el('nextButton').disabled = state.page >= totalPages;

        el('batchBar').hidden = !state.batchMode;
        el('batchToggleBtn').classList.toggle('active', state.batchMode);
        el('batchCountText').textContent = '已选 ' + state.selectedIds.size + ' 张照片';
        el('batchDeleteBtn').disabled = state.selectedIds.size === 0;
    }

    return { renderTimeline: renderTimeline, syncChrome: syncChrome };
})();
