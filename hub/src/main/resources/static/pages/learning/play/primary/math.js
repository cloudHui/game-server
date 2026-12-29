/**
 * 小学数学馆主控
 * 职责：1–6 年级分级口算、巧算 24 点界面交互，并调度轴对称/鸡兔同笼思维实验
 * 注：24 点核心算法在 math-24.js，轴对称与鸡兔同笼实验拆分在 math-lab.js
 */
(function () {
    'use strict';

    LearnKit.initPage('primary');

    /** DOM 快捷查询函数 */
    var getEl = LearnKit.el;
    /** 口算年级选择下拉框 */
    var gradeSelect = getEl('gradeSel');
    /** 当前发出的 24 点谜题对象 {nums, solution} */
    var currentPuzzle24 = null;

    /**
     * 按所选年级生成一道符合课标难度的口算选择题
     * @returns {Object} 符合 LearnUi.quiz 格式的题目对象
     */
    function makeOralQuestion() {
        var grade = Number(gradeSelect.value) || 2;
        var leftNum, rightNum, operator, answer;

        if (grade === 1) {
            leftNum = 2 + Math.floor(Math.random() * 15);
            rightNum = 1 + Math.floor(Math.random() * 9);
            if (Math.random() < 0.5) {
                operator = '+';
                answer = leftNum + rightNum;
            } else {
                // 保证一年级减法被减数大于等于减数，不出现负数
                if (leftNum < rightNum) { var temp = leftNum; leftNum = rightNum; rightNum = temp; }
                operator = '-';
                answer = leftNum - rightNum;
            }
        } else if (grade === 2) {
            leftNum = 2 + Math.floor(Math.random() * 8);
            rightNum = 2 + Math.floor(Math.random() * 8);
            operator = '×';
            answer = leftNum * rightNum;
        } else if (grade === 3) {
            // 先生成除数与商再反推被除数，保证小学三年级除法整除
            rightNum = 2 + Math.floor(Math.random() * 8);
            answer = 3 + Math.floor(Math.random() * 12);
            leftNum = rightNum * answer;
            operator = '÷';
        } else if (grade === 4) {
            leftNum = 12 + Math.floor(Math.random() * 35);
            rightNum = 3 + Math.floor(Math.random() * 9);
            operator = '×';
            answer = leftNum * rightNum;
        } else {
            leftNum = Number(((1 + Math.floor(Math.random() * 45)) / 10).toFixed(1));
            rightNum = Number(((1 + Math.floor(Math.random() * 35)) / 10).toFixed(1));
            operator = '+';
            answer = Number((leftNum + rightNum).toFixed(1));
        }

        return {
            prompt: leftNum + ' ' + operator + ' ' + rightNum + ' = ?',
            sub: grade + ' 年级口算练习',
            answer: answer,
            options: LearnKit.numOpts(answer, 0, undefined, grade >= 5 ? 0.5 : 1)
        };
    }

    /**
     * 按当前下拉框选中的年级重启口算闯关
     */
    function startOralQuiz() {
        LearnKit.quiz(getEl('oralArea'), {
            stage: 'primary',
            subject: gradeSelect.value + '年级口算',
            cols: 2,
            autoSpeak: false,
            makeQ: makeOralQuestion
        });
    }

    /**
     * 发一组新的 24 点四张牌并渲染快捷数字按键
     */
    function dealNew24() {
        currentPuzzle24 = Math24.nextPuzzle();
        var cardRow = getEl('cards24');
        cardRow.innerHTML = '';
        currentPuzzle24.nums.forEach(function (num) {
            var cardBtn = LearnKit.btn(String(num), 'qz-opt', function () {
                var inputBox = getEl('expr24');
                inputBox.value += String(num);
                inputBox.focus();
            });
            cardBtn.style.cssText = 'width:68px;min-height:84px;font-size:28px;';
            cardRow.appendChild(cardBtn);
        });
        getEl('expr24').value = '';
        LearnKit.tip(getEl('msg24'), '用 + - × ÷ 和括号把这 4 个数凑成 24！');
    }

    gradeSelect.onchange = startOralQuiz;
    getEl('btnCheck24').onclick = function () {
        var checkRes = Math24.checkExpr(getEl('expr24').value, currentPuzzle24.nums);
        LearnKit.tip(getEl('msg24'), checkRes.msg, checkRes.ok ? 'ok' : 'warn');
        if (checkRes.ok) {
            LearnKit.addDone('primary', '巧算24点');
            LearnKit.cheer(5, '24点高手！');
        }
    };
    getEl('btnHint24').onclick = function () {
        LearnKit.tip(getEl('msg24'), '💡 参考解法：' + currentPuzzle24.solution + ' = 24');
    };
    getEl('btnNew24').onclick = dealNew24;

    LearnKit.bindTabs('.mc-tabs .mc-tab');
    startOralQuiz();
    dealNew24();
    PrimaryMathLab.init();

    // 挂载小学 1–6 年级应用题与思维专题题库（带分步解析）
    LearnKit.loadData('primary/math-word.json').then(function (items) {
        BankRunner.mountChoiceBank(getEl('mathWordArea'), {
            stage: 'primary',
            subject: '小学应用思维',
            items: items || [],
            cols: 2,
            allLabel: '全部应用与思维题 (' + (items ? items.length : 0) + '题)'
        });
    });
})();
