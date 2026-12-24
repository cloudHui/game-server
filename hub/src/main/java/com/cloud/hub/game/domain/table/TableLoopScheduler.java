package com.cloud.hub.game.domain.table;

import java.util.concurrent.ScheduledFuture;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import com.cloud.hub.game.Game;
import com.cloud.hub.game.manager.thread.GameThreadPoolManager;

import utils.registry.enums.TableState;

/**
 * 牌桌状态机主循环调度器。
 * <p>
 * 负责封装牌桌的定时 tick 启停、活跃/空闲频率动态切换，以及 DEDICATED 实时专用引擎的注册与反注册，
 * 将调度细节从 {@link Table} 核心业务状态中剥离。
 *
 * @author cloud
 */
final class TableLoopScheduler {

    /** 日志记录器 */
    private static final Logger logger = LoggerFactory.getLogger(TableLoopScheduler.class);
    /** 对局活跃期状态机高频轮询间隔（毫秒） */
    static final long ACTIVE_INTERVAL_MS = 500L;
    /** 等待/结算等空闲期轮询间隔（毫秒） */
    static final long IDLE_INTERVAL_MS = 2000L;

    /** 所属牌桌实例 */
    private final Table table;
    /** 当前调度中的周期任务句柄 */
    private ScheduledFuture<?> loopFuture;
    /** 当前生效的轮询间隔（毫秒） */
    private long currentIntervalMs = IDLE_INTERVAL_MS;

    /**
     * 构造绑定指定牌桌的循环调度器。
     *
     * @param table 所属牌桌实例
     */
    TableLoopScheduler(Table table) {
        this.table = table;
    }

    /**
     * 启动牌桌主循环（按当前线程模型模式选择普通定时调度或 DEDICATED 帧引擎）。
     */
    void start() {
        try {
            GameThreadPoolManager poolMgr = Game.getInstance().getThreadPoolManager();
            if (poolMgr != null && poolMgr.getThreadModelMode() == GameThreadPoolManager.ThreadModelMode.DEDICATED) {
                poolMgr.getDedicatedGameLoopEngine().registerRoom(table);
                logger.info("启动实时专用引擎桌子循环(Mode 3 DEDICATED), tableId: {}", table.getTableId());
                return;
            }
            if (loopFuture != null && !loopFuture.isCancelled()) {
                return;
            }
            loopFuture = poolMgr.scheduleTable(table.getTableId(), table::tableLoop, 1000L, IDLE_INTERVAL_MS);
            currentIntervalMs = IDLE_INTERVAL_MS;
            logger.info("启动桌子逻辑循环, tableId: {}", table.getTableId());
        } catch (Exception e) {
            logger.error("启动桌子逻辑循环失败, tableId: {}", table.getTableId(), e);
        }
    }

    /**
     * 停止牌桌主循环并取消已注册的定时任务，防止删桌后残留回调。
     */
    void stop() {
        try {
            GameThreadPoolManager poolMgr = Game.getInstance().getThreadPoolManager();
            if (poolMgr != null && poolMgr.getThreadModelMode() == GameThreadPoolManager.ThreadModelMode.DEDICATED) {
                poolMgr.getDedicatedGameLoopEngine().unregisterRoom(table);
                logger.info("停止实时专用引擎桌子循环(Mode 3 DEDICATED), tableId: {}", table.getTableId());
            }
            if (loopFuture != null) {
                poolMgr.cancelTableSchedule(loopFuture);
                loopFuture = null;
                logger.info("停止桌子逻辑循环, tableId: {}", table.getTableId());
            }
        } catch (Exception e) {
            logger.error("停止桌子逻辑循环失败, tableId: {}", table.getTableId(), e);
        }
    }

    /**
     * 根据牌桌目标状态自动在高频对局间隔与低频空闲间隔之间切换。
     *
     * @param state 新的牌桌状态
     */
    void adjustForState(TableState state) {
        if (state == TableState.TABLE_DIS) {
            return;
        }
        // 空闲与结算态降频至 2000ms 以节省 CPU，其余对局态切回 500ms 保证响应及时
        if (state == TableState.WAITING || state == TableState.ROUND_OVER || state == TableState.TABLE_OVER) {
            setInterval(IDLE_INTERVAL_MS);
        } else {
            setInterval(ACTIVE_INTERVAL_MS);
        }
    }

    /**
     * 动态调整牌桌主循环的轮询间隔。
     *
     * @param intervalMs 新的调度间隔（毫秒）
     */
    void setInterval(long intervalMs) {
        if (currentIntervalMs == intervalMs) {
            return;
        }
        try {
            GameThreadPoolManager poolMgr = Game.getInstance().getThreadPoolManager();
            if (loopFuture != null) {
                poolMgr.cancelTableSchedule(loopFuture);
            }
            loopFuture = poolMgr.scheduleTable(table.getTableId(), table::tableLoop, 0L, intervalMs);
            currentIntervalMs = intervalMs;
        } catch (Exception e) {
            logger.error("调整循环间隔失败, tableId: {}", table.getTableId(), e);
        }
    }
}
