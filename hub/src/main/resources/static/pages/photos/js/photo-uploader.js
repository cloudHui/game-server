/**
 * 家庭云相册前端上传调度器（复用 PhotoApi.createUuid / headers）
 * 职责：3 路并发队列上传、客户端 50MB/格式预检、上传进度回调、携带 file.lastModified、秒传识别与失败单张重试
 */
(function () {
    'use strict';

    /** 单文件大小上限（与服务端 50MB 默认配置对齐） */
    var MAX_FILE_BYTES = 50 * 1024 * 1024;
    /** 并发上传协程数 */
    var CONCURRENCY = 3;
    /** 单张上传请求超时时长（5 分钟） */
    var REQUEST_TIMEOUT_MS = 5 * 60 * 1000;
    /** 支持的图片 MIME 类型集合 */
    var ALLOWED_MIME = { 'image/jpeg': true, 'image/png': true, 'image/webp': true };
    /** 支持的文件名扩展名正则 */
    var ALLOWED_EXT = /\.(jpe?g|png|webp)$/i;

    /**
     * 安全解析 XHR 返回的 JSON 文本
     * @param {XMLHttpRequest} xhr 已完成请求对象
     * @returns {Object} 响应字典
     */
    function parseJson(xhr) {
        try { return JSON.parse(xhr.responseText); } catch (ignored) { return {}; }
    }

    /**
     * 上传前客户端快速校验（空文件、50MB 大小上限与图片格式）
     * @param {File} file 本地文件对象
     * @returns {string|null} 不合法返回中文错误提示，合法返回 null
     */
    function validateFile(file) {
        if (!file || file.size <= 0) return '文件为空，无法上传';
        if (file.size > MAX_FILE_BYTES) return '超过 50MB 单文件大小上限';
        if ((!file.type || !ALLOWED_MIME[file.type.toLowerCase()]) && !ALLOWED_EXT.test(file.name || '')) {
            return '仅支持 JPEG、PNG、WebP 图片';
        }
        return null;
    }

    /**
     * 构造相册上传控制器实例
     * @param {Object} options 配置项 {uploadUrl, tasksUrl, token, onChange, onSettled}
     * @returns {{restore: Function, start: Function, retry: Function}} 上传控制接口
     */
    window.PhotoUploader = function (options) {
        /** 本地与服务端合并后的任务映射表 <taskId, task> */
        var taskMap = new Map();
        /** 轮询定时器句柄 */
        var pollTimer = null;
        /** 当前是否有批次正在执行 */
        var isRunning = false;
        /** 上次轮询是否存在活跃任务 */
        var hadActive = false;

        /** 获取按创建时间倒序排列的全部任务快照 */
        function snapshot() {
            return Array.from(taskMap.values()).sort(function (a, b) { return b.createdAt - a.createdAt; });
        }

        /** 判断任务是否未完结 */
        function isActive(t) { return t.status === 'UPLOADING' || t.status === 'WAITING' || t.status === 'PROCESSING'; }

        /** 触发任务列表重绘 */
        function notify() { options.onChange(snapshot()); }

        /**
         * 上传单个文件任务并追踪实时进度、秒传标记与失败重试条件
         * @param {Object} task 单文件任务对象
         * @returns {Promise<void>} 上传结束后的 Promise
         */
        function uploadOne(task) {
            var localErr = validateFile(task.file);
            if (localErr) {
                task.status = 'FAILED'; task.error = localErr; task.canRetry = false; delete task.file;
                notify();
                return Promise.resolve();
            }
            return new Promise(function (resolve) {
                var xhr = new XMLHttpRequest();
                var form = new FormData();
                form.append('files', task.file);
                if (task.file.lastModified) form.append('lastModified', String(task.file.lastModified));

                xhr.open('POST', options.uploadUrl);
                xhr.setRequestHeader('X-Session-Token', options.token);
                xhr.setRequestHeader('X-Upload-Task-ID', task.id);
                xhr.timeout = REQUEST_TIMEOUT_MS;

                xhr.upload.onprogress = function (ev) {
                    if (ev.lengthComputable) {
                        task.status = 'UPLOADING';
                        task.progress = Math.round((ev.loaded / ev.total) * 100);
                        notify();
                    }
                };
                xhr.onload = function () {
                    var res = parseJson(xhr);
                    var item = res.results && res.results[0];
                    if (item && item.success) {
                        task.status = item.photo && item.photo.duplicate ? 'DUPLICATE' : 'SUCCESS';
                        task.error = null; task.canRetry = false; delete task.file;
                    } else {
                        task.status = 'FAILED';
                        task.error = (item && item.error) || (xhr.status >= 400 ? (res.msg || '上传失败（' + xhr.status + '）') : '上传失败');
                        task.canRetry = !!task.file;
                    }
                    notify(); resolve();
                };
                xhr.onerror = function () { task.status = 'FAILED'; task.error = '网络连接中断，可点重试'; task.canRetry = !!task.file; notify(); resolve(); };
                xhr.ontimeout = function () { task.status = 'FAILED'; task.error = '处理超时，可点重试或刷新查看'; task.canRetry = !!task.file; notify(); resolve(); };
                xhr.send(form);
            });
        }

        /** 轮询服务端近期任务状态，支持刷新后恢复后台处理进度 */
        function pollTasks() {
            clearTimeout(pollTimer);
            fetch(options.tasksUrl, { headers: PhotoApi.headers(false) })
                .then(function (r) { if (!r.ok) throw new Error(); return r.json(); })
                .then(function (serverTasks) {
                    serverTasks.forEach(function (st) {
                        var local = taskMap.get(st.id);
                        if (!local || (local.status !== 'SUCCESS' && local.status !== 'DUPLICATE')) {
                            taskMap.set(st.id, Object.assign(local || {}, st));
                        }
                    });
                    notify();
                    var stillActive = snapshot().some(isActive);
                    if (hadActive && !stillActive && options.onSettled) options.onSettled();
                    hadActive = stillActive;
                })
                .catch(function () {})
                .finally(function () { if (snapshot().some(isActive)) pollTimer = setTimeout(pollTasks, 2000); });
        }

        /**
         * 发起一批文件上传（自动按 3 路并发排队），返回本批次任务最终结果
         * @param {FileList|Array<File>} fileList 选中的文件列表
         * @returns {Promise<Array<Object>>} 本批次任务结果数组
         */
        async function start(fileList) {
            if (isRunning) throw new Error('已有照片正在上传，请等待本批完成');
            var files = Array.prototype.slice.call(fileList || []);
            if (!files.length) return [];

            isRunning = true;
            var batch = files.map(function (file) {
                var task = {
                    id: PhotoApi.createUuid(),
                    filename: file.name || ('image-' + Date.now() + '.png'),
                    file: file, status: 'WAITING', progress: 0, canRetry: false, createdAt: Date.now()
                };
                taskMap.set(task.id, task);
                return task;
            });

            var queue = batch.slice();
            hadActive = true; notify(); pollTimer = setTimeout(pollTasks, 1000);

            /** 单个并发上传协程：持续消费队列直至为空 */
            async function runWorker() { while (queue.length) await uploadOne(queue.shift()); }
            var workers = [];
            for (var i = 0; i < Math.min(CONCURRENCY, queue.length); i++) workers.push(runWorker());
            await Promise.all(workers);

            isRunning = false; pollTasks();
            return batch;
        }

        /**
         * 对单条失败且仍保留文件引用的任务发起一键重试
         * @param {string} oldTaskId 原失败任务编号
         * @returns {Promise<Object|null>} 重试后的任务状态对象
         */
        async function retry(oldTaskId) {
            var old = taskMap.get(oldTaskId);
            if (!old || !old.file) return null;
            taskMap.delete(oldTaskId);
            var next = {
                id: PhotoApi.createUuid(), filename: old.filename, file: old.file,
                status: 'WAITING', progress: 0, canRetry: false, createdAt: Date.now()
            };
            taskMap.set(next.id, next);
            hadActive = true; notify();
            await uploadOne(next);
            pollTasks();
            if (options.onSettled) options.onSettled();
            return next;
        }

        return { restore: pollTasks, start: start, retry: retry };
    };
})();
