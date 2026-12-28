/** 你画我猜画布模块：支持本地作画与远程笔画重放 */
window.DrawPad = (function () {
    'use strict';

    var COLORS = ['#111827', '#ef4444', '#f97316', '#eab308', '#22c55e', '#3b82f6', '#8b5cf6', '#ffffff'];

    function create(canvas, onStroke) {
        var ctx = canvas.getContext('2d');
        var color = '#111827';
        var size = 7;
        var canDraw = true;
        var down = false;
        var last = null;

        function clear() {
            ctx.fillStyle = '#ffffff';
            ctx.fillRect(0, 0, canvas.width, canvas.height);
        }

        function line(x1, y1, x2, y2, col, sz) {
            ctx.strokeStyle = col;
            ctx.lineWidth = sz;
            ctx.lineCap = 'round';
            ctx.lineJoin = 'round';
            ctx.beginPath();
            ctx.moveTo(x1, y1);
            ctx.lineTo(x2, y2);
            ctx.stroke();
        }

        function pt(e) {
            var r = canvas.getBoundingClientRect();
            return {
                x: Math.round(((e.clientX - r.left) / r.width) * canvas.width),
                y: Math.round(((e.clientY - r.top) / r.height) * canvas.height)
            };
        }

        canvas.addEventListener('pointerdown', function (e) {
            if (!canDraw) return;
            e.preventDefault();
            down = true;
            last = pt(e);
            if (canvas.setPointerCapture) canvas.setPointerCapture(e.pointerId);
        });
        canvas.addEventListener('pointermove', function (e) {
            if (!down || !canDraw) return;
            var cur = pt(e);
            line(last.x, last.y, cur.x, cur.y, color, size);
            if (onStroke) onStroke({ x1: last.x, y1: last.y, x2: cur.x, y2: cur.y, color: color, size: size });
            last = cur;
        });
        window.addEventListener('pointerup', function () { down = false; });

        clear();
        return {
            COLORS: COLORS,
            clear: clear,
            drawRemote: function (s) { line(s.x1, s.y1, s.x2, s.y2, s.color, s.size); },
            setColor: function (c) { color = c; },
            setSize: function (s) { size = s; },
            setCanDraw: function (v) { canDraw = !!v; }
        };
    }

    return { create: create };
})();
