/**
 * 初中历史时间轴排序与生物地理自测模块（44 条中外历史重大事件 + 30 道生地选择题）
 * 挂载在 window.JuniorHistoryLab，供 stem-hub.js 加载 junior/hist-geo.json 后初始化
 */
window.JuniorHistoryLab = (function () {
    'use strict';

    /** 全部 44 条中外历史事件列表 [{year, text, scope}] */
    var allEvents = [];
    /** 当前一轮随机抽出的 4 条待排序事件 */
    var roundEvents = [];
    /** 玩家按先后顺序已点选的事件数组 */
    var pickedOrder = [];

    /**
     * 将整数年份格式化为「公元前 / 公元」中文描述
     * @param {number} year 年份整数（负数表示公元前）
     * @returns {string} 格式化后的中文年份字符串
     */
    function formatYear(year) {
        return year < 0 ? ('公元前 ' + (-year) + ' 年') : ('公元 ' + year + ' 年');
    }

    /**
     * 按所选历史范围（全部 / 中国史 / 世界史）随机开启一轮 4 事件时间轴排序
     */
    function startHistoryRound() {
        var scope = LearnKit.el('histScope').value;
        var sourceList = scope === 'all'
            ? allEvents
            : allEvents.filter(function (ev) { return ev.scope === scope; });
        roundEvents = MiniKit.shuffle(MiniKit.pick(sourceList, 4));
        pickedOrder = [];
        LearnKit.tip(LearnKit.el('histMsg'), '请按历史发生的先后顺序（从最早到最晚）依次点击下面 4 件事！');
        renderHistoryRound();
    }

    /**
     * 绘制上方已排好的事件序列标签与下方待点击的 4 个事件按钮
     */
    function renderHistoryRound() {
        var pickedBox = LearnKit.el('histPicked');
        pickedBox.innerHTML = pickedOrder.length
            ? pickedOrder.map(function (ev, index) { return '<span class="lk-tag">' + (index + 1) + '. ' + ev.text + '</span>'; }).join(' ')
            : '<span class="mc-tip">已选顺序将显示在这里</span>';

        var poolBox = LearnKit.el('histPool');
        poolBox.innerHTML = '';
        roundEvents.forEach(function (ev) {
            var evBtn = LearnKit.btn(ev.text, 'qz-opt', function () {
                pickedOrder.push(ev);
                renderHistoryRound();
                if (pickedOrder.length === roundEvents.length) checkHistoryOrder();
            });
            evBtn.style.cssText = 'min-height:62px;font-size:15px;';
            evBtn.disabled = pickedOrder.indexOf(ev) >= 0;
            poolBox.appendChild(evBtn);
        });
    }

    /**
     * 校验已选 4 条历史事件的年份是否单调递增，并展示完整正确时间轴
     */
    function checkHistoryOrder() {
        var isCorrect = pickedOrder.every(function (ev, idx) {
            return idx === 0 || ev.year >= pickedOrder[idx - 1].year;
        });
        var timelineText = roundEvents.slice().sort(function (a, b) { return a.year - b.year; })
            .map(function (ev) { return formatYear(ev.year) + ' ' + ev.text; }).join(' → ');

        LearnKit.tip(LearnKit.el('histMsg'), (isCorrect ? '🎉 顺序完全正确！' : '正确时间轴：') + timelineText, isCorrect ? 'ok' : 'warn');
        if (isCorrect) {
            LearnKit.addDone('junior', '历史时间轴');
            LearnKit.cheer(5, '历史时间线达人！');
        } else {
            LearnKit.addWrong('junior', '历史时间轴', '先后顺序排序', timelineText);
        }
    }

    /**
     * 初始化中外历史时间轴排序与 30 道初中生物/地理选择题
     * @param {{historyEvents: Array<Object>, bioGeoQuiz: Array<Object>}} data 史地生数据包
     */
    function init(data) {
        allEvents = (data && data.historyEvents) || [];
        LearnKit.el('histNew').onclick = startHistoryRound;
        LearnKit.el('histScope').onchange = startHistoryRound;
        startHistoryRound();

        LearnKit.quiz(LearnKit.el('bioGeoQuiz'), {
            stage: 'junior',
            subject: '生物与地理',
            cols: 2,
            autoSpeak: false,
            makeQ: function () {
                var item = MiniKit.pick((data && data.bioGeoQuiz) || []);
                return {
                    prompt: item.q,
                    answer: item.ans,
                    explain: item.exp,
                    options: MiniKit.shuffle(item.opts).map(function (choice) {
                        return { val: choice, label: choice };
                    })
                };
            }
        });
    }

    return { init: init };
})();
