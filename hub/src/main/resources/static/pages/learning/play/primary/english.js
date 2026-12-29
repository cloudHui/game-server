/**
 * 小学英语馆主控
 * 职责：按需加载人教版 PEP 小学 3–6 年级全 8 册共 851 词，提供音标闪卡、字母点拼和听音选义
 */
(function () {
    'use strict';

    LearnKit.initPage('primary');

    /** DOM 快捷查询函数 */
    var getEl = LearnKit.el;
    /** 当前选中教材分册的单词列表 [{en, cn, ph, u}] */
    var wordList = [];
    /** 拼词模式当前正在拼写的单词对象 */
    var currentWord = null;
    /** 玩家按顺序已点选的字母字符数组 */
    var pickedLetters = [];
    /** 当前单词打乱后的备选字母按键数组 */
    var shuffledLetters = [];
    /** 已点选的备选按钮下标集合（防止同一字母键被重复点两次） */
    var usedBtnIndexes = [];

    /**
     * 按分册编号加载人教版 PEP 小学词库并刷新闪卡、听选与拼词三个面板
     * @param {string} bookId 分册标识（如 'g3-s1' ~ 'g6-s2'）
     */
    function loadBook(bookId) {
        LearnKit.loadData('primary/en-' + bookId + '.json').then(function (words) {
            wordList = words || [];

            LearnKit.flash(getEl('enFlash'), wordList.map(function (wordItem) {
                return {
                    main: wordItem.en,
                    sub: (wordItem.ph ? wordItem.ph + ' · ' : '') + wordItem.u,
                    back: '中文释义：' + wordItem.cn,
                    speak: wordItem.en,
                    lang: 'en-US'
                };
            }), { lang: 'en-US' });

            LearnKit.quiz(getEl('enQuiz'), {
                stage: 'primary',
                subject: '小学PEP英语',
                cols: 2,
                makeQ: function () {
                    var quizData = LearnKit.pickQuiz(wordList, function (wordItem) {
                        return { val: wordItem.cn, label: wordItem.cn };
                    });
                    return {
                        prompt: quizData.ans.en,
                        sub: (quizData.ans.ph || '') + ' · 听读音选释义',
                        speak: quizData.ans.en,
                        lang: 'en-US',
                        answer: quizData.ans.cn,
                        explain: quizData.ans.en + ' = ' + quizData.ans.cn,
                        options: quizData.options
                    };
                }
            });

            nextSpellWord();
        });
    }

    /**
     * 从当前分册随机抽取一个 3~9 个纯英文字母的单词用于字母块点拼
     */
    function nextSpellWord() {
        var spellableWords = wordList.filter(function (wordItem) {
            return /^[a-zA-Z]{3,9}$/.test(wordItem.en);
        });
        if (!spellableWords.length) return;

        currentWord = MiniKit.pick(spellableWords);
        pickedLetters = [];
        usedBtnIndexes = [];
        shuffledLetters = MiniKit.shuffle(currentWord.en.toLowerCase().split(''));

        getEl('spPrompt').innerHTML =
            '<div class="qz-big">' + currentWord.cn + '</div>' +
            '<div class="qz-sub">' + (currentWord.ph || '') + ' · 点字母拼出单词</div>';
        LearnKit.tip(getEl('spMsg'), '点「听发音」可反复听读音');
        renderSpellBoard();
    }

    /**
     * 绘制当前单词的字母填空槽与下方打乱的字母按键池
     */
    function renderSpellBoard() {
        var slotRow = getEl('spSlots');
        var letterPool = getEl('spPool');
        slotRow.innerHTML = '';
        letterPool.innerHTML = '';

        for (var i = 0; i < currentWord.en.length; i++) {
            var slotNode = document.createElement('span');
            slotNode.className = 'qz-opt';
            slotNode.style.cssText = 'min-height:50px;min-width:44px;padding:6px 10px;font-size:22px;';
            slotNode.textContent = pickedLetters[i] || '_';
            slotRow.appendChild(slotNode);
        }

        shuffledLetters.forEach(function (letter, btnIndex) {
            var letterBtn = LearnKit.btn(letter, 'mc-soft', function () {
                pickedLetters.push(letter);
                usedBtnIndexes.push(btnIndex);
                if (window.MiniSound) MiniSound.beep(540, 0.06);
                renderSpellBoard();
                checkSpellResult();
            });
            letterBtn.style.cssText = 'min-width:48px;height:48px;font-size:20px;font-weight:800;';
            letterBtn.disabled = usedBtnIndexes.indexOf(btnIndex) >= 0;
            letterPool.appendChild(letterBtn);
        });
    }

    /**
     * 当所有字母槽填满后校验拼写是否正确，答对自动换下一词
     */
    function checkSpellResult() {
        if (pickedLetters.length < currentWord.en.length) return;
        var userSpelling = pickedLetters.join('');
        var targetSpelling = currentWord.en.toLowerCase();

        if (userSpelling === targetSpelling) {
            LearnKit.tip(getEl('spMsg'), '🎉 拼写完全正确：' + currentWord.en + '！', 'ok');
            LearnKit.addDone('primary', '英语拼词');
            LearnKit.cheer(5, '拼词小能手！');
            LearnKit.say(currentWord.en, 'en-US');
            setTimeout(nextSpellWord, 1000);
        } else {
            LearnKit.tip(getEl('spMsg'), '拼成了 ' + userSpelling + '，点「重写」再试一次！', 'warn');
            LearnKit.addWrong('primary', '小学英语拼写', currentWord.cn, currentWord.en);
        }
    }

    getEl('spSpeak').onclick = function () { if (currentWord) LearnKit.say(currentWord.en, 'en-US'); };
    getEl('spReset').onclick = function () { pickedLetters = []; usedBtnIndexes = []; renderSpellBoard(); };
    getEl('spSkip').onclick = nextSpellWord;
    getEl('enTheme').onchange = function (event) { loadBook(event.target.value); };

    LearnKit.bindTabs('.mc-tabs .mc-tab');

    // 加载 8 册目录索引并默认打开三年级上册
    LearnKit.loadData('primary/en-index.json').then(function (bookIndex) {
        LearnKit.fillSelect(getEl('enTheme'), bookIndex,
            function (b) { return b.id; },
            function (b) { return 'PEP ' + b.name + ' (' + b.count + '词)'; });
        if (bookIndex.length) loadBook(bookIndex[0].id);
    });

    // 挂载小学核心日常句型闪卡与基础语法单选
    LearnKit.loadData('primary/en-grammar.json').then(function (data) {
        var sentences = (data && data.sentences) || [];
        var grammar = (data && data.grammar) || [];
        BankRunner.mountEnPhrases(getEl('enSentFlash'), sentences, '全部核心句型 (' + sentences.length + '句)', '场景');
        BankRunner.mountChoiceBank(getEl('enGramQuiz'), {
            stage: 'primary',
            subject: '小学英语语法',
            items: grammar,
            cols: 2,
            allLabel: '全部语法题 (' + grammar.length + '题)'
        });
    });
})();
