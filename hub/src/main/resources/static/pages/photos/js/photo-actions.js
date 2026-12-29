/**
 * 家庭云相册用户动作处理器
 * 职责：选图/拖拽/粘贴即传、单张重命名与删除、批量多选删除以及结果提示条更新
 */
window.PhotoActions = (function () {
    'use strict';

    /**
     * 创建绑定到当前状态与上传器的动作处理器
     * @param {Object} ctx 上下文 {state, getUploader, reloadGallery, rerender}
     * @returns {{uploadFiles: Function, renameOne: Function, deleteOne: Function, deleteBatch: Function, bindDropAndPaste: Function}} 动作接口
     */
    function create(ctx) {
        /** DOM 快捷查询函数 */
        var el = PhotoApi.el;

        /**
         * 更新上传区结果提示条
         * @param {string} text 提示文案（空字符串隐藏）
         * @param {boolean} [isError=false] 是否错误高亮
         */
        function setBanner(text, isError) {
            var node = el('message');
            if (!text) { node.hidden = true; return; }
            node.textContent = text;
            node.className = 'ph-banner' + (isError ? ' error' : '');
            node.hidden = false;
        }

        /**
         * 提交一批待上传文件并汇总新增/秒传跳过/失败结果
         * @param {FileList|Array<File>} fileList 文件列表
         */
        function uploadFiles(fileList) {
            var files = Array.prototype.slice.call(fileList || []);
            if (!files.length) return;
            setBanner('正在上传 ' + files.length + ' 张照片，可继续浏览相册…', false);

            ctx.getUploader().start(files).then(function (batch) {
                var added = batch.filter(function (t) { return t.status === 'SUCCESS'; }).length;
                var dup = batch.filter(function (t) { return t.status === 'DUPLICATE'; }).length;
                var fail = batch.filter(function (t) { return t.status === 'FAILED'; }).length;

                var parts = ['新增 ' + added + ' 张'];
                if (dup) parts.push('秒传跳过 ' + dup + ' 张');
                if (fail) parts.push('失败 ' + fail + ' 张（可在下方点重试）');
                var summary = '上传完成：' + parts.join('，');
                setBanner(summary, fail > 0);
                PhotoApi.toast(summary, fail > 0);

                el('fileInput').value = '';
                el('dropFileInput').value = '';
                ctx.state.page = 1;
                ctx.reloadGallery();
            }).catch(function (err) {
                setBanner(err.message, true);
                PhotoApi.toast(err.message, true);
            });
        }

        /**
         * 弹出重命名输入框并保存新名称
         * @param {Object} photo 目标照片
         * @param {Function} [onDone] 重命名成功回调
         */
        function renameOne(photo, onDone) {
            PhotoModal.promptName('重命名照片', photo.displayName).then(function (newName) {
                if (!newName || newName === photo.displayName) return;
                PhotoApi.request('/' + photo.id, {
                    method: 'PATCH',
                    body: JSON.stringify({ displayName: newName })
                }).then(function () {
                    photo.displayName = newName;
                    if (onDone) onDone(newName);
                    ctx.rerender();
                    PhotoApi.toast('名称已更新');
                }).catch(function (err) { PhotoApi.toast(err.message, true); });
            });
        }

        /**
         * 弹出确认框并删除单张照片
         * @param {Object} photo 目标照片
         * @param {Function} [onDone] 删除成功回调
         */
        function deleteOne(photo, onDone) {
            PhotoModal.confirmAction('删除这张照片？', '「' + photo.displayName + '」删除后将同步清理缩略图与原图文件。')
                .then(function (ok) {
                    if (!ok) return;
                    PhotoApi.request('/' + photo.id, { method: 'DELETE' })
                        .then(function () {
                            ctx.state.selectedIds.delete(photo.id);
                            if (onDone) onDone();
                            PhotoApi.toast('照片已删除');
                            ctx.reloadGallery();
                        })
                        .catch(function (err) { PhotoApi.toast(err.message, true); });
                });
        }

        /**
         * 批量删除当前勾选的多张照片
         */
        function deleteBatch() {
            var ids = Array.from(ctx.state.selectedIds);
            if (!ids.length) return;
            PhotoModal.confirmAction('批量删除 ' + ids.length + ' 张照片？',
                '删除后将同步清理所选照片的原图与缩略图，无法撤销。', '删除这 ' + ids.length + ' 张')
                .then(async function (ok) {
                    if (!ok) return;
                    var deleted = 0;
                    for (var i = 0; i < ids.length; i++) {
                        try { await PhotoApi.request('/' + ids[i], { method: 'DELETE' }); deleted++; } catch (ignored) {}
                    }
                    ctx.state.selectedIds.clear();
                    ctx.state.batchMode = false;
                    PhotoApi.toast('已删除 ' + deleted + ' 张照片');
                    ctx.reloadGallery();
                });
        }

        /**
         * 绑定文件选择器、整页拖拽与 Ctrl+V 粘贴截图上传
         */
        function bindDropAndPaste() {
            el('fileInput').onchange = function () { uploadFiles(this.files); };
            el('dropFileInput').onchange = function () { uploadFiles(this.files); };
            var dropZone = el('uploadDropZone');

            ['dragenter', 'dragover'].forEach(function (evName) {
                window.addEventListener(evName, function (ev) { ev.preventDefault(); dropZone.classList.add('dragover'); });
            });
            ['dragleave', 'drop'].forEach(function (evName) {
                window.addEventListener(evName, function (ev) {
                    if (evName === 'drop' || ev.relatedTarget === null) { ev.preventDefault(); dropZone.classList.remove('dragover'); }
                });
            });
            window.addEventListener('drop', function (ev) {
                if (ev.dataTransfer && ev.dataTransfer.files && ev.dataTransfer.files.length) uploadFiles(ev.dataTransfer.files);
            });
            window.addEventListener('paste', function (ev) {
                var items = ev.clipboardData && ev.clipboardData.items;
                if (!items) return;
                var pasted = [];
                for (var i = 0; i < items.length; i++) {
                    if (items[i].type && items[i].type.indexOf('image/') === 0) {
                        var file = items[i].getAsFile();
                        if (file) pasted.push(file);
                    }
                }
                if (pasted.length) uploadFiles(pasted);
            });
        }

        return {
            uploadFiles: uploadFiles,
            renameOne: renameOne,
            deleteOne: deleteOne,
            deleteBatch: deleteBatch,
            bindDropAndPaste: bindDropAndPaste
        };
    }

    return { create: create };
})();
