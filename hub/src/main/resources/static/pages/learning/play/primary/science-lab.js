/**
 * 小学科学实验模块（太阳系八大行星探索 + 串并联电路开关实验 + 30 道小学科学常识问答）
 * 挂载在 window.PrimaryScienceLab，供 china-science.js 传入数据后初始化
 */
window.PrimaryScienceLab = (function () {
    'use strict';

    /**
     * 初始化太阳系八大行星点击探索栏（默认高亮展示地球）
     * @param {Array<{order: number, name: string, color: string, size: number, fact: string}>} planets 行星列表
     */
    function initSolarSystem(planets) {
        var buttonRow = LearnKit.el('solarRow');
        var infoBox = LearnKit.el('solarInfo');

        /**
         * 展示选中行星的科普简介并语音播报
         * @param {Object} planet 行星数据对象
         */
        function showPlanet(planet) {
            infoBox.innerHTML =
                '<div class="qz-big">第 ' + planet.order + ' 颗 · ' + planet.name + '</div>' +
                '<div class="qz-sub" style="font-size:16px;color:#334155;">' + planet.fact + '</div>';
            LearnKit.say(planet.name + '，' + planet.fact);
        }

        planets.forEach(function (planet) {
            var planetBtn = LearnKit.btn('', 'mc-soft', function () { showPlanet(planet); });
            planetBtn.style.cssText = 'display:flex;flex-direction:column;align-items:center;gap:6px;padding:10px;';
            planetBtn.innerHTML =
                '<span style="width:' + planet.size + 'px;height:' + planet.size +
                'px;border-radius:50%;background:' + planet.color + ';display:inline-block;"></span>' +
                '<span>' + planet.name + '</span>';
            buttonRow.appendChild(planetBtn);
        });

        if (planets[2]) showPlanet(planets[2]);
    }

    /**
     * 初始化串并联电路开关模拟实验，直观演示串联互相影响、并联互不干扰的规律
     */
    function initCircuitLab() {
        var getEl = LearnKit.el;
        var modeSelect = getEl('cirMode');
        var mainSwitch = getEl('swMain');
        var switch1 = getEl('sw1');
        var switch2 = getEl('sw2');

        /** 根据串/并联模式与三个开关通断状态刷新两盏小灯泡亮灭 */
        function updateCircuit() {
            var isSeries = modeSelect.value === 'series';
            var mainOn = mainSwitch.checked;
            var s1On = switch1.checked;
            var s2On = switch2.checked;

            // 串联要求全部开关闭合；并联只需总开关与各自支路开关闭合
            var bulb1Lit = isSeries ? (mainOn && s1On && s2On) : (mainOn && s1On);
            var bulb2Lit = isSeries ? (mainOn && s1On && s2On) : (mainOn && s2On);
            var principleText = isSeries
                ? '串联电路只有一条路径：任意一个开关断开，两盏灯都会同时熄灭！'
                : '并联电路有两条支路：支路开关各自控制一盏灯，互不影响！';

            var litStyle = 'drop-shadow(0 0 14px #facc15)';
            var offStyle = 'grayscale(1) opacity(.35)';
            getEl('cirStage').innerHTML =
                '<div class="bead-row" style="gap:24px;">' +
                    '<div style="text-align:center;"><div style="font-size:44px;">🔋</div><small>电源</small></div>' +
                    '<div style="text-align:center;"><div style="font-size:48px;filter:' + (bulb1Lit ? litStyle : offStyle) + ';">💡</div><small>1号灯：' + (bulb1Lit ? '亮' : '灭') + '</small></div>' +
                    '<div style="text-align:center;"><div style="font-size:48px;filter:' + (bulb2Lit ? litStyle : offStyle) + ';">💡</div><small>2号灯：' + (bulb2Lit ? '亮' : '灭') + '</small></div>' +
                '</div><p class="lk-msg mt-sm" style="font-size:14px;">' + principleText + '</p>';
        }

        modeSelect.onchange = mainSwitch.onchange = switch1.onchange = switch2.onchange = updateCircuit;
        updateCircuit();
    }

    /**
     * 启动 30 道小学科学常识选择题闯关
     * @param {Array<{q: string, ans: string, opts: Array<string>, exp: string}>} scienceQuestions 科学问答列表
     */
    function initScienceQuiz(scienceQuestions) {
        LearnKit.quiz(LearnKit.el('sciQuiz'), {
            stage: 'primary',
            subject: '小学科学常识',
            cols: 2,
            autoSpeak: false,
            makeQ: function () {
                var question = MiniKit.pick(scienceQuestions);
                return {
                    prompt: question.q,
                    answer: question.ans,
                    explain: question.exp,
                    options: MiniKit.shuffle(question.opts).map(function (choice) {
                        return { val: choice, label: choice };
                    })
                };
            }
        });
    }

    /**
     * 统一初始化太阳系、电路实验和科学常识问答
     * @param {Array<Object>} planets 行星数组
     * @param {Array<Object>} scienceQuestions 科学问答数组
     */
    function init(planets, scienceQuestions) {
        initSolarSystem(planets || []);
        initCircuitLab();
        initScienceQuiz(scienceQuestions || []);
    }

    return { init: init };
})();
