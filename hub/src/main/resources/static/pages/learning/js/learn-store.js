/**
 * 成长学习乐园本地记录、每日打卡、错题本与语音鼓励模块
 * 职责：管理本机练习次数、每日练习打卡、错题本增删查、语音播报，并在变更时联动 LearnSync 自动云同步
 * 同时挂载在 window.LearnStore 与 window.LearnKit 上，方便各学习页统一调用
 */
(function (win) {
    'use strict';

    /** 本地缓存键：本机错题本列表（JSON 数组） */
    var WRONG_BOOK_KEY = 'learn_wrongs_v2';
    /** 本地缓存键：各模块累计完成练习次数映射表 */
    var DONE_COUNT_KEY = 'learn_done_v2';
    /** 本地缓存键：每日练习打卡次数映射表（yyyy-MM-dd -> count） */
    var DAILY_COUNT_KEY = 'learn_daily_v2';
    /** 本地缓存键：家长自定义听写与题单列表（JSON 数组） */
    var CUSTOM_DECKS_KEY = 'learn_decks_v2';
    /** 本地缓存键：宝宝星星贴纸墙数据（scene/owned/placed） */
    var STICKERS_KEY = 'learn_stickers_v2';
    /** 本地缓存键：语音静音标记（'1' 表示静音，'0' 表示开启） */
    var VOICE_MUTE_KEY = 'learn_mute_v2';
    /** 错题本最多保留的条数，避免本地缓存无限膨胀 */
    var MAX_WRONG_ITEMS = 60;

    /**
     * 安全读取本地 JSON 缓存，解析失败时返回默认值
     * @param {string} storageKey 缓存键名
     * @param {any} fallback 默认兜底值
     * @returns {any} 反序列化后的对象或兜底值
     */
    function readJson(storageKey, fallback) {
        try {
            var rawText = MiniKit.get(storageKey, '');
            return rawText ? JSON.parse(rawText) : fallback;
        } catch (err) {
            return fallback;
        }
    }

    /**
     * 安全写入 JSON 对象到本地缓存
     * @param {string} storageKey 缓存键名
     * @param {any} value 待保存的数据对象
     */
    function writeJson(storageKey, value) {
        try { MiniKit.set(storageKey, JSON.stringify(value)); } catch (err) {}
    }

    /**
     * 将日期对象格式化为本地 yyyy-MM-dd 键值
     * @param {Date} date 日期对象
     * @returns {string} 日期字符串
     */
    function formatDateKey(date) {
        var m = date.getMonth() + 1;
        var d = date.getDate();
        return date.getFullYear() + '-' + (m < 10 ? '0' + m : m) + '-' + (d < 10 ? '0' + d : d);
    }

    /**
     * 若云同步模块已挂载则触发防抖上报
     * @param {boolean} [replaceWrongs=false] 是否包含错题删除操作
     * @param {boolean} [replaceDecks=false] 是否包含家长题单编辑/删除操作
     * @param {boolean} [replaceStickers=false] 是否包含贴纸墙摆放变更
     */
    function triggerSync(replaceWrongs, replaceDecks, replaceStickers) {
        if (win.LearnSync && typeof win.LearnSync.schedulePush === 'function') {
            win.LearnSync.schedulePush(!!replaceWrongs, !!replaceDecks, !!replaceStickers);
        }
    }

    /**
     * 判断当前语音播报是否处于开启状态
     * @returns {boolean} true 表示允许朗读，false 表示已静音
     */
    function isVoiceOn() {
        return MiniKit.get(VOICE_MUTE_KEY, '0') !== '1';
    }

    /**
     * 切换全局语音静音状态；切为静音时立即停止正在朗读的声音
     * @returns {boolean} 切换后的语音开启状态
     */
    function toggleVoice() {
        var nextEnabled = !isVoiceOn();
        MiniKit.set(VOICE_MUTE_KEY, nextEnabled ? '0' : '1');
        if (!nextEnabled && win.speechSynthesis) {
            try { win.speechSynthesis.cancel(); } catch (err) {}
        }
        return nextEnabled;
    }

    /**
     * 播放中/英文离线朗读语音（自动受静音开关控制）
     * @param {string} text 待朗读的文案
     * @param {string} [lang='zh-CN'] 语音语言代码，如 'zh-CN' 或 'en-US'
     */
    function say(text, lang) {
        if (!isVoiceOn()) return;
        MiniKit.speak(text, lang || 'zh-CN');
    }

    /**
     * 记录一次练习完成足迹（同步累计模块次数与今日打卡次数）
     * @param {string} stage 学段标识（kids / primary / junior）
     * @param {string} subject 模块或科目名称
     */
    function addDone(stage, subject) {
        var doneMap = readJson(DONE_COUNT_KEY, {});
        var recordKey = stage + ':' + subject;
        doneMap[recordKey] = (doneMap[recordKey] || 0) + 1;
        writeJson(DONE_COUNT_KEY, doneMap);

        var dailyMap = readJson(DAILY_COUNT_KEY, {});
        var today = formatDateKey(new Date());
        dailyMap[today] = (dailyMap[today] || 0) + 1;
        writeJson(DAILY_COUNT_KEY, dailyMap);
        triggerSync(false);
    }

    /**
     * 统计本机全部学习模块累计完成的练习总次数
     * @returns {number} 累计完成次数
     */
    function getDoneCount() {
        var doneMap = readJson(DONE_COUNT_KEY, {});
        var totalCount = 0;
        Object.keys(doneMap).forEach(function (recordKey) {
            totalCount += doneMap[recordKey] || 0;
        });
        return totalCount;
    }

    /**
     * 统计今日与近 7 天的练习次数汇总（供首页家长概况展示）
     * @returns {{todayCount: number, weekCount: number, activeDays7d: number}} 近期打卡统计
     */
    function getRecentStats() {
        var dailyMap = readJson(DAILY_COUNT_KEY, {});
        var now = new Date();
        var todayCount = dailyMap[formatDateKey(now)] || 0;
        var weekCount = 0;
        var activeDays7d = 0;
        for (var i = 0; i < 7; i++) {
            var d = new Date(now.getFullYear(), now.getMonth(), now.getDate() - i);
            var v = dailyMap[formatDateKey(d)] || 0;
            weekCount += v;
            if (v > 0) activeDays7d++;
        }
        return { todayCount: todayCount, weekCount: weekCount, activeDays7d: activeDays7d };
    }

    /**
     * 记录一条错题到本机错题本（自动按题干+答案去重，最新排在前面）
     * @param {string} stage 学段标识
     * @param {string} subject 所属学科或练习模块名
     * @param {string} question 题干摘要
     * @param {string} answer 参考正确答案
     */
    function addWrong(stage, subject, question, answer) {
        var wrongList = readJson(WRONG_BOOK_KEY, []);
        var exists = wrongList.some(function (item) {
            return item.q === question && item.ans === answer;
        });
        if (!exists) {
            wrongList.unshift({ stage: stage, subject: subject, q: question, ans: answer });
            if (wrongList.length > MAX_WRONG_ITEMS) wrongList.pop();
            writeJson(WRONG_BOOK_KEY, wrongList);
            triggerSync(false);
        }
    }

    /**
     * 读取本机全部待巩固错题列表
     * @returns {Array<{stage: string, subject: string, q: string, ans: string}>} 错题数组
     */
    function getWrongs() {
        return readJson(WRONG_BOOK_KEY, []);
    }

    /**
     * 按索引移除一条已掌握的错题，并通知云端覆盖同步删除状态
     * @param {number} index 错题在列表中的下标
     */
    function removeWrong(index) {
        var wrongList = readJson(WRONG_BOOK_KEY, []);
        wrongList.splice(index, 1);
        writeJson(WRONG_BOOK_KEY, wrongList);
        triggerSync(true);
    }

    /**
     * 读取本机与云端同步的家长自定义听写题单列表
     * @returns {Array<Object>} 自定义题单数组
     */
    function getDecks() {
        return readJson(CUSTOM_DECKS_KEY, []);
    }

    /**
     * 保存家长自定义听写题单列表并立即触发云端覆盖同步
     * @param {Array<Object>} decks 题单数组
     */
    function saveDecks(decks) {
        writeJson(CUSTOM_DECKS_KEY, Array.isArray(decks) ? decks : []);
        triggerSync(false, true, false);
    }

    /**
     * 读取宝宝星星贴纸墙数据（场景、已解锁贴纸与墙面摆放）
     * @returns {{scene: string, owned: Array<string>, placed: Array<Object>}} 贴纸墙对象
     */
    function getStickers() {
        var raw = readJson(STICKERS_KEY, null) || {};
        return {
            scene: raw.scene || 'castle',
            owned: Array.isArray(raw.owned) ? raw.owned : [],
            placed: Array.isArray(raw.placed) ? raw.placed : []
        };
    }

    /**
     * 保存宝宝星星贴纸墙并触发云同步
     * @param {Object} wall 贴纸墙对象
     */
    function saveStickers(wall) {
        writeJson(STICKERS_KEY, wall || { scene: 'castle', owned: [], placed: [] });
        triggerSync(false, false, true);
    }

    /**
     * 导出当前完整学习快照供 LearnSync 上传云端合并
     * @returns {{done: Object, wrongs: Array, daily: Object, decks: Array, stickers: Object}} 快照对象
     */
    function getSnapshot() {
        return {
            done: readJson(DONE_COUNT_KEY, {}),
            wrongs: readJson(WRONG_BOOK_KEY, []),
            daily: readJson(DAILY_COUNT_KEY, {}),
            decks: readJson(CUSTOM_DECKS_KEY, []),
            stickers: getStickers()
        };
    }

    /**
     * 将云端合并后的最新快照写回本机缓存
     * @param {Object} cloudData 服务端返回的合并数据 {done, wrongs, daily, decks, stickers}
     */
    function applyCloudSnapshot(cloudData) {
        if (!cloudData || typeof cloudData !== 'object') return;
        if (cloudData.done && typeof cloudData.done === 'object') writeJson(DONE_COUNT_KEY, cloudData.done);
        if (Array.isArray(cloudData.wrongs)) writeJson(WRONG_BOOK_KEY, cloudData.wrongs);
        if (cloudData.daily && typeof cloudData.daily === 'object') writeJson(DAILY_COUNT_KEY, cloudData.daily);
        if (Array.isArray(cloudData.decks)) writeJson(CUSTOM_DECKS_KEY, cloudData.decks);
        if (cloudData.stickers && typeof cloudData.stickers === 'object') writeJson(STICKERS_KEY, cloudData.stickers);
    }

    /**
     * 播放答对鼓励音效，每满 5 题触发一次撒花表扬弹窗
     * @param {number} starCount 当前累计答对题数
     * @param {string} [title='太棒啦！'] 撒花表扬标题
     */
    function cheer(starCount, title) {
        if (win.MiniSound) MiniSound.pop();
        if (starCount > 0 && starCount % 5 === 0 && win.MiniCelebrate) {
            MiniCelebrate.play({
                tone: 'success',
                title: title || '太棒啦！',
                note: '已经答对 ' + starCount + ' 题！'
            });
        }
    }

    /** 暴露独立存储与语音模块 */
    var storeApi = {
        say: say,
        isVoiceOn: isVoiceOn,
        toggleVoice: toggleVoice,
        addDone: addDone,
        getDoneCount: getDoneCount,
        getRecentStats: getRecentStats,
        addWrong: addWrong,
        getWrongs: getWrongs,
        removeWrong: removeWrong,
        getDecks: getDecks,
        saveDecks: saveDecks,
        getStickers: getStickers,
        saveStickers: saveStickers,
        getSnapshot: getSnapshot,
        applyCloudSnapshot: applyCloudSnapshot,
        cheer: cheer
    };

    win.LearnStore = storeApi;

    // 同步挂载到 LearnKit，让业务页面保持简洁统一的 LearnKit.xxx 调用方式
    if (win.LearnKit) {
        Object.keys(storeApi).forEach(function (methodName) {
            win.LearnKit[methodName] = storeApi[methodName];
        });
    }
})(window);
