/** 四子棋蓝色立式棋架与红黄棋子绘制层 */
window.C4Draw = (function () {
    'use strict';

    function render(g, board, last) {
        var W = 490, H = 420, cell = 70;
        g.fillStyle = '#1d4ed8';
        g.fillRect(0, 0, W, H);

        for (var r = 0; r < 6; r++) {
            for (var c = 0; c < 7; c++) {
                var cx = (c + 0.5) * cell, cy = (r + 0.5) * cell, rad = 26;
                var v = board[r][c];
                g.beginPath();
                g.arc(cx, cy, rad, 0, Math.PI * 2);
                g.fillStyle = v === 1 ? '#ef4444' : (v === 2 ? '#facc15' : '#e0f2fe');
                g.fill();
                g.strokeStyle = v === 0 ? '#1e40af' : '#ffffff';
                g.lineWidth = (last && last[0] === r && last[1] === c) ? 4 : 2;
                g.stroke();
            }
        }
    }

    return { render: render };
})();
