/**
 * 鱼了个鱼主题与难度配置表（移植自 liyupi/yulegeyu MIT）
 */
window.YULE_DATA = {
    themes: {
        animals: { cls: '', items: ['🐔','🐟','🦆','🐶','🐱','🐴','🐑','🐦','🐧','🐊','🐺','🐒','🐳','🐬','🐢','🦖','🦒','🦁','🐍','🐭','🐂'] },
        fruits:  { cls: '', items: ['🍎','🍊','🍋','🍉','🍇','🍓','🍑','🍍','🍒','🥝','🥭','🍰','🍩','🍪','🧁','🍦','🍫','🍭','🍿','🥨','🥐'] },
        hanzi:   { cls: 'text-mode', items: ['日','月','山','水','火','木','田','禾','风','云','雨','雪','花','草','鸟','鱼','虫','马','牛','羊','星'] },
        english: { cls: 'en-mode', items: ['CAT','DOG','SUN','BUS','CUP','HAT','BED','PIG','FOX','BEE','ANT','CAR','KEY','PEN','BOX','EGG','ICE','JAM','MAP','OWL','ZOO'] }
    },
    configs: {
        easy:    { slotNum: 7, composeNum: 3, typeNum: 8,  levelBlockNum: 10, borderStep: 1, levelNum: 5, randomBlocks: [4, 4] },
        middle:  { slotNum: 7, composeNum: 3, typeNum: 10, levelBlockNum: 12, borderStep: 1, levelNum: 6, randomBlocks: [5, 5] },
        hard:    { slotNum: 7, composeNum: 3, typeNum: 12, levelBlockNum: 16, borderStep: 1, levelNum: 7, randomBlocks: [6, 6] },
        lunatic: { slotNum: 7, composeNum: 3, typeNum: 14, levelBlockNum: 18, borderStep: 2, levelNum: 8, randomBlocks: [8, 8] },
        yang:    { slotNum: 7, composeNum: 3, typeNum: 16, levelBlockNum: 22, borderStep: 2, levelNum: 10, randomBlocks: [8, 8] }
    }
};
