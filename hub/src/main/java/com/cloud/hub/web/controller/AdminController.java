package com.cloud.hub.web.controller;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import javax.validation.Valid;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import com.cloud.hub.common.annotation.Log;
import com.cloud.hub.common.annotation.RequiresAdmin;
import com.cloud.hub.common.core.domain.AjaxResult;
import com.cloud.hub.common.core.page.TableDataInfo;
import com.cloud.hub.common.enums.BusinessType;
import com.cloud.hub.framework.metrics.HubMetrics;
import com.cloud.hub.framework.security.LoginUser;
import com.cloud.hub.framework.security.SecurityUtils;
import com.cloud.hub.game.db.ScoreRepository;
import com.cloud.hub.game.inspector.MjTileCheatService;
import com.cloud.hub.game.inspector.TableInspectorService;
import com.cloud.hub.lobby.manager.UserManager;
import com.cloud.hub.web.account.AccountService;
import com.cloud.hub.web.account.AccountUser;
import com.cloud.hub.web.dto.InviteCreateDto;
import com.cloud.hub.web.dto.InviteReactivateDto;
import com.cloud.hub.web.dto.InviteRevokeDto;
import com.cloud.hub.web.dto.ShellExecDto;
import com.cloud.hub.web.dto.UserEnableDto;
import com.cloud.hub.web.service.ReplayService;
import com.cloud.hub.web.service.RoomManagementService;
import com.cloud.hub.web.service.ShellService;

/**
 * 管理后台核心控制器。
 * <p>
 * 提供邀请码管理、用户启停、活跃桌子监控、战局回放检索、机器人验收以及管理员远程终端等接口。
 * 全局由 {@link RequiresAdmin} 拦截鉴权，各领域请求直接路由至对应业务服务。
 *
 * @author cloud
 */
@RestController
@RequestMapping("/api/admin")
@RequiresAdmin
public class AdminController {

    /** 日志记录器 */
    private static final Logger logger = LoggerFactory.getLogger(AdminController.class);

    /** 账号与邀请码领域服务 */
    private final AccountService accountService;
    /** 房间模板与机器人验收编排服务 */
    private final RoomManagementService roomManagementService;
    /** 牌桌上帝视角透视服务 */
    private final TableInspectorService tableInspectorService;
    /** 麻将换牌调试服务 */
    private final MjTileCheatService mjTileCheatService;
    /** 对局回放记录查询与文件读取服务 */
    private final ReplayService replayService;
    /** 管理员远程受控 Shell 执行服务 */
    private final ShellService shellService;

    /**
     * 构造管理后台控制器。
     *
     * @param accountService        账号与邀请码服务
     * @param roomManagementService 房间与机器人验收编排服务
     * @param tableInspectorService 牌桌透视服务
     * @param mjTileCheatService    麻将换牌调试服务
     * @param replayService         回放查询服务
     * @param shellService          远程终端服务
     */
    public AdminController(AccountService accountService,
                           RoomManagementService roomManagementService,
                           TableInspectorService tableInspectorService,
                           MjTileCheatService mjTileCheatService,
                           ReplayService replayService,
                           ShellService shellService) {
        this.accountService = accountService;
        this.roomManagementService = roomManagementService;
        this.tableInspectorService = tableInspectorService;
        this.mjTileCheatService = mjTileCheatService;
        this.replayService = replayService;
        this.shellService = shellService;
    }

    /**
     * 查询系统内所有邀请码列表。
     *
     * @return 邀请码列表包装结果
     */
    @GetMapping("/invites")
    public AjaxResult list() {
        try {
            return AjaxResult.successData("invites", accountService.listInvites());
        } catch (Exception e) {
            return AjaxResult.error(500, e.getMessage());
        }
    }

    /**
     * 创建新的邀请码。
     *
     * @param body 邀请码创建请求体
     * @return 响应结果
     */
    @PostMapping("/invites")
    @Log(title = "邀请码管理", businessType = BusinessType.INSERT)
    public AjaxResult create(@RequestBody @Valid InviteCreateDto body) {
        LoginUser user = SecurityUtils.getRequiredUser();
        try {
            int maxUses = body.getMaxUses() != null ? body.getMaxUses() : 1;
            int expiresDays = body.getExpiresDays() != null ? body.getExpiresDays() : 7;
            Map<String, Object> invite = accountService.createInvite(
                    user.getUsername(), body.getNote(), maxUses, expiresDays);
            return AjaxResult.successData("invite", invite);
        } catch (Exception e) {
            return AjaxResult.error(500, e.getMessage());
        }
    }

    /**
     * 作废指定的邀请码。
     *
     * @param body 作废请求参数
     * @return 响应结果
     */
    @PostMapping("/invites/revoke")
    @Log(title = "邀请码管理", businessType = BusinessType.DELETE)
    public AjaxResult revoke(@RequestBody @Valid InviteRevokeDto body) {
        try {
            return accountService.revokeInvite(body.getToken())
                    ? AjaxResult.success()
                    : AjaxResult.error(404, "邀请码不存在");
        } catch (Exception e) {
            return AjaxResult.error(500, e.getMessage());
        }
    }

    /**
     * 重新激活或延长邀请码有效期。
     *
     * @param body 重新激活请求参数
     * @return 响应结果
     */
    @PostMapping("/invites/reactivate")
    @Log(title = "邀请码管理", businessType = BusinessType.UPDATE)
    public AjaxResult reactivate(@RequestBody @Valid InviteReactivateDto body) {
        try {
            int expiresDays = body.getExpiresDays() != null ? body.getExpiresDays() : 7;
            int additionalUses = body.getAdditionalUses() != null ? body.getAdditionalUses() : 1;
            return accountService.reactivateInvite(body.getToken(), expiresDays, additionalUses)
                    ? AjaxResult.success()
                    : AjaxResult.error(404, "邀请码不存在");
        } catch (Exception e) {
            return AjaxResult.error(500, e.getMessage());
        }
    }

    /**
     * 全量查询注册用户列表。
     *
     * @return 用户列表数据
     */
    @GetMapping("/users")
    public AjaxResult users() {
        List<Map<String, Object>> users = new ArrayList<>();
        for (AccountUser user : accountService.listUsers()) {
            Map<String, Object> row = new LinkedHashMap<>();
            row.put("id", user.id);
            row.put("username", user.username);
            row.put("nickname", user.nickname);
            row.put("enabled", user.enabled);
            row.put("createdAt", user.createdAt);
            row.put("lastLoginAt", user.lastLoginAt);
            users.add(row);
        }
        return AjaxResult.successData("users", users);
    }

    /**
     * 启用或禁用指定用户账号。
     *
     * @param body 账号状态更新参数
     * @return 响应结果
     */
    @PostMapping("/users/enable")
    @Log(title = "用户管理", businessType = BusinessType.UPDATE)
    public AjaxResult enableUser(@RequestBody @Valid UserEnableDto body) {
        boolean updated = accountService.setEnabledById(body.getUserId(), Boolean.TRUE.equals(body.getEnabled()));
        return updated ? AjaxResult.success() : AjaxResult.error(404, "用户不存在");
    }

    /**
     * 获取大厅当前存活的所有房间/桌子信息。
     *
     * @param tableId 可选指定桌号过滤
     * @return 桌子列表与在线人数统计
     */
    @GetMapping("/tables")
    public AjaxResult tables(@RequestParam(value = "tableId", required = false) Long tableId) {
        List<Map<String, Object>> tables = tableInspectorService.listAllTablesOverview(tableId);
        // 同步输出 tables 与 rooms 键，保持管理前端历史字段兼容
        return AjaxResult.successData("tables", tables)
                .put("rooms", tables)
                .put("onlineUsers", UserManager.getInstance().getUserCount());
    }

    /**
     * 查询指定桌子的上帝视角透视详情（包含状态码、各玩家手牌明牌、牌堆与底牌）。
     *
     * @param tableId 桌号
     * @return 牌桌上帝视角全景透视数据
     */
    @GetMapping("/tables/{tableId}")
    public AjaxResult tableDetail(@PathVariable("tableId") long tableId) {
        Map<String, Object> detail = tableInspectorService.getTableDetail(tableId);
        if (detail == null) {
            return AjaxResult.error(404, "桌子不存在或已解散");
        }
        return AjaxResult.successData("table", detail);
    }

    /**
     * 管理员强制解散指定牌桌。
     *
     * @param tableId 目标桌号
     * @return 操作结果
     */
    @PostMapping("/tables/{tableId}/dismiss")
    @Log(title = "强制解散牌桌", businessType = BusinessType.DELETE)
    public AjaxResult dismissTable(@PathVariable("tableId") long tableId) {
        boolean dismissed = tableInspectorService.dismissTable(tableId);
        return dismissed ? AjaxResult.success("已发起解散") : AjaxResult.error(404, "桌子不存在或已解散");
    }

    /**
     * 对指定麻将桌执行换牌调试命令（动态替换剩余摸牌或杠牌）。
     *
     * @param tableId 桌号
     * @param body    包含 command 命令字符串的请求体
     * @return 执行反馈结果
     */
    @PostMapping("/tables/{tableId}/mj-cheat")
    @Log(title = "牌桌换牌调试", businessType = BusinessType.UPDATE)
    public AjaxResult mjCheat(@PathVariable("tableId") long tableId, @RequestBody Map<String, Object> body) {
        String command = body.get("command") != null ? String.valueOf(body.get("command")) : "";
        if (command.isEmpty() && body.containsKey("action")) {
            command = body.get("action") + " " + body.get("tile");
        }
        String msg = mjTileCheatService.executeCommand(tableId, command);
        boolean success = !msg.startsWith("错误");
        AjaxResult result = success ? AjaxResult.successData("message", msg) : AjaxResult.error(400, msg);
        return result.put("cheatStatus", mjTileCheatService.getCheatStatus(tableId));
    }

    /**
     * 发起机器人对局测试。
     *
     * @param body 对局配置参数
     * @return 创建结果
     */
    @PostMapping("/robot-matches")
    @Log(title = "机器人对局", businessType = BusinessType.INSERT)
    public AjaxResult createRobotMatch(@RequestBody Map<String, Object> body) {
        Map<String, Object> payload = new HashMap<>(body);
        payload.remove("sessionId");
        try {
            AjaxResult result = AjaxResult.success();
            result.putAll(roomManagementService.createRobotMatch(payload));
            return result;
        } catch (IllegalArgumentException e) {
            return AjaxResult.error(400, e.getMessage());
        } catch (Exception e) {
            return AjaxResult.error(500, "启动失败: " + e.getMessage());
        }
    }

    /**
     * 分页检索全局对局回放文件列表。
     *
     * @param page     当前页码
     * @param size     分页大小
     * @param category 分类过滤
     * @param gameType 玩法类型
     * @return 分页回放列表
     */
    @GetMapping("/replays")
    public AjaxResult replays(@RequestParam(required = false, defaultValue = "1") int page,
                              @RequestParam(required = false, defaultValue = "20") int size,
                              @RequestParam(required = false, defaultValue = "") String category,
                              @RequestParam(required = false, defaultValue = "") String gameType) {
        Map<String, Object> result = replayService.page(page, size, category, gameType);
        result.put("code", 0);
        return toAjax(result);
    }

    /**
     * 分页查询游戏大厅持久化对局记录。
     *
     * @param page 页码
     * @param size 每页记录条数
     * @return 表格分页结构
     */
    @GetMapping("/records")
    public TableDataInfo records(@RequestParam(required = false, defaultValue = "1") int page,
                                 @RequestParam(required = false, defaultValue = "20") int size) {
        List<Map<String, Object>> records = ScoreRepository.getInstance().listRecords(page, size);
        long total = records != null ? records.size() : 0;
        return TableDataInfo.build(records, total, page, size);
    }

    /**
     * 获取指定日期和文件名的回放详情。
     *
     * @param date 日期目录
     * @param name 文件名
     * @return 回放详情
     */
    @GetMapping("/replays/detail")
    public AjaxResult replayDetail(@RequestParam String date, @RequestParam String name) {
        return toAjax(replayService.getReplay(date, name));
    }

    /**
     * 根据回放码快捷解析回放详情。
     *
     * @param code 回放提取码 (日期/文件名)
     * @return 回放详情或校验错误
     */
    @GetMapping("/replays/code")
    public AjaxResult replayByCode(@RequestParam String code) {
        int slash = code == null ? -1 : code.indexOf('/');
        if (slash <= 0 || slash == code.length() - 1) {
            return AjaxResult.error(400, "回放码格式为 日期/文件名");
        }
        return toAjax(replayService.getReplay(code.substring(0, slash), code.substring(slash + 1)));
    }

    /**
     * 获取当前管理员 Linux 虚拟终端工作目录。
     *
     * @return 包含当前工作目录信息
     */
    @GetMapping("/shell")
    public AjaxResult shellCwd() {
        LoginUser user = SecurityUtils.getRequiredUser();
        String cwd = shellService.currentCwd(user.getSessionId());
        return AjaxResult.success()
                .put("cwd", cwd)
                .put("user", "ec2-user")
                .put("host", "server");
    }

    /**
     * 管理员执行单行 Shell 终端命令。
     *
     * @param body 终端执行请求体
     * @return 执行输出、返回值与最新工作路径
     */
    @PostMapping("/shell")
    @Log(title = "管理员终端", businessType = BusinessType.EXECUTE)
    public AjaxResult shellExec(@RequestBody @Valid ShellExecDto body) {
        LoginUser user = SecurityUtils.getRequiredUser();
        String sessionId = user.getSessionId();
        String command = body.getCommand();
        logger.info("管理员终端执行, user: {}, cmd: {}", user.getUsername(), command);

        Map<String, Object> exec = shellService.execute(sessionId, command);
        exec.put("msg", "success");
        Object exit = exec.remove("code");
        exec.put("exitCode", exit == null ? 0 : exit);
        exec.put("code", 0);
        return toAjax(exec);
    }

    /**
     * 查询系统实时监控与运行时度量指标（仅限管理员访问）。
     *
     * @return 包含实时在线人数、活跃桌子、累计对局数、JVM 性能等指标
     */
    @GetMapping("/metrics")
    public AjaxResult metrics() {
        return AjaxResult.success(HubMetrics.getInstance().getSystemOverview());
    }

    private AjaxResult toAjax(Map<String, Object> result) {
        if (result == null) {
            return AjaxResult.error(500, "服务返回为空");
        }
        AjaxResult ajax = new AjaxResult();
        ajax.putAll(result);
        return ajax;
    }
}
