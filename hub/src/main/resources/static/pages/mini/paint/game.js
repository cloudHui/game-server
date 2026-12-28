/**
 * 儿童绘画与涂色板
 * 工具栏交互灵感参考 bitbof/klecks (MIT License)，内置矢量线稿涂色模板与像素洪泛油漆桶填色。
 */
(function () {
    'use strict';

    MiniKit.back();

    var COLORS = [
        '#111827', '#ef4444', '#f97316', '#facc15', '#22c55e', '#10b981',
        '#06b6d4', '#3b82f6', '#6366f1', '#a855f7', '#ec4899', '#f43f5e',
        '#92400e', '#fbbf24', '#a3e635', '#93c5fd', '#f9a8d4', '#ffffff'
    ];

    var canvas = document.getElementById('canvas');
    var ctx = canvas.getContext('2d', { willReadFrequently: true });
    var elPalette = document.getElementById('palette');
    var elSize = document.getElementById('sizeRange');
    var elTpl = document.getElementById('tplSelect');

    var tool = 'brush';
    var color = '#ef4444';
    var hue = 0;
    var drawing = false;
    var lastPt = null;
    var undoStack = [];
    var redoStack = [];
    var MAX_UNDO = 20;

    function pushHistory() {
        undoStack.push(ctx.getImageData(0, 0, canvas.width, canvas.height));
        if (undoStack.length > MAX_UNDO) undoStack.shift();
        redoStack = [];
    }

    function clearCanvas(tpl) {
        ctx.fillStyle = '#ffffff';
        ctx.fillRect(0, 0, canvas.width, canvas.height);
        if (tpl && tpl !== 'blank') drawTemplate(tpl);
        pushHistory();
    }

    /** 6 套儿童涂色线稿模板（闭合纯黑粗线，完美适配油漆桶一键填色） */
    function drawTemplate(name) {
        ctx.save();
        ctx.strokeStyle = '#111827';
        ctx.lineWidth = 5;
        ctx.lineCap = 'round';
        ctx.lineJoin = 'round';

        if (name === 'cat') {
            // 头与耳朵
            ctx.beginPath(); ctx.arc(380, 230, 110, 0, Math.PI * 2); ctx.stroke();
            ctx.beginPath(); ctx.moveTo(295, 160); ctx.lineTo(280, 70); ctx.lineTo(355, 125); ctx.closePath(); ctx.stroke();
            ctx.beginPath(); ctx.moveTo(465, 160); ctx.lineTo(480, 70); ctx.lineTo(405, 125); ctx.closePath(); ctx.stroke();
            // 眼睛鼻子
            ctx.beginPath(); ctx.arc(340, 215, 16, 0, Math.PI * 2); ctx.stroke();
            ctx.beginPath(); ctx.arc(420, 215, 16, 0, Math.PI * 2); ctx.stroke();
            ctx.beginPath(); ctx.moveTo(368, 250); ctx.lineTo(392, 250); ctx.lineTo(380, 266); ctx.closePath(); ctx.stroke();
            // 身体与肚皮
            ctx.beginPath(); ctx.ellipse(380, 410, 120, 95, 0, 0, Math.PI * 2); ctx.stroke();
            ctx.beginPath(); ctx.ellipse(380, 420, 62, 58, 0, 0, Math.PI * 2); ctx.stroke();
            // 尾巴
            ctx.beginPath(); ctx.arc(530, 390, 42, -0.5, 2.2); ctx.stroke();
        } else if (name === 'rocket') {
            // 火箭主体
            ctx.beginPath();
            ctx.moveTo(380, 60);
            ctx.quadraticCurveTo(470, 160, 450, 360);
            ctx.lineTo(310, 360);
            ctx.quadraticCurveTo(290, 160, 380, 60);
            ctx.closePath(); ctx.stroke();
            // 顶锥分割线
            ctx.beginPath(); ctx.moveTo(327, 165); ctx.lineTo(433, 165); ctx.stroke();
            // 舷窗
            ctx.beginPath(); ctx.arc(380, 240, 42, 0, Math.PI * 2); ctx.stroke();
            ctx.beginPath(); ctx.arc(380, 240, 24, 0, Math.PI * 2); ctx.stroke();
            // 尾翼与火焰
            ctx.beginPath(); ctx.moveTo(310, 290); ctx.lineTo(245, 385); ctx.lineTo(310, 360); ctx.closePath(); ctx.stroke();
            ctx.beginPath(); ctx.moveTo(450, 290); ctx.lineTo(515, 385); ctx.lineTo(450, 360); ctx.closePath(); ctx.stroke();
            ctx.beginPath(); ctx.moveTo(335, 360); ctx.lineTo(380, 470); ctx.lineTo(425, 360); ctx.closePath(); ctx.stroke();
            // 星球
            ctx.beginPath(); ctx.arc(150, 130, 44, 0, Math.PI * 2); ctx.stroke();
            ctx.beginPath(); ctx.arc(620, 170, 34, 0, Math.PI * 2); ctx.stroke();
        } else if (name === 'fish') {
            ctx.beginPath(); ctx.ellipse(350, 260, 165, 105, 0, 0, Math.PI * 2); ctx.stroke();
            ctx.beginPath(); ctx.moveTo(505, 260); ctx.lineTo(630, 165); ctx.lineTo(610, 260); ctx.lineTo(630, 355); ctx.closePath(); ctx.stroke();
            ctx.beginPath(); ctx.moveTo(270, 166); ctx.quadraticCurveTo(295, 260, 270, 354); ctx.stroke();
            ctx.beginPath(); ctx.moveTo(360, 155); ctx.quadraticCurveTo(385, 260, 360, 365); ctx.stroke();
            ctx.beginPath(); ctx.arc(235, 235, 18, 0, Math.PI * 2); ctx.stroke();
            // 泡泡
            [[140,170,22],[115,115,16],[165,95,12]].forEach(function (b) {
                ctx.beginPath(); ctx.arc(b[0], b[1], b[2], 0, Math.PI * 2); ctx.stroke();
            });
        } else if (name === 'house') {
            // 太阳与云
            ctx.beginPath(); ctx.arc(630, 100, 45, 0, Math.PI * 2); ctx.stroke();
            // 屋顶与墙体
            ctx.beginPath(); ctx.moveTo(190, 250); ctx.lineTo(380, 95); ctx.lineTo(570, 250); ctx.closePath(); ctx.stroke();
            ctx.strokeRect(230, 250, 300, 210);
            ctx.strokeRect(345, 340, 70, 120);
            ctx.strokeRect(255, 285, 62, 62);
            ctx.strokeRect(443, 285, 62, 62);
            // 烟囱
            ctx.strokeRect(465, 120, 42, 76);
            // 草地线
            ctx.beginPath(); ctx.moveTo(0, 460); ctx.lineTo(760, 460); ctx.stroke();
        } else if (name === 'butterfly') {
            ctx.beginPath(); ctx.ellipse(380, 260, 26, 120, 0, 0, Math.PI * 2); ctx.stroke();
            ctx.beginPath(); ctx.ellipse(260, 195, 115, 78, -0.3, 0, Math.PI * 2); ctx.stroke();
            ctx.beginPath(); ctx.ellipse(500, 195, 115, 78, 0.3, 0, Math.PI * 2); ctx.stroke();
            ctx.beginPath(); ctx.ellipse(275, 340, 95, 68, 0.35, 0, Math.PI * 2); ctx.stroke();
            ctx.beginPath(); ctx.ellipse(485, 340, 95, 68, -0.35, 0, Math.PI * 2); ctx.stroke();
            ctx.beginPath(); ctx.arc(245, 190, 32, 0, Math.PI * 2); ctx.stroke();
            ctx.beginPath(); ctx.arc(515, 190, 32, 0, Math.PI * 2); ctx.stroke();
        } else if (name === 'cake') {
            ctx.strokeRect(210, 320, 340, 130);
            ctx.strokeRect(265, 210, 230, 110);
            ctx.strokeRect(310, 130, 140, 80);
            // 三根蜡烛
            [335, 375, 415].forEach(function (cx) {
                ctx.strokeRect(cx, 78, 14, 52);
                ctx.beginPath(); ctx.ellipse(cx + 7, 60, 10, 16, 0, 0, Math.PI * 2); ctx.stroke();
            });
            // 装饰圆点
            [260, 330, 400, 470].forEach(function (dx) {
                ctx.beginPath(); ctx.arc(dx, 385, 18, 0, Math.PI * 2); ctx.stroke();
            });
        }
        ctx.restore();
    }

    function hexToRgba(hex) {
        var h = hex.replace('#', '');
        return [parseInt(h.slice(0, 2), 16), parseInt(h.slice(2, 4), 16), parseInt(h.slice(4, 6), 16), 255];
    }

    /** 迭代扫描线油漆桶填色（带色差容忍，不破黑线） */
    function floodFill(startX, startY, fillHex) {
        var w = canvas.width, h = canvas.height;
        var sx = Math.floor(startX), sy = Math.floor(startY);
        if (sx < 0 || sx >= w || sy < 0 || sy >= h) return;
        var img = ctx.getImageData(0, 0, w, h);
        var d = img.data;
        var idx0 = (sy * w + sx) * 4;
        var sr = d[idx0], sg = d[idx0 + 1], sb = d[idx0 + 2];
        // 点在深黑轮廓线上时不填色
        if (sr < 45 && sg < 45 && sb < 45) return;
        var fc = hexToRgba(fillHex);
        if (Math.abs(sr - fc[0]) < 8 && Math.abs(sg - fc[1]) < 8 && Math.abs(sb - fc[2]) < 8) return;

        var visited = new Uint8Array(w * h);
        var stack = [sx, sy];
        var tol = 48;

        function match(pos) {
            var k = pos * 4;
            return Math.abs(d[k] - sr) <= tol && Math.abs(d[k + 1] - sg) <= tol && Math.abs(d[k + 2] - sb) <= tol;
        }

        while (stack.length) {
            var y = stack.pop();
            var x = stack.pop();
            var p = y * w + x;
            if (x < 0 || x >= w || y < 0 || y >= h || visited[p] || !match(p)) continue;
            visited[p] = 1;
            var k = p * 4;
            d[k] = fc[0]; d[k + 1] = fc[1]; d[k + 2] = fc[2]; d[k + 3] = 255;
            if (x > 0) { stack.push(x - 1, y); }
            if (x < w - 1) { stack.push(x + 1, y); }
            if (y > 0) { stack.push(x, y - 1); }
            if (y < h - 1) { stack.push(x, y + 1); }
        }
        ctx.putImageData(img, 0, 0);
        pushHistory();
    }

    function getPt(e) {
        var r = canvas.getBoundingClientRect();
        return {
            x: ((e.clientX - r.left) / r.width) * canvas.width,
            y: ((e.clientY - r.top) / r.height) * canvas.height
        };
    }

    function drawSegment(p1, p2) {
        var sz = parseInt(elSize.value, 10) || 10;
        if (tool === 'spray') {
            ctx.fillStyle = color;
            for (var i = 0; i < 24; i++) {
                var a = Math.random() * Math.PI * 2;
                var rad = Math.random() * sz * 1.3;
                ctx.fillRect(p2.x + Math.cos(a) * rad, p2.y + Math.sin(a) * rad, 2, 2);
            }
            return;
        }
        ctx.save();
        ctx.lineCap = 'round';
        ctx.lineJoin = 'round';
        ctx.lineWidth = tool === 'eraser' ? sz * 1.8 : sz;
        if (tool === 'eraser') {
            ctx.strokeStyle = '#ffffff';
        } else if (tool === 'rainbow') {
            hue = (hue + 5) % 360;
            ctx.strokeStyle = 'hsl(' + hue + ', 92%, 55%)';
        } else {
            ctx.strokeStyle = color;
        }
        ctx.beginPath();
        ctx.moveTo(p1.x, p1.y);
        ctx.lineTo(p2.x, p2.y);
        ctx.stroke();
        ctx.restore();
    }

    canvas.addEventListener('pointerdown', function (e) {
        e.preventDefault();
        var pt = getPt(e);
        if (tool === 'fill') {
            floodFill(pt.x, pt.y, color);
            return;
        }
        drawing = true;
        lastPt = pt;
        drawSegment(pt, { x: pt.x + 0.1, y: pt.y + 0.1 });
        if (canvas.setPointerCapture) canvas.setPointerCapture(e.pointerId);
    });
    canvas.addEventListener('pointermove', function (e) {
        if (!drawing) return;
        var pt = getPt(e);
        drawSegment(lastPt, pt);
        lastPt = pt;
    });
    canvas.addEventListener('pointerup', function () {
        if (!drawing) return;
        drawing = false;
        pushHistory();
    });

    // 调色板
    COLORS.forEach(function (hex) {
        var sw = document.createElement('button');
        sw.type = 'button';
        sw.className = 'swatch' + (hex === color ? ' active' : '');
        sw.style.background = hex;
        sw.addEventListener('click', function () {
            color = hex;
            document.querySelectorAll('.swatch').forEach(function (s) { s.classList.remove('active'); });
            sw.classList.add('active');
            if (tool === 'eraser') selectTool('brush');
        });
        elPalette.appendChild(sw);
    });

    function selectTool(t) {
        tool = t;
        document.querySelectorAll('.tbtn[data-tool]').forEach(function (b) {
            b.classList.toggle('active', b.getAttribute('data-tool') === t);
        });
    }
    document.querySelectorAll('.tbtn[data-tool]').forEach(function (b) {
        b.addEventListener('click', function () { selectTool(b.getAttribute('data-tool')); });
    });

    document.getElementById('btnUndo').addEventListener('click', function () {
        if (undoStack.length <= 1) return;
        redoStack.push(undoStack.pop());
        ctx.putImageData(undoStack[undoStack.length - 1], 0, 0);
    });
    document.getElementById('btnRedo').addEventListener('click', function () {
        if (!redoStack.length) return;
        var img = redoStack.pop();
        undoStack.push(img);
        ctx.putImageData(img, 0, 0);
    });
    document.getElementById('btnClear').addEventListener('click', function () { clearCanvas(elTpl.value); });
    elTpl.addEventListener('change', function () { clearCanvas(elTpl.value); });
    document.getElementById('btnSave').addEventListener('click', function () {
        var a = document.createElement('a');
        a.download = 'painting-' + Date.now() + '.png';
        a.href = canvas.toDataURL('image/png');
        a.click();
    });

    clearCanvas('cat');
    elTpl.value = 'cat';
})();
