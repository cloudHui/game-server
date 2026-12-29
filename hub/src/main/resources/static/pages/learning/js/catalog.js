/**
 * 三学段学习乐园目录配置表（启蒙 3-6 岁 / 小学 1-6 年级 / 初中 7-9 年级）
 * 与首页渲染逻辑完全解耦，后续增删学习模块只需在此增减条目即可
 *
 * 每学段配置结构：
 * - title: 学段主标题
 * - desc:  学段副标题说明
 * - items: 模块入口数组，每项包含 { icon 图标, tag 分类标签, title 模块名, desc 简介, href 相对路径 }
 */
window.LEARN_CATALOG = {
    /** 启蒙学段（3–6 岁，零门槛语音引导） */
    kids: {
        title: '🧸 启蒙乐园（3–6 岁）',
        desc: '大图标 · 语音陪伴 · 零文字门槛，专为学龄前宝宝设计',
        items: [
            { icon: '🌈', tag: '认知习惯', title: '认知与好习惯', desc: '10色8形配对、80物品找不同、28垃圾分类与20条安全常识问答', href: 'play/kids/cognition.html' },
            { icon: '🍓', tag: '趣味数学', title: '宝宝趣味数学', desc: '喂小动物数数(1–15)、水果实物加减、彩色珍珠串珠找规律', href: 'play/kids/math-fun.html' },
            { icon: '✍️', tag: '识字描红', title: '象形识字与笔顺描红', desc: '299 个幼小衔接高频字朗读、标准逐笔动画演示与田字格描红', href: 'play/kids/hanzi-trace.html' },
            { icon: '🐻', tag: '英语启蒙', title: '英语磨耳朵', desc: '10 大生活主题共 160 个启蒙英语词听音点图与闪卡', href: 'play/kids/english-kids.html' },
            { icon: '🎀', tag: '美育专注', title: '贴纸画 · 翻牌 · 迷宫', desc: '公主萌宠贴纸场景画、可爱记忆翻牌、帮小兔找萝卜走迷宫', href: 'play/kids/sticker-play.html' },
            { icon: '🎨', tag: '创意绘画', title: '儿童绘画与涂色板', desc: '6 套闭合线稿油漆桶一键填色、彩虹笔与画作保存', href: '../mini/paint/index.html' },
            { icon: '🎹', tag: '音乐启蒙', title: '自由钢琴 & 音乐实验室', desc: '儿歌跟弹教学、彩色旋律积木与画画作曲', href: '../mini/music-lab/index.html' },
            { icon: '⏰', tag: '生活数学', title: '互动认时钟', desc: '拨动时针分针认识整点与半点，带趣味闯关', href: '../mini/clock-fraction/index.html' },
            { icon: '🧩', tag: '动手观察', title: '家庭照片拼图', desc: '可用家里相册照片或内置卡通图做 3×3 轻松拼图', href: '../mini/jigsaw/index.html' },
            { icon: '🔤', tag: '自然拼读', title: '字母与自然拼读', desc: '26 个字母发音与简单拼读启蒙互动', href: '../mini/phonics/index.html' },
            { icon: '🔺', tag: '空间几何', title: '趣味七巧板', desc: '动手拼出小猫、小鸟、房子等可爱几何图案', href: '../mini/tangram/index.html' },
            { icon: '🐾', tag: '观察配对', title: '小朋友连连看', desc: '把相同可爱图案连起来消除，练手眼协调', href: '../mini/kids-match/index.html' }
        ]
    },

    /** 小学学段（1–6 年级，语数英科地全科同步） */
    primary: {
        title: '🎒 小学全科（1–6 年级）',
        desc: '语文古诗拼音 · 分级口算与思维 · 英语听拼 · 地理与科学实验',
        items: [
            { icon: '📜', tag: '小学语文', title: '拼音 · 79古诗 · 成语馆', desc: '声韵调拼读、部编版 79 首必背古诗、218 高频成语与 120 歇后语', href: 'play/primary/chinese.html' },
            { icon: '🧮', tag: '小学数学', title: '分级口算 · 24点 · 思维', desc: '1–6 年级分级口算、巧算 24 点、轴对称画板与鸡兔同笼可视化', href: 'play/primary/math.html' },
            { icon: '📘', tag: '小学英语', title: '人教 PEP 8 册完整词库', desc: '同步三年级上至六年级下全 8 册 851 词（音标闪卡/拼词/听选）', href: 'play/primary/english.html' },
            { icon: '🗺️', tag: '科学地理', title: '中外地理与科学实验', desc: '中国 34 省、世界 24 国首都、太阳系、串并联电路与 30 道科学问答', href: 'play/primary/china-science.html' },
            { icon: '🤖', tag: '编程思维', title: 'Blockly 少儿编程', desc: 'Google 离线中文积木编程，7 大主题循序渐进练逻辑', href: '../mini/blockly-games/play.html' },
            { icon: '🀄', tag: '成语推理', title: '汉兜 · 拼音成语猜词', desc: '从声母、韵母、声调四维线索推理四字成语', href: '../mini/handle/index.html' },
            { icon: '🍕', tag: '分数理解', title: '分数披萨与天平比较', desc: '动手给披萨涂色理解分子分母，直观比较分数大小', href: '../mini/clock-fraction/index.html' },
            { icon: '🔢', tag: '逻辑思维', title: '数独与逻辑谜题馆', desc: '4×4/9×9 数独、数织像素画、点灯与连线逻辑训练', href: '../mini/sudoku/index.html' }
        ]
    },

    /** 初中学段（7–9 年级，古诗文、函数、词库与理化生史地） */
    junior: {
        title: '🎓 初中全科（7–9 年级）',
        desc: '古诗文言 · 函数图像画板 · 核心词拼写 · 理化生史地互动实验',
        items: [
            { icon: '📖', tag: '初中语文', title: '128 古诗文与文言实词', desc: '部编版 7–9 年级 128 篇必背古诗文译注、221 组名句与 60 文言词', href: 'play/junior/chinese.html' },
            { icon: '📈', tag: '初中数学', title: '函数图像实验室', desc: '一次/反比例/二次函数参数滑块实时绘图，直观观察顶点与零点', href: 'play/junior/math-graph.html' },
            { icon: '🎧', tag: '初中英语', title: '人教 PEP 5 册 2642 词', desc: '七年级上至九年级全 5 册同步词汇（带音标）与 96 不规则动词三态', href: 'play/junior/english.html' },
            { icon: '⚗️', tag: '理化生史地', title: '118 元素表 · 物理 · 史地生', desc: '完整 118 号元素周期表、30 方程式配平、44 条中外历史与 30 生化地题', href: 'play/junior/stem-hub.html' },
            { icon: '♟️', tag: '策略脑力', title: '国际象棋 / 中国象棋', desc: '支持人机 AI 与 1v1 联机对弈，锻炼长远局势推演能力', href: '../mini/intl-chess/index.html' },
            { icon: '🧠', tag: '数理逻辑', title: '0h h1 / 0h n0 推理', desc: '纯规则约束推理棋盘，训练严密反证思维', href: '../mini/oh-logic/index.html' }
        ]
    }
};
