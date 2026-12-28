/** 吃豆人 19x19 经典迷宫定义：# 墙, . 小豆, o 能量豆, 空格 通道 */
window.PacMap = (function () {
    'use strict';

    var RAW = [
        '###################',
        '#o.......#.......o#',
        '#.##.###.#.###.##.#',
        '#.................#',
        '#.##.#.#####.#.##.#',
        '#....#...#...#....#',
        '####.### # ###.####',
        '   #.#       #.#   ',
        '####.# ## ## #.####',
        '    .  #   #  .    ',
        '####.# ##### #.####',
        '   #.#       #.#   ',
        '####.# ##### #.####',
        '#........#........#',
        '#.##.###.#.###.##.#',
        '#o.#..... .....#.o#',
        '##.#.#.#####.#.#.##',
        '#....#...#...#....#',
        '###################'
    ];

    function build() {
        var grid = [];
        var dots = 0;
        for (var r = 0; r < RAW.length; r++) {
            var row = [];
            for (var c = 0; c < RAW[r].length; c++) {
                var ch = RAW[r][c];
                if (ch === '#') row.push(1);
                else if (ch === '.') { row.push(2); dots++; }
                else if (ch === 'o') { row.push(3); dots++; }
                else row.push(0);
            }
            grid.push(row);
        }
        return { rows: RAW.length, cols: RAW[0].length, grid: grid, dots: dots };
    }

    return { build: build };
})();
