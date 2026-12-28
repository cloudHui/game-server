/** 纸牌公共工具：洗牌、花色、红黑判断与牌面 DOM 构建 */
window.CardKit = (function () {
    'use strict';

    var SUITS = ['♠', '♥', '♣', '♦'];
    var RANKS = ['', 'A', '2', '3', '4', '5', '6', '7', '8', '9', '10', 'J', 'Q', 'K'];

    function isRed(suit) { return suit === 1 || suit === 3; }

    function makeDeck(suitsCount) {
        var deck = [];
        var sc = suitsCount || 4;
        for (var s = 0; s < 4; s++) {
            var realSuit = sc === 1 ? 0 : (sc === 2 ? (s % 2) : s);
            for (var r = 1; r <= 13; r++) {
                deck.push({ suit: realSuit, rank: r, up: false });
            }
        }
        return MiniKit.shuffle(deck);
    }

    function cardEl(c, selected) {
        var div = document.createElement('div');
        div.className = 'card ' + (c.up ? (isRed(c.suit) ? 'red' : 'black') : 'back') + (selected ? ' sel' : '');
        if (c.up) {
            div.innerHTML = '<div>' + RANKS[c.rank] + SUITS[c.suit] + '</div><div class="card-mid">' + SUITS[c.suit] + '</div>';
        }
        return div;
    }

    return { SUITS: SUITS, RANKS: RANKS, isRed: isRed, makeDeck: makeDeck, shuffle: MiniKit.shuffle, cardEl: cardEl };
})();
