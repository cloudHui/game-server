/**
 * 家庭云相册沉浸式高清大图查看器
 * 职责：列表左右切图、高清原图异步替换与 Blob 内存回收、键盘快捷键及顶/底操作栏
 * 注：缩放/拖动/双指手势计算已拆至 viewer-gesture.js 复用
 */
(function () {
    'use strict';

    /**
     * 创建并绑定沉浸式大图查看器实例
     * @param {Object} callbacks 外部动作回调 {onRename, onDelete}
     * @returns {{openList: Function, close: Function}} 查看器控制接口
     */
    window.PhotoViewer = function (callbacks) {
        /** DOM 快捷查询函数 */
        var getEl = PhotoApi.el;
        /** 查看器全屏根容器 */
        var viewerEl = getEl('viewer');
        /** 图片节点 */
        var imgEl = getEl('originalImage');
        /** 当前列表中的全部照片 */
        var photoList = [];
        /** 当前正在浏览的照片下标 */
        var currentIndex = 0;
        /** 原图临时 Blob URL（关闭或切图时立即释放） */
        var objectUrl = null;
        /** 异步请求序号，防止快速切图造成旧图覆盖 */
        var loadSeq = 0;

        /** 手势与缩放控制器（独立模块） */
        var gestureCtrl = ViewerGesture.attach(getEl('stage'), imgEl, {
            onScaleChange: function (pct) { getEl('viewerZoomReset').textContent = pct + '%'; },
            onSwipePrev: function () { if (currentIndex > 0) showAt(currentIndex - 1); },
            onSwipeNext: function () { if (currentIndex < photoList.length - 1) showAt(currentIndex + 1); }
        });

        /** 释放上次加载的原图临时 Blob URL */
        function revokeUrl() {
            if (objectUrl) {
                URL.revokeObjectURL(objectUrl);
                objectUrl = null;
            }
        }

        /**
         * 切换到指定下标的照片（先展示缩略图占位，后台拉取高清原图无缝替换）
         * @param {number} targetIndex 目标照片下标
         */
        function showAt(targetIndex) {
            if (!photoList.length) { close(); return; }
            currentIndex = Math.max(0, Math.min(photoList.length - 1, targetIndex));
            var photo = photoList[currentIndex];
            var seq = ++loadSeq;

            gestureCtrl.reset();
            gestureCtrl.clearPointers();
            revokeUrl();

            getEl('viewerName').textContent = photo.displayName || photo.originalName;
            getEl('viewerMeta').textContent = PhotoApi.formatShortTime(photo.capturedAt) + ' · ' +
                photo.width + '×' + photo.height + ' · ' + PhotoApi.formatBytes(photo.originalSize) +
                ' · ' + photo.ownerUsername;
            getEl('viewerIndex').textContent = (currentIndex + 1) + ' / ' + photoList.length;
            getEl('viewerPrev').disabled = currentIndex <= 0;
            getEl('viewerNext').disabled = currentIndex >= photoList.length - 1;

            imgEl.src = PhotoApi.thumbUrl(photo);
            fetch(appUrl(photo.originalUrl), { headers: PhotoApi.headers(false) })
                .then(function (r) { if (!r.ok) throw new Error(); return r.blob(); })
                .then(function (blob) {
                    if (seq !== loadSeq || viewerEl.hidden) return;
                    objectUrl = URL.createObjectURL(blob);
                    imgEl.src = objectUrl;
                })
                .catch(function () {});
        }

        /**
         * 打开查看器并定位到指定照片
         * @param {Array<Object>} list 当前照片列表
         * @param {number} index 初始定位下标
         */
        function openList(list, index) {
            photoList = (list || []).slice();
            if (!photoList.length) return;
            viewerEl.hidden = false;
            document.body.style.overflow = 'hidden';
            showAt(index || 0);
        }

        /** 关闭查看器并恢复页面滚动与内存 */
        function close() {
            loadSeq++;
            viewerEl.hidden = true;
            document.body.style.overflow = '';
            gestureCtrl.clearPointers();
            revokeUrl();
            imgEl.removeAttribute('src');
        }

        // 绑定顶/左右/底按钮事件
        getEl('closeViewer').onclick = close;
        getEl('viewerPrev').onclick = function () { showAt(currentIndex - 1); };
        getEl('viewerNext').onclick = function () { showAt(currentIndex + 1); };
        getEl('viewerZoomIn').onclick = function () { gestureCtrl.stepScale(0.5); };
        getEl('viewerZoomOut').onclick = function () { gestureCtrl.stepScale(-0.5); };
        getEl('viewerZoomReset').onclick = gestureCtrl.reset;
        getEl('viewerDownload').onclick = function () {
            var photo = photoList[currentIndex];
            if (!photo) return;
            PhotoApi.toast('正在准备高清原图下载…');
            PhotoApi.downloadOriginal(photo).catch(function (err) { PhotoApi.toast(err.message, true); });
        };
        getEl('viewerRename').onclick = function () {
            var photo = photoList[currentIndex];
            if (photo && callbacks && callbacks.onRename) {
                callbacks.onRename(photo, function (newName) {
                    photo.displayName = newName;
                    getEl('viewerName').textContent = newName;
                });
            }
        };
        getEl('viewerDelete').onclick = function () {
            var photo = photoList[currentIndex];
            if (photo && callbacks && callbacks.onDelete) {
                callbacks.onDelete(photo, function () {
                    photoList.splice(currentIndex, 1);
                    if (!photoList.length) close();
                    else showAt(Math.min(currentIndex, photoList.length - 1));
                });
            }
        };

        // 键盘快捷键：Esc 关闭、←/→ 切图、+ / - 缩放
        window.addEventListener('keydown', function (ev) {
            if (viewerEl.hidden || !getEl('photoModal').hidden) return;
            if (ev.key === 'Escape') close();
            else if (ev.key === 'ArrowLeft') showAt(currentIndex - 1);
            else if (ev.key === 'ArrowRight') showAt(currentIndex + 1);
            else if (ev.key === '+' || ev.key === '=') gestureCtrl.stepScale(0.5);
            else if (ev.key === '-') gestureCtrl.stepScale(-0.5);
        });
        window.addEventListener('resize', function () { if (!viewerEl.hidden) gestureCtrl.clamp(); });

        return { openList: openList, close: close };
    };
})();
