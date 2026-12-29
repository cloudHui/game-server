/**
 * 小学语文拼音拼读工坊模块（声母 × 韵母组合拼读与常见汉字示例）
 * 挂载在 window.PinyinLab，供 primary/chinese.js 调用初始化
 */
window.PinyinLab = (function () {
    'use strict';

    /** 汉语拼音 23 个常用声母列表 */
    var INITIAL_LIST = ['b','p','m','f','d','t','n','l','g','k','h','j','q','x','zh','ch','sh','r','z','c','s','y','w'];

    /** 汉语拼音 17 个常用韵母列表 */
    var FINAL_LIST = ['a','o','e','i','u','ü','ai','ei','ao','ou','an','en','in','ang','eng','ing','ong'];

    /** 常见声韵组合对应的低年级汉字例字映射表 <拼音键, 常见汉字> */
    var EXAMPLE_CHAR_MAP = {
        ba:'爸、八、把',pa:'爬、怕',ma:'妈、马、麻',fa:'发、法',da:'大、打',ta:'他、塔',na:'拿、那',la:'拉、辣',
        ga:'嘎',ka:'卡',ha:'哈',bo:'波、伯',po:'坡、破',mo:'摸、磨',fo:'佛',de:'的、得',ne:'呢',le:'乐、了',
        ge:'哥、歌',ke:'科、课',he:'河、和',bi:'笔、比',pi:'皮、批',mi:'米、蜜',di:'地、弟',ti:'梯、提',
        ni:'你、泥',li:'梨、力',ji:'鸡、机',qi:'七、气',xi:'西、喜',bu:'不、布',pu:'扑、葡',mu:'木、母',
        fu:'父、福',du:'读、肚',tu:'兔、土',lu:'路、鹿',gu:'鼓、古',ku:'哭、苦',hu:'虎、湖',zhu:'猪、竹',
        chu:'出、初',shu:'书、树',ru:'入、如',zu:'足、祖',su:'素、速',yi:'一、衣',wu:'五、屋',yu:'鱼、雨',
        bai:'白、百',pai:'拍、排',mai:'买、卖',dai:'带、代',tai:'太、台',lai:'来',kai:'开',hai:'海、孩',
        bao:'包、宝',pao:'跑、泡',mao:'猫、帽',dao:'刀、道',tao:'桃、逃',lao:'老、劳',gao:'高、告',hao:'好、号',
        ban:'班、半',man:'慢、满',fan:'饭、翻',dan:'蛋、单',nan:'南、男',lan:'蓝、篮',kan:'看',han:'汉、汗',
        bang:'帮、棒',fang:'房、放',tang:'糖、汤',lang:'狼、浪',ming:'明、名',ting:'听、停',xing:'星、行',
        qing:'青、晴',dong:'东、冬',tong:'同、童',long:'龙',gong:'公、工',hong:'红、虹',zhong:'中、钟'
    };

    /** 当前选中的声母 */
    var currentInitial = 'b';
    /** 当前选中的韵母 */
    var currentFinal = 'a';

    /**
     * 查找当前声韵母组合的例字并刷新展示区与语音朗读
     */
    function updateDisplay() {
        var lookupKey = currentInitial + currentFinal.replace('ü', 'u');
        var exampleChars = EXAMPLE_CHAR_MAP[lookupKey] || EXAMPLE_CHAR_MAP[currentFinal];
        LearnKit.el('pyResult').innerHTML =
            '<div class="fl-main">' + currentInitial + currentFinal + '</div>' +
            '<div class="fl-sub">' + (exampleChars ? '常见汉字：' + exampleChars : '试试换个声母或韵母组合拼拼看！') + '</div>';
        if (exampleChars) LearnKit.say(exampleChars.split('、')[0]);
    }

    /**
     * 渲染声母、韵母按键并绑定朗读事件
     */
    function init() {
        var initialBox = LearnKit.el('pyIni');
        var finalBox = LearnKit.el('pyFin');

        INITIAL_LIST.forEach(function (initial) {
            initialBox.appendChild(LearnKit.btn(initial, 'mc-soft', function () {
                currentInitial = initial;
                updateDisplay();
            }));
        });
        FINAL_LIST.forEach(function (finalSound) {
            finalBox.appendChild(LearnKit.btn(finalSound, 'mc-soft', function () {
                currentFinal = finalSound;
                updateDisplay();
            }));
        });
        LearnKit.el('pySpeak').onclick = function () {
            var exampleChars = EXAMPLE_CHAR_MAP[currentInitial + currentFinal.replace('ü', 'u')];
            LearnKit.say(exampleChars ? exampleChars.split('、')[0] : (currentInitial + currentFinal));
        };
        updateDisplay();
    }

    return { init: init };
})();
