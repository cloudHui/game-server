/** UNO 规则模块：标准牌堆构建、洗牌与出牌合法校验 */
window.UnoRule = (function () {
    'use strict';

    var COLORS = ['red', 'yellow', 'green', 'blue'];
    var HEX = { red: '#ef4444', yellow: '#eab308', green: '#22c55e', blue: '#3b82f6' };
    var CN = { red: '红', yellow: '黄', green: '绿', blue: '蓝' };

    function makeDeck() {
        var deck = [];
        COLORS.forEach(function (c) {
            deck.push({ color: c, val: '0' });
            ['1','2','3','4','5','6','7','8','9','⊘','⇄','+2'].forEach(function (v) {
                deck.push({ color: c, val: v });
                deck.push({ color: c, val: v });
            });
        });
        for (var i = 0; i < 4; i++) {
            deck.push({ color: 'wild', val: '变色' });
            deck.push({ color: 'wild', val: '+4' });
        }
        return MiniKit.shuffle(deck);
    }

    function canPlay(card, top, activeColor) {
        if (card.color === 'wild') return true;
        return card.color === activeColor || card.val === top.val;
    }

    return { COLORS: COLORS, HEX: HEX, CN: CN, makeDeck: makeDeck, shuffle: MiniKit.shuffle, canPlay: canPlay };
})();
