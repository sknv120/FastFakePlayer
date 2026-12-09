# FastFakePlayer (FFP) 架构设计文档

## 1. 项目概述

**FastFakePlayer (FFP)** 是一款面向 **Paper / Purpur 系 1.21.x** 服务端的高性能生电/通用真假人插件。
底层通过多版本隔离的 NMS 适配器构造真实的 `ServerPlayer` 与虚拟 Netty `EmbeddedChannel` 连接，使假人在服务端中与真实玩家一致：支持区块加载、刷怪半径触发、实体/方块交互、攻击挖掘、背包管理、自动补货、离线保活与服务器重启自动恢复。

---

## 2. 多模块工程架构

采用 **Gradle Kotlin DSL 多模块架构**，最终由 `fastfakeplayer-dist` 聚合打包为**单个 Mojang 映射通用 JAR**（无需 Shadow 冗余服务端依赖，体积轻量）：

```text
FastFakePlayer (/storage/emulated/0/jiarenDev)
├── fastfakeplayer-api     # 纯 Paper API 公共契约：数据模型、动作枚举、事件、NmsBotAdapter / NmsBotBridge 接口
├── fastfakeplayer-core    # 核心业务：主类、配置/多语言、版本路由、假人管理器、动作引擎、背包GUI、自动补货、皮肤、多后端存储、登录兼容、CommandAPI指令
├── nms-v1_21_1            # Paper 1.21.1-R0.1-SNAPSHOT 适配器（兼容 1.21 / 1.21.1）
├── nms-v1_21_4            # Paper 1.21.4-R0.1-SNAPSHOT 适配器（兼容 1.21.2 / 1.21.3 / 1.21.4）
├── nms-v1_21_8            # Paper 1.21.8-R0.1-SNAPSHOT 适配器（兼容 1.21.5 / 1.21.6 / 1.21.7 / 1.21.8）
├── nms-v1_21_11           # Paper 1.21.11-R0.1-SNAPSHOT 适配器（兼容 1.21.9 / 1.21.10 / 1.21.11）
└── fastfakeplayer-dist    # 聚合全部子模块编译产物，并注入 MANIFEST 属性 paperweight-mappings-namespace: mojang
```

### 关键构建约束
- **Java 版本**：Java 21（Paper 1.21.x 强制要求）
- **映射模式**：Paper 1.20.5+ 原生运行于 Mojang 映射，各 NMS 子模块使用 `paperweight-userdev` (`MOJANG_PRODUCTION`) 编译，聚合 JAR 在 `META-INF/MANIFEST.MF` 声明 `paperweight-mappings-namespace: mojang`。
- **外部前置**：`CommandAPI` (`dev.jorel:commandapi-paper-core:12.1.0`，`compileOnly`，支持 Paper 1.20.6 ~ 1.21.11)。
- **服务端内置库复用**：`sqlite-jdbc` 与 `Gson` 由 Paper 1.21.x 服务端原生提供，插件声明为 `compileOnly`，避免打包臃肿的 native 二进制。

---

## 3. Paper 1.21.x 四版本 NMS 关键差异矩阵

| 差异点 | `nms-v1_21_1` | `nms-v1_21_4` | `nms-v1_21_8` | `nms-v1_21_11` |
|---|---|---|---|---|
| `paperDevBundle` | `1.21.1-R0.1-SNAPSHOT` | `1.21.4-R0.1-SNAPSHOT` | `1.21.8-R0.1-SNAPSHOT` | `1.21.11-R0.1-SNAPSHOT` |
| `GameProfile` 构建 | `CraftPlayerProfile.asAuthlibCopy(...)`（跨版本统一规避 Authlib 6/7 不可变 `PropertyMap` 差异） | 同左 | 同左 | 同左 |
| 绝对定位方法 | `absMoveTo(x, y, z, yaw, pitch)` | `absMoveTo(x, y, z, yaw, pitch)` | `absSnapTo(x, y, z, yaw, pitch)` | `absSnapTo(x, y, z, yaw, pitch)` |
| 获取 `ServerLevel` | `player.serverLevel()` | `player.serverLevel()` | `player.level()` | `player.level()` |
| 客户端加载就绪 | 无需额外标记 | `player.setClientLoaded(true)` | `player.setClientLoaded(true)` | `player.connection.markClientLoaded()` |
| 跨维/坐标传送 | `teleportTo(level, x, y, z, yaw, pitch)` | `teleportTo(level, x, y, z, Set.of(), yaw, pitch, true)` | 同 `1.21.4` | 同 `1.21.4` |
| 发包监听回调 | `send(Packet<?>)` + `send(Packet<?>, PacketSendListener)` | 同 `1.21.1` | `send(Packet<?>)` + `send(Packet<?>, ChannelFutureListener)` | 同 `1.21.8` |
| 心跳保活防超时 | 覆写 `keepConnectionAlive()` 为空操作 | 同左 | 同左 | 同左 |
| 建筑上限高度 | `bukkitWorld.getMaxHeight()` | `bukkitWorld.getMaxHeight()` | `bukkitWorld.getMaxHeight()` | `bukkitWorld.getMaxHeight()` |

---

## 4. 核心子系统设计

### 4.1 假人网络与生命周期
1. **虚拟连接 (`FakeConnection`)**：继承 `net.minecraft.network.Connection(PacketFlow.SERVERBOUND)`，绑定 Netty `EmbeddedChannel` 并设置本地回环地址 `127.0.0.1:0`，拦截底层写包操作避免内存堆积与异常。
2. **虚拟包监听 (`FakePacketListener`)**：继承 `ServerGamePacketListenerImpl`，在 `placeNewPlayer` 后替换绑定，静默吞掉发往客户端的数据包，覆写 `keepConnectionAlive()` 防止 30 秒超时被踢。
3. **实体登录与同步**：构造 `CommonListenerCookie.createInitial(gameProfile, false)` -> 实例化 `ServerPlayer` -> 设定目标世界与位置 -> `PlayerList.placeNewPlayer(...)` -> 替换 `FakePacketListener` -> 标记客户端加载就绪 -> 广播皮肤、外观、Tab 样式与属性。
4. **物理与 Tick 驱动**：在主线程每 Tick 驱动 `ServerPlayer` 的动作引擎、基础移动速度/重力同步、朝向同步与寿命到期检查。

### 4.2 动作引擎 (`ActionEngine`)
每个假人可同时维护多个独立动作槽（如“边潜行边定时右键”或“持续攻击”）：
- 模式：`ONCE`（执行一次即停）、`CONTINUOUS`（每 Tick 持续触发）、`INTERVAL`（按指定 Tick 间隔触发）、`STOP`（停止指定或全部动作）。
- 动作集：`ATTACK`、`USE`、`MINE`、`JUMP`、`SNEAK`、`SPRINT`、`DROP`、`DROP_STACK`、`DROP_ALL`、`SWAP_HANDS`；以及独立的状态型指令 `LOOK`（朝向）与 `MOVE`（方向持续行走）与 `MOUNT`/`DISMOUNT`（骑乘）。
- 挖掘 (`MINE`) 支持完整的 `START_DESTROY_BLOCK` -> 逐 Tick 累加破坏进度 -> `STOP_DESTROY_BLOCK` / 切换目标自动 `ABORT_DESTROY_BLOCK` 状态机。

### 4.3 背包管理与自动补货
- **实时同步 GUI (`InventoryGuiManager`)**：54 格箱子界面映射假人的 36 格主背包 + 4 格盔甲 + 1 格副手 + 状态信息/快速操作按钮，支持 `/ffp invsee <bot>` 与对假人右键打开，任何修改实时写回假人真实 `PlayerInventory`。
- **自动补货 (`AutoReplenishService`)**：在假人执行 `USE` / `ATTACK` / `MINE` / `DROP` 后，当主手或副手物品数量耗尽或工具损坏时，自动在假人背包中查找同材质物品补充到手持槽位。
- **数据序列化 (`InventorySerializer`)**：基于 Paper 1.21 原生 `ItemStack.serializeItemsAsBytes` / `deserializeItemsFromBytes` + Base64 编码，无损保存 1.21.x 全部 `DataComponents`。

### 4.4 可切换多后端存储 (`BotStorage`)
通过 `config.yml` 中 `storage.type` 自由切换：
- `sqlite`（默认）：单文件 `plugins/FastFakePlayer/data/bots.db`，开启 WAL 模式，原子事务读写。
- `yaml`：分文件 `plugins/FastFakePlayer/data/bots/<key>.yml`，纯文本，便于服主直接审阅和手动修改。
- `json`：分文件 `plugins/FastFakePlayer/data/bots/<key>.json`，基于 Paper 内置 Gson 美化格式化输出。

### 4.5 皮肤服务与登录插件兼容
- **异步皮肤 (`SkinService`)**：先查内存与磁盘 TTL 缓存，未命中时异步依次请求 Mojang 官方 Session API 与 Ashcon API 兜底，拉取后回到主线程应用（生成前等待短超时或生成后热更新）。
- **登录插件软兼容 (`LoginPluginCompat`)**：启动时检测已安装的 `AuthMe`（AuthMeReloaded）、`CatSeedLogin`、`LibreLogin`、`LoginSecurity` 等常见登录插件，通过反射免编译依赖地自动为假人执行强制登录/放行逻辑，避免假人卡在登录验证状态。
