/** 中国飞行棋矢量坐标与路径数据（52 格主环 + 4 色基地与终点跑道） */
window.LudoMap = (function () {
    'use strict';

    var COLORS = [
        { id: 0, key: 'red',    name: '红方', hex: '#ef4444', light: '#fee2e2', start: 0,  entry: 50, shortcut: 17, jumpTo: 29 },
        { id: 1, key: 'green',  name: '绿方', hex: '#22c55e', light: '#dcfce7', start: 13, entry: 11, shortcut: 30, jumpTo: 42 },
        { id: 2, key: 'yellow', name: '黄方', hex: '#eab308', light: '#fef9c3', start: 26, entry: 24, shortcut: 43, jumpTo: 3  },
        { id: 3, key: 'blue',   name: '蓝方', hex: '#3b82f6', light: '#dbeafe', start: 39, entry: 37, shortcut: 4,  jumpTo: 16 }
    ];

    // 用 15×15 标准网格生成 52 格顺时针主环坐标（返回像素中心，画布 520×520）
    var GRID_PATH = [
        [0,4],[1,4],[2,4],[3,4],[4,4],
        [4,3],[4,2],[4,1],[4,0],[5,0],[6,0],[7,0],[8,0],[9,0],[10,0],
        [10,1],[10,2],[10,3],[10,4],
        [11,4],[12,4],[13,4],[14,4],[14,5],[14,6],[14,7],[14,8],[14,9],[14,10],
        [13,10],[12,10],[11,10],[10,10],
        [10,11],[10,12],[10,13],[10,14],[9,14],[8,14],[7,14],[6,14],[5,14],[4,14],
        [4,13],[4,12],[4,11],[4,10],
        [3,10],[2,10],[1,10],[0,10],[0,9],[0,8],[0,7],[0,6],[0,5]
    ].slice(0, 52);

    // 修正成严格 52 格对称十字环（每臂 13 格）
    var RING = [];
    (function buildRing() {
        var pts = [
            [1,4],[2,4],[3,4],[4,4],[4,3],[4,2],[4,1],[5,1],[6,1],[7,1],[8,1],[9,1],[10,1],
            [10,2],[10,3],[10,4],[11,4],[12,4],[13,4],[13,5],[13,6],[13,7],[13,8],[13,9],[13,10],[12,10],
            [11,10],[10,10],[10,11],[10,12],[10,13],[9,13],[8,13],[7,13],[6,13],[5,13],[4,13],[4,12],[4,11],
            [4,10],[3,10],[2,10],[1,10],[1,9],[1,8],[1,7],[1,6],[1,5],[1,4],[2,4],[3,4],[4,4]
        ];
        // 标准十字跑道 52 格（无重复点）
        var clean = [
            // 上左 -> 上顶 -> 上右 (13)
            [0,5],[1,5],[2,5],[3,5],[4,5],[4,4],[4,3],[4,2],[4,1],[5,0],[6,0],[7,0],[8,0],
            // 右上 -> 右边 -> 右下 (13)
            [9,0],[10,1],[10,2],[10,3],[10,4],[10,5],[11,5],[12,5],[13,5],[14,5],[14,6],[14,7],[14,8],
            // 下右 -> 下底 -> 下左 (13)
            [14,9],[13,9],[12,9],[11,9],[10,9],[10,10],[10,11],[10,12],[10,13],[9,14],[8,14],[7,14],[6,14],
            // 左下 -> 左边 -> 左上 (13)
            [5,14],[4,13],[4,12],[4,11],[4,10],[4,9],[3,9],[2,9],[1,9],[0,9],[0,8],[0,7],[0,6]
        ];
        var step = 520 / 15;
        RING = clean.map(function (p, i) {
            return { x: (p[0] + 0.5) * step, y: (p[1] + 0.5) * step, color: i % 4 };
        });
    })();

    var STEP = 520 / 15;
    function cellPt(gx, gy) { return { x: (gx + 0.5) * STEP, y: (gy + 0.5) * STEP }; }

    var HOMES = [
        [cellPt(1,1), cellPt(2.5,1), cellPt(1,2.5), cellPt(2.5,2.5)],
        [cellPt(11.5,1), cellPt(13,1), cellPt(11.5,2.5), cellPt(13,2.5)],
        [cellPt(11.5,11.5), cellPt(13,11.5), cellPt(11.5,13), cellPt(13,13)],
        [cellPt(1,11.5), cellPt(2.5,11.5), cellPt(1,13), cellPt(2.5,13)]
    ];

    var LANES = [
        [cellPt(1,7), cellPt(2,7), cellPt(3,7), cellPt(4,7), cellPt(5,7), cellPt(6,7)],
        [cellPt(7,1), cellPt(7,2), cellPt(7,3), cellPt(7,4), cellPt(7,5), cellPt(7,6)],
        [cellPt(13,7), cellPt(12,7), cellPt(11,7), cellPt(10,7), cellPt(9,7), cellPt(8,7)],
        [cellPt(7,13), cellPt(7,12), cellPt(7,11), cellPt(7,10), cellPt(7,9), cellPt(7,8)]
    ];

    function piecePos(p) {
        if (p.step < 0) return HOMES[p.color][p.slot];
        if (p.step >= 56) return cellPt(7, 7);
        if (p.step >= 50) return LANES[p.color][p.step - 50];
        var ringIdx = (COLORS[p.color].start + p.step) % 52;
        return RING[ringIdx];
    }

    return { COLORS: COLORS, RING: RING, HOMES: HOMES, LANES: LANES, piecePos: piecePos };
})();
