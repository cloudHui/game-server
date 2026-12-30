/**
 * 启蒙「儿歌节奏拍拍乐」3 轨鼓面音游模块 + 趣味游乐场总入口
 * 职责：
 * 1. 加载 kids/fun-play.json，分发给 KidsDotDraw 与本节奏引擎；
 * 2. 以 3 条彩色轨道下落儿歌音符，宝宝触屏或按 1/2/3 敲击小鼓即奏出真实 WebAudio 儿歌旋律。
 */
(function () {
    'use strict';

    LearnKit.initPage('kids');

    /** DOM 快捷查询函数 */
    var getEl = LearnKit.el;
    /** 节奏画布与 2D 上下文 */
    var canvas = getEl('drumCanvas');
    var ctx = canvas.getContext('2d');
    /** 三条轨道主题配色 */
    var LANE_COLORS = ['#ec4899', '#f59e0b', '#0ea5e9'];
    /** 判定光圈 Y 坐标与宽松判定窗口（像素，专为 4 岁儿童调宽） */
    var HIT_Y = 248;
    var HIT_WINDOW_PX = 58;
    /** 音符下落速度（像素/秒） */
    var FALL_SPEED = 115;

    /** 全部 6 首儿歌节奏数据 */
    var songs = [];
    /** 当前正在运行的动画帧句柄 */
    var rafId = null;
    /** 本轮开始时间戳与音符实例数组 */
    var startMs = 0;
    var activeNotes = [];
    /** 当前得分与最近一次判定提示 */
    var score = 0;
    var hitBanner = '';
    var hitBannerUntil = 0;

    /**
     * 停止节奏动画循环
     */
    function stopDrum() {
        if (rafId) cancelAnimationFrame(rafId);
        rafId = null;
    }

    /**
     * 绘制 3 条鼓轨、底部光圈以及当前下落中的所有彩色音符
     * @param {number} elapsedSec 歌曲已播放秒数
     */
    function drawStage(elapsedSec) {
        var w = canvas.width;
        var h = canvas.height;
        var laneW = w / 3;
        ctx.clearRect(0, 0, w, h);

        for (var i = 0; i < 3; i++) {
            var cx = laneW * i + laneW / 2;
            ctx.fillStyle = i % 2 === 0 ? '#fdf2f8' : '#fefce8';
            ctx.fillRect(laneW * i, 0, laneW, h);
            ctx.strokeStyle = '#e2e8f0';
            ctx.beginPath(); ctx.moveTo(laneW * i, 0); ctx.lineTo(laneW * i, h); ctx.stroke();

            // 底部击打光圈
            ctx.beginPath();
            ctx.arc(cx, HIT_Y, 28, 0, Math.PI * 2);
            ctx.strokeStyle = LANE_COLORS[i];
            ctx.lineWidth = 4;
            ctx.stroke();
        }

        // 绘制每个未命中的音符球
        activeNotes.forEach(function (n) {
            if (n.hit) return;
            var y = HIT_Y - (n.targetSec - elapsedSec) * FALL_SPEED;
            if (y < -26 || y > h + 30) return;
            var cx = laneW * n.lane + laneW / 2;
            ctx.beginPath();
            ctx.arc(cx, y, 22, 0, Math.PI * 2);
            ctx.fillStyle = LANE_COLORS[n.lane];
            ctx.fill();
            ctx.font = 'bold 18px Arial, sans-serif';
            ctx.textAlign = 'center';
            ctx.textBaseline = 'middle';
            ctx.fillStyle = '#ffffff';
            ctx.fillText('♪', cx, y);
        });

        if (hitBanner && performance.now() < hitBannerUntil) {
            ctx.font = 'bold 28px Arial, sans-serif';
            ctx.textAlign = 'center';
            ctx.fillStyle = '#ec4899';
            ctx.fillText(hitBanner, w / 2, 46);
        }
    }

    /**
     * 启动选定儿歌的节奏打鼓回合
     */
    function startDrum() {
        stopDrum();
        var song = songs[Number(getEl('drumSongSel').value) || 0];
        if (!song) return;
        var beatSec = 60 / (song.bpm || 96);
        score = 0;
        getEl('drumScore').textContent = '⭐ 节拍得分 0';
        activeNotes = song.notes.map(function (row) {
            return { freq: row[0], lane: row[1], targetSec: 1.8 + row[2] * beatSec, hit: false };
        });
        var endSec = activeNotes[activeNotes.length - 1].targetSec + 2.2;
        startMs = performance.now();
        LearnKit.tip(getEl('drumMsg'), '🎵 正在演奏：' + song.name + '，跟着音符敲敲鼓！');

        /** 逐帧驱动音符下落并在歌曲末尾结算奖励 */
        function loop(now) {
            var sec = (now - startMs) / 1000;
            drawStage(sec);
            if (sec >= endSec) {
                rafId = null;
                LearnKit.tip(getEl('drumMsg'), '🎉 演奏完成！宝宝拿到 ' + score + ' 分，真是小小节奏大师！', 'ok');
                LearnKit.addDone('kids', '节奏拍拍乐');
                LearnKit.cheer(5, '小小鼓手太棒啦！');
                return;
            }
            rafId = requestAnimationFrame(loop);
        }
        rafId = requestAnimationFrame(loop);
    }

    /**
     * 响应敲击指定轨道鼓面，判定是否击中落入光圈的音符并奏响对应旋律
     * @param {number} lane 轨道索引 0 | 1 | 2
     */
    function tapLane(lane) {
        var btn = document.querySelector('.kf-drum[data-lane="' + lane + '"]');
        if (btn) {
            btn.classList.add('hit');
            setTimeout(function () { btn.classList.remove('hit'); }, 110);
        }
        var sec = rafId ? (performance.now() - startMs) / 1000 : -1;
        var best = null;
        var bestDist = HIT_WINDOW_PX;
        activeNotes.forEach(function (n) {
            if (n.hit || n.lane !== lane) return;
            var dist = Math.abs((n.targetSec - sec) * FALL_SPEED);
            if (dist < bestDist) { bestDist = dist; best = n; }
        });

        if (best) {
            best.hit = true;
            score += 10;
            getEl('drumScore').textContent = '⭐ 节拍得分 ' + score;
            hitBanner = bestDist < 24 ? '✨ Perfect! +10' : '👍 Good! +10';
            hitBannerUntil = performance.now() + 550;
            if (window.MiniSound) MiniSound.beep(best.freq, 0.22, 'triangle', 0.16);
        } else {
            // 即使空敲也发出轻柔卡通鼓声，保护 4 岁宝宝的演奏乐趣
            if (window.MiniSound) MiniSound.beep([262, 330, 392][lane] || 300, 0.12, 'sine', 0.09);
        }
    }

    document.querySelectorAll('.kf-drum').forEach(function (btn) {
        btn.onpointerdown = function () { tapLane(Number(btn.getAttribute('data-lane'))); };
    });
    document.addEventListener('keydown', function (ev) {
        if (document.querySelector('[data-panel="drum"]').hidden) return;
        var map = { '1': 0, 'a': 0, 'A': 0, '2': 1, 's': 1, 'S': 1, '3': 2, 'd': 2, 'D': 2 };
        if (ev.key in map) tapLane(map[ev.key]);
    });

    getEl('btnDrumStart').onclick = startDrum;
    getEl('btnDrumStop').onclick = stopDrum;
    LearnKit.bindTabs('.mc-tabs .mc-tab', function (tabKey) {
        if (tabKey !== 'drum') stopDrum();
    });

    LearnKit.loadData('kids/fun-play.json').then(function (data) {
        KidsDotDraw.init((data && data.dots) || []);
        songs = (data && data.songs) || [];
        LearnKit.fillSelect(getEl('drumSongSel'), songs,
            function (_, idx) { return idx; },
            function (s) { return s.name; });
        drawStage(0);
    });
})();
