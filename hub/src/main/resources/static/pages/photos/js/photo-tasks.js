/**
 * 照片上传任务折叠进度列表组件
 * 职责：展示进行中/秒传跳过/失败汇总，支持展开查看每张进度与点击失败项一键重试
 */
(function () {
    'use strict';

    /**
     * 将内部任务状态枚举映射为通俗中文标签
     * @param {Object} task 单条任务对象
     * @returns {string} 中文状态文案
     */
    function formatStatusLabel(task) {
        if (task.status === 'UPLOADING') return '上传 ' + task.progress + '%';
        var labelMap = {
            WAITING: '排队中',
            PROCESSING: '处理中',
            SUCCESS: '已上传',
            DUPLICATE: '已存在(跳过)',
            FAILED: '失败'
        };
        return labelMap[task.status] || task.status;
    }

    /**
     * 初始化上传任务折叠面板组件
     * @param {Object} options DOM 与回调配置 {root, toggle, text, list, onRetry}
     * @returns {Function} 渲染函数 render(tasks)
     */
    window.PhotoUploadTaskList = function (options) {
        /** 面板当前是否处于展开状态 */
        var isExpanded = false;

        /**
         * 切换折叠/展开状态并同步 ARIA 属性
         * @param {boolean} nextOpen 目标展开状态
         */
        function setExpanded(nextOpen) {
            isExpanded = nextOpen;
            options.root.classList.toggle('open', isExpanded);
            options.list.hidden = !isExpanded;
            options.toggle.setAttribute('aria-expanded', String(isExpanded));
        }

        options.toggle.onclick = function () { setExpanded(!isExpanded); };

        // 委托处理失败任务上的「重试」按钮点击
        options.list.onclick = function (event) {
            var retryId = event.target.dataset && event.target.dataset.retryTask;
            if (retryId && options.onRetry) options.onRetry(retryId);
        };

        /**
         * 按最新任务快照刷新摘要栏与逐条明细
         * @param {Array<Object>} tasks 任务快照数组
         */
        return function render(tasks) {
            options.root.hidden = !tasks.length;
            if (!tasks.length) return;

            var activeCount = tasks.filter(function (t) {
                return t.status === 'UPLOADING' || t.status === 'WAITING' || t.status === 'PROCESSING';
            }).length;
            var duplicateCount = tasks.filter(function (t) { return t.status === 'DUPLICATE'; }).length;
            var failedCount = tasks.filter(function (t) { return t.status === 'FAILED'; }).length;

            // 存在失败项时自动展开列表，方便用户立刻看到原因并点击重试
            if (failedCount > 0 && !isExpanded) setExpanded(true);

            var summaryParts = [activeCount ? ('上传进度：进行中 ' + activeCount + ' 张') : '上传任务：已全部完成'];
            if (duplicateCount) summaryParts.push('秒传跳过 ' + duplicateCount);
            if (failedCount) summaryParts.push('失败 ' + failedCount);
            options.text.textContent = summaryParts.join(' · ');

            var esc = PhotoApi.escapeHtml;
            options.list.innerHTML = tasks.map(function (task) {
                var progressHtml = task.status === 'UPLOADING'
                    ? '<div class="ph-task-progress"><span style="width:' + task.progress + '%"></span></div>'
                    : '';
                var errorHtml = task.error
                    ? '<div class="ph-task-error" title="' + esc(task.error) + '">' + esc(task.error) + '</div>'
                    : '';
                var retryHtml = task.status === 'FAILED' && task.canRetry
                    ? '<button type="button" class="ph-retry-btn" data-retry-task="' + esc(task.id) + '">重试</button>'
                    : '';

                return '<div class="ph-task-row">' +
                    '<span class="ph-task-name" title="' + esc(task.filename) + '">' + esc(task.filename) + '</span>' +
                    '<span class="ph-task-right">' +
                        '<span class="ph-task-status ' + task.status.toLowerCase() + '">' + formatStatusLabel(task) + '</span>' +
                        retryHtml +
                    '</span>' +
                    progressHtml +
                    errorHtml +
                    '</div>';
            }).join('');
        };
    };
})();
