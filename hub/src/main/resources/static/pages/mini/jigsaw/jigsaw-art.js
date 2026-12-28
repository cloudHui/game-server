/** 内置 6 套高清矢量卡通画生成器（返回正方形 DataURL） */
window.JigsawArt = (function () {
    'use strict';

    function draw(name) {
        var c = document.createElement('canvas');
        c.width = 480;
        c.height = 480;
        var g = c.getContext('2d');

        if (name === 'space') {
            var bg = g.createLinearGradient(0, 0, 0, 480);
            bg.addColorStop(0, '#0f172a'); bg.addColorStop(1, '#312e81');
            g.fillStyle = bg; g.fillRect(0, 0, 480, 480);
            g.fillStyle = '#fde047';
            for (var i = 0; i < 45; i++) {
                g.beginPath(); g.arc((i * 97) % 470 + 5, (i * 61) % 460 + 5, (i % 3) + 1.5, 0, Math.PI * 2); g.fill();
            }
            g.fillStyle = '#f97316'; g.beginPath(); g.arc(110, 110, 56, 0, Math.PI * 2); g.fill();
            g.strokeStyle = '#fed7aa'; g.lineWidth = 10;
            g.beginPath(); g.ellipse(110, 110, 88, 22, -0.35, 0, Math.PI * 2); g.stroke();
            g.fillStyle = '#38bdf8'; g.beginPath(); g.arc(380, 355, 72, 0, Math.PI * 2); g.fill();
            g.fillStyle = '#4ade80'; g.beginPath(); g.arc(360, 340, 26, 0, Math.PI * 2); g.fill();
            g.font = '110px sans-serif'; g.textAlign = 'center'; g.textBaseline = 'middle';
            g.fillText('🚀', 250, 230);
        } else if (name === 'ocean') {
            var obg = g.createLinearGradient(0, 0, 0, 480);
            obg.addColorStop(0, '#38bdf8'); obg.addColorStop(1, '#1d4ed8');
            g.fillStyle = obg; g.fillRect(0, 0, 480, 480);
            g.fillStyle = '#fde68a'; g.fillRect(0, 390, 480, 90);
            g.font = '86px sans-serif'; g.textAlign = 'center';
            g.fillText('🐳', 240, 175);
            g.font = '64px sans-serif';
            g.fillText('🐠', 110, 300); g.fillText('🐙', 360, 320); g.fillText('🦀', 220, 440); g.fillText('🪸', 85, 435); g.fillText('🐚', 390, 445);
        } else if (name === 'garden') {
            g.fillStyle = '#bae6fd'; g.fillRect(0, 0, 480, 290);
            g.fillStyle = '#4ade80'; g.fillRect(0, 290, 480, 190);
            g.fillStyle = '#facc15'; g.beginPath(); g.arc(395, 85, 48, 0, Math.PI * 2); g.fill();
            g.font = '76px sans-serif'; g.textAlign = 'center';
            g.fillText('🌻', 120, 340); g.fillText('🌷', 240, 360); g.fillText('🌹', 360, 345);
            g.fillText('🦋', 175, 195); g.fillText('🐝', 320, 220); g.fillText('☁️', 115, 95);
        } else if (name === 'castle') {
            var cbg = g.createLinearGradient(0, 0, 0, 480);
            cbg.addColorStop(0, '#c084fc'); cbg.addColorStop(1, '#fbcfe8');
            g.fillStyle = cbg; g.fillRect(0, 0, 480, 480);
            ['#ef4444','#f97316','#facc15','#22c55e','#3b82f6'].forEach(function (col, idx) {
                g.strokeStyle = col; g.lineWidth = 14;
                g.beginPath(); g.arc(240, 340, 210 - idx * 14, Math.PI, 0); g.stroke();
            });
            g.fillStyle = '#86efac'; g.fillRect(0, 355, 480, 125);
            g.font = '130px sans-serif'; g.textAlign = 'center';
            g.fillText('🏰', 240, 345);
            g.font = '56px sans-serif'; g.fillText('🦄', 105, 425); g.fillText('🌳', 395, 415);
        } else if (name === 'fruit') {
            g.fillStyle = '#fef3c7'; g.fillRect(0, 0, 480, 480);
            var grid = ['🍉','🍓','🍍','🍊','🍇','🍑','🥝','🍒','🍋'];
            g.font = '88px sans-serif'; g.textAlign = 'center'; g.textBaseline = 'middle';
            grid.forEach(function (em, idx) {
                g.fillText(em, 85 + (idx % 3) * 155, 85 + Math.floor(idx / 3) * 155);
            });
        } else {
            var bbg = g.createLinearGradient(0, 0, 0, 480);
            bbg.addColorStop(0, '#60a5fa'); bbg.addColorStop(1, '#fed7aa');
            g.fillStyle = bbg; g.fillRect(0, 0, 480, 480);
            g.fillStyle = '#15803d';
            g.beginPath(); g.moveTo(0, 480); g.lineTo(150, 310); g.lineTo(310, 480); g.fill();
            g.fillStyle = '#16a34a';
            g.beginPath(); g.moveTo(190, 480); g.lineTo(360, 290); g.lineTo(480, 480); g.fill();
            g.font = '94px sans-serif'; g.textAlign = 'center';
            g.fillText('🎈', 150, 175); g.fillText('🎈', 330, 145);
            g.font = '66px sans-serif'; g.fillText('☁️', 95, 95); g.fillText('☀️', 410, 80);
        }
        return c.toDataURL('image/png');
    }

    return { draw: draw };
})();
