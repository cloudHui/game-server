package com.cloud.hub.web.minigame;

import java.util.HashMap;
import java.util.Map;

/**
 * 1v1 棋类对战引擎轻量基类。
 * <p>
 * 收敛游戏名、阵营名、整参解析与通用结果 Map 构造，减少各棋类引擎的重复样板代码。
 */
public abstract class BoardEngine implements MiniGameEngine {

    /** 游戏标识名 */
    private final String game;

    /** 先手方（A 方）名称 */
    private final String sideA;

    /** 后手方（B 方）名称 */
    private final String sideB;

    /**
     * 构造棋类引擎基类。
     *
     * @param game  游戏标识名（如 "reversi"）
     * @param sideA 先手方名称（如 "black"）
     * @param sideB 后手方名称（如 "white"）
     */
    protected BoardEngine(String game, String sideA, String sideB) {
        this.game = game;
        this.sideA = sideA;
        this.sideB = sideB;
    }

    @Override
    public String gameName() {
        return game;
    }

    @Override
    public String sideAName() {
        return sideA;
    }

    @Override
    public String sideBName() {
        return sideB;
    }

    /**
     * 从客户端参数 Map 安全读取整数参数。
     *
     * @param data 参数 Map
     * @param key  字段名
     * @return 整数值，缺失或非数字时返回 null
     */
    protected static Integer intArg(Map<String, Object> data, String key) {
        Object val = data == null ? null : data.get(key);
        return (val instanceof Number) ? ((Number) val).intValue() : null;
    }

    /**
     * 快速构造轻量键值对 Map（参数须成对传入 key, value）。
     *
     * @param kv 交替排列的键值序列
     * @return 新建的可变 HashMap
     */
    protected static Map<String, Object> mapOf(Object... kv) {
        Map<String, Object> m = new HashMap<>(kv.length);
        for (int i = 0; i + 1 < kv.length; i += 2) {
            m.put(String.valueOf(kv[i]), kv[i + 1]);
        }
        return m;
    }

    /**
     * 构造统一格式的终局结果 Map。
     *
     * @param winner 胜方标识（颜色编号或阵营字符串）
     * @param reason 终局说明文本
     * @return 含 winner、finished、reason 字段的 Map
     */
    protected static Map<String, Object> endMap(Object winner, String reason) {
        return mapOf("winner", winner, "finished", true, "reason", reason);
    }
}
