/** 中国飞行棋高清矢量棋盘与飞机棋子绘制层 */
window.LudoDraw = (function () {
    'use strict';

    function render(g, s) {
        var W = 520;
        g.fillStyle = '#fffdf7';
        g.fillRect(0, 0, W, W);

        // 四个彩色基地
        var bases = [[8,8,0],[380,8,1],[380,380,2],[8,380,3]];
        bases.forEach(function (b) {
            var c = LudoMap.COLORS[b[2]];
            g.fillStyle = c.light;
            g.strokeStyle = c.hex;
            g.lineWidth = 3;
            g.beginPath();
            g.roundRect(b[0], b[1], 132, 132, 16);
            g.fill();
            g.stroke();
        });

        // 中央终点菱形
        g.fillStyle = '#fef3c7';
        g.strokeStyle = '#f59e0b';
        g.lineWidth = 3;
        g.beginPath();
        g.arc(W / 2, W / 2, 34, 0, Math.PI * 2);
        g.fill();
        g.stroke();
        g.font = '24px sans-serif';
        g.textAlign = 'center';
        g.textBaseline = 'middle';
        g.fillText('🏆', W / 2, W / 2);

        // 52 格彩色主环
        LudoMap.RING.forEach(function (cell, idx) {
            var c = LudoMap.COLORS[cell.color];
            g.fillStyle = c.light;
            g.strokeStyle = c.hex;
            g.lineWidth = 2;
            g.beginPath();
            g.arc(cell.x, cell.y, 14, 0, Math.PI * 2);
            g.fill();
            g.stroke();
            if (idx === 17 || idx === 30 || idx === 43 || idx === 4) {
                g.fillStyle = c.hex;
                g.font = 'bold 11px sans-serif';
                g.fillText('★', cell.x, cell.y + 1);
            }
        });

        // 4 色终点跑道
        LudoMap.LANES.forEach(function (lane, cid) {
            var c = LudoMap.COLORS[cid];
            lane.forEach(function (pt) {
                g.fillStyle = c.hex;
                g.globalAlpha = 0.25;
                g.beginPath(); g.arc(pt.x, pt.y, 12, 0, Math.PI * 2); g.fill();
                g.globalAlpha = 1;
                g.strokeStyle = c.hex; g.lineWidth = 1.8; g.stroke();
            });
        });

        // 全部棋子
        s.pieces.forEach(function (p) {
            if (!s.active[p.color] || p.step >= 56) return;
            var pos = LudoMap.piecePos(p);
            var c = LudoMap.COLORS[p.color];
            var movable = s.movableIds.indexOf(p.id) >= 0;

            g.save();
            if (movable) {
                g.beginPath();
                g.arc(pos.x, pos.y, 17, 0, Math.PI * 2);
                g.strokeStyle = '#facc15';
                g.lineWidth = 3.5;
                g.stroke();
            }
            g.fillStyle = c.hex;
            g.beginPath();
            g.arc(pos.x, pos.y, 13, 0, Math.PI * 2);
            g.fill();
            g.strokeStyle = '#ffffff';
            g.lineWidth = 2.5;
            g.stroke();
            g.fillStyle = '#ffffff';
            g.font = 'bold 12px sans-serif';
            g.fillText('✈', pos.x, pos.y + 1);
            g.restore();
        });
    }

    return { render: render };
})();
