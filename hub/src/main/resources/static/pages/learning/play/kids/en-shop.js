/**
 * 小熊双语小店模块 + 英语趣味游乐场总入口
 * 职责：
 * 1. 小动物顾客用英文礼貌点单（1–3 个物品），宝宝点击货架配齐商品即可完成订单并计星；
 * 2. 统一初始化听音戳泡泡（EnBubbles）、双语公主换装（EnDress）与页签切换。
 */
(function () {
    'use strict';

    LearnKit.initPage('kids');

    /** DOM 快捷查询函数 */
    var getEl = LearnKit.el;
    /** 英文数字词表（1–3） */
    var NUM_WORDS = ['', 'one', 'two', 'three'];

    /** 小店顾客与商品数据包 */
    var shopData = { customers: [], items: [] };
    /** 当前小动物顾客订单 {customer, item, need, got} */
    var order = null;
    /** 累计完成小店订单数 */
    var shopDone = 0;

    /**
     * 用英文朗读当前小动物顾客的点单需求
     */
    function speakOrder() {
        if (!order) return;
        var noun = order.need > 1 ? order.item.plural : order.item.en;
        LearnKit.say('Hello! I want ' + NUM_WORDS[order.need] + ' ' + noun + ', please!', 'en-US');
    }

    /**
     * 刷新顾客点单气泡提示与篮子里已拿取的商品数量
     */
    function renderOrder() {
        if (!order) return;
        var noun = order.need > 1 ? order.item.plural : order.item.en;
        var icons = new Array(order.got + 1).join(order.item.icon + ' ');
        getEl('shopOrder').innerHTML =
            '<div class="qz-big">' + LearnKit.esc(order.customer.icon) + ' “I want ' + NUM_WORDS[order.need] + ' ' + LearnKit.esc(noun) + ', please!”</div>' +
            '<div class="qz-sub">' + LearnKit.esc(order.customer.cn) + '想要 ' + order.need + ' 个 ' + LearnKit.esc(order.item.cn) +
            ' · 篮子里：' + (icons || '空的') + '（' + order.got + ' / ' + order.need + '）</div>';
    }

    /**
     * 随机迎来下一位小动物顾客并生成新的英文点单任务
     */
    function nextOrder() {
        if (!shopData.customers.length || !shopData.items.length) return;
        order = {
            customer: MiniKit.pick(shopData.customers),
            item: MiniKit.pick(shopData.items),
            need: 1 + Math.floor(Math.random() * 3),
            got: 0
        };
        renderOrder();
        speakOrder();
    }

    /**
     * 处理宝宝从货架拿取商品递给小顾客的交互逻辑
     * @param {Object} picked 被点击的商品对象
     */
    function pickItem(picked) {
        if (!order) return;
        if (picked.id !== order.item.id) {
            if (window.MiniSound) MiniSound.beep(260, 0.08, 'sine', 0.08);
            LearnKit.tip(getEl('shopMsg'), '这是 ' + picked.en + '（' + picked.cn + '），顾客想要 ' + order.item.en + ' 哦！', 'warn');
            LearnKit.say(picked.en, 'en-US');
            return;
        }
        order.got++;
        if (window.MiniSound) MiniSound.beep(580 + order.got * 90, 0.07);
        renderOrder();
        if (order.got >= order.need) {
            shopDone++;
            getEl('shopScore').textContent = '⭐ 已完成 ' + shopDone + ' 单';
            LearnKit.tip(getEl('shopMsg'), '🎉 Thank you! 小店长真棒，订单完成！', 'ok');
            LearnKit.say('Thank you! Here you are!', 'en-US');
            LearnKit.addDone('kids', '双语小熊小店');
            LearnKit.cheer(shopDone, '金牌小店长！');
            setTimeout(nextOrder, 1400);
        } else {
            LearnKit.tip(getEl('shopMsg'), '拿对 1 个啦，还差 ' + (order.need - order.got) + ' 个！', 'ok');
            LearnKit.say(NUM_WORDS[order.got], 'en-US');
        }
    }

    /**
     * 渲染下方小熊小店货架的全部商品卡片
     */
    function renderShelf() {
        var shelf = getEl('shopShelf');
        shelf.innerHTML = '';
        shopData.items.forEach(function (item) {
            var btn = document.createElement('button');
            btn.type = 'button';
            btn.className = 'kf-choice-item';
            btn.innerHTML = '<div class="kf-choice-ico">' + LearnKit.esc(item.icon) + '</div>' +
                '<strong>' + LearnKit.esc(item.en) + '</strong><br>' +
                '<span class="mc-tip">' + LearnKit.esc(item.cn) + '</span>';
            btn.onclick = function () { pickItem(item); };
            shelf.appendChild(btn);
        });
    }

    getEl('btnShopSpeak').onclick = speakOrder;
    getEl('btnShopNext').onclick = nextOrder;
    LearnKit.bindTabs('.mc-tabs .mc-tab', function (tabKey) {
        if (tabKey === 'shop' && order) speakOrder();
    });

    EnBubbles.init();
    LearnKit.loadData('kids/en-play.json').then(function (data) {
        EnDress.init(data && data.outfits);
        shopData.customers = (data && data.customers) || [];
        shopData.items = (data && data.shopItems) || [];
        renderShelf();
        nextOrder();
    });
})();
