/**
 * 家庭云相册轻量弹窗组件（取代浏览器原生 prompt / confirm）
 * 职责：提供美观统一的「重命名输入框弹窗」与「删除确认弹窗」，支持回车确认、Esc 关闭和点击遮罩取消
 */
window.PhotoModal = (function () {
    'use strict';

    /** 当前等待用户操作的 Promise 回调 */
    var activeResolver = null;
    /** 当前弹窗模式（'confirm' 确认 / 'prompt' 输入） */
    var currentMode = 'confirm';

    /**
     * 关闭弹窗并返回用户选择结果
     * @param {any} result 确认结果（输入模式返回文本或 null，确认模式返回 true/false）
     */
    function finish(result) {
        var modal = PhotoApi.el('photoModal');
        modal.hidden = true;
        var resolver = activeResolver;
        activeResolver = null;
        if (resolver) resolver(result);
    }

    /**
     * 绑定弹窗确定、取消、遮罩点击与键盘 Enter/Escape 快捷键（仅首次调用初始化）
     */
    function bindOnce() {
        var modal = PhotoApi.el('photoModal');
        if (modal.dataset.bound) return;
        modal.dataset.bound = '1';

        PhotoApi.el('modalCancel').onclick = function () {
            finish(currentMode === 'prompt' ? null : false);
        };
        PhotoApi.el('modalConfirm').onclick = function () {
            if (currentMode === 'prompt') {
                finish(PhotoApi.el('modalInput').value.trim());
            } else {
                finish(true);
            }
        };
        modal.onclick = function (event) {
            if (event.target === modal) finish(currentMode === 'prompt' ? null : false);
        };
        PhotoApi.el('modalInput').onkeydown = function (event) {
            if (event.key === 'Enter') {
                event.preventDefault();
                PhotoApi.el('modalConfirm').click();
            }
        };
        window.addEventListener('keydown', function (event) {
            if (event.key === 'Escape' && !modal.hidden) {
                event.stopImmediatePropagation();
                finish(currentMode === 'prompt' ? null : false);
            }
        }, true);
    }

    /**
     * 弹出重命名输入框弹窗
     * @param {string} title 弹窗标题
     * @param {string} defaultText 默认填入的原名称
     * @returns {Promise<string|null>} 用户确认后的新名称，取消返回 null
     */
    function promptName(title, defaultText) {
        bindOnce();
        currentMode = 'prompt';
        PhotoApi.el('modalTitle').textContent = title;
        PhotoApi.el('modalDesc').hidden = true;

        var inputNode = PhotoApi.el('modalInput');
        inputNode.hidden = false;
        inputNode.value = defaultText || '';

        var confirmBtn = PhotoApi.el('modalConfirm');
        confirmBtn.className = 'ph-btn ph-btn-primary';
        confirmBtn.textContent = '保存';

        PhotoApi.el('photoModal').hidden = false;
        setTimeout(function () { inputNode.focus(); inputNode.select(); }, 20);
        return new Promise(function (resolve) { activeResolver = resolve; });
    }

    /**
     * 弹出危险操作确认弹窗（如删除照片）
     * @param {string} title 弹窗标题
     * @param {string} description 风险说明文案
     * @param {string} [confirmText='确定删除'] 确认按钮文案
     * @returns {Promise<boolean>} 用户点击确定返回 true，否则返回 false
     */
    function confirmAction(title, description, confirmText) {
        bindOnce();
        currentMode = 'confirm';
        PhotoApi.el('modalTitle').textContent = title;

        var descNode = PhotoApi.el('modalDesc');
        descNode.textContent = description;
        descNode.hidden = false;
        PhotoApi.el('modalInput').hidden = true;

        var confirmBtn = PhotoApi.el('modalConfirm');
        confirmBtn.className = 'ph-btn ph-btn-danger';
        confirmBtn.textContent = confirmText || '确定删除';

        PhotoApi.el('photoModal').hidden = false;
        return new Promise(function (resolve) { activeResolver = resolve; });
    }

    return { promptName: promptName, confirmAction: confirmAction };
})();
