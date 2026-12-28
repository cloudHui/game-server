/** 吃豆人渲染层：迷宫墙、豆子、吃豆人动画与四色幽灵 */
window.PacDraw = (function () {
    'use strict';

    function render(g, s) {
        var cell = s.cell;
        g.fillStyle = '#020617';
        g.fillRect(0, 0, s.cols * cell, s.rows * cell);

        // 迷宫与豆子
        for (var r = 0; r < s.rows; r++) {
            for (var c = 0; c < s.cols; c++) {
                var v = s.grid[r][c];
                var px = c * cell, py = r * cell;
                if (v === 1) {
                    g.fillStyle = '#1d4ed8';
                    g.fillRect(px + 2, py + 2, cell - 4, cell - 4);
                    g.strokeStyle = '#60a5fa';
                    g.lineWidth = 1;
                    g.strokeRect(px + 3, py + 3, cell - 6, cell - 6);
                } else if (v === 2) {
                    g.fillStyle = '#fde68a';
                    g.beginPath(); g.arc(px + cell / 2, py + cell / 2, 3, 0, Math.PI * 2); g.fill();
                } else if (v === 3) {
                    var rad = (Math.floor(s.tick / 12) % 2 === 0) ? 7 : 5;
                    g.fillStyle = '#fef08a';
                    g.beginPath(); g.arc(px + cell / 2, py + cell / 2, rad, 0, Math.PI * 2); g.fill();
                }
            }
        }

        // 吃豆人
        var p = s.pac;
        var pcx = (p.x + 0.5) * cell, pcy = (p.y + 0.5) * cell;
        var mouth = Math.abs(Math.sin(s.tick * 0.28)) * 0.35 + 0.04;
        var baseAng = p.dx === 1 ? 0 : (p.dx === -1 ? Math.PI : (p.dy === 1 ? Math.PI / 2 : -Math.PI / 2));
        g.fillStyle = '#facc15';
        g.beginPath();
        g.moveTo(pcx, pcy);
        g.arc(pcx, pcy, cell * 0.44, baseAng + mouth, baseAng + Math.PI * 2 - mouth);
        g.closePath();
        g.fill();

        // 幽灵
        s.ghosts.forEach(function (gh) {
            var gx = (gh.x + 0.5) * cell, gy = (gh.y + 0.5) * cell, r = cell * 0.42;
            g.fillStyle = s.fright > 0 ? (s.fright < 90 && Math.floor(s.tick / 8) % 2 === 0 ? '#ffffff' : '#2563eb') : gh.color;
            g.beginPath();
            g.arc(gx, gy - 2, r, Math.PI, 0);
            g.lineTo(gx + r, gy + r);
            g.lineTo(gx - r, gy + r);
            g.closePath();
            g.fill();
            g.fillStyle = '#fff';
            g.beginPath(); g.arc(gx - 3.5, gy - 3, 3, 0, Math.PI * 2); g.arc(gx + 3.5, gy - 3, 3, 0, Math.PI * 2); g.fill();
            g.fillStyle = '#0f172a';
            g.beginPath(); g.arc(gx - 3.5 + gh.dx, gy - 3 + gh.dy, 1.5, 0, Math.PI * 2); g.arc(gx + 3.5 + gh.dx, gy - 3 + gh.dy, 1.5, 0, Math.PI * 2); g.fill();
        });
    }

    return { render: render };
})();
