package com.cloud.hub.web.service;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

import org.springframework.stereotype.Service;

import com.cloud.hub.game.Game;
import com.cloud.hub.game.domain.table.Table;
import com.cloud.hub.lobby.manager.table.LobbyTableManager;
import com.google.protobuf.ByteString;

import model.tablemodel.RobotRoomTemplates;
import model.tablemodel.TableModel;
import model.tablemodel.TableModelJson;
import proto.ModelProto;

/**
 * 房间模板注册与管理员机器人验收对局编排服务。
 * <p>
 * 负责玩家自定义规则房间模板构建、管理后台机器人对局压测启动及大厅注册，
 * 取代历史分布式过渡胶水类 {@code LobbyAdminClient} 中的房间编排职责。
 *
 * @author cloud
 */
@Service
public class RoomManagementService {

    /** 压测/验收机器人虚拟角色 ID 生成基准（负数区间，避免与真实用户 ID 冲突） */
    private static final AtomicInteger ROBOT_ID = new AtomicInteger(-2000000000);

    /**
     * 发起管理后台机器人对局验收并自动填满机器座位。
     *
     * @param body 对局模板与规则覆盖参数（含 roomId、totalRounds、baseScore、maxFan 等）
     * @return 包含 tableId / roomId / gameType 的创建结果字典
     * @throws Exception 当参数非法、建桌超时或执行失败时抛出
     */
    public Map<String, Object> createRobotMatch(Map<String, Object> body) throws Exception {
        int roomId = integer(body.get("roomId"), RobotRoomTemplates.MAHJONG_ROOM_ID);
        TableModel source = LobbyTableManager.getInstance().getTableModel(roomId);
        if (source == null || !RobotRoomTemplates.isRobotRoom(roomId)) {
            throw new IllegalArgumentException("不支持的机器人验收玩法");
        }
        Map<String, String> values = new LinkedHashMap<>();
        for (Map.Entry<String, Object> entry : body.entrySet()) {
            if (entry.getValue() != null) {
                values.put(entry.getKey(), String.valueOf(entry.getValue()));
            }
        }
        TableModel model = AdminRobotMatchRules.create(source, values);
        // 30000+ 号段专用于管理后台验收房，避免与官方模板和玩家自定义房号段冲突
        model.setId(30000 + roomId);
        LobbyTableManager.getInstance().putRuntimeModel(model, "admin-robot-test");
        int robotId = ROBOT_ID.incrementAndGet();
        ModelProto.RoomRole role = ModelProto.RoomRole.newBuilder()
                .setRoleId(robotId)
                .setNickName(ByteString.copyFromUtf8("管理员验收"))
                .setAvatar(ByteString.copyFromUtf8("TMJSON:" + TableModelJson.toJson(model)))
                .build();
        Table table = Game.getInstance().getTableManager()
                .createTableAsync(model.getId(), role).get(5, TimeUnit.SECONDS);
        table.execute("管理后台填充机器人", table::fillRobotSeats).get(5, TimeUnit.SECONDS);
        ModelProto.RoomTableInfo info = ModelProto.RoomTableInfo.newBuilder()
                .setTableId(table.getTableId())
                .setRoomId(model.getId())
                .setGameType(model.getType())
                .setCreatorId(robotId)
                .setOwnerId(robotId)
                .addTableRoles(role)
                .build();
        LobbyTableManager.getInstance().putRoomInfo(info);

        Map<String, Object> result = new LinkedHashMap<>();
        result.put("tableId", table.getTableId());
        result.put("roomId", model.getId());
        result.put("gameType", model.getType());
        return result;
    }

    /**
     * 注册自定义规则房间模板并返回新分配的运行时房间 ID。
     *
     * @param username 创建者用户名
     * @param body     自定义规则参数（需包含 gameType 1~5 及可选局数/底分/玩法开关）
     * @return 包含 roomId / gameType 的注册结果字典
     */
    public Map<String, Object> createCustomRoom(String username, Map<String, Object> body) {
        int gameType = integer(body.get("gameType"), 1);
        if (gameType < 1 || gameType > 5) {
            throw new IllegalArgumentException("gameType 须为 1~5（麻将/斗地主/跑得快/拖拉机/牛牛）");
        }
        LobbyTableManager manager = LobbyTableManager.getInstance();
        int modelId = manager.nextRuntimeModelId();
        TableModel model = TableModelJson.parse(rulesJson(body, gameType, modelId));
        if (model == null) {
            throw new IllegalArgumentException("规则无效");
        }
        model.setId(modelId);
        model.setType(gameType);
        manager.putRuntimeModel(model, username != null ? username : "player");

        Map<String, Object> result = new LinkedHashMap<>();
        result.put("roomId", modelId);
        result.put("gameType", gameType);
        return result;
    }

    private static int integer(Object value, int fallback) {
        if (value == null) {
            return fallback;
        }
        try {
            return Integer.parseInt(String.valueOf(value));
        } catch (Exception e) {
            return fallback;
        }
    }

    private static String rulesJson(Map<String, Object> b, int type, int id) {
        // 根据玩法类型自动推导默认座位数、起手牌数与底牌数，防止跨玩法创房参数错位
        int defaultSeats = (type == 2 || type == 3) ? 3 : 4;
        int defaultCardNum = type == 2 ? 17 : (type == 3 ? 16 : (type == 4 ? 25 : (type == 5 ? 5 : 13)));
        int defaultExCardNum = type == 2 ? 3 : (type == 4 ? 8 : 0);
        StringBuilder s = new StringBuilder("{\"id\":").append(id).append(",\"type\":").append(type);
        append(s, "seatNum", integer(b.get("seatNum"), defaultSeats));
        append(s, "cardNum", integer(b.get("cardNum"), defaultCardNum));
        append(s, "exCardNum", integer(b.get("exCardNum"), defaultExCardNum));
        append(s, "baseScore", integer(b.get("baseScore"), 1));
        append(s, "maxFan", integer(b.get("maxFan"), 16));
        append(s, "allowChi", integer(b.get("allowChi"), 1));
        append(s, "allowDianPao", integer(b.get("allowDianPao"), 1));
        append(s, "allowPeng", integer(b.get("allowPeng"), 1));
        append(s, "allowGang", integer(b.get("allowGang"), 1));
        append(s, "allowHu", integer(b.get("allowHu"), 1));
        append(s, "allowSevenPairs", integer(b.get("allowSevenPairs"), 1));
        append(s, "gameSubType", integer(b.get("gameSubType"), 0));
        append(s, "gangScore", integer(b.get("gangScore"), 1));
        append(s, "allowGangMing", integer(b.get("allowGangMing"), 1));
        append(s, "allowGangAn", integer(b.get("allowGangAn"), 1));
        append(s, "allowGangBu", integer(b.get("allowGangBu"), 1));
        append(s, "totalRounds", integer(b.get("totalRounds"), 4));
        append(s, "autoNextRound", integer(b.get("autoNextRound"), 0));
        append(s, "autoPlay", integer(b.get("autoPlay"), 0));
        append(s, "allowMultiHu", integer(b.get("allowMultiHu"), 0));
        return s.append('}').toString();
    }

    private static void append(StringBuilder s, String key, int value) {
        s.append(",\"").append(key).append("\":").append(value);
    }

    /**
     * 管理后台机器人验收房的规则参数校验与覆盖助手。
     */
    private static final class AdminRobotMatchRules {

        private AdminRobotMatchRules() {
        }

        static TableModel create(TableModel source, Map<String, String> input) {
            TableModel model = TableModelJson.parse(TableModelJson.toJson(source));
            if (model == null) {
                throw new IllegalArgumentException("规则无效");
            }
            model.setTotalRounds(value(input, "totalRounds", 3, 1, 20));
            model.setBaseScore(value(input, "baseScore", source.getBaseScore(), 1, 100));
            model.setMaxFan(value(input, "maxFan", source.getMaxFan(), 1, 128));
            if (model.getType() == 1) {
                model.setAllowChi(flag(input, "allowChi", source.getAllowChi()));
                model.setAllowDianPao(flag(input, "allowDianPao", source.getAllowDianPao()));
                model.setAllowGang(flag(input, "allowGang", source.getAllowGang()));
                model.setAllowSevenPairs(flag(input, "allowSevenPairs", source.getAllowSevenPairs()));
                model.setAllowMultiHu(flag(input, "allowMultiHu", source.getAllowMultiHu()));
            }
            model.setAutoNextRound(1);
            model.setAutoPlay(1);
            return model;
        }

        private static int flag(Map<String, String> input, String key, int fallback) {
            return value(input, key, fallback, 0, 1);
        }

        private static int value(Map<String, String> input, String key, int fallback, int min, int max) {
            String raw = input.get(key);
            int value;
            try {
                value = raw == null ? fallback : Integer.parseInt(raw);
            } catch (NumberFormatException error) {
                throw new IllegalArgumentException(key + " 格式错误");
            }
            if (value < min || value > max) {
                throw new IllegalArgumentException(key + " 超出范围");
            }
            return value;
        }
    }
}
