/**
 * 宝宝星星贴纸墙主控（接入 LearnStore + LearnSync 跨端云同步）
 * 职责：
 * 1. 按需加载 data/kids/stickers.json（24 枚萌宠/公主/独角兽贴纸）；
 * 2. 每完成 3 次学习兑换 1 次盲盒抽贴纸机会（首次进入赠送 1 次欢迎抽奖）；
 * 3. 贴纸收藏与 3 大场景墙面布局实时自动云同步到家庭全部设备。
 */
(function () {
    'use strict';

    LearnKit.initPage('kids');

    /** DOM 快捷查询函数 */
    var getEl = LearnKit.el;
    /** 24 枚可收集贴纸目录（从 kids/stickers.json 加载） */
    var stickerCatalog = [];
    /** 当前选中待贴上墙的贴纸 ID */
    var activeStickerId = '';

    /**
     * 按 ID 查找贴纸配置对象
     * @param {string} id 贴纸 ID
     * @returns {Object|null} 贴纸条目
     */
    function findSticker(id) {
        return stickerCatalog.find(function (s) { return s.id === id; }) || null;
    }

    /**
     * 计算当前宝宝还剩多少次未使用的抽贴纸机会（每 3 次练习 + 首次免费 1 次）
     * @param {Object} wall 贴纸墙状态
     * @returns {{stars: number, leftDraws: number}} 星星总数与剩余抽奖次数
     */
    function calcDraws(wall) {
        var stars = LearnStore.getDoneCount();
        var totalAllowed = Math.min(stickerCatalog.length, 1 + Math.floor(stars / 3));
        return { stars: stars, leftDraws: Math.max(0, totalAllowed - wall.owned.length) };
    }

    /**
     * 渲染上方梦幻场景墙面上已粘贴的全部贴纸节点
     * @param {Object} wall 贴纸墙状态对象
     */
    function renderWallStage(wall) {
        var stage = getEl('wallStage');
        stage.className = 'kf-wall-stage scene-' + wall.scene;
        stage.innerHTML = '';
        wall.placed.forEach(function (pos, idx) {
            var meta = findSticker(pos.id);
            if (!meta) return;
            var node = document.createElement('span');
            node.className = 'kf-placed-sticker';
            node.style.left = pos.x + '%';
            node.style.top = pos.y + '%';
            node.title = meta.cn + '（点击揭下）';
            node.textContent = meta.icon;
            node.onclick = function (ev) {
                ev.stopPropagation();
                var cur = LearnStore.getStickers();
                cur.placed.splice(idx, 1);
                LearnStore.saveStickers(cur);
                renderAll();
            };
            stage.appendChild(node);
        });
    }

    /**
     * 渲染下方 24 枚贴纸收藏册（已解锁可点选，未解锁半透明置灰）
     * @param {Object} wall 贴纸墙状态对象
     */
    function renderShelf(wall) {
        var shelf = getEl('stickerShelf');
        shelf.innerHTML = '';
        stickerCatalog.forEach(function (item) {
            var unlocked = wall.owned.indexOf(item.id) >= 0;
            var btn = document.createElement('button');
            btn.type = 'button';
            btn.className = 'kf-choice-item' + (activeStickerId === item.id ? ' active' : '');
            btn.disabled = !unlocked;
            btn.innerHTML = '<div class="kf-choice-ico' + (unlocked ? '' : ' is-locked') + '">' +
                LearnKit.esc(item.icon) + '</div><strong>' + LearnKit.esc(unlocked ? item.cn : '未解锁') +
                '</strong><br><span class="mc-tip">' + LearnKit.esc(unlocked ? item.en : '学习得星') + '</span>';
            btn.onclick = function () {
                activeStickerId = item.id;
                LearnKit.say(item.en + '，' + item.cn, 'zh-CN');
                LearnKit.tip(getEl('wallMsg'), '已选中「' + item.cn + '」，点上面贴纸墙任意位置就能贴上去啦！', 'ok');
                renderAll();
            };
            shelf.appendChild(btn);
        });
    }

    /**
     * 刷新顶栏统计、墙面场景贴纸以及下方贴纸收藏册
     */
    function renderAll() {
        if (!stickerCatalog.length) return;
        var wall = LearnStore.getStickers();
        var stat = calcDraws(wall);
        getEl('starBanner').textContent = '⭐ 累计学习 ' + stat.stars + ' 次 · 剩余抽奖 ' + stat.leftDraws + ' 次';
        getEl('btnDrawSticker').disabled = stat.leftDraws <= 0 || wall.owned.length >= stickerCatalog.length;
        getEl('wallSceneSel').value = wall.scene;
        getEl('ownedHeading').textContent = '🎀 我的贴纸收藏册 (' + wall.owned.length + ' / ' + stickerCatalog.length + ')';

        if (!activeStickerId && wall.owned.length) activeStickerId = wall.owned[0];
        renderWallStage(wall);
        renderShelf(wall);
    }

    /**
     * 消耗 1 次抽奖机会随机解锁一枚尚未拥有的新贴纸并触发庆祝弹窗
     */
    function drawNewSticker() {
        var wall = LearnStore.getStickers();
        var stat = calcDraws(wall);
        if (stat.leftDraws <= 0) return;
        var locked = stickerCatalog.filter(function (s) { return wall.owned.indexOf(s.id) < 0; });
        if (!locked.length) return;
        var prize = MiniKit.pick(locked);
        wall.owned.push(prize.id);
        activeStickerId = prize.id;
        LearnStore.saveStickers(wall);
        LearnKit.tip(getEl('wallMsg'), '🎉 哇！抽到新贴纸「' + prize.icon + ' ' + prize.cn + ' (' + prize.en + ')」！', 'ok');
        LearnKit.say(prize.en + '，抽到' + prize.cn + '贴纸啦！', 'zh-CN');
        if (window.MiniCelebrate) {
            MiniCelebrate.play({ tone: 'success', title: '抽到新贴纸 ' + prize.icon, note: prize.cn + ' · ' + prize.en });
        }
        renderAll();
    }

    getEl('btnDrawSticker').onclick = drawNewSticker;
    getEl('wallSceneSel').onchange = function () {
        var wall = LearnStore.getStickers();
        wall.scene = getEl('wallSceneSel').value;
        LearnStore.saveStickers(wall);
        renderAll();
    };
    getEl('btnClearWall').onclick = function () {
        var wall = LearnStore.getStickers();
        wall.placed = [];
        LearnStore.saveStickers(wall);
        renderAll();
    };
    getEl('wallStage').onclick = function (ev) {
        if (!activeStickerId) return LearnKit.tip(getEl('wallMsg'), '先点「抽一枚新贴纸」或选下方已有贴纸哦！', 'warn');
        var rect = getEl('wallStage').getBoundingClientRect();
        var x = Math.round(((ev.clientX - rect.left) / rect.width) * 100);
        var y = Math.round(((ev.clientY - rect.top) / rect.height) * 100);
        var wall = LearnStore.getStickers();
        if (wall.placed.length >= 40) wall.placed.shift();
        wall.placed.push({ id: activeStickerId, x: Math.max(4, Math.min(96, x)), y: Math.max(6, Math.min(94, y)) });
        LearnStore.saveStickers(wall);
        if (window.MiniSound) MiniSound.pop();
        renderAll();
    };

    if (window.LearnSync) {
        LearnSync.onChange(function (st) {
            var hint = getEl('wallSyncHint');
            if (hint) hint.textContent = st.label;
            renderAll();
        });
    }

    LearnKit.loadData('kids/stickers.json').then(function (list) {
        stickerCatalog = list || [];
        renderAll();
    });
})();
