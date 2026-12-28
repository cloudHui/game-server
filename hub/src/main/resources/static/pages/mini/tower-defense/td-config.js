/** 塔防配置：2 张地图路径与 4 种防御塔参数 */
window.TdConfig = {
    CELL: 40,
    COLS: 15,
    ROWS: 10,
    TOWERS: {
        gun:    { name: '机枪塔', cost: 50,  range: 115, rate: 22, dmg: 14, color: '#2563eb', speed: 8,  splash: 0,  slow: 0 },
        ice:    { name: '冰冻塔', cost: 70,  range: 110, rate: 36, dmg: 9,  color: '#06b6d4', speed: 7,  splash: 0,  slow: 90 },
        cannon: { name: '加农炮', cost: 100, range: 135, rate: 55, dmg: 38, color: '#dc2626', speed: 6,  splash: 48, slow: 0 },
        laser:  { name: '激光塔', cost: 130, range: 165, rate: 16, dmg: 22, color: '#9333ea', speed: 14, splash: 0,  slow: 0 }
    },
    MAPS: [
        // 地图 0：翠绿山谷 S 弯
        [[0,2],[3,2],[3,7],[7,7],[7,2],[11,2],[11,8],[14,8]],
        // 地图 1：回旋要塞
        [[0,1],[13,1],[13,5],[2,5],[2,8],[14,8]]
    ]
};
