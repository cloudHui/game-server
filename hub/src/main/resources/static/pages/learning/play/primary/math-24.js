/**
 * 巧算 24 点核心求解器与算式校验工具（纯离线算法，保证每题必有解并给出参考算式）
 * 挂载在 window.Math24，供 primary/math.js 调用
 */
window.Math24 = (function () {
    'use strict';

    /** 浮点运算误差容忍阈值，用于安全判断除法结果是否等于 24 或除数是否为 0 */
    var FLOAT_EPSILON = 1e-6;

    /**
     * 求解给定数字数组能否通过四则运算凑出 24
     * @param {Array<number>} numbers 4 张牌的数字数组
     * @returns {string|null} 若有解返回一条参考算式字符串，无解返回 null
     */
    function solve(numbers) {
        var nodes = numbers.map(function (num) {
            return { value: num, expr: String(num) };
        });
        return searchSolution(nodes);
    }

    /**
     * 深度优先搜索：每次任选两数做加减乘除合并，直到只剩 1 个数时检查是否等于 24
     * @param {Array<{value: number, expr: string}>} nodeList 当前剩余待合并的数值表达式节点
     * @returns {string|null} 匹配 24 时的完整算式或 null
     */
    function searchSolution(nodeList) {
        if (nodeList.length === 1) {
            return Math.abs(nodeList[0].value - 24) < FLOAT_EPSILON ? nodeList[0].expr : null;
        }
        for (var i = 0; i < nodeList.length; i++) {
            for (var j = i + 1; j < nodeList.length; j++) {
                var left = nodeList[i];
                var right = nodeList[j];
                var remaining = nodeList.filter(function (_, idx) { return idx !== i && idx !== j; });

                var combinedList = [
                    { value: left.value + right.value, expr: '(' + left.expr + '+' + right.expr + ')' },
                    { value: left.value - right.value, expr: '(' + left.expr + '-' + right.expr + ')' },
                    { value: right.value - left.value, expr: '(' + right.expr + '-' + left.expr + ')' },
                    { value: left.value * right.value, expr: '(' + left.expr + '*' + right.expr + ')' }
                ];
                if (Math.abs(right.value) > FLOAT_EPSILON) {
                    combinedList.push({ value: left.value / right.value, expr: '(' + left.expr + '/' + right.expr + ')' });
                }
                if (Math.abs(left.value) > FLOAT_EPSILON) {
                    combinedList.push({ value: right.value / left.value, expr: '(' + right.expr + '/' + left.expr + ')' });
                }

                for (var k = 0; k < combinedList.length; k++) {
                    var found = searchSolution(remaining.concat([combinedList[k]]));
                    if (found) return found;
                }
            }
        }
        return null;
    }

    /**
     * 随机生成一组 1~10 范围内必有解的 4 张扑克数字及其参考解法
     * @returns {{nums: Array<number>, solution: string}} 24 点谜题对象
     */
    function nextPuzzle() {
        for (var attempt = 0; attempt < 200; attempt++) {
            var cards = [];
            for (var i = 0; i < 4; i++) {
                cards.push(1 + Math.floor(Math.random() * 10));
            }
            var solution = solve(cards);
            if (solution) return { nums: cards, solution: solution };
        }
        // 极端兜底经典名题，确保永远返回有解组合
        return { nums: [3, 3, 8, 8], solution: '8/(3-8/3)' };
    }

    /**
     * 校验玩家输入的算式是否合法、是否恰好用完给定 4 张牌且结果等于 24
     * @param {string} rawInput 用户输入的算式文本（支持中文 × ÷ 符号）
     * @param {Array<number>} targetNums 本题给定的 4 个数字
     * @returns {{ok: boolean, msg: string}} 校验结果与反馈提示
     */
    function checkExpr(rawInput, targetNums) {
        var cleanExpr = String(rawInput || '').replace(/×/g, '*').replace(/÷/g, '/').replace(/\s+/g, '');
        // 仅放行纯数字、括号与四则运算符，杜绝任意脚本注入
        if (!/^[\d+\-*/().]+$/.test(cleanExpr)) {
            return { ok: false, msg: '只能输入数字、括号和 + - * / 运算符哦！' };
        }
        var usedNums = (cleanExpr.match(/\d+/g) || []).map(Number).sort(function (a, b) { return a - b; });
        var needNums = targetNums.slice().sort(function (a, b) { return a - b; });
        if (usedNums.length !== 4 || usedNums.some(function (val, idx) { return val !== needNums[idx]; })) {
            return { ok: false, msg: '必须且只能使用这 4 个数字各一次！' };
        }
        try {
            var result = Function('"use strict";return (' + cleanExpr + ')')();
            if (Math.abs(result - 24) < FLOAT_EPSILON) {
                return { ok: true, msg: '🎉 算对了！结果正好等于 24！' };
            }
            return { ok: false, msg: '当前算式结果是 ' + Number(result.toFixed(2)) + '，再调一调凑成 24！' };
        } catch (err) {
            return { ok: false, msg: '算式括号或符号有误，请检查一下。' };
        }
    }

    return { solve: solve, nextPuzzle: nextPuzzle, checkExpr: checkExpr };
})();
