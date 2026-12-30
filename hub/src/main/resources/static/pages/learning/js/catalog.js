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
        desc: '大图标 · 语音陪伴 · 绘本故事/国学儿歌/幼小衔接拼音全覆盖',
        items: [
            { icon: '🔤', tag: '自然拼读', title: '26字母自然拼读与描红', desc: 'A–Z 大小写点读与例词、四线三格字母描红、30 组 CVC 拼读小火车与 ABC 字母歌', href: 'play/kids/phonics-park.html' },
            { icon: '📚', tag: '英文绘本', title: '英文分级绘本与童谣', desc: '24 篇 RAZ AA–B 双语分级绘本（纯英/双语/隐中文切换+问答）与 16 首英文童谣', href: 'play/kids/en-story.html' },
            { icon: '🫧', tag: '英语趣玩', title: '戳泡泡 · 公主换装 · 小店', desc: '听音戳彩色词汇泡泡、双语公主换装打扮、小熊双语点单小店边玩边说英语', href: 'play/kids/en-play.html' },
            { icon: '✨', tag: '趣味启蒙', title: '连点成画与节奏拍拍乐', desc: '10 幅数字/字母连点成画自动上色 + 6 首经典儿歌 3 轨彩色小鼓节奏游戏', href: 'play/kids/fun-arcade.html' },
            { icon: '🏅', tag: '激励收藏', title: '宝宝星星贴纸墙', desc: '学习集星抽 24 枚独角兽/公主/萌宠贴纸，自由装扮 3 大梦幻场景（云同步）', href: 'play/kids/sticker-wall.html' },
            { icon: '📖', tag: '听读绘本', title: '睡前故事与国学儿歌', desc: '36 篇睡前童话好习惯故事（逐句连读+问答）与 36 篇儿歌/三字经/弟子规/节气歌', href: 'play/kids/story-rhyme.html' },
            { icon: '🔤', tag: '幼小衔接', title: '63 拼音看图点读园', desc: '23 声母 + 24 韵母 + 16 整体认读，象形口诀、标准跟读与听音闯关', href: 'play/kids/pinyin-kids.html' },
            { icon: '🌈', tag: '认知习惯', title: '认知 · 情绪 · 自然百科', desc: '10色8形配对、80物找不同、垃圾分类、安全习惯与 60 道情绪/自然百科', href: 'play/kids/cognition.html' },
            { icon: '🐻', tag: '英语启蒙', title: '英语磨耳朵与亲子口语', desc: '16 大生活主题 256 词看图跟读/听音点图 + 80 句日常亲子英语口语', href: 'play/kids/english-kids.html' },
            { icon: '✍️', tag: '识字描红', title: '象形识字与笔顺描红', desc: '299 个幼小衔接高频字朗读、标准逐笔动画演示与田字格描红', href: 'play/kids/hanzi-trace.html' },
            { icon: '🍓', tag: '趣味数学', title: '宝宝趣味数学', desc: '喂小动物数数(1–15)、水果实物加减、彩色珍珠串珠找规律', href: 'play/kids/math-fun.html' },
            { icon: '✏️', tag: '家长定制', title: '家长自定义听写题单', desc: '粘贴生字/单词一键生成语音听写、翻面闪卡与 4 选 1 闯关（云同步）', href: 'play/custom-deck.html' },
            { icon: '🎀', tag: '美育专注', title: '贴纸画 · 翻牌 · 迷宫', desc: '公主萌宠贴纸场景画、可爱记忆翻牌、帮小兔找萝卜走迷宫', href: 'play/kids/sticker-play.html' },
            { icon: '🎨', tag: '创意绘画', title: '儿童绘画与涂色板', desc: '6 套闭合线稿油漆桶一键填色、彩虹笔与画作保存', href: '../mini/paint/index.html' },
            { icon: '🎹', tag: '音乐启蒙', title: '自由钢琴 & 音乐实验室', desc: '儿歌跟弹教学、彩色旋律积木与画画作曲', href: '../mini/music-lab/index.html' },
            { icon: '⏰', tag: '生活数学', title: '互动认时钟', desc: '拨动时针分针认识整点与半点，带趣味闯关', href: '../mini/clock-fraction/index.html' },
            { icon: '🧩', tag: '动手观察', title: '家庭照片拼图', desc: '可用家里相册照片或内置卡通图做 3×3 轻松拼图', href: '../mini/jigsaw/index.html' },
            { icon: '🔺', tag: '空间几何', title: '趣味七巧板', desc: '动手拼出小猫、小鸟、房子等可爱几何图案', href: '../mini/tangram/index.html' },
            { icon: '🐾', tag: '观察配对', title: '小朋友连连看', desc: '把相同可爱图案连起来消除，练手眼协调', href: '../mini/kids-match/index.html' }
        ]
    },

    /** 小学学段（1–6 年级，语数英科地全科同步） */
    primary: {
        title: '🎒 小学全科（1–6 年级）',
        desc: '语文古诗字词病句 · 分级口算与应用思维 · PEP 词库句型语法 · 科学地理',
        items: [
            { icon: '📜', tag: '小学语文', title: '拼音 · 79古诗 · 字词病句', desc: '拼读工坊、部编 79 必背古诗、218 成语/120 歇后语 + 120 道易错字/多音字/修辞病句', href: 'play/primary/chinese.html' },
            { icon: '🧮', tag: '小学数学', title: '口算 · 24点 · 应用思维', desc: '1–6 年级分级口算、巧算 24 点、鸡兔同笼与 90 道分专题应用思维题（带解析）', href: 'play/primary/math.html' },
            { icon: '📘', tag: '小学英语', title: 'PEP 8册 · 句型与语法', desc: '同步 3–6 年级 8 册 851 词（闪卡/拼词/听选）+ 48 核心句型与 48 语法题', href: 'play/primary/english.html' },
            { icon: '🗺️', tag: '科学地理', title: '中外地理与科学实验', desc: '中国 34 省、世界 48 国首都、太阳系、电路实验与 66 道科学节气问答', href: 'play/primary/china-science.html' },
            { icon: '✏️', tag: '家长听写', title: '每日生字与单词听写', desc: '家长自定义听写题单，自动定时语音报词、一键核对与错题归集（跨端同步）', href: 'play/custom-deck.html' },
            { icon: '🤖', tag: '编程思维', title: 'Blockly 少儿编程', desc: 'Google 离线中文积木编程，7 大主题循序渐进练逻辑', href: '../mini/blockly-games/play.html' },
            { icon: '🀄', tag: '成语推理', title: '汉兜 · 拼音成语猜词', desc: '从声母、韵母、声调四维线索推理四字成语', href: '../mini/handle/index.html' },
            { icon: '🍕', tag: '分数理解', title: '分数披萨与天平比较', desc: '动手给披萨涂色理解分子分母，直观比较分数大小', href: '../mini/clock-fraction/index.html' },
            { icon: '🔢', tag: '逻辑思维', title: '数独与逻辑谜题馆', desc: '4×4/9×9 数独、数织像素画、点灯与连线逻辑训练', href: '../mini/sudoku/index.html' }
        ]
    },

    /** 初中学段（7–9 年级，古诗文、函数题库、词库语法与理化生史地） */
    junior: {
        title: '🎓 初中全科（7–9 年级）',
        desc: '古诗文言 · 函数与中考公式题库 · PEP 词库与语法 · 理化生史地全专题',
        items: [
            { icon: '📖', tag: '初中语文', title: '128 古诗文与文言实词', desc: '部编版 7–9 年级 128 篇必背古诗文译注、221 组名句与 60 文言实词', href: 'play/junior/chinese.html' },
            { icon: '📈', tag: '初中数学', title: '函数画板 · 公式与中考题', desc: '一次/反比例/二次函数实时绘图 + 24 条核心公式卡与 40 道中考分类专题', href: 'play/junior/math-graph.html' },
            { icon: '🎧', tag: '初中英语', title: '2642词 · 短语与中考语法', desc: '人教 7–9 年级 5 册全词库、96 不规则动词 + 40 高频短语与 30 中考语法题', href: 'play/junior/english.html' },
            { icon: '⚗️', tag: '理化生史地', title: '理化公式 · 84历史 · 60生地', desc: '118 元素表、60 化学方程式与检验速查、物理公式/题库、84 条历史轴与 60 生地题', href: 'play/junior/stem-hub.html' },
            { icon: '✏️', tag: '自建词本', title: '家长/自建背诵听写单', desc: '自定义文言词、英语短语或考点卡片，自动云同步随时复习', href: 'play/custom-deck.html' },
            { icon: '♟️', tag: '策略脑力', title: '国际象棋 / 中国象棋', desc: '支持人机 AI 与 1v1 联机对弈，锻炼长远局势推演能力', href: '../mini/intl-chess/index.html' },
            { icon: '🧠', tag: '数理逻辑', title: '0h h1 / 0h n0 推理', desc: '纯规则约束推理棋盘，训练严密反证思维', href: '../mini/oh-logic/index.html' }
        ]
    }
};
