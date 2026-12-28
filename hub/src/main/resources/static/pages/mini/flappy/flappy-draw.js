/** 笨鸟先飞绘制层：蓝天白云、水管、振翅小鸟与结束提示 */
window.FlappyDraw = (function () {
    'use strict';

    function render(g, s) {
        var W = s.w, H = s.h;
        var sky = g.createLinearGradient(0, 0, 0, H);
        sky.addColorStop(0, '#38bdf8');
        sky.addColorStop(0.8, '#bae6fd');
        sky.addColorStop(1, '#dcfce7');
        g.fillStyle = sky;
        g.fillRect(0, 0, W, H);

        // 移动白云
        g.fillStyle = 'rgba(255,255,255,0.8)';
        for (var c = 0; c < 4; c++) {
            var cx = ((c * 140 - s.tick * 0.5) % (W + 80) + (W + 80)) % (W + 80) - 40;
            var cy = 65 + (c % 2) * 45;
            g.beginPath(); g.arc(cx, cy, 18, 0, Math.PI * 2); g.arc(cx + 18, cy - 6, 22, 0, Math.PI * 2); g.arc(cx + 36, cy, 16, 0, Math.PI * 2); g.fill();
        }

        // 水管
        s.pipes.forEach(function (p) {
            g.fillStyle = '#22c55e';
            g.strokeStyle = '#14532d';
            g.lineWidth = 2.5;
            // 上管
            g.fillRect(p.x, 0, p.w, p.top);
            g.strokeRect(p.x, -2, p.w, p.top + 2);
            g.fillRect(p.x - 4, p.top - 22, p.w + 8, 22);
            g.strokeRect(p.x - 4, p.top - 22, p.w + 8, 22);
            // 下管
            var botY = p.top + p.gap;
            g.fillRect(p.x, botY, p.w, H - 56 - botY);
            g.strokeRect(p.x, botY, p.w, H - 56 - botY);
            g.fillRect(p.x - 4, botY, p.w + 8, 22);
            g.strokeRect(p.x - 4, botY, p.w + 8, 22);
        });

        // 草坪地面
        g.fillStyle = '#84cc16';
        g.fillRect(0, H - 56, W, 14);
        g.fillStyle = '#d97706';
        g.fillRect(0, H - 42, W, 42);

        // 小鸟
        var b = s.bird;
        g.save();
        g.translate(b.x, b.y);
        g.rotate(Math.max(-0.5, Math.min(1.1, b.vy * 0.08)));
        g.fillStyle = '#facc15';
        g.beginPath(); g.arc(0, 0, b.r, 0, Math.PI * 2); g.fill();
        g.strokeStyle = '#b45309'; g.lineWidth = 2; g.stroke();
        // 翅膀
        g.fillStyle = '#fef08a';
        var wy = Math.sin(s.tick * 0.35) * 4;
        g.beginPath(); g.ellipse(-4, 2 + wy, 8, 5, -0.3, 0, Math.PI * 2); g.fill();
        // 眼与嘴
        g.fillStyle = '#fff'; g.beginPath(); g.arc(6, -5, 5, 0, Math.PI * 2); g.fill();
        g.fillStyle = '#0f172a'; g.beginPath(); g.arc(8, -5, 2.5, 0, Math.PI * 2); g.fill();
        g.fillStyle = '#f97316';
        g.beginPath(); g.moveTo(12, -1); g.lineTo(22, 3); g.lineTo(12, 7); g.closePath(); g.fill();
        g.restore();

        // 分数大字
        g.fillStyle = '#fff';
        g.strokeStyle = '#0f172a';
        g.lineWidth = 4;
        g.font = '900 38px sans-serif';
        g.textAlign = 'center';
        g.strokeText(String(s.score), W / 2, 64);
        g.fillText(String(s.score), W / 2, 64);

        if (!s.started || s.over) {
            g.fillStyle = 'rgba(15,23,42,0.68)';
            g.fillRect(48, H / 2 - 48, W - 96, 96);
            g.fillStyle = '#fff';
            g.font = 'bold 21px sans-serif';
            g.fillText(s.over ? '撞到啦！得分 ' + s.score : '点击画面起飞', W / 2, H / 2 - 6);
            g.font = '14px sans-serif';
            g.fillStyle = '#fde047';
            g.fillText(s.over ? '点击任意处立刻再来一局' : '控制节奏穿越绿色水管', W / 2, H / 2 + 24);
        }
    }

    return { render: render };
})();
