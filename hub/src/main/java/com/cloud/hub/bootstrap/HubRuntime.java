package com.cloud.hub.bootstrap;

import java.util.Arrays;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.event.EventListener;

import com.cloud.hub.game.Game;
import com.cloud.hub.game.config.GameRuntimeConfig;
import com.cloud.hub.game.domain.replay.ReplayDirectories;
import com.cloud.hub.lobby.manager.table.LobbyTableManager;
import com.cloud.hub.storage.DataPathResolver;
import com.cloud.hub.storage.HubSqlitePool;
import com.cloud.hub.web.account.AccountDatabase;
import com.cloud.hub.web.service.LocalGatewayTransport;

/**
 * Hub 服务核心运行时引导器与 Spring 容器桥接配置。
 * <p>
 * 负责在 Spring Boot 应用就绪事件 ({@link ApplicationReadyEvent}) 触发时，
 * 显式装配运行路径与各子系统（存储、大厅、对局引擎、本地网关），并将其纳入 {@link HubLifecycle} 统一启停编排，
 * 同时将核心引擎门面暴露为 Spring Bean 以便业务层直接依赖注入。
 *
 * @author cloud
 */
@Configuration
public class HubRuntime {

    /** 系统生命周期状态管理器 */
    private final HubLifecycle lifecycle;
    /** 基础数据目录解析器 */
    private final DataPathResolver paths;
    /** 账号库 Spring 托管入口（确保共享 SQLite 池优先就绪） */
    private final AccountDatabase accountDatabaseBean;
    /** 进程内本地网关传输实现（启动时校验消息处理器注册完整） */
    private final LocalGatewayTransport gatewayTransport;
    /** 账号数据库文件名或相对路径 */
    private final String accountDatabase;
    /** 桌子配置文件所在目录 */
    private final String tableConfigDir;
    /** 对局回放数据存储目录 */
    private final String replayDir;
    /** Web 端玩家离线判定超时时间（秒） */
    private final int webOfflineTimeoutSeconds;
    /** 机器人出牌最小拟人延迟（毫秒） */
    private final int robotDelayMinMs;
    /** 机器人出牌最大拟人延迟（毫秒） */
    private final int robotDelayMaxMs;
    /** 对局引擎业务工作线程数 */
    private final int gameWorkers;
    /** 对局引擎任务队列容量上限 */
    private final int gameQueueCapacity;
    /** 对局引擎数据库落库异步线程数 */
    private final int gameDatabaseThreads;

    /**
     * 构造运行时引导器并由 Spring 自动注入配置参数与受管组件。
     *
     * @param lifecycle                状态生命周期总线
     * @param paths                    路径解析器
     * @param accountDatabaseBean      账号库托管 Bean
     * @param gatewayTransport         本地进程内网关传输组件
     * @param accountDatabase          账号数据库相对路径
     * @param tableConfigDir           桌子配置目录
     * @param replayDir                回放保存目录
     * @param webOfflineTimeoutSeconds 网页离线超时阈值（秒）
     * @param robotDelayMinMs          机器人思考最小延迟（毫秒）
     * @param robotDelayMaxMs          机器人思考最大延迟（毫秒）
     * @param gameWorkers              对局工作线程数
     * @param gameQueueCapacity        对局工作队列长度
     * @param gameDatabaseThreads      对局落库线程数
     */
    public HubRuntime(HubLifecycle lifecycle, DataPathResolver paths,
                      AccountDatabase accountDatabaseBean,
                      LocalGatewayTransport gatewayTransport,
                      @Value("${account.db-path:data/lobby.db}") String accountDatabase,
                      @Value("${hub.table-config-dir:config}") String tableConfigDir,
                      @Value("${game.replay-dir:data/replay}") String replayDir,
                      @Value("${game.web-offline-timeout-seconds:30}") int webOfflineTimeoutSeconds,
                      @Value("${game.robot-operation-delay-min-ms:3000}") int robotDelayMinMs,
                      @Value("${game.robot-operation-delay-max-ms:6000}") int robotDelayMaxMs,
                      @Value("${game.worker-threads:4}") int gameWorkers,
                      @Value("${game.queue-capacity:100000}") int gameQueueCapacity,
                      @Value("${game.database-threads:2}") int gameDatabaseThreads) {
        this.lifecycle = lifecycle;
        this.paths = paths;
        this.accountDatabaseBean = accountDatabaseBean;
        this.gatewayTransport = gatewayTransport;
        this.accountDatabase = accountDatabase;
        this.tableConfigDir = tableConfigDir;
        this.replayDir = replayDir;
        this.webOfflineTimeoutSeconds = webOfflineTimeoutSeconds;
        this.robotDelayMinMs = robotDelayMinMs;
        this.robotDelayMaxMs = robotDelayMaxMs;
        this.gameWorkers = gameWorkers;
        this.gameQueueCapacity = gameQueueCapacity;
        this.gameDatabaseThreads = gameDatabaseThreads;
    }

    /**
     * 将嵌入式对局引擎门面暴露为 Spring Bean，方便 Web 层逐步从静态单例过渡到构造注入。
     *
     * @return Game 引擎实例
     */
    @Bean
    public Game hubGameEngine() {
        return Game.getInstance();
    }

    /**
     * 监听 Spring Boot 启动就绪事件，按拓扑顺序启动并校验各核心组件。
     */
    @EventListener(ApplicationReadyEvent.class)
    public void start() {
        String databasePath = paths.resolve(accountDatabase).toString();
        String resolvedConfigDir = paths.resolve(tableConfigDir).toString();
        ReplayDirectories.configure(paths.resolve(replayDir));
        GameRuntimeConfig.configure(webOfflineTimeoutSeconds, robotDelayMinMs, robotDelayMaxMs);

        HubSqlitePool pool = accountDatabaseBean.getPool();
        final HubSqlitePool sharedPool = (pool != null && !pool.isClosed())
                ? pool
                : HubSqlitePool.open(databasePath);

        // 按 STORAGE -> LOBBY -> GAME -> GATEWAY 拓扑顺序编排启停，停服时由 HubLifecycle 逆序释放
        lifecycle.start(Arrays.asList(
                managed(HubComponent.STORAGE,
                        sharedPool::ensureCoreSchema,
                        sharedPool::close),
                managed(HubComponent.LOBBY,
                        () -> LobbyTableManager.getInstance().init(resolvedConfigDir, sharedPool),
                        () -> LobbyTableManager.getInstance().shutdown()),
                managed(HubComponent.GAME,
                        () -> Game.getInstance().startEmbedded(databasePath, gameWorkers,
                                gameQueueCapacity, gameDatabaseThreads),
                        () -> Game.getInstance().shutdown()),
                managed(HubComponent.GATEWAY,
                        this::verifyGatewayReady,
                        gatewayTransport::shutdown)));

        lifecycle.markReady(HubComponent.WEB);
    }

    /**
     * 校验进程内网关已成功扫描并注册牌局消息处理器，避免包名配置错误导致静默失活。
     */
    private void verifyGatewayReady() {
        if (gatewayTransport.registeredHandlerCount() <= 0) {
            throw new IllegalStateException("LocalGatewayTransport 未注册任何牌局消息处理器");
        }
    }

    /**
     * 构造被生命周期总线托管的适配组件。
     *
     * @param component 组件类型枚举
     * @param start     启动动作
     * @param stop      停止动作
     * @return 包装后的可管理组件实例
     */
    private static ManagedComponent managed(HubComponent component, CheckedAction start, CheckedAction stop) {
        return new ManagedComponent() {
            @Override
            public HubComponent component() {
                return component;
            }

            @Override
            public void start() throws Exception {
                start.run();
            }

            @Override
            public void stop() throws Exception {
                stop.run();
            }
        };
    }

    /**
     * 允许抛出受检异常的动作函数式接口。
     */
    @FunctionalInterface
    private interface CheckedAction {
        /**
         * 执行具体的启动或停止逻辑。
         *
         * @throws Exception 运行期发生的异常
         */
        void run() throws Exception;
    }
}
