/** 塔防绘制层：道路、防塔、敌人血条与子弹特效 */
window.TdDraw = (function () {
    'use strict';

    function render(g, s) {
        var C = TdConfig.CELL;
        // 草地网格
        for (var r = 0; r < TdConfig.ROWS; r++) {
            for (var c = 0; c < TdConfig.COLS; c++) {
                g.fillStyle = (r + c) % 2 === 0 ? '#4ade80' : '#22c55e';
                g.fillRect(c * C, r * C, C, C);
            }
        }

        // 道路
        g.strokeStyle = '#d6b27c';
        g.lineWidth = C - 4;
        g.lineCap = 'round';
        g.lineJoin = 'round';
        g.beginPath();
        s.path.forEach(function (pt, idx) {
            var x = pt[0] * C + C / 2, y = pt[1] * C + C / 2;
            if (idx === 0) g.moveTo(x, y);
            else g.lineTo(x, y);
        });
        g.stroke();

        // 起点与基地标志
        var p0 = s.path[0], pEnd = s.path[s.path.length - 1];
        g.font = '24px sans-serif'; g.textAlign = 'center'; g.textBaseline = 'middle';
        g.fillText('🚩', p0[0] * C + C / 2, p0[1] * C + C / 2);
        g.fillText('🏰', pEnd[0] * C + C / 2, pEnd[1] * C + C / 2);

        // 防御塔
        s.towers.forEach(function (t) {
            var cx = t.c * C + C / 2, cy = t.r * C + C / 2;
            if (s.selTower === t) {
                g.fillStyle = 'rgba(255,255,255,0.18)';
                g.beginPath(); g.arc(cx, cy, t.range, 0, Math.PI * 2); g.fill();
            }
            g.fillStyle = '#334155';
            g.fillRect(t.c * C + 4, t.r * C + 4, C - 8, C - 8);
            g.fillStyle = t.color;
            g.beginPath(); g.arc(cx, cy, 13, 0, Math.PI * 2); g.fill();
            g.fillStyle = '#fff';
            g.font = 'bold 11px sans-serif';
            g.fillText('L' + t.lv, cx, cy + 1);
        });

        // 敌人与血条
        s.enemies.forEach(function (e) {
            g.fillStyle = e.slow > 0 ? '#38bdf8' : (e.boss ? '#7c2d12' : '#ef4444');
            g.beginPath(); g.arc(e.x, e.y, e.boss ? 15 : 11, 0, Math.PI * 2); g.fill();
            g.strokeStyle = '#fff'; g.lineWidth = 2; g.stroke();
            var bw = 26;
            g.fillStyle = '#1e293b'; g.fillRect(e.x - bw / 2, e.y - 20, bw, 4);
            g.fillStyle = '#22c55e'; g.fillRect(e.x - bw / 2, e.y - 20, bw * Math.max(0, e.hp / e.maxHp), 4);
        });

        // 子弹
        s.shots.forEach(function (sh) {
            g.fillStyle = sh.color;
            g.beginPath(); g.arc(sh.x, sh.y, sh.splash ? 5 : 3.5, 0, Math.PI * 2); g.fill();
        });

        if (s.over) {
            g.fillStyle = 'rgba(15,23,42,0.72)';
            g.fillRect(140, 145, 320, 110);
            g.fillStyle = '#facc15';
            g.font = 'bold 24px sans-serif';
            g.fillText('基地沦陷！坚守 ' + s.wave + ' 波', 300, 190);
            g.fillStyle = '#fff';
            g.font = '14px sans-serif';
            g.fillText('点击右上角「重开」再次布防', 300, 224);
        }
    }

    return { render: render };
})();
