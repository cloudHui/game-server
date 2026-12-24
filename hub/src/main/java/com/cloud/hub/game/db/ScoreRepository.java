package com.cloud.hub.game.db;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.Executor;
import java.util.concurrent.Executors;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import com.cloud.hub.game.domain.table.GameResult;
import com.cloud.hub.game.domain.table.Table;
import com.cloud.hub.game.domain.table.TableUser;
import com.cloud.hub.storage.HubSqlitePool;

import utils.concurrent.thread.DecoratedRunnable;

/**
 * 对局结算积分历史持久化仓储。
 * <p>
 * <b>不可变快照隔离设计：</b>
 * 在对局桌业务线程内迅速深拷贝结算不可变快照 {@link RoundSnapshot}，
 * 随后投递到专用异步阻塞 I/O 线程池，复用 {@link HubSqlitePool} 共享连接池执行批量 JDBC Batch 写入，
 * 避免数据库锁对游戏主循环造成卡顿。
 *
 * @author cloud
 */
public class ScoreRepository {

    /** 日志记录器 */
    private static final Logger logger = LoggerFactory.getLogger(ScoreRepository.class);
    /** 全局默认仓储单例 */
    private static volatile ScoreRepository instance;

    /** 托管的共享 SQLite 连接池 */
    private final HubSqlitePool pool;
    /** 异步阻塞落库执行器 */
    private final Executor asyncIoExecutor;

    /**
     * 使用默认单线程异步 I/O 执行器构造战绩仓储。
     *
     * @param dbPath SQLite 数据库路径
     */
    public ScoreRepository(String dbPath) {
        this(dbPath, Executors.newSingleThreadExecutor(r -> {
            Thread t = new Thread(r, "ScoreRepo-IO");
            t.setDaemon(true);
            return t;
        }));
    }


    /**
     * 使用指定异步执行器构造战绩仓储并接入共享连接池。
     *
     * @param dbPath          SQLite 数据库路径
     * @param asyncIoExecutor 异步落库执行器
     */
    public ScoreRepository(String dbPath, Executor asyncIoExecutor) {
        this.asyncIoExecutor = asyncIoExecutor;
        this.pool = HubSqlitePool.open(dbPath);
    }

    /**
     * 初始化全局战绩仓储单例（默认单线程异步落库）。
     *
     * @param dbPath SQLite 数据库路径
     */
    public static void initialize(String dbPath) {
        instance = new ScoreRepository(dbPath);
    }


    /**
     * 初始化全局战绩仓储单例并绑定外部异步 I/O 线程池。
     *
     * @param dbPath          SQLite 数据库路径
     * @param asyncIoExecutor 异步落库执行器
     */
    public static void initialize(String dbPath, Executor asyncIoExecutor) {
        instance = new ScoreRepository(dbPath, asyncIoExecutor);
    }

    /**
     * 获取全局战绩仓储单例。
     *
     * @return ScoreRepository 实例
     */
    public static ScoreRepository getInstance() {
        ScoreRepository value = instance;
        if (value == null) {
            synchronized (ScoreRepository.class) {
                value = instance;
                if (value == null) {
                    instance = value = new ScoreRepository("data/lobby.db");
                }
            }
        }
        return value;
    }

    /**
     * 异步持久化指定牌桌的本小局结算战绩。
     *
     * @param table 当前对局桌
     */
    public void saveRound(Table table) {
        RoundSnapshot snapshot = createSnapshot(table);
        if (snapshot == null) {
            return;
        }
        CompletableFuture.runAsync(
                DecoratedRunnable.of(() -> writeRound(snapshot), "ScoreRepo-WriteRound", snapshot.tableId),
                asyncIoExecutor
        ).exceptionally(error -> {
            logger.error("保存战绩异步任务失败, tableId={}", snapshot.tableId, error);
            return null;
        });
    }

    /**
     * 分页查询历史对局结算战绩列表。
     *
     * @param page 页码（从 1 开始）
     * @param size 每页大小（最大限制 100）
     * @return 战绩记录字典列表
     */

    public List<Map<String, Object>> listRecords(int page, int size) {
        List<Map<String, Object>> rows = new ArrayList<>();
        String sql = "SELECT * FROM score_record ORDER BY created_at DESC LIMIT ? OFFSET ?";
        try (Connection c = pool.getConnection(); PreparedStatement p = c.prepareStatement(sql)) {
            p.setInt(1, Math.min(Math.max(size, 1), 100));
            p.setInt(2, Math.max(0, (page - 1) * size));
            try (ResultSet r = p.executeQuery()) {
                while (r.next()) {
                    Map<String, Object> row = new LinkedHashMap<>();
                    row.put("tableId", r.getLong("table_id"));
                    row.put("roomId", r.getInt("room_id"));
                    row.put("gameType", r.getInt("game_type"));
                    row.put("round", r.getInt("round"));
                    row.put("userId", r.getInt("user_id"));
                    row.put("seat", r.getInt("seat"));
                    row.put("score", r.getInt("score"));
                    row.put("totalScore", r.getInt("total_score"));
                    row.put("createdAt", r.getLong("created_at"));
                    rows.add(row);
                }
            }
        } catch (SQLException e) {
            logger.error("listRecords 查询战绩失败", e);
        }
        return rows;
    }

    /**
     * 在桌子主逻辑线程复制结算数据快照，确保落库线程只接触不可变数据对象。
     *
     * @param table 当前对局桌
     * @return 不可变小局结算快照，若尚无结算记录则返回 null
     */
    private RoundSnapshot createSnapshot(Table table) {
        if (table.getGameResult().getRoundEntries().isEmpty()) {
            return null;
        }
        GameResult.RoundEntry entry = table.getGameResult().getRoundEntries()
                .get(table.getGameResult().getRoundEntries().size() - 1);
        List<ScoreRow> rows = new ArrayList<>();
        for (int seat = 0; seat < table.getTableModel().getSeatNum(); seat++) {
            TableUser user = table.getSeatUser(seat);
            if (user != null) {
                rows.add(new ScoreRow(user.getUserId(), seat, entry.getScores()[seat],
                        table.getGameResult().getTotalScore(seat)));
            }
        }
        return new RoundSnapshot(table.getTableId(), table.getRoomId(), table.getGameType(), entry.getRound(),
                entry.getWinnerSeat(), entry.getScore(), entry.getWinType(), System.currentTimeMillis(), rows);
    }

    /**
     * 在单事务内批量执行 JDBC Batch 写入战绩行。
     *
     * @param snapshot 不可变结算快照
     */
    private void writeRound(RoundSnapshot snapshot) {
        String sql = "INSERT OR REPLACE INTO score_record(table_id, room_id, game_type, round, user_id, seat, score, total_score, winner_seat, score_value, win_type, created_at)"
                + " VALUES(?,?,?,?,?,?,?,?,?,?,?,?)";
        try (Connection conn = pool.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {
            conn.setAutoCommit(false);
            try {
                for (ScoreRow row : snapshot.rows) {
                    ps.setLong(1, snapshot.tableId);
                    ps.setInt(2, snapshot.roomId);
                    ps.setInt(3, snapshot.gameType);
                    ps.setInt(4, snapshot.round);
                    ps.setInt(5, row.userId);
                    ps.setInt(6, row.seat);
                    ps.setInt(7, row.score);
                    ps.setInt(8, row.totalScore);
                    ps.setInt(9, snapshot.winnerSeat);
                    ps.setInt(10, snapshot.scoreValue);
                    ps.setString(11, snapshot.winType);
                    ps.setLong(12, snapshot.createdAt);
                    ps.addBatch();
                }
                ps.executeBatch();
                conn.commit();
            } catch (SQLException ex) {
                conn.rollback();
                throw ex;
            } finally {
                // 归还连接到 HikariCP 前恢复 autoCommit，防止污染后续借用方
                conn.setAutoCommit(true);
            }
        } catch (SQLException e) {
            logger.error("保存战绩失败, tableId={}, round={}", snapshot.tableId, snapshot.round, e);
        }
    }

    /**
     * 不可变小局结算快照。
     */
    private static final class RoundSnapshot {
        /** 牌桌唯一 ID */
        private final long tableId;
        /** 房间模板 ID */
        private final int roomId;
        /** 玩法类型 */
        private final int gameType;
        /** 当前局数 */
        private final int round;
        /** 胜者座位号 */
        private final int winnerSeat;
        /** 本局核心分值 */
        private final int scoreValue;
        /** 结算胜型描述 */
        private final String winType;
        /** 结算时间戳（毫秒） */
        private final long createdAt;
        /** 各座位得分明细 */
        private final List<ScoreRow> rows;

        private RoundSnapshot(long tableId, int roomId, int gameType, int round, int winnerSeat,
                              int scoreValue, String winType, long createdAt, List<ScoreRow> rows) {
            this.tableId = tableId;
            this.roomId = roomId;
            this.gameType = gameType;
            this.round = round;
            this.winnerSeat = winnerSeat;
            this.scoreValue = scoreValue;
            this.winType = winType;
            this.createdAt = createdAt;
            this.rows = Collections.unmodifiableList(rows);
        }
    }

    /**
     * 单名玩家本小局的得分明细。
     */
    private static final class ScoreRow {
        /** 玩家用户 ID */
        private final int userId;
        /** 座位号 */
        private final int seat;
        /** 本局增减分 */
        private final int score;
        /** 累计总分 */
        private final int totalScore;

        private ScoreRow(int userId, int seat, int score, int totalScore) {
            this.userId = userId;
            this.seat = seat;
            this.score = score;
            this.totalScore = totalScore;
        }
    }
}
