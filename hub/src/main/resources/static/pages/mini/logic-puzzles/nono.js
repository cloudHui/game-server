/** 数织像素画（Nonogram）模块 */
window.LpNono = (function () {
    'use strict';

    var PUZZLES = [
        { name: '爱心 (5×5)', grid: ['01010','11111','11111','01110','00100'] },
        { name: '小房子 (5×5)', grid: ['00100','01110','11111','10101','11111'] },
        { name: '笑脸 (5×5)', grid: ['01010','01010','00000','10001','01110'] },
        { name: '箭头 (5×5)', grid: ['00100','01110','10101','00100','00100'] },
        { name: '音符 (6×6)', grid: ['001111','001001','001001','111011','111011','000000'] },
        { name: '小猫 (7×7)', grid: ['1000001','1100011','1111111','1011101','1110111','0111110','0011100'] },
        { name: '帆船 (7×7)', grid: ['0001000','0011000','0111000','1111000','0001000','1111111','0111110'] },
        { name: '蘑菇 (7×7)', grid: ['0011100','0110110','1101111','1111111','0011100','0011100','0011100'] }
    ];

    var fillMode = true;
    var cells = [];
    var cur = 0;

    function runs(arr) {
        var res = [], cnt = 0;
        arr.forEach(function (v) { if (v) cnt++; else if (cnt) { res.push(cnt); cnt = 0; } });
        if (cnt) res.push(cnt);
        return res.length ? res : [0];
    }

    function init(lv, ui) {
        cur = lv % PUZZLES.length;
        var p = PUZZLES[cur];
        cells = p.grid.map(function (row) { return new Array(row.length).fill(0); });
        ui.setRule('根据行首与列顶的连续黑块数字提示，还原隐藏像素画！');
        ui.setStatus('当前图案：' + p.name);
        ui.setModeBtn(true, fillMode ? '画笔：⬛ 涂黑' : '画笔：✕ 标记空');
        draw(ui);
    }

    function toggleBrush(ui) {
        fillMode = !fillMode;
        ui.setModeBtn(true, fillMode ? '画笔：⬛ 涂黑' : '画笔：✕ 标记空');
    }

    function draw(ui) {
        var p = PUZZLES[cur], h = p.grid.length, w = p.grid[0].length;
        var rHints = p.grid.map(function (r) { return runs(Array.from(r).map(Number)); });
        var cHints = [];
        for (var c = 0; c < w; c++) {
            var col = [];
            for (var r = 0; r < h; r++) col.push(Number(p.grid[r][c]));
            cHints.push(runs(col));
        }

        var table = document.createElement('table');
        table.className = 'nono-table';
        var head = document.createElement('tr');
        head.appendChild(document.createElement('th'));
        var allOk = true;
        for (var c2 = 0; c2 < w; c2++) {
            var th = document.createElement('th');
            var uc = [];
            for (var r2 = 0; r2 < h; r2++) uc.push(cells[r2][c2] === 1 ? 1 : 0);
            if (runs(uc).join(',') === cHints[c2].join(',')) th.classList.add('done'); else allOk = false;
            th.innerHTML = cHints[c2].join('<br>');
            head.appendChild(th);
        }
        table.appendChild(head);

        for (var r3 = 0; r3 < h; r3++) {
            var tr = document.createElement('tr');
            var thR = document.createElement('th');
            var ur = cells[r3].map(function (v) { return v === 1 ? 1 : 0; });
            if (runs(ur).join(',') === rHints[r3].join(',')) thR.classList.add('done'); else allOk = false;
            thR.textContent = rHints[r3].join(' ');
            tr.appendChild(thR);
            for (var c3 = 0; c3 < w; c3++) {
                (function (rr, cc) {
                    var td = document.createElement('td');
                    td.className = 'nono-cell' + (cells[rr][cc] === 1 ? ' fill' : '');
                    if (cells[rr][cc] === 2) td.textContent = '×';
                    td.onclick = function () { var t = fillMode ? 1 : 2; cells[rr][cc] = cells[rr][cc] === t ? 0 : t; draw(ui); };
                    td.oncontextmenu = function (e) { e.preventDefault(); cells[rr][cc] = cells[rr][cc] === 2 ? 0 : 2; draw(ui); };
                    tr.appendChild(td);
                })(r3, c3);
            }
            table.appendChild(tr);
        }
        ui.mount(table);
        if (allOk) ui.win('数织通关！', p.name);
    }

    return { names: function () { return PUZZLES.map(function (p) { return p.name; }); }, init: init, toggleBrush: toggleBrush };
})();
