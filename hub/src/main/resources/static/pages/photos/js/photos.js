/**
 * 家庭云相册主页面协调入口
 * 职责：维护分页/搜索/密度/多选状态，组装 PhotoGrid、PhotoActions、PhotoUploader、PhotoViewer 等独立子模块
 */
(function () {
    'use strict';

    /** 校验登录状态并获取当前会话令牌 */
    var sessionToken = PhotoApi.requireToken();
    if (!sessionToken) return;

    /** DOM 快捷查询函数 */
    var el = PhotoApi.el;
    /** 视图密度本地记忆键名 */
    var DENSITY_KEY = 'photo_density_v1';

    /** 页面核心状态 */
    var state = {
        page: 1,
        size: 36,
        total: 0,
        items: [],
        filtered: [],
        keyword: '',
        density: MiniKit.get(DENSITY_KEY, 'md'),
        batchMode: false,
        selectedIds: new Set()
    };

    /** 绑定回大厅路径并自动挂载顶栏一键全屏按钮 */
    MiniKit.back('backLink', '/pages/lobby/index.html');
    el('userName').textContent = localStorage.getItem('nickname') || localStorage.getItem('username') || '';

    /** 按搜索关键词过滤当前页照片并刷新网格与导航条 */
    function refreshView() {
        var kw = state.keyword.trim().toLowerCase();
        state.filtered = kw
            ? state.items.filter(function (p) {
                return (p.displayName || '').toLowerCase().indexOf(kw) >= 0 ||
                    (p.ownerUsername || '').toLowerCase().indexOf(kw) >= 0;
            })
            : state.items.slice();
        PhotoGrid.renderTimeline(state);
        PhotoGrid.syncChrome(state);
    }

    /** 拉取当前页照片数据 */
    function loadGallery() {
        PhotoApi.request('?page=' + state.page + '&pageSize=' + state.size)
            .then(function (data) {
                state.items = data.items || [];
                state.total = data.total || 0;
                refreshView();
            })
            .catch(function (err) { PhotoApi.toast(err.message, true); });
    }

    /** 切换大/中/小视图密度并记忆到本地缓存 */
    function setDensity(next) {
        state.density = ['lg', 'md', 'sm'].indexOf(next) >= 0 ? next : 'md';
        MiniKit.set(DENSITY_KEY, state.density);
        el('densityGroup').querySelectorAll('button').forEach(function (btn) {
            btn.classList.toggle('active', btn.getAttribute('data-density') === state.density);
        });
        PhotoGrid.renderTimeline(state);
    }

    /** 上传调度器引用 */
    var uploader = null;

    /** 增删改与上传动作处理器 */
    var actions = PhotoActions.create({
        state: state,
        getUploader: function () { return uploader; },
        reloadGallery: loadGallery,
        rerender: refreshView
    });

    /** 高清大图查看器 */
    var viewer = PhotoViewer({ onRename: actions.renameOne, onDelete: actions.deleteOne });

    /** 上传任务进度折叠列表 */
    var renderTasks = PhotoUploadTaskList({
        root: el('uploadTasks'),
        toggle: el('uploadTasksToggle'),
        text: el('uploadTasksText'),
        list: el('uploadTasksList'),
        onRetry: function (taskId) {
            if (!uploader) return;
            uploader.retry(taskId).then(function (task) {
                if (task && (task.status === 'SUCCESS' || task.status === 'DUPLICATE')) { state.page = 1; loadGallery(); }
            });
        }
    });

    uploader = PhotoUploader({
        uploadUrl: appUrl('/api/photos/upload'),
        tasksUrl: appUrl('/api/photos/upload/tasks'),
        token: sessionToken,
        onChange: renderTasks,
        onSettled: loadGallery
    });

    // 委托处理照片墙点击：悬浮图标动作、批量勾选或打开大图查看器
    el('gallery').onclick = function (ev) {
        var opBtn = ev.target.closest('[data-op]');
        if (opBtn) {
            ev.stopPropagation();
            var op = opBtn.getAttribute('data-op');
            var photo = state.filtered.find(function (p) { return p.id === Number(opBtn.getAttribute('data-id')); });
            if (!photo) return;
            if (op === 'download') {
                PhotoApi.toast('正在下载高清原图…');
                PhotoApi.downloadOriginal(photo).catch(function (err) { PhotoApi.toast(err.message, true); });
            } else if (op === 'rename') actions.renameOne(photo);
            else if (op === 'delete') actions.deleteOne(photo);
            return;
        }
        var card = ev.target.closest('.ph-card');
        if (!card) return;
        var cardId = Number(card.getAttribute('data-id'));
        if (state.batchMode) {
            if (state.selectedIds.has(cardId)) state.selectedIds.delete(cardId);
            else state.selectedIds.add(cardId);
            PhotoGrid.renderTimeline(state);
            PhotoGrid.syncChrome(state);
            return;
        }
        viewer.openList(state.filtered, Number(card.getAttribute('data-index')));
    };

    // 绑定工具栏、批量管理与分页按钮
    el('searchInput').oninput = function (ev) { state.keyword = ev.target.value; refreshView(); };
    el('densityGroup').onclick = function (ev) { var b = ev.target.closest('[data-density]'); if (b) setDensity(b.getAttribute('data-density')); };
    el('batchToggleBtn').onclick = function () { state.batchMode = !state.batchMode; if (!state.batchMode) state.selectedIds.clear(); refreshView(); };
    el('batchCancelBtn').onclick = function () { state.batchMode = false; state.selectedIds.clear(); refreshView(); };
    el('batchSelectAllBtn').onclick = function () {
        var all = state.filtered.length > 0 && state.filtered.every(function (p) { return state.selectedIds.has(p.id); });
        if (all) state.selectedIds.clear();
        else state.filtered.forEach(function (p) { state.selectedIds.add(p.id); });
        refreshView();
    };
    el('batchDeleteBtn').onclick = actions.deleteBatch;
    el('prevButton').onclick = function () { if (state.page > 1) { state.page--; loadGallery(); } };
    el('nextButton').onclick = function () { state.page++; loadGallery(); };
    el('refreshButton').onclick = loadGallery;

    actions.bindDropAndPaste();
    setDensity(state.density);
    uploader.restore();
    loadGallery();
})();
