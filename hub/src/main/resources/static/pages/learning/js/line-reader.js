/**
 * 启蒙绘本与儿歌通用逐句高亮朗读器 + 故事互动问答挂载工具
 * 职责：
 * 1. 为中文绘本/儿歌（story-rhyme.js）与英文分级绘本/童谣（en-story.js）提供统一的逐句高亮、防串扰连读与双语跟读能力；
 * 2. 统一挂载故事末尾的趣味小问答模块，消除双端重复代码。
 */
(function (global) {
    'use strict';

    /**
     * 创建一个绑定到指定句子容器的逐句朗读器实例
     * @param {string} boxId 句子列表容器元素 ID
     * @returns {{clear: Function, stop: Function, speak: Function, playAll: Function}} 朗读控制器
     */
    function create(boxId) {
        /** 主连读定时器句柄 */
        var mainTimer = null;
        /** 双语第二语音延迟播报句柄 */
        var subTimer = null;
        /** 防并发串扰递增版本号 */
        var runId = 0;

        /**
         * 清除容器内全部句子行的高亮样式
         */
        function clear() {
            document.querySelectorAll('#' + boxId + ' .lk-story-line.is-speaking').forEach(function (row) {
                row.classList.remove('is-speaking');
            });
        }

        /**
         * 停止当前连读调度并立即取消浏览器待播语音
         */
        function stop() {
            runId++;
            clearTimeout(mainTimer);
            clearTimeout(subTimer);
            if (global.speechSynthesis) {
                try { global.speechSynthesis.cancel(); } catch (err) {}
            }
            clear();
        }

        /**
         * 朗读单句内容并高亮对应文本行，可选在延迟后紧接着朗读第二语言释义
         * @param {{text: string, lang?: string, afterText?: string, afterLang?: string, afterDelayMs?: number}} spec 朗读配置
         * @param {HTMLElement|null} rowEl 对应句子行节点
         */
        function speak(spec, rowEl) {
            clear();
            if (rowEl) rowEl.classList.add('is-speaking');
            LearnKit.say(spec.text, spec.lang || 'zh-CN');
            if (spec.afterText) {
                var myRun = runId;
                subTimer = setTimeout(function () {
                    if (myRun === runId) LearnKit.say(spec.afterText, spec.afterLang || 'zh-CN');
                }, spec.afterDelayMs || 1500);
            }
        }

        /**
         * 顺序逐句连读整篇句子列表，全部读完后触发完成回调
         * @param {Array<Object>} specs 每句的朗读配置数组（需含 delayMs）
         * @param {Function} [onDone] 全部读完后的回调
         */
        function playAll(specs, onDone) {
            stop();
            if (!specs || !specs.length) return;
            var myRun = runId;
            var rows = document.querySelectorAll('#' + boxId + ' .lk-story-line');
            var idx = 0;

            /** 递归调度下一句高亮与语音播报 */
            function step() {
                if (myRun !== runId) return;
                if (idx >= specs.length) {
                    if (onDone) onDone();
                    return;
                }
                var spec = specs[idx];
                speak(spec, rows[idx]);
                idx++;
                mainTimer = setTimeout(step, spec.delayMs || 2200);
            }
            step();
        }

        return { clear: clear, stop: stop, speak: speak, playAll: playAll };
    }

    /**
     * 统一挂载故事/绘本末尾的趣味互动问答区
     * @param {HTMLElement|null} qaBox 问答容器节点
     * @param {Array<{q: string, ans: string, opts: Array<string>}>} qaList 问答题目列表
     * @param {{subject: string, lang?: string, promptPrefix?: string, stripParen?: boolean}} cfg 问答配置
     */
    function mountQa(qaBox, qaList, cfg) {
        if (!qaBox) return;
        if (!qaList || !qaList.length) {
            qaBox.hidden = true;
            qaBox.innerHTML = '';
            return;
        }
        qaBox.hidden = false;
        var opt = cfg || {};
        var qaIdx = 0;
        LearnKit.quiz(qaBox, {
            stage: 'kids',
            subject: opt.subject || '绘本问答',
            cols: 3,
            autoSpeak: false,
            makeQ: function () {
                var item = qaList[qaIdx++ % qaList.length];
                return {
                    prompt: (opt.promptPrefix || '') + item.q,
                    speak: opt.stripParen ? item.q.replace(/（.*?）/g, '') : item.q,
                    lang: opt.lang || 'zh-CN',
                    answer: item.ans,
                    options: MiniKit.shuffle(item.opts.slice()).map(function (c) {
                        return { val: c, label: c };
                    })
                };
            }
        });
    }

    global.LineReader = { create: create, mountQa: mountQa };
})(window);
