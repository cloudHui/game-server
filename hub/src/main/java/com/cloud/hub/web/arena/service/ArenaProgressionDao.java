package com.cloud.hub.web.arena.service;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * 剑气除魔养成突破子域数据访问对象（神装精炼 / 九天雷劫渡劫 / 虚空秘境）。
 * <p>
 * 将中后期养成系统的数据库读写与数值校验从 {@link ArenaDao} 分离，保持主 DAO 简洁易读。
 *
 * @author cloud
 */
final class ArenaProgressionDao {

    /**
     * 读取玩家全部神装部位及其强化后的属性加成。
     *
     * @param c   数据库连接
     * @param uid 玩家唯一 ID
     * @return 按槽位索引的神装属性映射表
     * @throws SQLException 查询失败时抛出
     */
    Map<String, Object> readGears(Connection c, long uid) throws SQLException {
        Map<String, Object> gears = new LinkedHashMap<>();
        try (PreparedStatement p = c.prepareStatement(
                "SELECT slot, gear_id, level FROM arena_gear WHERE user_id=?")) {
            p.setLong(1, uid);
            try (ResultSet r = p.executeQuery()) {
                while (r.next()) {
                    String slot = r.getString("slot");
                    Map<String, Object> gear = new LinkedHashMap<>();
                    gear.put("slot", slot);
                    gear.put("name", r.getString("gear_id"));
                    int level = r.getInt("level");
                    gear.put("level", level);
                    fillGearStats(slot, level, gear);
                    gears.put(slot, gear);
                }
            }
        }
        return gears;
    }

    /**
     * 执行神装精炼打造，扣除灵币与背包精炼石并提升装备强化等级。
     *
     * @param dao  主 DAO（用于扣除基础货币）
     * @param c    数据库连接
     * @param uid  玩家唯一 ID
     * @param slot 装备槽位（weapon / armor / helmet / talisman）
     * @throws SQLException 读写失败时抛出
     */
    void refineGear(ArenaDao dao, Connection c, long uid, String slot) throws SQLException {
        int level;
        try (PreparedStatement p = c.prepareStatement(
                "SELECT level FROM arena_gear WHERE user_id=? AND slot=?")) {
            p.setLong(1, uid);
            p.setString(2, slot);
            try (ResultSet r = p.executeQuery()) {
                if (!r.next()) {
                    throw new IllegalArgumentException("未找到该部位装备");
                }
                level = r.getInt(1);
            }
        }
        if (level >= 15) {
            throw new IllegalArgumentException("该装备已达到最高精炼强化等级 (15级)");
        }
        int coinCost = (level + 1) * 300;
        int stoneCost = Math.max(1, (level + 1) / 2);

        dao.spend(c, uid, "coins", coinCost);
        String deductItemSql = "UPDATE arena_item SET quantity=quantity-? WHERE user_id=? AND item_id='refine_stone' AND quantity>=?";
        try (PreparedStatement p = c.prepareStatement(deductItemSql)) {
            p.setInt(1, stoneCost);
            p.setLong(2, uid);
            p.setInt(3, stoneCost);
            if (p.executeUpdate() != 1) {
                throw new IllegalArgumentException("精炼石不足，还需 " + stoneCost + " 块精炼石 (可前往无尽书阁炼制)");
            }
        }
        try (PreparedStatement p = c.prepareStatement(
                "UPDATE arena_gear SET level=level+1 WHERE user_id=? AND slot=?")) {
            p.setLong(1, uid);
            p.setString(2, slot);
            p.executeUpdate();
        }
    }

    /**
     * 执行九天雷劫渡劫试炼以突破大境界。
     *
     * @param dao 主 DAO（用于扣除灵液）
     * @param c   数据库连接
     * @param uid 玩家唯一 ID
     * @throws SQLException 读写失败时抛出
     */
    void tribulate(ArenaDao dao, Connection c, long uid) throws SQLException {
        int currentLevel = 0;
        try (PreparedStatement p = c.prepareStatement(
                "SELECT tribulation_level FROM arena_player WHERE user_id=?")) {
            p.setLong(1, uid);
            try (ResultSet r = p.executeQuery()) {
                if (r.next()) {
                    currentLevel = r.getInt(1);
                }
            }
        }
        if (currentLevel >= 6) {
            throw new IllegalArgumentException("已臻飞升真仙之境，功德圆满");
        }

        int maxRank = 0;
        try (PreparedStatement p = c.prepareStatement(
                "SELECT MAX(rank) FROM arena_hero WHERE user_id=?")) {
            p.setLong(1, uid);
            try (ResultSet r = p.executeQuery()) {
                if (r.next()) {
                    maxRank = r.getInt(1);
                }
            }
        }
        int reqRank = (currentLevel + 1) * 4;
        if (maxRank < reqRank) {
            throw new IllegalArgumentException("主修仙侣境界未稳，需达到 " + reqRank + " 阶方可引动九天雷劫");
        }

        dao.spend(c, uid, "liquid", (currentLevel + 1) * 2500L);
        if (currentLevel >= 1) {
            String deductPillSql = "UPDATE arena_item SET quantity=quantity-? WHERE user_id=? AND item_id='pill' AND quantity>=?";
            try (PreparedStatement p = c.prepareStatement(deductPillSql)) {
                p.setInt(1, currentLevel);
                p.setLong(2, uid);
                p.setInt(3, currentLevel);
                if (p.executeUpdate() != 1) {
                    throw new IllegalArgumentException(
                            "缺少聚元灵丹护体，还需 " + currentLevel + " 颗炼气丹抵御雷劫 (可前往书阁炼制)");
                }
            }
        }
        try (PreparedStatement p = c.prepareStatement(
                "UPDATE arena_player SET tribulation_level=tribulation_level+1 WHERE user_id=?")) {
            p.setLong(1, uid);
            p.executeUpdate();
        }
    }

    /**
     * 虚空秘境逐层闯关并发放层数奖励。
     *
     * @param dao 主 DAO（用于发放灵液与灵石）
     * @param c   数据库连接
     * @param uid 玩家唯一 ID
     * @throws SQLException 读写失败时抛出
     */
    void voidClimb(ArenaDao dao, Connection c, long uid) throws SQLException {
        int cleared = 0;
        try (PreparedStatement p = c.prepareStatement(
                "SELECT void_cleared FROM arena_player WHERE user_id=?")) {
            p.setLong(1, uid);
            try (ResultSet r = p.executeQuery()) {
                if (r.next()) {
                    cleared = r.getInt(1);
                }
            }
        }
        if (cleared >= 100) {
            throw new IllegalArgumentException("已臻虚空幻境第 100 层巅峰！");
        }
        int nextFloor = cleared + 1;
        dao.reward(c, uid, "liquid", nextFloor * 150L);
        dao.reward(c, uid, "stones", 20L);
        try (PreparedStatement p = c.prepareStatement(
                "UPDATE arena_player SET void_cleared=void_cleared+1 WHERE user_id=?")) {
            p.setLong(1, uid);
            p.executeUpdate();
        }
    }

    /**
     * 追加虚空秘境气运 Buff。
     *
     * @param c      数据库连接
     * @param uid    玩家唯一 ID
     * @param buffId 气运 Buff 标识
     * @throws SQLException 读写失败时抛出
     */
    void voidChooseBuff(Connection c, long uid, String buffId) throws SQLException {
        if (buffId == null || buffId.trim().isEmpty()) {
            return;
        }
        String current = "";
        try (PreparedStatement p = c.prepareStatement(
                "SELECT void_buffs FROM arena_player WHERE user_id=?")) {
            p.setLong(1, uid);
            try (ResultSet r = p.executeQuery()) {
                if (r.next() && r.getString(1) != null) {
                    current = r.getString(1);
                }
            }
        }
        String updated = current.isEmpty() ? buffId : current + "," + buffId;
        try (PreparedStatement p = c.prepareStatement(
                "UPDATE arena_player SET void_buffs=? WHERE user_id=?")) {
            p.setString(1, updated);
            p.setLong(2, uid);
            p.executeUpdate();
        }
    }

    /**
     * 重置虚空秘境挑战层数与已选气运。
     *
     * @param c   数据库连接
     * @param uid 玩家唯一 ID
     * @throws SQLException 写入失败时抛出
     */
    void voidReset(Connection c, long uid) throws SQLException {
        try (PreparedStatement p = c.prepareStatement(
                "UPDATE arena_player SET void_cleared=0, void_buffs='' WHERE user_id=?")) {
            p.setLong(1, uid);
            p.executeUpdate();
        }
    }

    /**
     * 按部位与强化等级填充装备战斗属性与展示文案。
     *
     * @param slot  装备槽位
     * @param level 强化等级
     * @param gear  目标属性字典
     */
    private static void fillGearStats(String slot, int level, Map<String, Object> gear) {
        if ("weapon".equals(slot)) {
            gear.put("atk", 120 + level * 65);
            gear.put("crit", (level / 3) * 1.5);
            gear.put("desc", "攻击 +" + (120 + level * 65) + " · 暴击 +" + ((level / 3) * 1.5) + "%");
        } else if ("armor".equals(slot)) {
            gear.put("hp", 1200 + level * 450);
            gear.put("def", 60 + level * 25);
            gear.put("desc", "气血 +" + (1200 + level * 450) + " · 防御 +" + (60 + level * 25));
        } else if ("helmet".equals(slot)) {
            gear.put("hp", 800 + level * 300);
            gear.put("reduction", 2.0 + level * 0.5);
            gear.put("desc", "气血 +" + (800 + level * 300) + " · 免伤 +" + (2.0 + level * 0.5) + "%");
        } else if ("talisman".equals(slot)) {
            gear.put("atk", 80 + level * 40);
            gear.put("dodge", 3.0 + level * 0.6);
            gear.put("desc", "攻击 +" + (80 + level * 40) + " · 闪避 +" + (3.0 + level * 0.6) + "%");
        }
    }
}
