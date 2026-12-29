/**
 * 启蒙萌宠记忆翻牌小游戏模块（6 对共 12 张大图标卡片）
 * 挂载在 window.KidsMemory，供 sticker-play.js 调用初始化
 */
window.KidsMemory = (function () {
    'use strict';

    /** 可选萌宠与水果图案池（每局随机抽 6 对） */
    var ICON_POOL = ['🐱','🐶','🐰','🐼','🦊','🦋','🍓','🌸','🦄','🐥'];

    /** 不匹配时自动盖回前的展示时长（毫秒） */
    var MISMATCH_DELAY_MS = 720;

    /** 当前牌面数组 [{icon, faceUp, matched}] */
    var cardDeck = [];
    /** 当前已翻开等待配对的卡片下标数组（最多 2 个） */
    var openIndexes = [];
    /** 已成功配对的卡片总张数 */
    var matchedCount = 0;
    /** 动画锁定标记（等待错误牌盖回期间禁止点击） */
    var isLocked = false;

    /**
     * 重新洗牌开新一局 6 对记忆翻牌
     */
    function startRound() {
        var chosenSix = MiniKit.pick(ICON_POOL, 6);
        cardDeck = MiniKit.shuffle(chosenSix.concat(chosenSix)).map(function (icon) {
            return { icon: icon, faceUp: false, matched: false };
        });
        openIndexes = [];
        matchedCount = 0;
        isLocked = false;
        LearnKit.tip(LearnKit.el('memMsg'), '翻开两张相同的可爱图案就能配对成功！');
        renderGrid();
    }

    /**
     * 根据当前牌面状态重绘 12 张翻牌按钮网格
     */
    function renderGrid() {
        var gridBox = LearnKit.el('memGrid');
        gridBox.innerHTML = '';
        cardDeck.forEach(function (card, index) {
            var isVisible = card.faceUp || card.matched;
            var cardBtn = LearnKit.btn(
                isVisible ? card.icon : '🎀',
                'qz-opt' + (card.matched ? ' good' : ''),
                function () { flipCard(index); }
            );
            cardBtn.style.minHeight = '76px';
            cardBtn.style.fontSize = isVisible ? '36px' : '24px';
            gridBox.appendChild(cardBtn);
        });
    }

    /**
     * 翻开指定下标的卡片并在翻开 2 张时判定是否配对成功
     * @param {number} cardIndex 被点击卡片在牌堆中的下标
     */
    function flipCard(cardIndex) {
        var targetCard = cardDeck[cardIndex];
        if (isLocked || targetCard.faceUp || targetCard.matched) return;

        targetCard.faceUp = true;
        openIndexes.push(cardIndex);
        if (window.MiniSound) MiniSound.beep(520, 0.06);
        renderGrid();
        if (openIndexes.length < 2) return;

        var firstCard = cardDeck[openIndexes[0]];
        var secondCard = cardDeck[openIndexes[1]];
        if (firstCard.icon === secondCard.icon) {
            firstCard.matched = secondCard.matched = true;
            matchedCount += 2;
            openIndexes = [];
            if (window.MiniSound) MiniSound.pop();
            renderGrid();
            if (matchedCount === cardDeck.length) {
                LearnKit.tip(LearnKit.el('memMsg'), '🎉 全部配对成功！宝宝记忆力真棒！', 'ok');
                LearnKit.addDone('kids', '记忆翻牌');
                LearnKit.cheer(5, '记忆小天才！');
                LearnKit.say('太棒了，全部配对成功啦！');
            }
        } else {
            // 图案不同：短暂展示让宝宝记住位置后再自动盖回
            isLocked = true;
            setTimeout(function () {
                firstCard.faceUp = secondCard.faceUp = false;
                openIndexes = [];
                isLocked = false;
                renderGrid();
            }, MISMATCH_DELAY_MS);
        }
    }

    /**
     * 初始化翻牌模块并绑定「重新洗牌」按钮
     */
    function init() {
        LearnKit.el('memNew').onclick = startRound;
        startRound();
    }

    return { init: init };
})();
