/**
 * 26 字母自然拼读点读墙与 ABC 字母歌主控
 * 职责：
 * 1. A–Z 大小写互动点读卡片墙 + 每字母 3 个配图高频词跟读；
 * 2. WebAudio 伴奏 ABC 字母歌与逐字母跳动高亮；
 * 3. 加载 kids/phonics.json 并分别初始化描红板（PhonicsTrace）与拼读火车（PhonicsTrain）。
 */
(function () {
    'use strict';

    LearnKit.initPage('kids');

    /** DOM 快捷查询函数 */
    var getEl = LearnKit.el;
    /** 26 字母自然拼读数据包 */
    var letters = [];
    /** ABC 字母歌定时句柄 */
    var songTimer = null;

    /** 《小星星/ABC 字母歌》简谱音高频率表（26 个字母对应节拍） */
    var ABC_NOTES = [
        262, 262, 392, 392, 440, 440, 392,
        349, 349, 330, 330, 294, 294, 294, 294, 262,
        392, 392, 349, 330, 330, 294,
        392, 392, 349, 330, 330, 294
    ];

    /**
     * 展示指定字母的自然拼读详情与 3 个配图高频词卡片
     * @param {number} idx 字母下标 0..25
     * @param {boolean} [autoSay=true] 是否自动英文朗读
     */
    function selectLetter(idx, autoSay) {
        var item = letters[idx];
        if (!item) return;

        document.querySelectorAll('#phGrid .kf-alpha-btn').forEach(function (b, i) {
            b.classList.toggle('active', i === idx);
        });
        getEl('phDetail').innerHTML =
            '<div class="qz-big lk-pinyin-big">' + LearnKit.esc(item.u + ' ' + item.l) + ' &nbsp; ' + LearnKit.esc(item.ph) + '</div>' +
            '<div class="qz-sub lk-pinyin-sub">发音口诀：' + LearnKit.esc(item.tip) + '</div>';
        getEl('phDetail').appendChild(LearnKit.btn('🔊 听字母与例词', 'lk-speak mt-sm', function () {
            LearnKit.say(item.u + ', ' + item.words[0].en, 'en-US');
        }));

        var wordsBox = getEl('phWords');
        wordsBox.innerHTML = '';
        item.words.forEach(function (w) {
            var card = document.createElement('div');
            card.className = 'kf-word-card';
            card.innerHTML = '<span class="kf-ico">' + LearnKit.esc(w.icon) + '</span><strong>' +
                LearnKit.esc(w.en) + '</strong><span>' + LearnKit.esc(w.cn) + '</span>';
            card.onclick = function () {
                LearnKit.say(w.en, 'en-US');
                LearnKit.addDone('kids', '自然拼读');
            };
            wordsBox.appendChild(card);
        });

        if (autoSay !== false) {
            LearnKit.say(item.u + ', ' + item.words[0].en, 'en-US');
            LearnKit.addDone('kids', '自然拼读');
        }
    }

    /**
     * 停止 ABC 字母歌播放并重置高亮状态
     */
    function stopSong() {
        clearTimeout(songTimer);
        songTimer = null;
        document.querySelectorAll('#songGrid .kf-alpha-btn.active').forEach(function (b) {
            b.classList.remove('active');
        });
    }

    /**
     * 播放 WebAudio 伴奏 ABC 字母歌并逐个点亮字母按钮
     */
    function playAbcSong() {
        stopSong();
        var btns = document.querySelectorAll('#songGrid .kf-alpha-btn');
        var i = 0;

        /** 逐节拍推进播放下一个字母 */
        function tick() {
            if (i >= letters.length) {
                getEl('songBanner').textContent = '🎉 ABC 字母歌唱完啦，宝宝真棒！';
                LearnKit.addDone('kids', 'ABC字母歌');
                LearnKit.cheer(5, '小歌唱家！');
                return;
            }
            btns.forEach(function (b, idx) { b.classList.toggle('active', idx === i); });
            var item = letters[i];
            getEl('songBanner').textContent = '🎵 ' + item.u + ' ' + item.l + ' — ' + item.words[0].icon + ' ' + item.words[0].en;
            if (window.MiniSound) MiniSound.beep(ABC_NOTES[i % ABC_NOTES.length], 0.24, 'triangle', 0.14);
            LearnKit.say(item.u, 'en-US');
            var delay = (i === 6 || i === 15 || i === 21 || i === 25) ? 760 : 480;
            i++;
            songTimer = setTimeout(tick, delay);
        }
        tick();
    }

    getEl('btnSongPlay').onclick = playAbcSong;
    getEl('btnSongStop').onclick = stopSong;

    LearnKit.bindTabs('.mc-tabs .mc-tab', function (tabKey) {
        if (tabKey !== 'song') stopSong();
        if (tabKey === 'trace') PhonicsTrace.redraw();
    });

    LearnKit.loadData('kids/phonics.json').then(function (data) {
        letters = (data && data.letters) || [];
        var grid = getEl('phGrid');
        var songGrid = getEl('songGrid');
        grid.innerHTML = '';
        songGrid.innerHTML = '';
        letters.forEach(function (item, idx) {
            grid.appendChild(LearnKit.btn(item.u + item.l, 'kf-alpha-btn', function () { selectLetter(idx, true); }));
            songGrid.appendChild(LearnKit.btn(item.u + item.l, 'kf-alpha-btn', function () { LearnKit.say(item.u, 'en-US'); }));
        });
        selectLetter(0, false);
        PhonicsTrace.init(letters);
        PhonicsTrain.init((data && data.cvc) || []);
    });
})();
