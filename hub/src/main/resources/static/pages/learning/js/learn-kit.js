/**
 * 成长学习乐园核心基础工具
 * 职责：题库 JSON 按需缓存加载、DOM 快捷构造、画布坐标换算、出题选项生成、页面与标签初始化
 * 注：学习记录、错题本与语音播报拆分在同目录 learn-store.js 中并自动合并挂载到 LearnKit
 */
(function (win) {
    'use strict';

    /** 已加载题库分片的内存缓存表 <相对路径名, Promise<Object>>，避免重复发请求 */
    var dataCache = {};

    /**
     * 按需加载 pages/learning/data/ 下的分片 JSON 题库（自带内存缓存，失败自动清缓存以便重试）
     * @param {string} filePath 相对 data/ 目录的路径（如 "kids/hanzi.json"）
     * @returns {Promise<any>} 解析后的 JSON 数据对象或数组
     */
    function loadData(filePath) {
        if (dataCache[filePath]) return dataCache[filePath];
        var fullPath = '/pages/learning/data/' + filePath;
        var requestUrl = typeof win.appUrl === 'function' ? win.appUrl(fullPath) : fullPath;
        dataCache[filePath] = fetch(requestUrl).then(function (response) {
            if (!response.ok) throw new Error('题库加载失败: ' + filePath);
            return response.json();
        }).catch(function (err) {
            // 请求失败时移除缓存项，防止后续重试永久卡在失败态
            delete dataCache[filePath];
            throw err;
        });
        return dataCache[filePath];
    }

    /**
     * 按元素 ID 获取页面 DOM 节点
     * @param {string} elementId DOM 节点的 id 属性
     * @returns {HTMLElement|null} 对应的页面节点
     */
    function el(elementId) {
        return document.getElementById(elementId);
    }

    /**
     * 快速创建带样式与点击事件的按钮节点
     * @param {string} label 按钮显示文字
     * @param {string} [className='mc-soft'] 按钮样式类名
     * @param {Function|null} [onClick] 点击回调函数
     * @returns {HTMLButtonElement} 创建好的按钮元素
     */
    function btn(label, className, onClick) {
        var button = document.createElement('button');
        button.type = 'button';
        button.className = className || 'mc-soft';
        button.textContent = label;
        if (onClick) button.onclick = onClick;
        return button;
    }

    /**
     * 统一刷新反馈提示条文案与配色状态
     * @param {HTMLElement|null} tipNode 提示条容器节点
     * @param {string} message 展示给孩子的提示文字
     * @param {string} [tone] 状态样式：'ok'(绿) / 'warn'(橙) / 空(默认灰)
     */
    function tip(tipNode, message, tone) {
        if (!tipNode) return;
        tipNode.className = 'lk-msg' + (tone ? ' ' + tone : '');
        tipNode.textContent = message;
    }

    /**
     * 将鼠标或手指的屏幕坐标换算为 Canvas 内部逻辑像素坐标（适配缩放后的响应式画布）
     * @param {HTMLCanvasElement} canvas 目标画布元素
     * @param {PointerEvent} event 指针事件对象
     * @returns {{x: number, y: number}} 画布内部坐标
     */
    function canvasPt(canvas, event) {
        var rect = canvas.getBoundingClientRect();
        return {
            x: ((event.clientX - rect.left) / rect.width) * canvas.width,
            y: ((event.clientY - rect.top) / rect.height) * canvas.height
        };
    }

    /**
     * 初始化学习子页面：应用对应学段配色主题、绑定返回首页链接并自动挂载全屏按钮
     * @param {string} stage 学段标识：'kids' | 'primary' | 'junior'
     */
    function initPage(stage) {
        if (stage) document.body.classList.add('learn-page', 'stage-' + stage);
        MiniKit.back('backLink', '/pages/learning/index.html');
    }

    /**
     * 生成包含正确答案在内的 4 个不重复数字干扰选项（已随机打乱）
     * @param {number} answer 正确答案数值
     * @param {number} [minValue] 干扰项允许的最小值（不传则不限下界）
     * @param {number} [maxValue] 干扰项允许的最大值（不传则在答案附近浮动）
     * @param {number} [step=1] 干扰项浮动步长（小数题可传 0.5）
     * @returns {Array<{val: number, label: string}>} 供 LearnUi.quiz 使用的选项数组
     */
    function numOpts(answer, minValue, maxValue, step) {
        var deltaStep = step || 1;
        var candidates = [answer];
        var guard = 0;
        // 最多尝试 80 次以防区间过窄陷入死循环
        while (candidates.length < 4 && guard < 80) {
            guard++;
            var candidate = minValue !== undefined && maxValue !== undefined
                ? minValue + Math.floor(Math.random() * (maxValue - minValue + 1))
                : Number((answer + (Math.floor(Math.random() * 7) - 3 || 1) * deltaStep).toFixed(1));
            if ((minValue === undefined || candidate >= minValue) && candidates.indexOf(candidate) < 0) {
                candidates.push(candidate);
            }
        }
        return MiniKit.shuffle(candidates).map(function (value) {
            return { val: value, label: String(value) };
        });
    }

    /**
     * 从题库列表随机抽取 4 项（第 1 项作为正确答案），再映射为打乱顺序的选项数组
     * @param {Array<any>} itemList 待抽题的数据数组（长度建议 >= 4）
     * @param {Function} mapToOption 将单条数据映射为 {val, label?, html?} 的转换函数
     * @returns {{ans: any, options: Array<Object>}} 包含正确答案对象和打乱后选项的对象
     */
    function pickQuiz(itemList, mapToOption) {
        var pickedFour = MiniKit.pick(itemList, 4);
        return {
            ans: pickedFour[0],
            options: MiniKit.shuffle(pickedFour).map(mapToOption)
        };
    }

    /**
     * 绑定顶部标签栏切换逻辑，自动切换对应 data-panel 面板的显示与隐藏
     * @param {string} [tabSelector='.mc-tabs .mc-tab'] 标签按钮 CSS 选择器
     * @param {Function} [onChange] 切换完成后的回调，参数为当前激活的 data-tab 键值
     */
    function bindTabs(tabSelector, onChange) {
        var tabs = document.querySelectorAll(tabSelector || '.mc-tabs .mc-tab');
        tabs.forEach(function (tabButton) {
            tabButton.onclick = function () {
                var activeKey = tabButton.getAttribute('data-tab');
                tabs.forEach(function (item) {
                    item.classList.toggle('active', item === tabButton);
                });
                document.querySelectorAll('[data-panel]').forEach(function (panel) {
                    panel.hidden = panel.getAttribute('data-panel') !== activeKey;
                });
                if (onChange) onChange(activeKey);
            };
        });
    }

    /**
     * 对展示文本执行基础 HTML 转义，避免数学符号（<、>）或特殊字符破坏卡片结构
     * @param {string} text 原始文本
     * @returns {string} 转义后的安全字符串
     */
    function esc(text) {
        return String(text == null ? '' : text)
            .replace(/&/g, '&amp;')
            .replace(/</g, '&lt;')
            .replace(/>/g, '&gt;');
    }

    /**
     * 统一填充下拉选择框选项，可选保留上次选中值并支持前置默认项
     * @param {HTMLSelectElement|null} selectEl 目标下拉框元素
     * @param {Array<any>} list 数据项数组
     * @param {Function} getVal 提取 option.value 的回调
     * @param {Function} getText 提取 option.textContent 的回调
     * @param {{keepPrev?: boolean, allText?: string}} [opts] 可选配置
     */
    function fillSelect(selectEl, list, getVal, getText, opts) {
        if (!selectEl) return;
        var cfg = opts || {};
        var prev = cfg.keepPrev ? selectEl.value : '';
        selectEl.innerHTML = '';
        if (cfg.allText) {
            var allOpt = document.createElement('option');
            allOpt.value = 'all';
            allOpt.textContent = cfg.allText;
            selectEl.appendChild(allOpt);
        }
        (list || []).forEach(function (item, idx) {
            var opt = document.createElement('option');
            opt.value = String(getVal(item, idx));
            opt.textContent = String(getText(item, idx));
            selectEl.appendChild(opt);
        });
        if (prev && Array.prototype.some.call(selectEl.options, function (o) { return o.value === prev; })) {
            selectEl.value = prev;
        }
    }

    /** 暴露到全局的底层基础工具集合 */
    win.LearnKit = {
        loadData: loadData,
        el: el,
        btn: btn,
        tip: tip,
        esc: esc,
        fillSelect: fillSelect,
        canvasPt: canvasPt,
        initPage: initPage,
        numOpts: numOpts,
        pickQuiz: pickQuiz,
        bindTabs: bindTabs
    };
})(window);
