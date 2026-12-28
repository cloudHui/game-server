# 第三方来源

你画我猜实时画布同步与猜词房间思路参考 scribble-rs/scribble.rs 与 Arp-G/pictionary：
- https://github.com/scribble-rs/scribble.rs
- https://github.com/Arp-G/pictionary

本版本后端采用 Spring Boot 原生 WebSocket（`PartyWsHandler`）实现零外置服务部署，前端拆分为画板（`draw-pad.js`）与房间控制（`draw-party.js`）。
