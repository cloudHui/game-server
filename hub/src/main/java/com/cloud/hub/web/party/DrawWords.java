package com.cloud.hub.web.party;

import java.util.concurrent.ThreadLocalRandom;

/**
 * 你画我猜内置家庭词库（老少皆宜，易画易猜）。
 */
public final class DrawWords {

    /** 精选 60 个适合家庭老少同乐的画词 */
    private static final String[] WORDS = {
            "太阳", "月亮", "星星", "彩虹", "雨伞", "雪人", "火山", "瀑布", "仙人掌", "向日葵",
            "西瓜", "草莓", "香蕉", "葡萄", "汉堡", "蛋糕", "饺子", "冰淇淋", "棒棒糖", "苹果",
            "小猫", "小狗", "熊猫", "大象", "长颈鹿", "企鹅", "兔子", "乌龟", "鲸鱼", "蝴蝶",
            "飞机", "火箭", "火车", "帆船", "自行车", "消防车", "热气球", "潜水艇", "汽车", "风筝",
            "房子", "城堡", "帐篷", "灯塔", "摩天轮", "电脑", "手机", "闹钟", "眼镜", "书包",
            "足球", "篮球", "羽毛球", "钢琴", "吉他", "皇冠", "宝剑", "圣诞树", "机器人", "宇航员"
    };

    private DrawWords() {
    }

    /**
     * 随机抽取一个画词。
     *
     * @return 中文词条
     */
    public static String pick() {
        return WORDS[ThreadLocalRandom.current().nextInt(WORDS.length)];
    }
}
