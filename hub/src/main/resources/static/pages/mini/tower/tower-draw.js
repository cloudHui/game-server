/** 盖楼大师渲染层：天空、建筑楼层、吊臂与连击浮字 */
window.TowerDraw = (function () {
    'use strict';

    var COLORS = ['#f97316', '#3b82f6', '#10b981', '#ec4899', '#8b5cf6', '#eab308'];

    function drawBlock(g, x, y, w, h, color) {
        g.fillStyle = color;
        g.fillRect(x, y, w, h);
        g.strokeStyle = 'rgba(0,0,0,0.22)';
        g.lineWidth = 2;
        g.strokeRect(x + 1, y + 1, w - 2, h - 2);
        // 窗户
        g.fillStyle = '#fef9c3';
        var cols = Math.max(2, Math.floor(w / 24));
        var gap = w / cols;
        for (var i = 0; i < cols; i++) {
            g.fillRect(x + i * gap + 6, y + 10, gap - 12, h - 20);
        }
    }

    function render(g, s) {
        var W = s.w, H = s.h;
        // 随高度从蓝天过渡到星空
        var ratio = Math.min(1, s.floors.length / 25);
        var sky = g.createLinearGradient(0, 0, 0, H);
        sky.addColorStop(0, ratio > 0.5 ? '#0f172a' : '#38bdf8');
        sky.addColorStop(1, ratio > 0.5 ? '#1e3a8a' : '#e0f2fe');
        g.fillStyle = sky;
        g.fillRect(0, 0, W, H);

        // 地面
        var groundY = H - 40 + s.camY;
        if (groundY < H + 40) {
            g.fillStyle = '#22c55e';
            g.fillRect(0, groundY, W, 60);
        }

        // 已堆楼层
        s.floors.forEach(function (f, idx) {
            var y = f.y + s.camY;
            if (y > H + 60 || y < -80) return;
            drawBlock(g, f.x, y, f.w, f.h, COLORS[idx % COLORS.length]);
        });

        // 吊绳与当前块
        if (s.hook) {
            var bx = s.hook.x, by = s.hook.y;
            if (s.hook.state === 'swing') {
                g.strokeStyle = '#334155';
                g.lineWidth = 3;
                g.beginPath();
                g.moveTo(W / 2, 0);
                g.lineTo(bx + s.hook.w / 2, by);
                g.stroke();
            }
            drawBlock(g, bx, by + (s.hook.state === 'swing' ? 0 : s.camY), s.hook.w, s.hook.h, COLORS[s.floors.length % COLORS.length]);
        }

        // 浮字提示
        s.tips.forEach(function (t) {
            g.save();
            g.globalAlpha = t.life;
            g.fillStyle = t.color;
            g.font = 'bold 20px sans-serif';
            g.textAlign = 'center';
            g.fillText(t.text, t.x, t.y);
            g.restore();
        });
    }

    return { render: render };
})();
