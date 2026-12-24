package com.cloud.hub.game.domain.table;

import java.util.Set;

import com.cloud.hub.game.domain.cards.Card;
import com.google.protobuf.ByteString;

import proto.GameProto;
import proto.ModelProto;

/**
 * 牌桌通用 Protobuf 协议包构建器。
 * <p>
 * 集中组装入桌回包、桌元信息、状态切换通知、大厅视图快照、多局总结算及断线重连基础快照，
 * 避免 {@link Table} 被大量协议拼装代码稀释核心状态逻辑。
 *
 * @author cloud
 */
final class TableProtocolBuilder {

    private TableProtocolBuilder() {
    }

    /**
     * 构建入桌与座位变更共用的玩家列表应答包。
     *
     * @param table 牌桌实例
     * @return 入桌应答协议包
     */
    static GameProto.AckEnterTable buildEnterTableAck(Table table) {
        GameProto.AckEnterTable.Builder response = GameProto.AckEnterTable.newBuilder()
                .setTableInfo(buildTableInfo(table));
        for (TableUser tableUser : table.getUsers().values()) {
            response.addPlayers(GameProto.Player.newBuilder()
                    .setPosition(tableUser.getSeated())
                    .setRoleId(tableUser.getUserId())
                    .setNickName(ByteString.copyFromUtf8(
                            tableUser.getNick() == null ? "" : tableUser.getNick()))
                    .setAvatar(ByteString.copyFromUtf8(
                            tableUser.getHead() == null ? "" : tableUser.getHead()))
                    .build());
        }
        return response.build();
    }

    /**
     * 构建基础牌桌元信息（桌号、房间模板 ID、当前局数、总局数）。
     *
     * @param table 牌桌实例
     * @return 牌桌元信息协议包
     */
    static GameProto.TableInfo buildTableInfo(Table table) {
        return GameProto.TableInfo.newBuilder()
                .setTableId(table.getTableId())
                .setRoomId(table.getRoomId())
                .setCurrentRound(table.getCurrentRound())
                .setTotalRounds(table.getTableModel().getTotalRounds())
                .build();
    }

    /**
     * 构建带局数信息的统一牌桌状态通知。
     *
     * @param table    牌桌实例
     * @param state    状态编号
     * @param start    状态起始时间戳（毫秒）
     * @param duration 状态持续时长（秒）
     * @return 状态通知协议包
     */
    static GameProto.NotTableState buildStateNotification(Table table, int state, long start, int duration) {
        return GameProto.NotTableState.newBuilder()
                .setState(state)
                .setStateStart(start)
                .setStateDuration(duration)
                .setCurrentRound(table.getCurrentRound())
                .setTotalRounds(table.getTableModel().getTotalRounds())
                .build();
    }

    /**
     * 构建供大厅展示的牌桌只读成员信息快照。
     *
     * @param table 牌桌实例
     * @return 大厅房间桌信息协议包
     */
    static ModelProto.RoomTableInfo buildRoomTableInfo(Table table) {
        ModelProto.RoomTableInfo.Builder builder = ModelProto.RoomTableInfo.newBuilder()
                .setTableId(table.getTableId())
                .setRoomId(table.getRoomId())
                .setOwnerId(table.getOwnerId())
                .setCreatorId(table.getOwnerId())
                .setGameType(table.getGameType());
        for (TableUser user : table.getSeatUsers().values()) {
            if (user == null) {
                continue;
            }
            builder.addTableRoles(ModelProto.RoomRole.newBuilder()
                    .setRoleId(user.getUserId())
                    .setNickName(ByteString.copyFromUtf8(user.getNick()))
                    .build());
        }
        return builder.build();
    }

    /**
     * 构建多局汇总总结算通知包。
     *
     * @param table 牌桌实例
     * @return 总结算通知协议包
     */
    static GameProto.NotGameResult buildGameResult(Table table) {
        GameResult gameResult = table.getGameResult();
        int seatNum = table.getTableModel().getSeatNum();
        GameProto.NotGameResult.Builder builder = GameProto.NotGameResult.newBuilder()
                .setTotalRounds(gameResult.getTotalRounds())
                .setCompletedRounds(gameResult.getCompletedRounds());
        for (int i = 0; i < seatNum; i++) {
            builder.addTotalScores(GameProto.SeatScore.newBuilder()
                    .setSeat(i)
                    .setScore(gameResult.getTotalScore(i))
                    .build());
        }
        for (GameResult.RoundEntry entry : gameResult.getRoundEntries()) {
            GameProto.RoundSummary.Builder summary = GameProto.RoundSummary.newBuilder()
                    .setRound(entry.getRound())
                    .setWinnerSeat(entry.getWinnerSeat())
                    .setFan(entry.getScore())
                    .setWinType(ByteString.copyFromUtf8(entry.getWinType() == null ? "" : entry.getWinType()));
            for (int i = 0; i < seatNum; i++) {
                summary.addSeatScores(GameProto.SeatScore.newBuilder()
                        .setSeat(i)
                        .setScore(entry.getScores()[i])
                        .build());
            }
            builder.addRounds(summary.build());
        }
        return builder.build();
    }

    /**
     * 构建面向指定观察者的基础断线重连快照构建器（仅向本人下发手牌明文）。
     *
     * @param table           牌桌实例
     * @param viewer          当前快照观察者
     * @param snapshotVersion 快照单调递增版本号
     * @return 填充公共字段后的快照 Builder
     */
    static GameProto.AckTableSnapshot.Builder newSnapshotBuilder(Table table, TableUser viewer, long snapshotVersion) {
        GameProto.AckTableSnapshot.Builder builder = GameProto.AckTableSnapshot.newBuilder()
                .setTableId(table.getTableId())
                .setGameType(table.getGameType())
                .setVersion(snapshotVersion)
                .setRound(table.getCurrentRound())
                .setState(table.getTableState().getId())
                .setStateStart(table.getStateStartTime())
                .setStateDuration(table.getTableState().getOverTime())
                .setOpSeat(table.getOp().getCurrOpSeat());
        Set<GameProto.OpInfo> choices = table.getOp().getSeatOps(viewer.getSeated());
        if (choices != null) {
            builder.addAllChoices(choices);
        }
        for (TableUser user : table.getSeatUsers().values()) {
            GameProto.SnapshotPlayer.Builder player = GameProto.SnapshotPlayer.newBuilder()
                    .setRoleId(user.getUserId())
                    .setSeat(user.getSeated())
                    .setNick(ByteString.copyFromUtf8(user.getNick() == null ? "" : user.getNick()))
                    .setOnline(user.isOnline())
                    .setCardCount(user.getCards().size())
                    .setTotalScore(table.getGameResult().getTotalScore(user.getSeated()));
            // 仅对观察者本人填充具体手牌，防止向其他玩家泄露私牌信息
            if (user == viewer) {
                for (Card card : user.getCards()) {
                    player.addCards(card.getId());
                }
            }
            builder.addPlayers(player);
        }
        return builder;
    }
}
