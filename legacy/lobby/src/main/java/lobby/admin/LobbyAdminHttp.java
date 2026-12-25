package lobby.admin;

import com.sun.net.httpserver.Headers;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import lobby.Lobby;
import lobby.db.*;
import lobby.client.ClientProto;
import model.tablemodel.TableModel;
import model.tablemodel.TableModelJson;
import model.tablemodel.RobotRoomTemplates;
import utils.registry.enums.ServerType;
import msg.registor.message.SMsg;
import net.connect.handle.ConnectHandler;
import proto.ModelProto;
import proto.ServerProto;
import tools.manager.HandleManager;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * 邀请管理轻量 HTTP（仅 admin token 可访问；供 web 反代）
 */
public class LobbyAdminHttp {
    private static final Logger logger = LoggerFactory.getLogger(LobbyAdminHttp.class);

    private HttpServer server;
    private static final AtomicInteger ROBOT_REQUEST_ID = new AtomicInteger(-2000000000);

    public void start(int port) throws IOException {
        if (port <= 0) {
            logger.info("Lobby admin HTTP 未启用 (port={})", port);
            return;
        }
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", port), 0);
        server.createContext("/invites", this::handleInvites);
        server.createContext("/users", this::handleUsers);
        server.createContext("/tables", this::handleTables);
        server.createContext("/robot-matches", this::handleRobotMatches);
        server.createContext("/records", this::handleRecords);
        server.createContext("/rooms/custom", this::handleCustomRoom);
        server.setExecutor(Executors.newCachedThreadPool());
        server.start();
        logger.info("Lobby admin HTTP 已启动: 127.0.0.1:{}", port);
    }

    private void handleRobotMatches(HttpExchange ex) throws IOException {
        if (!authenticateAdmin(ex).isPresent()) {
            writeJson(ex, 401, jsonError(401, "需要 admin 登录"));
            return;
        }
        if (!"POST".equalsIgnoreCase(ex.getRequestMethod())) {
            writeJson(ex, 405, jsonError(405, "method not allowed"));
            return;
        }
        Map<String, String> body = parseJsonObject(readBody(ex));
        int sourceRoomId = parseInt(body.get("roomId"), RobotRoomTemplates.MAHJONG_ROOM_ID);
        TableModel source = lobby.manager.table.TableManager.getInstance().getTableModel(sourceRoomId);
        if (source == null || !RobotRoomTemplates.isRobotRoom(sourceRoomId)) {
            writeJson(ex, 400, jsonError(400, "不支持的机器人验收玩法"));
            return;
        }
        ConnectHandler gameServer = Lobby.getInstance().getServerManager().getServerClient(ServerType.Game);
        if (gameServer == null) {
            writeJson(ex, 503, jsonError(503, "Game 服务不可用"));
            return;
        }

        int requestId = ROBOT_REQUEST_ID.incrementAndGet();
        TableModel model;
        try {
            model = AdminRobotMatchRules.create(source, body);
        } catch (IllegalArgumentException error) {
            writeJson(ex, 400, jsonError(400, error.getMessage()));
            return;
        }
        // 每种玩法复用一个管理员测试模板槽位，避免反复测试累积运行时模板。
        model.setId(30000 + sourceRoomId);
        lobby.manager.table.TableManager.getInstance().putRuntimeModel(model, "admin-robot-test");
        java.util.concurrent.CompletableFuture<ModelProto.RoomTableInfo> future =
                AdminRobotMatchPending.create(requestId);
        ModelProto.RoomRole role = ModelProto.RoomRole.newBuilder()
                .setRoleId(requestId)
                .setNickName(com.google.protobuf.ByteString.copyFromUtf8("管理员验收"))
                .setAvatar(com.google.protobuf.ByteString.copyFromUtf8("TMJSON:" + TableModelJson.toJson(model)))
                .build();
        ServerProto.ReqCreateGameTable request = ServerProto.ReqCreateGameTable.newBuilder()
                .setRoomId(model.getId()).setRoomRole(role).build();
        try {
            HandleManager.sendMsg(SMsg.REQ_CREATE_TABLE_MSG, request, gameServer,
                    ClientProto.PARSER, Math.abs(requestId), requestId, true);
            ModelProto.RoomTableInfo table = future.get(5, TimeUnit.SECONDS);
            writeJson(ex, 200, "{\"code\":0,\"msg\":\"已启动\",\"tableId\":"
                    + table.getTableId() + ",\"roomId\":" + table.getRoomId()
                    + ",\"gameType\":" + table.getGameType() + "}");
        } catch (Exception error) {
            AdminRobotMatchPending.remove(requestId);
            logger.error("启动管理员机器人验收局失败, roomId: {}", sourceRoomId, error);
            writeJson(ex, 500, jsonError(500, "启动失败: " + error.getMessage()));
        }
    }

    public void stop() {
        if (server != null) {
            server.stop(0);
            server = null;
        }
    }

    private void handleUsers(HttpExchange ex) throws IOException {
        Optional<UserEntity> admin = authenticateAdmin(ex);
        if (!admin.isPresent()) {
            writeJson(ex, 401, jsonError(401, "需要 admin 登录"));
            return;
        }
        String method = ex.getRequestMethod();
        if ("GET".equalsIgnoreCase(method)) {
            listUsers(ex);
            return;
        }
        if ("POST".equalsIgnoreCase(method) && ex.getRequestURI().getPath().endsWith("/enable")) {
            setUserEnabled(ex);
            return;
        }
        writeJson(ex, 405, jsonError(405, "method not allowed"));
    }

    private void handleTables(HttpExchange ex) throws IOException {
        Optional<UserEntity> admin = authenticateAdmin(ex);
        if (!admin.isPresent()) {
            writeJson(ex, 401, jsonError(401, "需要 admin 登录"));
            return;
        }
        if (!"GET".equalsIgnoreCase(ex.getRequestMethod())) {
            writeJson(ex, 405, jsonError(405, "method not allowed"));
            return;
        }
        listTables(ex);
    }

    private void listUsers(HttpExchange ex) throws IOException {
        UserRepository repo = Lobby.getInstance().getUserRepository();
        List<UserEntity> list = repo.listAll(200);
        int online = lobby.manager.UserManager.getInstance().getUserCount();
        StringBuilder sb = new StringBuilder();
        sb.append("{\"code\":0,\"online\":").append(online).append(",\"users\":[");
        for (int i = 0; i < list.size(); i++) {
            if (i > 0) sb.append(',');
            UserEntity u = list.get(i);
            boolean isOnline = lobby.manager.UserManager.getInstance().getUser(u.getId()) != null;
            sb.append('{')
                    .append("\"id\":").append(u.getId()).append(',')
                    .append("\"username\":\"").append(escape(u.getUsername())).append("\",")
                    .append("\"nickname\":\"").append(escape(nullToEmpty(u.getNickname()))).append("\",")
                    .append("\"enabled\":").append(u.isEnabled()).append(',')
                    .append("\"online\":").append(isOnline).append(',')
                    .append("\"createdAt\":").append(u.getCreatedAt()).append(',')
                    .append("\"lastLoginAt\":").append(u.getLastLoginAt() == null ? "null" : u.getLastLoginAt())
                    .append('}');
        }
        sb.append("]}");
        writeJson(ex, 200, sb.toString());
    }

    private void setUserEnabled(HttpExchange ex) throws IOException {
        Map<String, String> body = parseJsonObject(readBody(ex));
        long userId = 0;
        try {
            userId = Long.parseLong(body.getOrDefault("userId", "0"));
        } catch (NumberFormatException ignored) {
        }
        boolean enabled = !"false".equalsIgnoreCase(body.getOrDefault("enabled", "true"))
                && !"0".equals(body.get("enabled"));
        if (userId <= 0) {
            writeJson(ex, 400, jsonError(400, "缺少 userId"));
            return;
        }
        boolean ok = Lobby.getInstance().getUserRepository().setEnabled(userId, enabled);
        writeJson(ex, 200, ok ? "{\"code\":0,\"msg\":\"ok\"}" : jsonError(404, "用户不存在"));
    }

    private void listTables(HttpExchange ex) throws IOException {
        lobby.manager.table.TableManager tm = lobby.manager.table.TableManager.getInstance();
        proto.LobbyProto.AckRoomList rooms = tm.getAllRoomTable();
        StringBuilder sb = new StringBuilder();
        sb.append("{\"code\":0,\"onlineUsers\":")
                .append(lobby.manager.UserManager.getInstance().getUserCount())
                .append(",\"rooms\":[");
        for (int i = 0; i < rooms.getRoomListCount(); i++) {
            if (i > 0) sb.append(',');
            proto.ModelProto.Room room = rooms.getRoomList(i);
            sb.append("{\"roomId\":").append(room.getRoomId())
                    .append(",\"gameType\":").append(room.getGameType())
                    .append(",\"tables\":[");
            for (int j = 0; j < room.getTablesCount(); j++) {
                if (j > 0) sb.append(',');
                proto.ModelProto.RoomTableInfo t = room.getTables(j);
                sb.append("{\"tableId\":").append(t.getTableId())
                        .append(",\"roomId\":").append(t.getRoomId())
                        .append(",\"gameType\":").append(t.getGameType())
                        .append(",\"state\":").append(t.getStat())
                        .append(",\"ownerId\":").append(t.getOwnerId())
                        .append(",\"playerCount\":").append(t.getTableRolesCount())
                        .append('}');
            }
            sb.append("]}");
        }
        sb.append("]}");
        writeJson(ex, 200, sb.toString());
    }

    private void handleRecords(HttpExchange ex) throws IOException {
        if (!authenticateAdmin(ex).isPresent()) {
            writeJson(ex, 401, jsonError(401, "需要 admin 登录"));
            return;
        }
        if (!"GET".equalsIgnoreCase(ex.getRequestMethod())) {
            writeJson(ex, 405, jsonError(405, "method not allowed"));
            return;
        }
        Map<String, String> query = parseQuery(ex.getRequestURI().getRawQuery());
        int page = Math.max(parseInt(query.get("page"), 1), 1);
        int size = Math.min(Math.max(parseInt(query.get("size"), 20), 1), 100);
        List<Map<String, Object>> rows = new lobby.db.ScoreQueryRepository(SqliteDatabase.getInstance())
                .list((page - 1) * size, size);
        StringBuilder sb = new StringBuilder("{\"code\":0,\"page\":").append(page)
                .append(",\"size\":").append(size).append(",\"records\":[");
        for (int i = 0; i < rows.size(); i++) {
            if (i > 0) sb.append(',');
            sb.append(mapJson(rows.get(i)));
        }
        sb.append("]}");
        writeJson(ex, 200, sb.toString());
    }

    private void handleInvites(HttpExchange ex) throws IOException {
        Optional<UserEntity> admin = authenticateAdmin(ex);
        if (!admin.isPresent()) {
            writeJson(ex, 401, jsonError(401, "需要 admin 登录"));
            return;
        }

        String method = ex.getRequestMethod();
        if ("GET".equalsIgnoreCase(method)) {
            listInvites(ex);
            return;
        }
        if ("POST".equalsIgnoreCase(method)) {
            String path = ex.getRequestURI().getPath();
            if (path.endsWith("/revoke")) {
                revokeInvite(ex);
            } else if (path.endsWith("/reactivate")) {
                reactivateInvite(ex);
            } else {
                createInvite(ex, admin.get());
            }
            return;
        }
        writeJson(ex, 405, jsonError(405, "method not allowed"));
    }

    private void listInvites(HttpExchange ex) throws IOException {
        InviteRepository repo = Lobby.getInstance().getInviteRepository();
        List<InviteEntity> list = repo.listAll();
        StringBuilder sb = new StringBuilder();
        sb.append("{\"code\":0,\"invites\":[");
        for (int i = 0; i < list.size(); i++) {
            if (i > 0) {
                sb.append(',');
            }
            sb.append(toJson(list.get(i)));
        }
        sb.append("]}");
        writeJson(ex, 200, sb.toString());
    }

    private void createInvite(HttpExchange ex, UserEntity admin) throws IOException {
        Map<String, String> body = parseJsonObject(readBody(ex));
        String note = body.getOrDefault("note", "");
        int maxUses = parseInt(body.get("maxUses"), 1);
        int expiresDays = parseInt(body.get("expiresDays"), 7);
        Long expiresAt = null;
        if (expiresDays > 0) {
            expiresAt = System.currentTimeMillis() + expiresDays * 24L * 60 * 60 * 1000;
        }
        InviteEntity entity = Lobby.getInstance().getInviteRepository()
                .create(note, admin.getUsername(), expiresAt, maxUses);
        if (entity == null) {
            writeJson(ex, 500, jsonError(500, "创建失败"));
            return;
        }
        writeJson(ex, 200, "{\"code\":0,\"invite\":" + toJson(entity) + "}");
    }

    private void revokeInvite(HttpExchange ex) throws IOException {
        Map<String, String> body = parseJsonObject(readBody(ex));
        String token = body.get("token");
        if (token == null || token.isEmpty()) {
            writeJson(ex, 400, jsonError(400, "缺少 token"));
            return;
        }
        boolean ok = Lobby.getInstance().getInviteRepository().revoke(token);
        writeJson(ex, 200, ok ? "{\"code\":0,\"msg\":\"ok\"}" : jsonError(404, "邀请码不存在"));
    }

    private void reactivateInvite(HttpExchange ex) throws IOException {
        Map<String, String> body = parseJsonObject(readBody(ex));
        String token = body.get("token");
        if (token == null || token.isEmpty()) {
            writeJson(ex, 400, jsonError(400, "缺少 token"));
            return;
        }
        int expiresDays = parseInt(body.get("expiresDays"), 7);
        int additionalUses = parseInt(body.get("additionalUses"), 1);
        Long expiresAt = expiresDays > 0
                ? System.currentTimeMillis() + expiresDays * 24L * 60 * 60 * 1000
                : null;
        boolean ok = Lobby.getInstance().getInviteRepository()
                .reactivate(token, expiresAt, additionalUses);
        writeJson(ex, 200, ok ? "{\"code\":0,\"msg\":\"ok\"}" : jsonError(404, "邀请码不存在"));
    }

    private void handleCustomRoom(HttpExchange ex) throws IOException {
        if (!"POST".equalsIgnoreCase(ex.getRequestMethod())) {
            writeJson(ex, 405, jsonError(405, "method not allowed"));
            return;
        }
        Optional<UserEntity> user = authenticateUser(ex);
        if (!user.isPresent()) {
            writeJson(ex, 401, jsonError(401, "需要登录"));
            return;
        }
        Map<String, String> body = parseJsonObject(readBody(ex));
        int gameType = parseInt(body.get("gameType"), 1);
        if (gameType < 1 || gameType > 5) {
            writeJson(ex, 400, jsonError(400, "gameType 须为 1~5（麻将/斗地主/跑得快/拖拉机/牛牛）"));
            return;
        }
        lobby.manager.table.TableManager tm = lobby.manager.table.TableManager.getInstance();
        int modelId = tm.nextRuntimeModelId();
        model.tablemodel.TableModel tableModel = model.tablemodel.TableModelJson.parse(buildRulesJson(body, gameType, modelId));
        if (tableModel == null) {
            writeJson(ex, 400, jsonError(400, "规则无效"));
            return;
        }
        tableModel.setId(modelId);
        tableModel.setType(gameType);
        tm.putRuntimeModel(tableModel, user.get().getUsername());
        writeJson(ex, 200, "{\"code\":0,\"roomId\":" + modelId
                + ",\"gameType\":" + gameType
                + ",\"msg\":\"ok\"}");
        logger.info("自定义房间模板已注册, roomId: {}, type: {}, by: {}", modelId, gameType, user.get().getUsername());
    }

    private static String buildRulesJson(Map<String, String> body, int gameType, int modelId) {
        // 根据不同玩法推导默认座位数、起手手牌张数与底牌张数，防止跨玩法创房参数错位
        int defaultSeats = (gameType == 2 || gameType == 3) ? 3 : 4;
        int defaultCardNum = gameType == 2 ? 17 : (gameType == 3 ? 16 : (gameType == 4 ? 25 : (gameType == 5 ? 5 : 13)));
        int defaultExCardNum = gameType == 2 ? 3 : (gameType == 4 ? 8 : 0);
        StringBuilder sb = new StringBuilder();
        sb.append("{\"id\":").append(modelId);
        sb.append(",\"type\":").append(gameType);
        sb.append(",\"seatNum\":").append(parseInt(body.get("seatNum"), defaultSeats));
        sb.append(",\"cardNum\":").append(parseInt(body.get("cardNum"), defaultCardNum));
        sb.append(",\"exCardNum\":").append(parseInt(body.get("exCardNum"), defaultExCardNum));
        sb.append(",\"baseScore\":").append(parseInt(body.get("baseScore"), 1));
        sb.append(",\"maxFan\":").append(parseInt(body.get("maxFan"), 16));
        sb.append(",\"allowChi\":").append(parseInt(body.get("allowChi"), 1));
        sb.append(",\"allowDianPao\":").append(parseInt(body.get("allowDianPao"), 1));
        sb.append(",\"allowPeng\":").append(parseInt(body.get("allowPeng"), 1));
        sb.append(",\"allowGang\":").append(parseInt(body.get("allowGang"), 1));
        sb.append(",\"allowHu\":").append(parseInt(body.get("allowHu"), 1));
        sb.append(",\"allowSevenPairs\":").append(parseInt(body.get("allowSevenPairs"), 1));
        sb.append(",\"gameSubType\":").append(parseInt(body.get("gameSubType"), 0));
        sb.append(",\"gangScore\":").append(parseInt(body.get("gangScore"), 1));
        sb.append(",\"allowGangMing\":").append(parseInt(body.get("allowGangMing"), 1));
        sb.append(",\"allowGangAn\":").append(parseInt(body.get("allowGangAn"), 1));
        sb.append(",\"allowGangBu\":").append(parseInt(body.get("allowGangBu"), 1));
        sb.append(",\"totalRounds\":").append(parseInt(body.get("totalRounds"), 4));
        sb.append(",\"autoNextRound\":").append(parseInt(body.get("autoNextRound"), 0));
        sb.append(",\"autoPlay\":").append(parseInt(body.get("autoPlay"), 0));
        sb.append(",\"allowMultiHu\":").append(parseInt(body.get("allowMultiHu"), 0));
        sb.append('}');
        return sb.toString();
    }

    private Optional<UserEntity> authenticateUser(HttpExchange ex) {
        Headers headers = ex.getRequestHeaders();
        String auth = headers.getFirst("Authorization");
        if (auth == null || !auth.startsWith("Bearer ")) {
            return Optional.empty();
        }
        String token = auth.substring(7).trim();
        if (token.isEmpty()) {
            return Optional.empty();
        }
        UserRepository users = Lobby.getInstance().getUserRepository();
        Optional<UserEntity> user = users.findByToken(token);
        if (!user.isPresent() || !user.get().isEnabled()) {
            return Optional.empty();
        }
        return user;
    }

    private Optional<UserEntity> authenticateAdmin(HttpExchange ex) {
        Headers headers = ex.getRequestHeaders();
        String auth = headers.getFirst("Authorization");
        if (auth == null || !auth.startsWith("Bearer ")) {
            return Optional.empty();
        }
        String token = auth.substring(7).trim();
        if (token.isEmpty()) {
            return Optional.empty();
        }
        UserRepository users = Lobby.getInstance().getUserRepository();
        Optional<UserEntity> user = users.findByToken(token);
        if (!user.isPresent() || !user.get().isEnabled()) {
            return Optional.empty();
        }
        if (!"admin".equals(user.get().getUsername())) {
            return Optional.empty();
        }
        return user;
    }

    private static String toJson(InviteEntity e) {
        StringBuilder sb = new StringBuilder();
        sb.append('{');
        sb.append("\"id\":").append(e.getId()).append(',');
        sb.append("\"token\":\"").append(escape(e.getToken())).append("\",");
        sb.append("\"note\":\"").append(escape(nullToEmpty(e.getNote()))).append("\",");
        sb.append("\"createdBy\":\"").append(escape(nullToEmpty(e.getCreatedBy()))).append("\",");
        sb.append("\"createdAt\":").append(e.getCreatedAt()).append(',');
        sb.append("\"expiresAt\":").append(e.getExpiresAt() == null ? "null" : e.getExpiresAt()).append(',');
        sb.append("\"maxUses\":").append(e.getMaxUses()).append(',');
        sb.append("\"usedCount\":").append(e.getUsedCount()).append(',');
        sb.append("\"enabled\":").append(e.isEnabled()).append(',');
        sb.append("\"valid\":").append(e.isValidNow());
        sb.append('}');
        return sb.toString();
    }

    private static String jsonError(int code, String msg) {
        return "{\"code\":" + code + ",\"msg\":\"" + escape(msg) + "\"}";
    }

    private static String mapJson(Map<String, Object> map) {
        StringBuilder sb = new StringBuilder("{");
        int i = 0;
        for (Map.Entry<String, Object> e : map.entrySet()) {
            if (i++ > 0) sb.append(',');
            sb.append('"').append(escape(e.getKey())).append("\":");
            Object value = e.getValue();
            if (value instanceof Number || value instanceof Boolean) sb.append(value);
            else sb.append('"').append(escape(String.valueOf(value))).append('"');
        }
        return sb.append('}').toString();
    }

    private static Map<String, String> parseQuery(String raw) {
        Map<String, String> result = new LinkedHashMap<>();
        if (raw == null) return result;
        for (String item : raw.split("&")) {
            int i = item.indexOf('=');
            if (i > 0) result.put(item.substring(0, i), item.substring(i + 1));
        }
        return result;
    }

    private static void writeJson(HttpExchange ex, int status, String body) throws IOException {
        byte[] bytes = body.getBytes(StandardCharsets.UTF_8);
        ex.getResponseHeaders().set("Content-Type", "application/json; charset=utf-8");
        ex.getResponseHeaders().set("Access-Control-Allow-Origin", "*");
        ex.sendResponseHeaders(status, bytes.length);
        try (OutputStream os = ex.getResponseBody()) {
            os.write(bytes);
        }
    }

    private static String readBody(HttpExchange ex) throws IOException {
        try (InputStream in = ex.getRequestBody()) {
            byte[] buf = new byte[8192];
            StringBuilder sb = new StringBuilder();
            int n;
            while ((n = in.read(buf)) >= 0) {
                sb.append(new String(buf, 0, n, StandardCharsets.UTF_8));
            }
            return sb.toString();
        }
    }

    /**
     * 极简 JSON object 解析（仅 string/number 字段）
     */
    private static Map<String, String> parseJsonObject(String raw) {
        Map<String, String> map = new LinkedHashMap<>();
        if (raw == null || raw.isEmpty()) {
            return map;
        }
        String s = raw.trim();
        if (s.startsWith("{")) {
            s = s.substring(1);
        }
        if (s.endsWith("}")) {
            s = s.substring(0, s.length() - 1);
        }
        List<String> parts = splitTopLevel(s);
        for (String part : parts) {
            int idx = part.indexOf(':');
            if (idx <= 0) {
                continue;
            }
            String key = unquote(part.substring(0, idx).trim());
            String val = unquote(part.substring(idx + 1).trim());
            map.put(key, val);
        }
        return map;
    }

    private static List<String> splitTopLevel(String s) {
        List<String> parts = new ArrayList<>();
        StringBuilder cur = new StringBuilder();
        boolean inStr = false;
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if (c == '"' && (i == 0 || s.charAt(i - 1) != '\\')) {
                inStr = !inStr;
            }
            if (c == ',' && !inStr) {
                parts.add(cur.toString());
                cur.setLength(0);
            } else {
                cur.append(c);
            }
        }
        if (cur.length() > 0) {
            parts.add(cur.toString());
        }
        return parts;
    }

    private static String unquote(String v) {
        if (v == null) {
            return "";
        }
        v = v.trim();
        if (v.startsWith("\"") && v.endsWith("\"") && v.length() >= 2) {
            return v.substring(1, v.length() - 1);
        }
        return v;
    }

    private static int parseInt(String v, int def) {
        if (v == null || v.isEmpty() || "null".equals(v)) {
            return def;
        }
        try {
            return Integer.parseInt(v.trim());
        } catch (NumberFormatException e) {
            return def;
        }
    }

    private static String escape(String s) {
        if (s == null) {
            return "";
        }
        return s.replace("\\", "\\\\").replace("\"", "\\\"").replace("\n", "\\n");
    }

    private static String nullToEmpty(String s) {
        return s == null ? "" : s;
    }
}
