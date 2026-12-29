/**
 * 学习乐园首页弹窗模块（本机错题本弹窗 + 后端家庭资料柜弹窗）
 * 挂载在 window.HomeModals，供 home.js 绑定按钮调用
 */
window.HomeModals = (function () {
    'use strict';

    /**
     * 初始化首页两个弹窗并绑定打开、关闭与分类筛选事件
     * @param {Function} onWrongChanged 当用户标记「已掌握」删除错题后的回调（用于刷新顶栏角标）
     */
    function init(onWrongChanged) {
        /** DOM 快捷查询函数 */
        var getEl = LearnKit.el;
        /** 错题本弹窗遮罩层 */
        var wrongModal = getEl('wrongModal');
        /** 错题列表容器 */
        var wrongListBox = getEl('wrongList');
        /** 家庭资料柜弹窗遮罩层 */
        var resourceModal = getEl('resModal');
        /** 家庭资料文件列表容器 */
        var resourceListBox = getEl('resList');
        /** 家庭资料分类下拉框 */
        var subjectSelect = getEl('resSubject');

        /**
         * 打开并渲染本机轻量错题本列表
         */
        function openWrongBook() {
            var wrongItems = LearnKit.getWrongs();
            wrongListBox.innerHTML = '';
            if (!wrongItems.length) {
                wrongListBox.innerHTML = '<p class="mc-tip">目前没有待巩固错题，继续保持！</p>';
            } else {
                wrongItems.forEach(function (record, index) {
                    var row = document.createElement('div');
                    row.className = 'lk-list-row';
                    row.innerHTML = '<div><strong>[' + record.subject + ']</strong> ' + record.q +
                        '<br><span style="color:#16a34a;">参考答案：' + record.ans + '</span></div>';
                    row.appendChild(LearnKit.btn('已掌握', 'mc-soft', function () {
                        LearnKit.removeWrong(index);
                        if (onWrongChanged) onWrongChanged();
                        openWrongBook();
                    }));
                    wrongListBox.appendChild(row);
                });
            }
            wrongModal.hidden = false;
        }

        /**
         * 向后端请求家庭资料列表并渲染可点击查看的条目（复用 /api/learning/resources）
         */
        function loadResources() {
            resourceListBox.innerHTML = '<p class="mc-tip">正在读取家庭资料柜…</p>';
            var query = subjectSelect.value ? '?subject=' + encodeURIComponent(subjectSelect.value) : '';
            fetch(appUrl('/api/learning/resources' + query), { credentials: 'include' })
                .then(function (response) {
                    if (!response.ok) {
                        throw new Error(response.status === 401 ? '请先登录家庭账号或在管理后台上传资料' : '资料列表暂不可用');
                    }
                    return response.json();
                })
                .then(function (files) {
                    resourceListBox.innerHTML = '';
                    if (!files || !files.length) {
                        resourceListBox.innerHTML = '<p class="mc-tip">该分类下还没有上传资料，可在右上角「资料管理」上传绘本/PDF/音频。</p>';
                        return;
                    }
                    files.forEach(function (fileItem) {
                        var row = document.createElement('div');
                        row.className = 'lk-list-row';
                        var fileName = (fileItem.path || fileItem.name || '').split('/').pop();
                        row.innerHTML = '<span>📄 ' + fileName + '</span>';

                        var openLink = document.createElement('a');
                        openLink.className = 'mc-soft';
                        openLink.textContent = '打开';
                        openLink.target = '_blank';
                        openLink.href = appUrl('/api/learning/resources/file?path=' + encodeURIComponent(fileItem.path));
                        row.appendChild(openLink);
                        resourceListBox.appendChild(row);
                    });
                })
                .catch(function (err) {
                    resourceListBox.innerHTML = '<p class="mc-tip">' + (err.message || '读取失败') + '</p>';
                });
        }

        getEl('btnWrong').onclick = openWrongBook;
        getEl('closeWrong').onclick = function () { wrongModal.hidden = true; };
        getEl('btnRes').onclick = function () { resourceModal.hidden = false; loadResources(); };
        getEl('closeRes').onclick = function () { resourceModal.hidden = true; };
        subjectSelect.onchange = loadResources;
    }

    return { init: init };
})();
