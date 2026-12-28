/** 小恐龙跑酷绘制层：像素恐龙、仙人掌、翼龙与昼夜背景 */
window.DinoDraw = (function () {
    'use strict';

    function render(g, s) {
        var W = s.w, H = s.h, gy = s.groundY;
        var night = Math.floor(s.score / 500) % 2 === 1;
        var bg = night ? '#0f172a' : '#f8fafc';
        var fg = night ? '#e2e8f0' : '#334155';

        g.fillStyle = bg;
        g.fillRect(0, 0, W, H);

        // 星星或云朵
        g.fillStyle = night ? '#fde047' : '#cbd5e1';
        for (var c = 0; c < 4; c++) {
            var cx = ((c * 185 - s.dist * 0.25) % (W + 80) + (W + 80)) % (W + 80) - 40;
            var cy = 36 + (c % 2) * 24;
            if (night) {
                g.fillRect(cx, cy, 4, 4);
            } else {
                g.beginPath(); g.arc(cx, cy, 14, 0, Math.PI * 2); g.arc(cx + 14, cy - 4, 16, 0, Math.PI * 2); g.arc(cx + 28, cy, 12, 0, Math.PI * 2); g.fill();
            }
        }

        // 地面与小石子
        g.strokeStyle = fg;
        g.lineWidth = 2;
        g.beginPath(); g.moveTo(0, gy); g.lineTo(W, gy); g.stroke();
        g.fillStyle = fg;
        for (var p = 0; p < 16; p++) {
            var px = ((p * 48 - s.dist) % W + W) % W;
            g.fillRect(px, gy + 6 + (p % 3) * 4, 6 + (p % 4) * 2, 2);
        }

        // 障碍物
        s.obs.forEach(function (o) {
            if (o.kind === 'bird') {
                g.fillStyle = night ? '#f472b6' : '#0284c7';
                var wing = Math.floor(s.tick / 10) % 2 === 0 ? -8 : 6;
                g.fillRect(o.x + 6, o.y + 8, 28, 12);
                g.fillRect(o.x, o.y + 10, 10, 6);
                g.fillRect(o.x + 14, o.y + 8 + wing, 12, 8);
            } else {
                g.fillStyle = '#16a34a';
                g.fillRect(o.x + 6, o.y, o.w - 12, o.h);
                g.fillRect(o.x, o.y + 10, 8, 14);
                g.fillRect(o.x + o.w - 8, o.y + 6, 8, 16);
            }
        });

        // 恐龙本体
        var d = s.dino;
        g.fillStyle = s.over ? '#ef4444' : fg;
        if (d.duck && d.onGround) {
            g.fillRect(d.x, d.y, 48, 22);
            g.fillStyle = bg;
            g.fillRect(d.x + 36, d.y + 5, 4, 4);
        } else {
            g.fillRect(d.x + 14, d.y, 22, 16);        // 头
            g.fillRect(d.x + 4, d.y + 14, 24, 20);    // 身体
            g.fillRect(d.x, d.y + 18, 6, 10);         // 尾
            g.fillStyle = bg;
            g.fillRect(d.x + 26, d.y + 4, 4, 4);      // 眼
            g.fillStyle = s.over ? '#ef4444' : fg;
            var leg = Math.floor(s.tick / 6) % 2;
            g.fillRect(d.x + 8, d.y + 34, 6, leg === 0 || !d.onGround ? 10 : 5);
            g.fillRect(d.x + 20, d.y + 34, 6, leg === 1 || !d.onGround ? 10 : 5);
        }

        if (!s.started || s.over) {
            g.fillStyle = night ? 'rgba(15,23,42,0.72)' : 'rgba(255,255,255,0.78)';
            g.fillRect(W / 2 - 140, H / 2 - 34, 280, 68);
            g.fillStyle = fg;
            g.font = 'bold 20px sans-serif';
            g.textAlign = 'center';
            g.fillText(s.over ? '撞到障碍啦 · 点画面重来' : '点击或按空格开始奔跑', W / 2, H / 2 + 7);
        }
    }

    return { render: render };
})();
