package com.cloud.hub.web.arena.service;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import com.cloud.hub.game.arena.ArenaRules;

/**
 * 剑气除魔底层数据持久层核心门面 (DAO)。
 * <p>
 * 承载玩家资源、仙修、抽卡流水、背包与全量状态快照读写；
 * 表结构初始化、洞府灵田与神装/渡劫/虚空秘境养成已分别拆至
 * {@link ArenaSchemaInitializer}、{@link ArenaFieldDao} 与 {@link ArenaProgressionDao}。
 *
 * @author cloud
 */
public class ArenaDao {

    /** 玩家主表需导出为驼峰字段的数值列清单 */
    private static final String[] PLAYER_FIELDS = {
            "liquid", "coins", "fate", "stones", "pity", "dungeon_cleared", "dungeon_attempts",
            "formation_level", "grotto_level", "grind_level", "grind_exp", "last_grind_time",
            "beast_level", "beast_shards", "beast_tower_cleared", "beast_tower_attempts",
            "pills_tier1", "pills_tier2", "pills_tier3", "pills_tier4", "dungeon_settled",
            "tribulation_level", "void_cleared"
    };

    /** 建表与新玩家初始化协作者 */
    private final ArenaSchemaInitializer schemaInitializer = new ArenaSchemaInitializer();
    /** 洞府灵田子域 DAO */
    private final ArenaFieldDao fieldDao = new ArenaFieldDao();
    /** 神装精炼、渡劫与虚空秘境子域 DAO */
    private final ArenaProgressionDao progressionDao = new ArenaProgressionDao();

    /**
     * 初始化表结构并平滑升级已有数据库列。
     *
     * @param c 数据库连接
     * @throws SQLException 建表或迁移失败时抛出
     */
    public void init(Connection c) throws SQLException {
        schemaInitializer.init(c);
    }

    /**
     * 确保玩家账号与初始仙侣、装备、材料及灵田数据存在。
     *
     * @param c   数据库连接
     * @param uid 玩家唯一标识
     * @throws SQLException 写入失败时抛出
     */
    public void ensure(Connection c, long uid) throws SQLException {
        schemaInitializer.ensurePlayerDefaults(c, uid);
    }

    /**
     * 跨天自动重置每日次数与任务进度。
     *
     * @param c   数据库连接
     * @param uid 玩家唯一标识
     * @throws SQLException 更新失败时抛出
     */
    public void refresh(Connection c, long uid) throws SQLException {
        String today = LocalDate.now().toString();
        String sql = "UPDATE arena_player SET task_day=?, dungeon_attempts=5, beast_tower_attempts=3, "
                + "task_login=1, task_dungeon=0, task_rank=0, task_recruit=0, task_arena=0, task_beast=0, "
                + "dungeon_settled=0, claimed='' WHERE user_id=? AND task_day<>?";
        try (PreparedStatement p = c.prepareStatement(sql)) {
            p.setString(1, today);
            p.setLong(2, uid);
            p.setString(3, today);
            p.executeUpdate();
        }
    }

    /**
     * 原子扣减玩家指定资源字段数值。
     *
     * @param c      数据库连接
     * @param uid    玩家唯一标识
     * @param col    资源字段列名（liquid / coins / fate / stones）
     * @param amount 扣减数量
     * @throws SQLException 更新失败时抛出
     */
    public void spend(Connection c, long uid, String col, long amount) throws SQLException {
        String sql = "UPDATE arena_player SET " + col + "=" + col + "-? WHERE user_id=? AND " + col + ">=?";
        try (PreparedStatement p = c.prepareStatement(sql)) {
            p.setLong(1, amount);
            p.setLong(2, uid);
            p.setLong(3, amount);
            if (p.executeUpdate() != 1) {
                throw new IllegalArgumentException("资源不足，扣减失败: " + col);
            }
        }
    }

    /**
     * 发放玩家基础资源（灵液、灵币、灵石等）。
     *
     * @param c      数据库连接
     * @param uid    玩家唯一标识
     * @param col    资源字段列名
     * @param amount 增加数量
     * @throws SQLException 更新失败时抛出
     */
    public void reward(Connection c, long uid, String col, long amount) throws SQLException {
        String sql = "UPDATE arena_player SET " + col + "=" + col + "+? WHERE user_id=?";
        try (PreparedStatement p = c.prepareStatement(sql)) {
            p.setLong(1, amount);
            p.setLong(2, uid);
            p.executeUpdate();
        }
    }

    /**
     * 累加玩家任务或业务计数进度。
     *
     * @param c     数据库连接
     * @param uid   玩家唯一标识
     * @param col   累加列名
     * @param count 累加增量
     * @throws SQLException 更新失败时抛出
     */
    public void progress(Connection c, long uid, String col, int count) throws SQLException {
        try (PreparedStatement p = c.prepareStatement(
                "UPDATE arena_player SET " + col + "=" + col + "+? WHERE user_id=?")) {
            p.setInt(1, count);
            p.setLong(2, uid);
            p.executeUpdate();
        }
    }

    /**
     * 查询玩家是否已拥有指定仙修。
     *
     * @param c      数据库连接
     * @param uid    玩家唯一标识
     * @param heroId 仙修 ID
     * @return true 表示已拥有
     * @throws SQLException 查询失败时抛出
     */
    public boolean hasHero(Connection c, long uid, String heroId) throws SQLException {
        try (PreparedStatement p = c.prepareStatement(
                "SELECT 1 FROM arena_hero WHERE user_id=? AND hero_id=?")) {
            p.setLong(1, uid);
            p.setString(2, heroId);
            try (ResultSet r = p.executeQuery()) {
                return r.next();
            }
        }
    }

    /**
     * 增加指定仙修碎片数量。
     *
     * @param c      数据库连接
     * @param uid    玩家唯一标识
     * @param heroId 仙修 ID
     * @param shards 增加碎片数
     * @throws SQLException 更新失败时抛出
     */
    public void addHeroShards(Connection c, long uid, String heroId, int shards) throws SQLException {
        try (PreparedStatement p = c.prepareStatement(
                "UPDATE arena_hero SET shards=shards+? WHERE user_id=? AND hero_id=?")) {
            p.setInt(1, shards);
            p.setLong(2, uid);
            p.setString(3, heroId);
            p.executeUpdate();
        }
    }

    /**
     * 解锁新仙修。
     *
     * @param c      数据库连接
     * @param uid    玩家唯一标识
     * @param heroId 仙修 ID
     * @throws SQLException 写入失败时抛出
     */
    public void addHero(Connection c, long uid, String heroId) throws SQLException {
        try (PreparedStatement p = c.prepareStatement(
                "INSERT INTO arena_hero(user_id,hero_id) VALUES(?,?)")) {
            p.setLong(1, uid);
            p.setString(2, heroId);
            p.executeUpdate();
        }
    }

    /**
     * 写入抽卡日志流水。
     *
     * @param c       数据库连接
     * @param uid     玩家唯一标识
     * @param heroId  仙修 ID
     * @param quality 品质标识
     * @param dup     是否重复转化为碎片
     * @throws SQLException 写入失败时抛出
     */
    public void logDraw(Connection c, long uid, String heroId, String quality, boolean dup) throws SQLException {
        String sql = "INSERT INTO arena_draw_log(user_id,hero_id,quality,duplicate,created_at) VALUES(?,?,?,?,?)";
        try (PreparedStatement p = c.prepareStatement(sql)) {
            p.setLong(1, uid);
            p.setString(2, heroId);
            p.setString(3, quality);
            p.setInt(4, dup ? 1 : 0);
            p.setLong(5, System.currentTimeMillis());
            p.executeUpdate();
        }
    }

    /**
     * 读取玩家全量状态快照（基础属性、任务、仙修、神装、背包材料与洞府灵田）。
     *
     * @param c   数据库连接
     * @param uid 玩家唯一标识
     * @return 状态映射表
     * @throws SQLException 查询失败时抛出
     */
    public Map<String, Object> read(Connection c, long uid) throws SQLException {
        Map<String, Object> out = new LinkedHashMap<>();
        try (PreparedStatement p = c.prepareStatement("SELECT * FROM arena_player WHERE user_id=?")) {
            p.setLong(1, uid);
            try (ResultSet r = p.executeQuery()) {
                if (r.next()) {
                    readPlayerProperties(r, out);
                    readTasks(r, out);
                }
            }
        }
        out.put("heroes", readHeroes(c, uid));
        out.put("gears", progressionDao.readGears(c, uid));
        out.put("items", readItems(c, uid));
        out.put("fields", fieldDao.readFields(c, uid, System.currentTimeMillis()));
        return out;
    }

    /**
     * 神装精炼打造：消耗灵币与精炼石提升装备等级。
     *
     * @param c    数据库连接
     * @param uid  玩家唯一标识
     * @param slot 装备槽位
     * @throws SQLException 读写失败时抛出
     */
    public void refineGear(Connection c, long uid, String slot) throws SQLException {
        progressionDao.refineGear(this, c, uid, slot);
    }

    /**
     * 洞府渡劫天劫试炼：突破大境界。
     *
     * @param c   数据库连接
     * @param uid 玩家唯一标识
     * @throws SQLException 读写失败时抛出
     */
    public void tribulate(Connection c, long uid) throws SQLException {
        progressionDao.tribulate(this, c, uid);
    }

    /**
     * 读取洞府 3 块灵田种植生长状态。
     *
     * @param c   数据库连接
     * @param uid 玩家唯一标识
     * @param now 当前时间戳（毫秒）
     * @return 灵田状态列表
     * @throws SQLException 查询失败时抛出
     */
    public List<Map<String, Object>> readFields(Connection c, long uid, long now) throws SQLException {
        return fieldDao.readFields(c, uid, now);
    }

    /**
     * 洞府灵田播种。
     *
     * @param c       数据库连接
     * @param uid     玩家唯一标识
     * @param fieldId 灵田编号
     * @param seedId  种子类型
     * @param now     当前时间戳（毫秒）
     * @throws SQLException 写入失败时抛出
     */
    public void plantField(Connection c, long uid, int fieldId, String seedId, long now) throws SQLException {
        fieldDao.plantField(c, uid, fieldId, seedId, now);
    }

    /**
     * 洞府灵田灵植成熟收获。
     *
     * @param c       数据库连接
     * @param uid     玩家唯一标识
     * @param fieldId 灵田编号
     * @param now     当前时间戳（毫秒）
     * @throws SQLException 读写失败时抛出
     */
    public void harvestField(Connection c, long uid, int fieldId, long now) throws SQLException {
        fieldDao.harvestField(this, c, uid, fieldId, now);
    }

    /**
     * 增加背包物品数量（具备 upsert 幂等支持）。
     *
     * @param c      数据库连接
     * @param uid    玩家唯一标识
     * @param itemId 物品 ID
     * @param count  增加数量
     * @throws SQLException 写入失败时抛出
     */
    public void addItem(Connection c, long uid, String itemId, int count) throws SQLException {
        String sql = "INSERT INTO arena_item(user_id, item_id, quantity) VALUES(?,?,?) "
                + "ON CONFLICT(user_id, item_id) DO UPDATE SET quantity=quantity+?";
        try (PreparedStatement p = c.prepareStatement(sql)) {
            p.setLong(1, uid);
            p.setString(2, itemId);
            p.setInt(3, count);
            p.setInt(4, count);
            p.executeUpdate();
        }
    }

    /**
     * 虚空秘境逐层闯关。
     *
     * @param c   数据库连接
     * @param uid 玩家唯一标识
     * @throws SQLException 读写失败时抛出
     */
    public void voidClimb(Connection c, long uid) throws SQLException {
        progressionDao.voidClimb(this, c, uid);
    }

    /**
     * 虚空秘境选择气运 Buff 加持。
     *
     * @param c      数据库连接
     * @param uid    玩家唯一标识
     * @param buffId Buff 标识
     * @throws SQLException 读写失败时抛出
     */
    public void voidChooseBuff(Connection c, long uid, String buffId) throws SQLException {
        progressionDao.voidChooseBuff(c, uid, buffId);
    }

    /**
     * 重置虚空秘境挑战层数与气运。
     *
     * @param c   数据库连接
     * @param uid 玩家唯一标识
     * @throws SQLException 写入失败时抛出
     */
    public void voidReset(Connection c, long uid) throws SQLException {
        progressionDao.voidReset(c, uid);
    }

    private List<Map<String, Object>> readItems(Connection c, long uid) throws SQLException {
        List<Map<String, Object>> items = new ArrayList<>();
        try (PreparedStatement p = c.prepareStatement(
                "SELECT item_id, quantity FROM arena_item WHERE user_id=? AND quantity>0")) {
            p.setLong(1, uid);
            try (ResultSet r = p.executeQuery()) {
                while (r.next()) {
                    Map<String, Object> item = new LinkedHashMap<>();
                    item.put("id", r.getString(1));
                    item.put("quantity", r.getInt(2));
                    items.add(item);
                }
            }
        }
        return items;
    }

    private void readPlayerProperties(ResultSet r, Map<String, Object> out) throws SQLException {
        for (String field : PLAYER_FIELDS) {
            out.put(toCamel(field), r.getLong(field));
        }
        out.put("equippedSkill", r.getString("equipped_skill"));
        out.put("voidBuffs", r.getString("void_buffs") != null ? r.getString("void_buffs") : "");

        int beastLv = r.getInt("beast_level");
        out.put("beastFormationAmp", ArenaRules.beastFormationMultiplier(beastLv));
        out.put("beastShardCost", ArenaRules.beastShardCost(beastLv));

        int grindLv = r.getInt("grind_level");
        out.put("grindExpNeeded", ArenaRules.grindExpForLevel(grindLv));

        int dungeonCleared = r.getInt("dungeon_cleared");
        out.put("grindRates", ArenaRules.grindRates(dungeonCleared));
        out.put("dungeonSettlement", ArenaRules.dungeonDailyReward(dungeonCleared));

        int pillsTotal = r.getInt("pills_tier1") + r.getInt("pills_tier2")
                + r.getInt("pills_tier3") + r.getInt("pills_tier4");
        out.put("pillsTotal", pillsTotal);
    }

    private void readTasks(ResultSet r, Map<String, Object> out) throws SQLException {
        String claimed = r.getString("claimed");
        Map<String, Object> tasks = new LinkedHashMap<>();
        for (String id : new String[]{"login", "dungeon", "rank", "recruit", "arena", "beast"}) {
            Map<String, Object> task = new LinkedHashMap<>();
            task.put("progress", r.getInt("task_" + id));
            task.put("claimed", Arrays.asList(claimed.split(",")).contains(id));
            tasks.put(id, task);
        }
        out.put("tasks", tasks);
    }

    private List<Map<String, Object>> readHeroes(Connection c, long uid) throws SQLException {
        List<Map<String, Object>> heroes = new ArrayList<>();
        try (PreparedStatement p = c.prepareStatement(
                "SELECT * FROM arena_hero WHERE user_id=? ORDER BY hero_id")) {
            p.setLong(1, uid);
            try (ResultSet r = p.executeQuery()) {
                while (r.next()) {
                    Map<String, Object> hero = new LinkedHashMap<>();
                    hero.put("id", r.getString("hero_id"));
                    hero.put("rank", r.getInt("rank"));
                    hero.put("stars", r.getInt("stars"));
                    hero.put("skill", r.getInt("skill_level"));
                    hero.put("shards", r.getInt("shards"));
                    heroes.add(hero);
                }
            }
        }
        return heroes;
    }

    private static String toCamel(String s) {
        StringBuilder builder = new StringBuilder();
        boolean upper = false;
        for (char ch : s.toCharArray()) {
            if (ch == '_') {
                upper = true;
            } else {
                builder.append(upper ? Character.toUpperCase(ch) : ch);
                upper = false;
            }
        }
        return builder.toString();
    }
}
