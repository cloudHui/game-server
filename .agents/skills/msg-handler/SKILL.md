---
name: msg-handler
description: >-
  为 game-server 新增或修改网络消息处理链路的全流程脚手架。
  当用户提出“加个接口”、“处理客户端请求”、“实现某个消息业务”时调用。
---

# Msg-Handler 全链路消息脚手架技能

## 何时使用
- 客户端有新需求，需要服务端暴露长连接消息接口；
- 新增棋牌操作（如理牌、摸牌、听牌、抢庄、托管）；
- 扩展大厅与对局交互协议。

## 标准流水线（四步闭环）

### 第一步：检查并更新 Proto 协议
- 确认 `proto/src/main/java/` 下是否有对应的消息结构体；
- 若无，使用技能 `proto-gen` 编写 `ReqXxx` 与 `AckXxx`，并执行 `genProto.bat` / `./genProto.sh` 重新生成 Java 类。

### 第二步：注册消息常量与 `@ClassField` 注解
在 `proto/src/main/java/msg/registor/message/` 对应的常量类（`GMsg` / `LMsg` / `SMsg`）中添加消息编号：
```java
@ClassField(value = GameProto.ReqPlayCard.class, des = "出牌请求")
public static final int REQ_PLAY_CARD = CMsg.GAME_TYPE | 25;

@ClassField(value = GameProto.AckPlayCard.class, des = "出牌响应")
public static final int ACK_PLAY_CARD = CMsg.GAME_TYPE | 26;
```
> **注意**：`utils.registry.HandlerRegistry` 启动时会自动扫描并绑定 MsgId 与 Proto Class，无需手动维护路由表。

### 第三步：编写 Handler 处理类
- 包路径：`com.cloud.hub.game.handle.role`
- 命名：`ReqXxxHandle.java`
- 接口：实现 `net.handler.Handler`
- 注解：标注 `@ProcessType(GMsg.REQ_PLAY_CARD)`（`utils.registry.annotation.ProcessType`）
- 结构：
  ```java
  package com.cloud.hub.game.handle.role;

  import org.slf4j.Logger;
  import org.slf4j.LoggerFactory;

  import com.cloud.hub.game.handle.TableHandlerHelper;
  import com.google.protobuf.Message;

  import msg.registor.message.GMsg;
  import net.client.Sender;
  import net.handler.Handler;
  import proto.GameProto;
  import utils.registry.annotation.ProcessType;

  @ProcessType(GMsg.REQ_PLAY_CARD)
  public class ReqPlayCardHandle implements Handler {
      private static final Logger logger = LoggerFactory.getLogger(ReqPlayCardHandle.class);

      @Override
      public boolean handler(Sender sender, int clientId, Message message, long mapId, int sequence) {
          GameProto.ReqPlayCard req = (GameProto.ReqPlayCard) message;
          logger.info("收到玩家出牌请求, userId: {}, tableId: {}", clientId, mapId);

          // 统一切入目标牌桌单线程串行队列，自动处理桌不存在兜底与异常隔离
          return TableHandlerHelper.dispatchOrReplyNull(sender, mapId, "玩家出牌", table -> {
              table.handlePlayCard(clientId, req, sender, sequence);
          });
      }
  }
  ```

### 第四步：在 Table / Manager 中编写具体业务与回包
- 单播回包：调用 `sender.sendMessage(clientId, GMsg.ACK_PLAY_CARD, mapId, ack.build(), sequence)`（注意保留原 `sequence` 供前端匹配）；
- 全桌广播：通过 `table.sendTableMessage(not.build(), GMsg.NOT_XXX)` 统一推送；
- 若需前端 WebSocket 接收该新推送，同步在 `GameWsPushFormatter` 增加 `@PushMapping` 格式化方法。
