/**
 * 成长学习乐园通用互动组件（问答引擎 + 翻面闪卡引擎，全三学段直接复用）
 * 挂载在 window.LearnUi 与 window.LearnKit 上
 */
(function (win) {
    'use strict';

    /** 答对后自动切换下一题的延迟时间（毫秒），给孩子留出看解析的缓冲 */
    var NEXT_QUESTION_DELAY_MS = 950;

    /**
     * 创建并启动通用选择题 / 听音选图交互引擎
     * @param {HTMLElement} container 问答区挂载容器
     * @param {Object} config 配置项
     * @param {string} config.stage 所属学段（kids / primary / junior）
     * @param {string} config.subject 学科或练习名称（用于记录足迹和错题）
     * @param {number} [config.cols=2] 选项网格列数（2 / 3 / 4）
     * @param {boolean} [config.autoSpeak=true] 出题时是否自动朗读题干
     * @param {string} [config.sayOk] 答对时的语音表扬语
     * @param {string} [config.hint] 默认底部操作提示语
     * @param {string} [config.wrongTip] 答错时的温和提示语
     * @param {boolean} [config.recordWrong=true] 答错时是否写入错题本
     * @param {Function} config.makeQ 出题函数，返回 {prompt, sub?, html?, speak?, lang?, answer, answerText?, explain?, options}
     * @returns {{next: Function}} 返回外部控制器（支持手动切换下一题）
     */
    function quiz(container, config) {
        /** 当前会话累计答对的题数 */
        var correctCount = 0;

        /** 是否已锁定点击（答对后短暂锁定，防止重复计分） */
        var isLocked = false;

        /** 当前正在展示的题目对象 */
        var currentQuestion = null;

        /**
         * 生成下一道题并重新绘制整个答题区 DOM
         */
        function nextQuestion() {
            isLocked = false;
            currentQuestion = config.makeQ();
            container.innerHTML = '';

            // 1. 顶部得分统计与朗读/换题按钮栏
            var headerBar = document.createElement('div');
            headerBar.className = 'qz-head';
            headerBar.innerHTML = '<span>⭐ 已答对 <strong>' + correctCount + '</strong> 题</span>';

            var actionRow = document.createElement('div');
            actionRow.className = 'mc-row';
            if (currentQuestion.speak) {
                actionRow.appendChild(LearnKit.btn('🔊 再听一遍', 'lk-speak', function () {
                    LearnKit.say(currentQuestion.speak, currentQuestion.lang);
                }));
            }
            actionRow.appendChild(LearnKit.btn('换一题', 'mc-soft', nextQuestion));
            headerBar.appendChild(actionRow);
            container.appendChild(headerBar);

            // 2. 题干与辅助图文展示盒
            var promptBox = document.createElement('div');
            promptBox.className = 'qz-prompt';
            promptBox.innerHTML = (currentQuestion.html || '') +
                (currentQuestion.prompt ? '<div class="qz-big">' + currentQuestion.prompt + '</div>' : '') +
                (currentQuestion.sub ? '<div class="qz-sub">' + currentQuestion.sub + '</div>' : '');
            container.appendChild(promptBox);

            // 3. 答题状态提示条
            var tipNode = document.createElement('div');
            LearnKit.tip(tipNode, config.hint || '点选你觉得正确的答案');
            container.appendChild(tipNode);

            // 4. 渲染选项按钮网格并绑定判题逻辑
            var optionGrid = document.createElement('div');
            optionGrid.className = 'qz-opts' + (config.cols ? ' cols-' + config.cols : '');
            currentQuestion.options.forEach(function (option) {
                var optionBtn = document.createElement('button');
                optionBtn.type = 'button';
                optionBtn.className = 'qz-opt';
                optionBtn.innerHTML = option.html || option.label;
                optionBtn.onclick = function () {
                    if (isLocked) return;
                    if (option.val === currentQuestion.answer) {
                        isLocked = true;
                        correctCount++;
                        optionBtn.classList.add('good');
                        LearnKit.tip(tipNode, '🎉 答对啦！' + (currentQuestion.explain || ''), 'ok');
                        LearnKit.addDone(config.stage, config.subject);
                        LearnKit.cheer(correctCount, config.subject + '小达人');
                        if (config.sayOk) LearnKit.say(config.sayOk);
                        setTimeout(nextQuestion, NEXT_QUESTION_DELAY_MS);
                    } else {
                        optionBtn.classList.add('bad');
                        LearnKit.tip(tipNode, config.wrongTip || '再仔细想想看哦～', 'warn');
                        if (win.MiniSound) MiniSound.beep(260, 0.12, 'triangle', 0.1);
                        if (config.recordWrong !== false) {
                            LearnKit.addWrong(
                                config.stage,
                                config.subject,
                                currentQuestion.prompt || currentQuestion.speak || config.subject,
                                String(currentQuestion.answerText || currentQuestion.answer)
                            );
                        }
                    }
                };
                optionGrid.appendChild(optionBtn);
            });
            container.appendChild(optionGrid);

            if (config.autoSpeak !== false && currentQuestion.speak) {
                LearnKit.say(currentQuestion.speak, currentQuestion.lang);
            }
        }

        nextQuestion();
        return { next: nextQuestion };
    }

    /**
     * 创建并启动通用翻面闪卡学习引擎（支持翻面看详解、朗读、前后翻页、随机打乱）
     * @param {HTMLElement} container 闪卡挂载容器
     * @param {Array<{main: string, sub?: string, back?: string, speak?: string, lang?: string}>} cardItems 卡片数据列表
     * @param {Object} [options] 可选默认配置（如 {lang: 'en-US'}）
     * @returns {{setItems: Function}} 控制器对象（支持动态切换卡片列表）
     */
    function flash(container, cardItems, options) {
        /** 默认闪卡选项 */
        var defaultOpts = options || {};

        /** 当前正在浏览的卡片列表副本（打乱时不污染原始数据） */
        var cardList = cardItems.slice();

        /** 当前展示卡片的下标 */
        var currentIndex = 0;

        /** 当前卡片是否已翻面显示背面详解 */
        var isFlipped = false;

        /**
         * 重绘当前闪卡及底部翻页/朗读/打乱控制条
         */
        function renderCard() {
            var currentCard = cardList[currentIndex];
            container.innerHTML = '';

            var cardBox = document.createElement('div');
            cardBox.className = 'fl-card';
            cardBox.innerHTML =
                '<div class="lk-tag">' + (currentIndex + 1) + ' / ' + cardList.length + ' · 点击翻面查看释义</div>' +
                '<div class="fl-main">' + currentCard.main + '</div>' +
                (currentCard.sub ? '<div class="fl-sub">' + currentCard.sub + '</div>' : '') +
                (isFlipped ? '<div class="fl-back">' + (currentCard.back || '') + '</div>' : '<div class="qz-sub">点击卡片看详解</div>');
            cardBox.onclick = function () {
                isFlipped = !isFlipped;
                renderCard();
            };
            container.appendChild(cardBox);

            var controlBar = document.createElement('div');
            controlBar.className = 'mc-row mt-sm';
            controlBar.appendChild(LearnKit.btn('◀ 上一张', 'mc-soft', function () {
                currentIndex = (currentIndex - 1 + cardList.length) % cardList.length;
                isFlipped = false;
                renderCard();
            }));
            controlBar.appendChild(LearnKit.btn('🔊 读一遍', 'lk-speak', function () {
                LearnKit.say(currentCard.speak || currentCard.main, currentCard.lang || defaultOpts.lang);
            }));
            controlBar.appendChild(LearnKit.btn('🔀 打乱', 'mc-soft', function () {
                cardList = MiniKit.shuffle(cardList);
                currentIndex = 0;
                isFlipped = false;
                renderCard();
            }));
            controlBar.appendChild(LearnKit.btn('下一张 ▶', 'mc-primary', function () {
                currentIndex = (currentIndex + 1) % cardList.length;
                isFlipped = false;
                renderCard();
            }));
            container.appendChild(controlBar);
        }

        renderCard();
        return {
            /**
             * 动态替换当前闪卡数据并回到第一张
             * @param {Array<Object>} nextList 新的卡片数组
             */
            setItems: function (nextList) {
                cardList = nextList.slice();
                currentIndex = 0;
                isFlipped = false;
                renderCard();
            }
        };
    }

    /** 暴露独立互动组件命名空间，并同步挂载到 LearnKit 方便调用 */
    win.LearnUi = { quiz: quiz, flash: flash };
    if (win.LearnKit) {
        win.LearnKit.quiz = quiz;
        win.LearnKit.flash = flash;
    }
})(window);
