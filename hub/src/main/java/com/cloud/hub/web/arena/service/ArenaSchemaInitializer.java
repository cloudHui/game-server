package com.cloud.hub.web.arena.service;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.SQLException;
import java.sql.Statement;

/**
 * 剑气除魔 SQLite 表结构初始化、列平滑迁移与新玩家默认数据播种器。
 * <p>
 * 将建表 DDL 与新账号初始装配从 {@link ArenaDao} 日常读写操作中拆离，便于独立维护表结构演进。
 *
 * @author cloud
 */
final class ArenaSchemaInitializer {

    /** arena_player 增量演进列定义列表（顺序追加，已存在列自动忽略） */
    private static final String[] UPGRADE_COLUMNS = {
            "grind_level INTEGER NOT NULL DEFAULT 1",
            "grind_exp INTEGER NOT NULL DEFAULT 0",
            "last_grind_time INTEGER NOT NULL DEFAULT 0",
            "beast_level INTEGER NOT NULL DEFAULT 1",
            "beast_shards INTEGER NOT NULL DEFAULT 0",
            "beast_tower_cleared INTEGER NOT NULL DEFAULT 0",
            "beast_tower_attempts INTEGER NOT NULL DEFAULT 3",
            "equipped_skill TEXT NOT NULL DEFAULT 'pierce'",
            "pills_tier1 INTEGER NOT NULL DEFAULT 0",
            "pills_tier2 INTEGER NOT NULL DEFAULT 0",
            "pills_tier3 INTEGER NOT NULL DEFAULT 0",
            "pills_tier4 INTEGER NOT NULL DEFAULT 0",
            "dungeon_settled INTEGER NOT NULL DEFAULT 0",
            "task_beast INTEGER NOT NULL DEFAULT 0",
            "tribulation_level INTEGER NOT NULL DEFAULT 0",
            "void_cleared INTEGER NOT NULL DEFAULT 0",
            "void_buffs TEXT NOT NULL DEFAULT ''"
    };

    /** 新手默认赠送的四部位装备 <槽位, 装备名> */
    private static final String[][] DEFAULT_GEARS = {
            {"weapon", "诛仙断界剑"},
            {"armor", "玄武神甲"},
            {"helmet", "天机星冠"},
            {"talisman", "混元金斗"}
    };

    /** 新手默认赠送的基础材料与丹药 <物品ID, 初始数量> */
    private static final String[][] DEFAULT_ITEMS = {
            {"herb", "20"},
            {"ore", "20"},
            {"refine_stone", "10"},
            {"pill", "10"},
            {"star_pill", "5"}
    };

    /**
     * 幂等创建剑气除魔全部业务表并补齐历史库缺失字段。
     *
     * @param c 数据库连接
     * @throws SQLException 建表失败时抛出
     */
    void init(Connection c) throws SQLException {
        try (Statement s = c.createStatement()) {
            s.execute("CREATE TABLE IF NOT EXISTS arena_player("
                    + "user_id INTEGER PRIMARY KEY,"
                    + "liquid INTEGER NOT NULL DEFAULT 5000,"
                    + "coins INTEGER NOT NULL DEFAULT 2500,"
                    + "fate INTEGER NOT NULL DEFAULT 12,"
                    + "stones INTEGER NOT NULL DEFAULT 800,"
                    + "pity INTEGER NOT NULL DEFAULT 0,"
                    + "dungeon_cleared INTEGER NOT NULL DEFAULT 0,"
                    + "dungeon_attempts INTEGER NOT NULL DEFAULT 5,"
                    + "formation_level INTEGER NOT NULL DEFAULT 1,"
                    + "grotto_level INTEGER NOT NULL DEFAULT 1,"
                    + "grotto_claim_at INTEGER NOT NULL DEFAULT 0,"
                    + "task_day TEXT NOT NULL DEFAULT '',"
                    + "task_login INTEGER NOT NULL DEFAULT 0,"
                    + "task_dungeon INTEGER NOT NULL DEFAULT 0,"
                    + "task_rank INTEGER NOT NULL DEFAULT 0,"
                    + "task_recruit INTEGER NOT NULL DEFAULT 0,"
                    + "task_arena INTEGER NOT NULL DEFAULT 0,"
                    + "claimed TEXT NOT NULL DEFAULT '',"
                    + "grind_level INTEGER NOT NULL DEFAULT 1,"
                    + "grind_exp INTEGER NOT NULL DEFAULT 0,"
                    + "last_grind_time INTEGER NOT NULL DEFAULT 0,"
                    + "beast_level INTEGER NOT NULL DEFAULT 1,"
                    + "beast_shards INTEGER NOT NULL DEFAULT 0,"
                    + "beast_tower_cleared INTEGER NOT NULL DEFAULT 0,"
                    + "beast_tower_attempts INTEGER NOT NULL DEFAULT 3,"
                    + "equipped_skill TEXT NOT NULL DEFAULT 'pierce',"
                    + "pills_tier1 INTEGER NOT NULL DEFAULT 0,"
                    + "pills_tier2 INTEGER NOT NULL DEFAULT 0,"
                    + "pills_tier3 INTEGER NOT NULL DEFAULT 0,"
                    + "pills_tier4 INTEGER NOT NULL DEFAULT 0,"
                    + "dungeon_settled INTEGER NOT NULL DEFAULT 0,"
                    + "task_beast INTEGER NOT NULL DEFAULT 0)");

            upgradeColumns(s);

            s.execute("CREATE TABLE IF NOT EXISTS arena_hero("
                    + "user_id INTEGER NOT NULL,"
                    + "hero_id TEXT NOT NULL,"
                    + "rank INTEGER NOT NULL DEFAULT 1,"
                    + "stars INTEGER NOT NULL DEFAULT 1,"
                    + "skill_level INTEGER NOT NULL DEFAULT 1,"
                    + "shards INTEGER NOT NULL DEFAULT 0,"
                    + "PRIMARY KEY(user_id,hero_id))");

            s.execute("CREATE TABLE IF NOT EXISTS arena_draw_log("
                    + "id INTEGER PRIMARY KEY AUTOINCREMENT,"
                    + "user_id INTEGER NOT NULL,"
                    + "hero_id TEXT NOT NULL,"
                    + "quality TEXT NOT NULL,"
                    + "duplicate INTEGER NOT NULL,"
                    + "created_at INTEGER NOT NULL)");

            s.execute("CREATE TABLE IF NOT EXISTS arena_gear("
                    + "user_id INTEGER NOT NULL,"
                    + "slot TEXT NOT NULL,"
                    + "gear_id TEXT NOT NULL,"
                    + "level INTEGER NOT NULL DEFAULT 0,"
                    + "PRIMARY KEY(user_id, slot))");

            s.execute("CREATE TABLE IF NOT EXISTS arena_item("
                    + "user_id INTEGER NOT NULL,"
                    + "item_id TEXT NOT NULL,"
                    + "quantity INTEGER NOT NULL DEFAULT 0,"
                    + "PRIMARY KEY(user_id, item_id))");

            s.execute("CREATE TABLE IF NOT EXISTS arena_field("
                    + "user_id INTEGER NOT NULL,"
                    + "field_id INTEGER NOT NULL,"
                    + "seed_id TEXT NOT NULL DEFAULT '',"
                    + "plant_time INTEGER NOT NULL DEFAULT 0,"
                    + "PRIMARY KEY(user_id, field_id))");
        }
    }

    /**
     * 确保玩家基础记录、本命仙侣、初始四部位装备、材料与 3 块灵田均已存在。
     *
     * @param c   数据库连接
     * @param uid 玩家唯一 ID
     * @throws SQLException 写入失败时抛出
     */
    void ensurePlayerDefaults(Connection c, long uid) throws SQLException {
        try (PreparedStatement p = c.prepareStatement(
                "INSERT OR IGNORE INTO arena_player(user_id, last_grind_time) VALUES(?,?)")) {
            p.setLong(1, uid);
            p.setLong(2, System.currentTimeMillis());
            p.executeUpdate();
        }
        try (PreparedStatement p = c.prepareStatement(
                "INSERT OR IGNORE INTO arena_hero(user_id,hero_id) VALUES(?,?)")) {
            for (String heroId : new String[]{"jianhuang", "leizun"}) {
                p.setLong(1, uid);
                p.setString(2, heroId);
                p.addBatch();
            }
            p.executeBatch();
        }
        try (PreparedStatement p = c.prepareStatement(
                "INSERT OR IGNORE INTO arena_gear(user_id, slot, gear_id, level) VALUES(?,?,?,0)")) {
            for (String[] gear : DEFAULT_GEARS) {
                p.setLong(1, uid);
                p.setString(2, gear[0]);
                p.setString(3, gear[1]);
                p.addBatch();
            }
            p.executeBatch();
        }
        try (PreparedStatement p = c.prepareStatement(
                "INSERT OR IGNORE INTO arena_item(user_id, item_id, quantity) VALUES(?,?,?)")) {
            for (String[] item : DEFAULT_ITEMS) {
                p.setLong(1, uid);
                p.setString(2, item[0]);
                p.setInt(3, Integer.parseInt(item[1]));
                p.addBatch();
            }
            p.executeBatch();
        }
        try (PreparedStatement p = c.prepareStatement(
                "INSERT OR IGNORE INTO arena_field(user_id, field_id, seed_id, plant_time) VALUES(?,?, '', 0)")) {
            for (int fieldId = 1; fieldId <= 3; fieldId++) {
                p.setLong(1, uid);
                p.setInt(2, fieldId);
                p.addBatch();
            }
            p.executeBatch();
        }
    }

    /**
     * 平滑补齐老版本数据库缺失的增量列。
     *
     * @param s SQL 语句执行器
     */
    private void upgradeColumns(Statement s) {
        for (String colDef : UPGRADE_COLUMNS) {
            try {
                s.execute("ALTER TABLE arena_player ADD COLUMN " + colDef);
            } catch (SQLException ignored) {
                // SQLite 不支持 ADD COLUMN IF NOT EXISTS，列已存在时忽略重复列异常
            }
        }
    }
}
