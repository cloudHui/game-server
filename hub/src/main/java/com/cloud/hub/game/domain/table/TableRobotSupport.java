package com.cloud.hub.game.domain.table;

import java.util.concurrent.ThreadLocalRandom;
import java.util.concurrent.atomic.AtomicInteger;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import model.tablemodel.RobotRoomTemplates;
import proto.ConstProto;
import proto.ModelProto;

/**
 * 牌桌陪练机器人补位与身份生成协作者。
 * <p>
 * 负责负向机器人 ID 分配、随机英文昵称生成、自动补满空位及首局手动加机器人校验，
 * 将机器人辅助逻辑从 {@link Table} 主流程中解耦。
 *
 * @author cloud
 */
final class TableRobotSupport {

    /** 日志记录器 */
    private static final Logger logger = LoggerFactory.getLogger(TableRobotSupport.class);
    /** 全局负向机器人 ID 序列（从 -100001 递减，与正数真人 userId 严格隔离） */
    private static final AtomicInteger ROBOT_ID_SEQ = new AtomicInteger(-100000);
    /** 随机机器人昵称字母表 */
    private static final String BOT_NAME_ALPHABET = "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz";

    private TableRobotSupport() {
    }

    /**
     * 自动补齐牌桌全部空位为机器人，并在补位成功后开启本桌运行时托管。
     *
     * @param table 目标牌桌
     */
    static void fillRobotSeats(Table table) {
        int added = 0;
        while (!table.sitFull()) {
            if (seatOneRobot(table) == 0) {
                break;
            }
            added++;
        }
        if (added > 0) {
            table.enableRuntimeAutoPlay();
            logger.info("桌子补机器人完成, tableId: {}, added: {}, seats: {}/{}",
                    table.getTableId(), added, table.getSeatUsers().size(), table.getTableModel().getSeatNum());
            table.notifySeatPlayers();
        }
    }

    /**
     * 在首局开局前等待阶段向空位手动添加一名陪练机器人。
     *
     * @param table 目标牌桌
     * @return 添加成功返回 true，座位已满或已开局返回 false
     */
    static boolean addOneRobot(Table table) {
        // 仅允许首局开局前补位，防止牛牛等非满座开局玩法在中途或局间塞入 0 手牌机器人破坏结算
        if (table.sitFull() || table.gaming() || table.getCurrentRound() > 1) {
            return false;
        }
        int botId = seatOneRobot(table);
        if (botId == 0) {
            return false;
        }
        table.enableRuntimeAutoPlay();
        logger.info("手动添加机器人入座, tableId: {}, botId: {}, seated: {}/{}",
                table.getTableId(), botId, table.getSeatUsers().size(), table.getTableModel().getSeatNum());
        table.notifySeatPlayers();
        return true;
    }

    /**
     * 判断指定牌桌是否属于机器人快速对局房。
     *
     * @param table 目标牌桌
     * @return true 表示属于机器人房或由机器人创建
     */
    static boolean isRobotRoom(Table table) {
        ModelProto.RoomRole creator = table.getCreator();
        return RobotRoomTemplates.isRobotRoom(table.getRoomId())
                || (creator != null && creator.getRoleId() < 0);
    }

    /**
     * 生成单个负向 ID 机器人并执行入座与自动准备。
     *
     * @param table 目标牌桌
     * @return 成功入座返回负向机器人 ID，失败返回 0
     */
    private static int seatOneRobot(Table table) {
        int botId = ROBOT_ID_SEQ.decrementAndGet();
        if (botId >= 0) {
            ROBOT_ID_SEQ.set(-100000);
            botId = ROBOT_ID_SEQ.decrementAndGet();
        }
        TableUser bot = new TableUser(botId, "", randomBotName(), 0);
        bot.setRobot(true);
        int result = table.addUser(bot);
        if (result != ConstProto.Result.SUCCESS_VALUE) {
            logger.warn("补机器人失败, tableId: {}, result: {}", table.getTableId(), result);
            return 0;
        }
        table.addReady(botId);
        return botId;
    }

    /**
     * 生成 10 位随机英文字母作为机器人昵称，避免直接暴露机器人标识。
     *
     * @return 10 位随机昵称
     */
    private static String randomBotName() {
        StringBuilder name = new StringBuilder(10);
        for (int i = 0; i < 10; i++) {
            name.append(BOT_NAME_ALPHABET.charAt(ThreadLocalRandom.current().nextInt(BOT_NAME_ALPHABET.length())));
        }
        return name.toString();
    }
}
