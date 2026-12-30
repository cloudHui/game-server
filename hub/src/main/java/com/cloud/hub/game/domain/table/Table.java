package com.cloud.hub.game.domain.table;

import java.util.Map;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicLong;
import java.util.function.Supplier;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import com.cloud.hub.framework.metrics.HubMetrics;
import com.cloud.hub.game.Game;
import com.cloud.hub.game.domain.op.Operate;
import com.cloud.hub.game.domain.replay.ReplayRecorder;
import com.cloud.hub.game.domain.state.TableHeartbeatLifecycle;
import com.cloud.hub.game.domain.state.TableStateHandleManager;
import com.google.protobuf.Message;

import model.tablemodel.TableModel;
import msg.registor.message.GMsg;
import net.client.Sender;
import proto.ConstProto;
import proto.GameProto;
import proto.ModelProto;
import utils.concurrent.realtime.FrameSyncRoom;
import utils.registry.enums.TableState;
import utils.trace.TraceContext;

/**
 * 棋牌桌子通用聚合根与生命周期基类。
 * <p>
 * 负责维护牌桌标识、玩家座位与准备状态、状态机流转、熔断保护与多态生命周期钩子；
 * 定时循环调度、陪练机器人补位与 Protobuf 协议拼装已分别下沉至
 * {@link TableLoopScheduler}、{@link TableRobotSupport} 与
 * {@link TableProtocolBuilder}。
 *
 * @author cloud
 */
public abstract class Table implements FrameSyncRoom {

    /** 日志记录器 */
    private static final Logger logger = LoggerFactory.getLogger(Table.class);
    /** 连续状态处理异常上限（超过立即熔断解散，防死循环与僵尸桌） */
    private static final int MAX_CONSECUTIVE_ERRORS = 3;
    /** 对局活跃期状态机高频轮询间隔（毫秒） */
    public static final long LOOP_INTERVAL = TableLoopScheduler.ACTIVE_INTERVAL_MS;

    /** 牌桌全局唯一 ID */
    private final long tableId;
    /** 牌桌绑定的玩法配置模板 */
    private final TableModel tableModel;
    /** 房主/创建者信息 */
    private final ModelProto.RoomRole creator;
    /** 已入桌玩家映射表 <玩家 UserId, TableUser> */
    private final Map<Integer, TableUser> users = new ConcurrentHashMap<>();
    /** 座位映射表 <座位号 0..seatNum-1, TableUser> */
    private final Map<Integer, TableUser> seatUsers = new ConcurrentHashMap<>();
    /** 已点击准备的玩家 ID 集合 */
    private final Set<Integer> readySet = ConcurrentHashMap.newKeySet();
    /** 操作权与可执行操作上下文 */
    private final Operate op;
    /** 多局累计战绩结果对象 */
    private final GameResult gameResult;
    /** 牌桌主循环调度协作者 */
    private final TableLoopScheduler loopScheduler;
    /** 快照单调递增版本号 */
    private final AtomicLong snapshotVersion = new AtomicLong(1);

    /** 当前牌桌状态机状态 */
    private TableState tableState = TableState.WAITING;
    /** 当前状态进入时间戳（毫秒） */
    private long stateStartTime;
    /** 牌桌创建时间戳（毫秒），用于无人入座空桌超时自动回收 */
    private final long createdAt;
    /** 是否曾有玩家成功入座（区分「刚建桌待入座」与「全员离开空桌」） */
    private volatile boolean everHadUser;
    /** 连续状态处理异常计数（正常执行成功自动清零） */
    private int consecutiveErrors;
    /** 当前进行中的局数（从 1 开始） */
    private int currentRound = 1;
    /** 对局回放记录器 */
    private ReplayRecorder replayRecorder;
    /** 本桌运行时托管开关（补机器人后开启，不修改共享 TableModel） */
    private boolean runtimeAutoPlay;
    /** 结束流程防重入标记 */
    private boolean closing;

    /**
     * 构造牌桌聚合根基类实例。
     *
     * @param tableId 牌桌唯一 ID
     * @param model   房间玩法配置模板
     * @param creator 创建者角色信息
     */
    protected Table(long tableId, TableModel model, ModelProto.RoomRole creator) {
        this.tableId = tableId;
        this.creator = creator;
        this.tableModel = model;
        this.op = new Operate(this);
        this.gameResult = createGameResult();
        this.loopScheduler = new TableLoopScheduler(this);
        this.createdAt = System.currentTimeMillis();
        this.stateStartTime = this.createdAt;
        logger.info("创建桌子实例, tableId: {}, type: {}", tableId, model.getType());
    }

    /**
     * 获取房主用户 ID。
     *
     * @return 房主角色 ID，无创建者时返回 0
     */
    public int getOwnerId() {
        return creator != null ? creator.getRoleId() : 0;
    }

    // ======================== 抽象方法(子类实现) ========================

    /**
     * 获取玩法类型编号（1=麻将, 2=斗地主等）。
     *
     * @return 玩法类型 ID
     */
    public abstract int getGameType();

    /**
     * 执行本局初始发牌。
     */
    public abstract void dealCards();

    /**
     * 重置玩法专属对局上下文（切换下一局时调用）。
     */
    public abstract void resetGameContext();

    /**
     * 处理玩家业务操作指令（多态分发）。
     *
     * @param userId   操作玩家 ID
     * @param op       操作协议体
     * @param sender   回包发送器
     * @param mapId    路由上下文 ID
     * @param sequence 请求序号
     * @return 处理结果状态码
     */

    public abstract int processOp(int userId, GameProto.OpInfo op, Sender sender, long mapId, int sequence);

    /**
     * 创建玩法专属战绩统计对象。
     *
     * @return GameResult 实例
     */
    public abstract GameResult createGameResult();

    /**
     * 向重连玩家同步当前对局状态。
     *
     * @param user 重连玩家对象
     */
    public abstract void syncGameState(TableUser user);

    /**
     * 在牌桌串行线程内构建指定玩家可见的只读完整快照。
     *
     * @param viewer 快照观察者
     * @return 牌桌完整快照应答包
     */
    public abstract GameProto.AckTableSnapshot buildTableSnapshot(TableUser viewer);

    /**
     * 初始化本局玩法配置（发牌前调用）。
     */
    public abstract void initGameConfig();

    /**
     * 创建玩法专属对局录像记录器。
     *
     * @return 回放记录器实例
     */
    public abstract ReplayRecorder createReplayRecorder();

    // ======================== 基础属性与状态查询 ========================

    /** @return 牌桌全局唯一 ID */
    public long getTableId() {
        return tableId;
    }

    /** @return 绑定的房间配置模板 */
    public TableModel getTableModel() {
        return tableModel;
    }

    /** @return 创建者信息 */
    public ModelProto.RoomRole getCreator() {
        return creator;
    }

    /**
     * 获取本桌绑定的房间规则配置模板 ID（对应 TableModel.id）。
     *
     * @return 房间模板配置 ID，未关联模板时返回 0
     */
    public int getModelId() {
        return tableModel != null ? tableModel.getId() : 0;
    }

    /**
     * 获取房间模板 ID（兼容 Proto 协议中的 roomId 字段）。
     *
     * @return 房间模板配置 ID
     */
    public int getRoomId() {
        return getModelId();
    }

    /** @return 桌内所有玩家映射 */
    public Map<Integer, TableUser> getUsers() {
        return users;
    }

    /** @return 当前状态机状态 */
    public TableState getTableState() {
        return tableState;
    }

    /** @return 当前状态起始时间戳（毫秒） */
    public long getStateStartTime() {
        return stateStartTime;
    }

    /** @return 牌桌创建时间戳（毫秒） */
    public long getCreatedAt() {
        return createdAt;
    }

    /** @return 是否曾有玩家成功入座 */
    public boolean hasEverHadUser() {
        return everHadUser;
    }

    /** @return 当前操作上下文 */
    public Operate getOp() {
        return op;
    }

    /** @return 座位玩家映射 */
    public Map<Integer, TableUser> getSeatUsers() {
        return seatUsers;
    }

    /**
     * 获取指定座位上的玩家。
     *
     * @param seat 座位号
     * @return 对应玩家对象，空座返回 null
     */
    public TableUser getSeatUser(int seat) {
        return seatUsers.get(seat);
    }

    /**
     * 计算顺时针下一个座位号。
     *
     * @param seat 当前座位号
     * @return 下一位座位号
     */
    public int nextSeat(int seat) {
        return ++seat >= tableModel.getSeatNum() ? 0 : seat;
    }

    /**
     * 获取下一顺位座位上的玩家。
     *
     * @param seat 当前座位号
     * @return 下一位玩家对象
     */
    public TableUser getNextSeatUser(int seat) {
        return seatUsers.get(nextSeat(seat));
    }

    /** @return 座位是否已全部坐满 */
    public boolean sitFull() {
        return seatUsers.size() >= tableModel.getSeatNum();
    }

    /**
     * 判断是否满足开局条件（默认满座开局，子类可重写如牛牛支持 2 人以上开局）。
     *
     * @return true 表示满足开局条件
     */
    public boolean canStartGame() {
        return sitFull();
    }

    /** @return 桌内是否无任何玩家 */
    public boolean isEmpty() {
        return users.isEmpty();
    }

    /** @return 牌桌是否处于对局进行中 */
    public boolean gaming() {
        return tableState != TableState.WAITING && tableState != TableState.TABLE_OVER
                && tableState != TableState.TABLE_DIS;
    }

    /** @return 桌内是否存在真人玩家 */
    public boolean hasHumanPlayer() {
        for (TableUser user : users.values()) {
            if (!user.isRobot()) {
                return true;
            }
        }
        return false;
    }

    /** @return 桌内是否存在在线真人玩家 */
    public boolean hasOnlineHumanPlayer() {
        for (TableUser user : users.values()) {
            if (!user.isRobot() && user.isOnline()) {
                return true;
            }
        }
        return false;
    }

    /**
     * 判断桌内是否仅剩网页心跳已超时的真人玩家，用于安全收尾解散僵尸桌。
     *
     * @param now           当前时间戳（毫秒）
     * @param timeoutMillis 心跳超时阈值（毫秒）
     * @return true 表示可安全关闭本桌
     */
    public boolean hasExpiredWebPlayersOnly(long now, long timeoutMillis) {
        boolean expired = false;
        for (TableUser user : users.values()) {
                if (user.isRobot()) {
                    continue;
                }
            if (user.isWebHeartbeatExpired(now, timeoutMillis)) {
                expired = true;
            } else if (!user.isWebHeartbeatManaged() || user.isOnline()) {
                return false;
            }
        }
        return expired;
    }

    /**
     * 原子标记桌子进入结束流程，避免相邻 tick 重复发送总结算。
     *
     * @return 首次进入关闭流程返回 true，已关闭返回 false
     */
    public boolean beginClosing() {
            if (closing) {
                return false;
            }
        closing = true;
        return true;
    }

    /** @return 当前桌内是否全为机器人 */
    public boolean isAllRobot() {
        if (users.isEmpty()) {
            return false;
        }
        for (TableUser user : users.values()) {
            if (!user.isRobot()) {
                return false;
            }
        }
        return true;
    }

    /** @return 是否开启了超时代打/托管 */
    public boolean isAutoPlayEnabled() {
        return runtimeAutoPlay || tableModel.getAutoPlay() != 0;
    }

    /**
     * 开启本桌运行时托管标记（供机器人补位协作者调用）。
     */
    void enableRuntimeAutoPlay() {
        this.runtimeAutoPlay = true;
    }

    // ======================== 机器人与协议辅助委托 ========================

    /**
     * 补齐空位为机器人；成功补位后打开本桌托管以便超时代打。
     */
    public void fillRobotSeats() {
        TableRobotSupport.fillRobotSeats(this);
    }

    /**
     * 在首局开局前等待阶段向空位手动添加一个陪玩机器人。
     *
     * @return 添加成功返回 true，座位已满或已开局返回 false
     */
    public boolean addOneRobot() {
        return TableRobotSupport.addOneRobot(this);
    }

    /**
     * 判断是否为机器人房（允许机器人快速补位开局）。
     *
     * @return true 表示机器人房
     */
    public boolean isRobotRoom() {
        return TableRobotSupport.isRobotRoom(this);
    }

    /**
     * 构建当前座位与桌信息快照应答包，供入桌回包与座位变更广播统一复用。
     *
     * @return 入桌应答协议包
     */
    public GameProto.AckEnterTable buildEnterTableAck() {
        return TableProtocolBuilder.buildEnterTableAck(this);
    }

    /**
     * 向在座玩家广播最新座位名单（补机器人后刷新前端显示）。
     */
    public void notifySeatPlayers() {
        sendTableMessage(buildEnterTableAck(), GMsg.ACK_ENTER_TABLE_MSG);
    }

    /**
     * 构建所有入桌、离桌和座位推送共用的桌信息。
     *
     * @return 牌桌基础元信息
     */
    public GameProto.TableInfo buildTableInfo() {
        return TableProtocolBuilder.buildTableInfo(this);
    }

    /**
     * 构建带局数信息的统一状态通知，供开局、重连和解散链路复用。
     *
     * @param state    状态编号
     * @param start    状态起始时间戳（毫秒）
     * @param duration 状态持续时长（秒）
     * @return 状态通知协议包
     */
    public GameProto.NotTableState buildStateNotification(int state, long start, int duration) {
        return TableProtocolBuilder.buildStateNotification(this, state, start, duration);
    }

    // ======================== 状态转换与异常熔断 ========================

    /**
     * 切换到指定目标状态。
     *
     * @param next 目标状态
     */
    public void upNextState(TableState next) {
        upNextStateWithTime(next, System.currentTimeMillis());
    }

    /**
     * 切换到当前状态枚举定义的默认下一个状态。
     */
    public void upNextState() {
        upNextStateWithTime(tableState.getNext(), System.currentTimeMillis());
    }

    /**
     * 使用显式时间戳切换牌桌状态并刷新快照版本与轮询频率。
     *
     * @param next 目标状态
     * @param now  状态切换时间戳（毫秒）
     */
    public void upNextStateWithTime(TableState next, long now) {
            if (next == null) {
                next = tableState.getNext();
            }
        if (next == null) {
            logger.error("table:{} stat:{} update to nextState:null error", tableId, tableState);
            return;
        }
        logger.info("table:{} change state old:{} new:{}", tableId, this.tableState, next);
        tableState = next;
        stateStartTime = now;
        snapshotVersion.incrementAndGet();
        loopScheduler.adjustForState(next);
    }

    /**
     * 连续状态处理异常累加，达到上限后触发熔断解散以防僵尸桌死循环。
     */
    public void addErrorTime() {
        if (++consecutiveErrors >= MAX_CONSECUTIVE_ERRORS) {
            if (!beginClosing()) {
                return;
            }
            logger.error("桌子连续发生 {} 次状态处理异常，触发熔断解散! tableId: {}, state: {}",
                    consecutiveErrors, tableId, tableState);
            if (Game.getInstance().getTableManager() != null) {
                Game.getInstance().getTableManager().removeTableAsync(tableId);
            }
        }

    }

    /**
     * 状态正常执行成功后清零连续异常计数。
     */
    public void resetErrorTime() {
        this.consecutiveErrors = 0;
    }

    // ======================== 串行执行与循环调度 ========================

    /**
     * 将桌子内状态任务投递到桌串行队列。
     *
     * @param task 待执行任务
     * @return 异步执行凭据
     */
    public CompletableFuture<Void> execute(Runnable task) {
        return Game.getInstance().getThreadPoolManager().submitTable(tableId, task);
    }

    /**
     * 将带返回值的计算任务投递到桌串行队列。
     *
     * @param <T>      返回值类型
     * @param supplier 计算逻辑
     * @return 异步结果凭据
     */
    public <T> CompletableFuture<T> execute(Supplier<T> supplier) {
        return Game.getInstance().getThreadPoolManager().submitTable(tableId, supplier);
    }

    /**
     * 将任务投递到桌串行队列，并内置异常日志兜底。
     *
     * @param actionName 业务动作名称
     * @param task       待执行任务
     * @return 异步执行凭据
     */
    public CompletableFuture<Void> execute(String actionName, Runnable task) {
        return execute(task).exceptionally(error -> {
            logger.error("桌子处理 [{}] 异常, tableId: {}", actionName, tableId, error);
            return null;
        });
    }

    @Override
    public long getSyncRoomId() {
        return this.tableId;
    }

    @Override
    public void onFixedTick(long deltaNs) {
        // 在 DEDICATED 实时竞技模式下作为定长帧回调驱动状态机
        this.tableLoop();
    }

    /**
     * 启动牌桌主循环。
     */
    public void start() {
        loopScheduler.start();
    }

    /**
     * 停止牌桌主循环，避免删桌后继续触发状态回调。
     */
    public void stop() {
        loopScheduler.stop();
    }

    /**
     * 动态调整牌桌主循环间隔。
     *
     * @param intervalMs 调度间隔（毫秒）
     */
    public void setLoopInterval(long intervalMs) {
        loopScheduler.setInterval(intervalMs);
    }

    /**
     * 执行单次牌桌状态机主循环。
     */
    public void tableLoop() {
        if (closing) {
            return;
        }
        try {
            TraceContext.setTableId(tableId);
            HubMetrics metrics = HubMetrics.getInstance();
            if (metrics != null) {
                metrics.recordTableLoop();
            }
                if (TableHeartbeatLifecycle.closeExpiredRobotRoom(this)) {
                    return;
                }
            TableStateHandleManager.handle(this);
        } catch (Exception e) {
            logger.error("桌子循环执行异常, tableId: {}", tableId, e);
        }
    }

    /**
     * 在本桌线程异步生成大厅需要的只读快照，避免并发读取座位状态。
     *
     * @return 房间牌桌信息快照 Future
     */
    public CompletableFuture<ModelProto.RoomTableInfo> getRoomTableInfoAsync() {
        return execute(() -> TableProtocolBuilder.buildRoomTableInfo(this));
    }

    // ======================== 玩家入退桌管理 ========================

    /**
     * 获取已有桌内玩家或构造尚未入座的临时玩家实例。
     *
     * @param userId 玩家 ID
     * @param gateId 网关 ID
     * @param req    入桌请求协议
     * @return TableUser 实例
     */
    public TableUser getUser(int userId, int gateId, GameProto.ReqEnterTable req) {
        TableUser tableUser = users.get(userId);
        if (tableUser == null) {
            // 先不写入 users，避免 addUser 前 sitFull 被预占导致正常玩家误判 TABLE_FULL
            tableUser = new TableUser(userId, req.getHead().toStringUtf8(), req.getNick().toStringUtf8(), gateId);
        }
        return tableUser;
    }

    /**
     * 将玩家加入牌桌并分配空余座位。
     *
     * @param user 玩家对象
     * @return 结果状态码（ConstProto.Result）
     */
    public int addUser(TableUser user) {
        try {
            if (user == null) {
                return ConstProto.Result.ROLE_NULL_VALUE;
            }
            int prevSeat = user.getSeated();
            if (prevSeat >= 0 && seatUsers.get(prevSeat) == user) {
                users.put(user.getUserId(), user);
                return ConstProto.Result.SUCCESS_VALUE;
            }
            if (prevSeat >= 0) {
                user.setSeated(-1);
            }
            if (sitFull()) {
                return ConstProto.Result.TABLE_FULL_VALUE;
            }
            if (isEmpty()) {
                start();
            }
            int seat = occupySeat(user);
            if (seat == -1) {
                return ConstProto.Result.TABLE_FULL_VALUE;
            }
            users.put(user.getUserId(), user);
            everHadUser = true;
            logger.info("玩家加入桌子, userId: {}, tableId: {} seat:{}", user.getUserId(), tableId, seat);
            // 机器人模板体验为进入即开局：首个真人入座后立即补齐空位，机器人自身跳过避免递归
            if (!user.isRobot() && isRobotRoom()) {
                fillRobotSeats();
            }
            return ConstProto.Result.SUCCESS_VALUE;
        } catch (Exception e) {
            logger.error("添加玩家到桌子失败, userId: {}, tableId: {}", user.getUserId(), tableId, e);
            return ConstProto.Result.ROLE_ERROR_VALUE;
        }
    }

    /**
     * 为玩家查找并占用最小编号的空闲座位。
     *
     * @param user 玩家对象
     * @return 分配到的座位号，满座返回 -1
     */
    private int occupySeat(TableUser user) {
        for (int index = 0; index < tableModel.getSeatNum(); index++) {
            if (!seatUsers.containsKey(index)) {
                seatUsers.put(index, user);
                user.setSeated(index);
                return index;
            }
        }
        return -1;
    }

    /**
     * 将玩家从牌桌与座位映射中安全移除。
     *
     * @param user 离开的玩家对象
     */
    public void removeUser(TableUser user) {
        try {
                if (user == null) {
                    return;
                }
            users.remove(user.getUserId());
            int seat = user.getSeated();
                if (seat >= 0) {
                    seatUsers.remove(seat);
                }
            user.removeTable(tableId);
            user.setSeated(-1);
            logger.info("玩家离开桌子, userId: {}, tableId: {}", user.getUserId(), tableId);
        } catch (Exception e) {
            logger.error("从桌子移除玩家失败, userId: {}, tableId: {}", user.getUserId(), tableId, e);
        }
    }

    // ======================== 消息广播与多局流转 ========================

    /**
     * 向全桌已就座玩家广播 Protobuf 协议消息。
     *
     * @param message   协议体
     * @param messageId 消息号
     */
    public void sendTableMessage(Message message, int messageId) {
        for (Map.Entry<Integer, TableUser> entry : seatUsers.entrySet()) {
            entry.getValue().sendRoleMessage(message, messageId, tableId);
        }
        logger.info("sendTableMessage:{} message:{}", tableId, message.toString());
    }

    /**
     * 向全桌已就座玩家广播原始字节负载。
     *
     * @param messageId 消息号
     * @param payload   已编码字节数组
     */
    public void sendTableMessageRaw(int messageId, byte[] payload) {
        for (Map.Entry<Integer, TableUser> entry : seatUsers.entrySet()) {
            entry.getValue().sendRoleMessageBytes(messageId, payload, tableId);
        }
    }

    /** 清空准备集合 */
    public void clearReadySet() {
        readySet.clear();
    }

    /**
     * 标记指定玩家为已准备状态。
     *
     * @param userId 玩家 ID
     */
    public void addReady(int userId) {
        readySet.add(userId);
    }

    /** @return 是否达到满座准备人数 */
    public boolean allReady() {
        return readySet.size() >= tableModel.getSeatNum();
    }

    /**
     * 判断当前所有在座真人玩家是否均已点击准备（机器人默认视为就绪）。
     *
     * @return true 表示全部在座真人均已准备
     */
    public boolean isAllSeatedReady() {
        if (seatUsers.isEmpty()) {
            return false;
        }
        for (TableUser user : seatUsers.values()) {
            if (!user.isRobot() && !readySet.contains(user.getUserId())) {
                return false;
            }
        }
        return true;
    }

    /** @return 已准备玩家数量 */
    public int getReadyCount() {
        return readySet.size();
    }

    /**
     * 重置牌桌上下文以进入下一小局。
     */
    public void resetForNextRound() {
        readySet.clear();
        currentRound++;
        op.reset();
            for (TableUser user : seatUsers.values()) {
                user.getCards().clear();
            }
        resetGameContext();
        tableState = TableState.WAITING;
        stateStartTime = System.currentTimeMillis();
        logger.info("牌桌重置准备下一局, tableId: {}, round: {}", tableId, currentRound);
    }

    /** @return 当前局数 */
    public int getCurrentRound() {
        return currentRound;
    }

    /** @return 累计战绩结果对象 */
    public GameResult getGameResult() {
        return gameResult;
    }

    /**
     * 广播多局汇总总结算通知，特殊玩法可在子类重写定制格式。
     */
    public void sendGameResult() {
        if (gameResult == null) {
            return;
        }
        sendTableMessage(TableProtocolBuilder.buildGameResult(this), GMsg.NOT_GAME_RESULT);
    }

    /**
     * 发送多局总结算（若为多局房）并异步销毁移除牌桌。
     */
    public void dismissAndSettle() {
        if (isMultiRound()) {
            sendGameResult();
        }
        if (Game.getInstance().getTableManager() != null) {
            Game.getInstance().getTableManager().removeTableAsync(tableId);
        }
    }

    /**
     * 创建已填充公共字段的重连快照构建器供子类补充玩法专属数据。
     *
     * @param viewer 当前快照观察者
     * @return 快照协议 Builder
     */
    protected GameProto.AckTableSnapshot.Builder newSnapshotBuilder(TableUser viewer) {
        return TableProtocolBuilder.newSnapshotBuilder(this, viewer, snapshotVersion.get());
    }

    /** @return 当前是否为最后一局 */
    public boolean isLastRound() {
        return currentRound >= tableModel.getTotalRounds();
    }

    /** @return 是否为多局模式房间 */
    public boolean isMultiRound() {
        return tableModel.getTotalRounds() > 1;
    }

    /** @return 对局回放记录器 */
    public ReplayRecorder getReplayRecorder() {
        return replayRecorder;
    }

    /**
     * 设置本局回放记录器。
     *
     * @param replayRecorder 回放记录器实例
     */
    public void setReplayRecorder(ReplayRecorder replayRecorder) {
        this.replayRecorder = replayRecorder;
    }

    // ======================== 状态机多态钩子（各游戏玩法特化重写） ========================

    /**
     * 抢地主/叫分阶段通知钩子。
     *
     * @return true 表示已由子类接管处理
     */
    public boolean onRobTiming() {
        return false;
    }

    /**
     * 叫分/抢庄阶段每 tick 检查，若当前为机器人且超过拟人延迟则触发超时自动决策。
     *
     * @return true 表示已由机器人逻辑处理
     */
    public boolean onIdleRobHandle() {
        int seat = op.getCurrOpSeat();
        TableUser user = getSeatUser(seat);
        if (user != null && user.isRobot()
                && System.currentTimeMillis() >= stateStartTime + RobotOperationDelay.randomMillis()) {
            onRobOverTime();
            return true;
        }
        return false;
    }

    /** 叫分/抢庄操作超时回调 */
    public void onRobOverTime() {
    }

    /**
     * 出牌阶段定时通知钩子。
     *
     * @return true 表示本 tick 已处理
     */
    public boolean onCardTiming() {
        return false;
    }

    /**
     * 出牌阶段机器人操作延迟毫秒数。
     *
     * @return 机器人出牌延迟（毫秒）
     */
    public long getRobotCardDelay() {
        return RobotOperationDelay.randomMillis();
    }

    /**
     * 开局动画/发牌阶段定时处理钩子。
     *
     * @return true 表示已由玩法子类接管
     */
    public boolean onStartAniTiming() {
        return false;
    }

    /**
     * 亮牌/扣底阶段每 tick 处理钩子。
     *
     * @return true 表示已拦截处理
     */
    public boolean onIdleShowCardHandle() {
        return false;
    }

    /** 亮牌/扣底阶段超时处理钩子 */
    public void onIdleShowCardOverTime() {
        upNextState(TableState.CARD);
    }

    /**
     * 获取洗牌发牌完毕后的开局初始目标状态。
     *
     * @return 初始状态枚举
     */
    public TableState getInitialStartState() {
        return TableState.START_ANI;
    }

    /** 发牌完毕后玩法专属初始化钩子 */
    public void onGameStarted() {
        op.setCurrOpSeat(0);
    }

    /**
     * 是否在开局阶段记录初始手牌到录像中。
     *
     * @return true 表示立即记录
     */
    public boolean shouldRecordInitHands() {
        return true;
    }

    /**
     * 获取玩法展示名称（用于录像与调试日志）。
     *
     * @return 玩法中文名称
     */
    public String getGameDisplayName() {
        return "游戏";
    }

    /**
     * 录像头初始化时的专有元数据写入钩子。
     *
     * @param replay 对局回放记录器
     */
    public void onInitReplayHeader(ReplayRecorder replay) {
    }

    /** 出牌等待超时自动代出/过牌处理钩子 */
    public void onCardOverTime() {
    }

    @Override
    public String toString() {
        return String.format("Table{tableId='%d', type=%d}", tableId, getGameType());
    }
}
