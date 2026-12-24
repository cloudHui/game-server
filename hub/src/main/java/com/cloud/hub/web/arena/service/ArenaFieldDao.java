package com.cloud.hub.web.arena.service;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 剑气除魔洞府灵田子域数据访问对象。
 * <p>
 * 独立承载 3 块灵田的生长状态查询、播种校验与成熟收获结算逻辑。
 *
 * @author cloud
 */
final class ArenaFieldDao {

    /**
     * 读取玩家洞府全部灵田的实时生长状态与剩余成熟秒数。
     *
     * @param c   数据库连接
     * @param uid 玩家唯一 ID
     * @param now 当前时间戳（毫秒）
     * @return 灵田状态视图列表
     * @throws SQLException 查询失败时抛出
     */
    List<Map<String, Object>> readFields(Connection c, long uid, long now) throws SQLException {
        List<Map<String, Object>> list = new ArrayList<>();
        try (PreparedStatement p = c.prepareStatement(
                "SELECT field_id, seed_id, plant_time FROM arena_field WHERE user_id=? ORDER BY field_id")) {
            p.setLong(1, uid);
            try (ResultSet r = p.executeQuery()) {
                while (r.next()) {
                    Map<String, Object> field = new LinkedHashMap<>();
                    int fieldId = r.getInt(1);
                    String seed = r.getString(2);
                    long plantTime = r.getLong(3);
                    int matureSec = seedDuration(seed);
                    long elapsedSec = plantTime > 0 ? (now - plantTime) / 1000 : 0;
                    long remainSec = Math.max(0, matureSec - elapsedSec);
                    field.put("fieldId", fieldId);
                    field.put("seedId", seed);
                    field.put("plantTime", plantTime);
                    field.put("remainingSeconds", remainSec);
                    field.put("isMature", plantTime > 0 && remainSec == 0);
                    field.put("name", fieldName(fieldId));
                    field.put("cropName", cropName(seed));
                    list.add(field);
                }
            }
        }
        return list;
    }

    /**
     * 在指定空闲灵田播种灵植。
     *
     * @param c       数据库连接
     * @param uid     玩家唯一 ID
     * @param fieldId 灵田编号（1..3）
     * @param seedId  种子类型（herb / ore / lotus）
     * @param now     播种时间戳（毫秒）
     * @throws SQLException 写入失败时抛出
     */
    void plantField(Connection c, long uid, int fieldId, String seedId, long now) throws SQLException {
        if (fieldId < 1 || fieldId > 3) {
            throw new IllegalArgumentException("灵田编号无效");
        }
        if (!"herb".equals(seedId) && !"ore".equals(seedId) && !"lotus".equals(seedId)) {
            throw new IllegalArgumentException("种子品类无效");
        }
        try (PreparedStatement p = c.prepareStatement(
                "SELECT seed_id FROM arena_field WHERE user_id=? AND field_id=?")) {
            p.setLong(1, uid);
            p.setInt(2, fieldId);
            try (ResultSet r = p.executeQuery()) {
                if (r.next() && !r.getString(1).isEmpty()) {
                    throw new IllegalArgumentException("该灵田已有灵植在生长中");
                }
            }
        }
        try (PreparedStatement p = c.prepareStatement(
                "INSERT OR REPLACE INTO arena_field(user_id, field_id, seed_id, plant_time) VALUES(?,?,?,?)")) {
            p.setLong(1, uid);
            p.setInt(2, fieldId);
            p.setString(3, seedId);
            p.setLong(4, now);
            p.executeUpdate();
        }
    }

    /**
     * 校验成熟状态并收获灵田产出，同时重置灵田为空闲槽位。
     *
     * @param dao     主 DAO（用于发放奖励资源与背包物品）
     * @param c       数据库连接
     * @param uid     玩家唯一 ID
     * @param fieldId 灵田编号
     * @param now     当前时间戳（毫秒）
     * @throws SQLException 读写失败时抛出
     */
    void harvestField(ArenaDao dao, Connection c, long uid, int fieldId, long now) throws SQLException {
        String seedId = "";
        long plantTime = 0;
        try (PreparedStatement p = c.prepareStatement(
                "SELECT seed_id, plant_time FROM arena_field WHERE user_id=? AND field_id=?")) {
            p.setLong(1, uid);
            p.setInt(2, fieldId);
            try (ResultSet r = p.executeQuery()) {
                if (r.next()) {
                    seedId = r.getString(1);
                    plantTime = r.getLong(2);
                }
            }
        }
        if (seedId == null || seedId.isEmpty()) {
            throw new IllegalArgumentException("该灵田尚未播种");
        }
        if ((now - plantTime) / 1000 < seedDuration(seedId)) {
            throw new IllegalArgumentException("灵植尚未成熟，还需培元生长");
        }

        if ("herb".equals(seedId)) {
            dao.addItem(c, uid, "herb", 3);
            dao.reward(c, uid, "liquid", 200);
        } else if ("ore".equals(seedId)) {
            dao.addItem(c, uid, "ore", 3);
            dao.reward(c, uid, "liquid", 500);
        } else if ("lotus".equals(seedId)) {
            dao.addItem(c, uid, "refine_stone", 2);
            dao.addItem(c, uid, "pill", 1);
        }

        try (PreparedStatement p = c.prepareStatement(
                "UPDATE arena_field SET seed_id='', plant_time=0 WHERE user_id=? AND field_id=?")) {
            p.setLong(1, uid);
            p.setInt(2, fieldId);
            p.executeUpdate();
        }
    }

    /**
     * 获取不同种子成熟所需秒数。
     *
     * @param seed 种子标识
     * @return 成熟时长（秒）
     */
    private static int seedDuration(String seed) {
        if ("herb".equals(seed)) {
            return 120;
        }
        if ("ore".equals(seed)) {
            return 300;
        }
        if ("lotus".equals(seed)) {
            return 600;
        }
        return 0;
    }

    /**
     * 获取灵田展示名。
     *
     * @param fieldId 灵田编号
     * @return 展示名称
     */
    private static String fieldName(int fieldId) {
        if (fieldId == 1) {
            return "一号·九品灵田";
        }
        if (fieldId == 2) {
            return "二号·五品灵田";
        }
        return "三号·玄天宝田";
    }

    /**
     * 获取作物展示名。
     *
     * @param seed 种子标识
     * @return 作物名称
     */
    private static String cropName(String seed) {
        if ("herb".equals(seed)) {
            return "凝气草";
        }
        if ("ore".equals(seed)) {
            return "玄铁藤";
        }
        if ("lotus".equals(seed)) {
            return "九叶金莲";
        }
        return "休耕";
    }
}
