/**
 * 双语公主换装互动子模块（供 en-shop.js 在英语趣味游乐场初始化）
 * 职责：
 * 1. 渲染可爱的矢量小公主造型与陪伴萌宠；
 * 2. 支持点选头饰/公主裙/小鞋子/萌宠即时换装并双语朗读英文名称。
 */
(function (global) {
    'use strict';

    /** DOM 快捷查询函数 */
    var getEl = LearnKit.el;
    /** 换装 4 大分类元数据 */
    var DRESS_CATS = [
        { key: 'hats', label: '👑 头饰' },
        { key: 'dresses', label: '👗 公主裙' },
        { key: 'shoes', label: '👠 小鞋子' },
        { key: 'pets', label: '🦄 小宠物' }
    ];

    /** 换装饰品配置数据 */
    var outfits = null;
    /** 当前公主穿戴方案 */
    var worn = { hats: null, dresses: null, shoes: null, pets: null };
    /** 当前激活的饰品分类键 */
    var activeCat = 'dresses';

    /**
     * 绘制左侧 SVG 矢量小公主造型与当前头饰、裙色、鞋色及萌宠
     */
    function renderPrincess() {
        var dressColor = (worn.dresses && worn.dresses.color) || '#f472b6';
        var shoeColor = (worn.shoes && worn.shoes.color) || '#ec4899';
        var hatIcon = worn.hats ? worn.hats.icon : '👑';
        var petIcon = worn.pets ? worn.pets.icon : '🦄';
        var petName = worn.pets ? worn.pets.en : '';

        getEl('princessStage').innerHTML =
            '<div class="kf-hat-icon">' + LearnKit.esc(hatIcon) + '</div>' +
            '<svg width="170" height="190" viewBox="0 0 170 190" aria-label="小公主造型">' +
                '<circle cx="85" cy="48" r="28" fill="#fde68a" />' +
                '<circle cx="85" cy="50" r="24" fill="#ffedd5" />' +
                '<circle cx="76" cy="48" r="3" fill="#0f172a" /><circle cx="94" cy="48" r="3" fill="#0f172a" />' +
                '<path d="M77 59 Q85 66 93 59" stroke="#ec4899" stroke-width="2.5" fill="none" stroke-linecap="round" />' +
                '<path d="M62 78 L108 78 L134 156 L36 156 Z" fill="' + dressColor + '" stroke="#ffffff" stroke-width="3" />' +
                '<circle cx="64" cy="166" r="10" fill="' + shoeColor + '" /><circle cx="106" cy="166" r="10" fill="' + shoeColor + '" />' +
            '</svg>' +
            '<div class="mc-row"><span class="lk-tag">萌宠伙伴：' + LearnKit.esc(petIcon + ' ' + petName) + '</span></div>';
    }

    /**
     * 渲染右侧分类切换按钮与当前分类可选单品网格
     */
    function renderPanel() {
        if (!outfits) return;
        var catBar = getEl('dressCats');
        catBar.innerHTML = '';
        DRESS_CATS.forEach(function (cat) {
            var cls = cat.key === activeCat ? 'mc-primary' : 'mc-soft';
            catBar.appendChild(LearnKit.btn(cat.label, cls, function () {
                activeCat = cat.key;
                renderPanel();
            }));
        });

        var grid = getEl('dressGrid');
        grid.innerHTML = '';
        (outfits[activeCat] || []).forEach(function (item) {
            var btn = document.createElement('button');
            btn.type = 'button';
            btn.className = 'kf-choice-item' + (worn[activeCat] && worn[activeCat].id === item.id ? ' active' : '');
            btn.innerHTML = '<div class="kf-choice-ico">' + LearnKit.esc(item.icon) + '</div>' +
                '<strong>' + LearnKit.esc(item.en) + '</strong><br>' +
                '<span class="mc-tip">' + LearnKit.esc(item.cn) + '</span>';
            btn.onclick = function () {
                worn[activeCat] = item;
                renderPrincess();
                renderPanel();
                LearnKit.tip(getEl('dressMsg'), '✨ ' + item.en + ' — ' + item.cn + '！', 'ok');
                LearnKit.say(item.en, 'en-US');
                LearnKit.addDone('kids', '双语公主换装');
            };
            grid.appendChild(btn);
        });
    }

    /**
     * 初始化双语公主换装面板并绑定夸夸/随机换装按钮
     * @param {Object} outfitData 换装四分类数据对象
     */
    function init(outfitData) {
        outfits = outfitData || {};
        DRESS_CATS.forEach(function (cat) {
            worn[cat.key] = (outfits[cat.key] && outfits[cat.key][0]) || null;
        });

        getEl('btnDressSay').onclick = function () {
            var text = 'Look! ' + (worn.hats ? worn.hats.en : '') + ', ' +
                (worn.dresses ? worn.dresses.en : '') + ', so pretty!';
            LearnKit.say(text, 'en-US');
        };
        getEl('btnDressRand').onclick = function () {
            DRESS_CATS.forEach(function (cat) {
                if (outfits[cat.key] && outfits[cat.key].length) {
                    worn[cat.key] = MiniKit.pick(outfits[cat.key]);
                }
            });
            renderPrincess();
            renderPanel();
            LearnKit.say('Wow, so pretty!', 'en-US');
        };

        renderPrincess();
        renderPanel();
    }

    global.EnDress = { init: init };
})(window);
