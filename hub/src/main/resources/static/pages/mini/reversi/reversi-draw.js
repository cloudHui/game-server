/** 黑白棋盘绘制层：绿色毡面、立体黑白棋子、合法落点提示与末手标记 */
window.ReversiDraw = (function () {
    'use strict';

    function render(g, board, hints, lastMove) {
        var S = 440, cell = S / 8;
        g.fillStyle = '#15803d';
        g.fillRect(0, 0, S, S);

        g.strokeStyle = '#14532d';
        g.lineWidth = 1.5;
        for (var i = 0; i <= 8; i++) {
            g.beginPath(); g.moveTo(i * cell, 0); g.lineTo(i * cell, S); g.stroke();
            g.beginPath(); g.moveTo(0, i * cell); g.lineTo(S, i * cell); g.stroke();
        }

        // 合法落点提示圆环
        hints.forEach(function (mv) {
            g.fillStyle = 'rgba(250, 204, 21, 0.35)';
            g.beginPath();
            g.arc((mv[0] + 0.5) * cell, (mv[1] + 0.5) * cell, cell * 0.18, 0, Math.PI * 2);
            g.fill();
        });

        // 棋子
        for (var y = 0; y < 8; y++) {
            for (var x = 0; x < 8; x++) {
                var v = board[y][x];
                if (!v) continue;
                var cx = (x + 0.5) * cell, cy = (y + 0.5) * cell, r = cell * 0.39;
                var grad = g.createRadialGradient(cx - r * 0.3, cy - r * 0.3, 2, cx, cy, r);
                if (v === 1) { grad.addColorStop(0, '#52525b'); grad.addColorStop(1, '#09090b'); }
                else { grad.addColorStop(0, '#ffffff'); grad.addColorStop(1, '#cbd5e1'); }
                g.fillStyle = grad;
                g.beginPath(); g.arc(cx, cy, r, 0, Math.PI * 2); g.fill();
                if (lastMove && lastMove[0] === x && lastMove[1] === y) {
                    g.strokeStyle = '#facc15'; g.lineWidth = 2.5; g.stroke();
                }
            }
        }
    }

    return { render: render };
})();
