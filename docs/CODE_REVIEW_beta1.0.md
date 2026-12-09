# FastFakePlayer (FFP) `beta1.0` 深度只读代码审查报告与功能扩展路线图

> 审查日期：2026-12-09  
> 审查对象：`/storage/emulated/0/jiarenDev`（`beta1.0` / commit `39766b6`）  
> 审查方式：独立只读子代理（`Read-Only Code Reviewer`）全量源码审计

---

## 一、高危风险摘要

- **Critical（6 项）**：
  1. `InventoryGuiManager` 单人/双人 100% 稳定刷物品与吞物品漏洞
  2. 默认权限 `/ffp save` + `/ffp remove` + `/ffp load` 无限刷物品漏洞
  3. `ContainerRestockService` 无视锁箱与领地保护，可隔墙抽空他人容器
  4. `death-policy: RESPAWN` 全版本失效（`FakeBotBridge` 持有旧死尸 `final ServerPlayer`）
  5. `placeNewPlayer` 后强替 `connection` 与 `FakeConnection` 断连僵尸残留隐患
  6. 确定性 UUID 复用原版 `world/playerdata/<uuid>.dat`，引发跨玩家窃物与残血暴毙
- **High（8 项）**：
  1. 钓鱼满包存箱因 `mat.isEdible()` 过滤全部生鱼 + 漏查冷却 -> 死循环且每 Tick 扫区块拖垮 TPS
  2. `actionsPaused` 单布尔锁在寻路打断后永久卡死假人状态机
  3. `BotMenuGuiManager` 全面绕过细粒度权限节点 + 列表索引错位
  4. `NmsVersionRouter` 对 1.21.2 / 1.21.3 / 1.21.5 的 Fallback 触发 `NoSuchMethodError`
  5. 主线程同步 SQLite/文件 I/O、关服重连泄漏与异常静默吞错
  6. `SkinService` 空字符串签名导致皮肤不渲染、无请求合并/负缓存、非原子写盘
  7. `AutoEatService` 优先啃掉玩家附魔金苹果/生肉，且移除/保存未还原交换槽位
  8. `chunk.getTileEntities()` 默认深拷贝快照造成高 GC 且重复扫描大箱子
- **Medium（9 项）**：
  1. `/ffp list` 与 `/ffp info` 暴露全服他人假人精确坐标
  2. `/ffp load` 允许普通玩家加载 `ownerUuid == null`（控制台）假人存档
  3. 物理模拟免疫击退、顶头漂浮、水下难上浮、速度硬编码
  4. `interaction-reach` 死配置、可隔墙攻击、无攻击冷却、挖掘进度提前 1 Tick
  5. A* 强开铁门、`-1L` 与 `(-1,-1,-1)` 坐标碰撞、对角线高度漏判
  6. `AutoFishService` 浮漂实体泄漏、`onBotDeath` 未设 `ignoreCancelled = true`
  7. `/ffp spawn` 参数顺序不便、同名子命令重复注册、`look here` 未判跨世界
  8. `LoginPluginCompat` 的 LibreLogin 查不到 DB User 失效、AuthMe 时序竞争
  9. 异步 PAPI 读取非线程安全集合（`EnumMap` / `LinkedHashMap` / `ArrayList`）

---

## 二、详细审查清单与修复方案

### 🔴 Critical

#### C1. `InventoryGuiManager` 单人/双人刷物品与吞物品
- **涉及文件**：`InventoryGuiManager.java:53-63, 65-89, 116-145, 172-181`、`BotManager.java:99, 157-159`
- **根因**：点击后用 `runTask` 延后 1 Tick 整包写回，但旧任务 `BotManager.tickTask` 优先级先执行，每 5 Tick 触发 `refreshAllOpenGuis()` 把假人旧背包覆写进 GUI，再被下一 Tick 的 `syncGuiToBot` 写回假人，稳定复现刷物/吞物；多查看者各自独立副本以及 `handleClose` 全量覆写也会复制物品；盔甲槽未校验物品类型。
- **修复**：引入单假人互斥查看锁（或共享同一 `Inventory`），废除延迟整包覆写与关闭全量覆写，改为事件内同步差量操作 + 盔甲合法性校验 + 按钮细粒度权限校验。

#### C2. `/ffp save + remove + load` 无限刷物品
- **涉及文件**：`plugin.yml:23-52`、`FastFakePlayerCommands.java:211, 921-960`、`BotManager.java:164, 301-342`、`FakePlayerListener.java:114`
- **根因**：普通玩家默认拥有 `spawn/save/invsee/remove`，保存满包后取空再移除（非 resident 不写盘）再 `/ffp load` 即可无限复制背包。
- **修复**：区分“无物品预设模板”与“含背包持久化”；含背包 `load` 后立即消费清空存档物品（或仅允许 `op` 执行带背包存档加载），且任何移除/死亡/过期路径均同步更新或清空持久化背包。

#### C3. `ContainerRestockService` 隔墙盗窃他人容器
- **涉及文件**：`ContainerRestockService.java:169-187, 274-334, 382-412`
- **根因**：无视保护/锁箱插件直接读写 12 格内全部 `Container`（包括熔炉/漏斗/他人锁箱）。
- **修复**：引入专属容器绑定机制 + 读写前触发 `PlayerInteractEvent` 权限校验 + 限制容器白名单（箱子/陷阱箱/木桶/潜影盒）。

#### C4. `death-policy: RESPAWN` 持有已死旧 `ServerPlayer` 引用
- **涉及文件**：`FakePlayerListener.java:116-123`、四个 `FakeBotBridgeV1_21_*.java`
- **根因**：Paper 重生后创建新 `ServerPlayer` 实例，但 `FakeBotBridge` 字段是 `final ServerPlayer player`。
- **修复**：将 `player` 改为可变引用，由 `NmsBotBridge#respawn()` 接管重生并刷新为返回的新 `ServerPlayer` 实例，同步重新标记 `clientLoaded` 与实体属性。

#### C5. `FakeConnection` 管道与僵尸假人残留
- **涉及文件**：四个 `NmsAdapterV1_21_*.java`、`FakeConnectionV1_21_*.java`、`BotManager.java:137-140, 400-405`
- **根因**：强替 `serverPlayer.connection` 导致 `fakeConnection` 内部仍指向旧 listener；外部踢出时 `handleDisconnection` 为空且 `cleanupDetachedBot` 未调 `disconnect()`，遗留僵尸假人。
- **修复**：同步更新 `fakeConnection` 监听与管道方法覆写；`cleanupDetachedBot` 兜底调用 `bridge.disconnect()` 确保 `PlayerList.remove(player)` 执行。

#### C6. 确定性 UUID 复用 `world/playerdata/<uuid>.dat`
- **涉及文件**：`BotManager.java:257, 356`
- **根因**：仅按名字生成 UUID 且 `remove(player)` 写回 `playerdata`，他人建同名假人可窃取残留背包/末影箱或继承死亡状态。
- **修复**：全新 `spawnBot` 在 `placeNewPlayer` 后显式重置背包/末影箱/血量/饱食/药水/着火状态（或为每次新假人隔离/清理原版 playerdata）。

---

### 🟠 High

- **H1（钓鱼存箱死循环）**：`depositLootIntoContainer` 排除生鱼（`COD/SALMON/TROPICAL_FISH/PUFFERFISH`）而非一刀切跳过所有 `isEdible()`；`triggerDepositLoot` 入口校验 `cooldownUntilTick` 且先确认存在至少 1 件可存战利品。
- **H2（`actionsPaused` 锁死）**：升级为 `EnumSet<PauseReason>`，且 `NavigationService` 取消或覆盖任务时必须触发旧任务清理回调释放暂停原因。
- **H3（GUI 权限绕过）**：补齐 `BotMenuGuiManager` 每个按钮对应权限节点检查，并用 `slotToBotUuid` 映射替代动态列表下标。
- **H4（1.21.2/3/5 路由崩溃）**：精确校验兼容版本或针对 `setClientLoaded` 做安全适配，拒绝在 ABI 不兼容版本强行 fallback。
- **H5（存储 I/O 与泄漏）**：采用单线程专有异步 I/O 队列串行化读写，关服前有序 flush 再关闭；SQLite 加 `closed` 标记与 `busy_timeout`；异步执行 `/ffp load` 与启动恢复；补全异常日志。
- **H6（皮肤服务隐患）**：无签名传 `null` 而非 `""`；加 in-flight 请求合并、失败负缓存、过期淘汰、原子写盘、`HttpClient.close()` 以及 `plugin.isEnabled()` 回调保护。
- **H7（自动进食逻辑缺陷）**：将附魔金苹果/金苹果移出常规补饱食（仅低血量可配置启用），生肉降权；保存与移除前先调用 `cancelAndRestore` 归位临时换槽的工具。
- **H8（容器扫描性能）**：改用 `chunk.getTileEntities(predicate, false)` 非快照扫描并对 `DoubleChest` 去重。

---

## 三、新功能扩展路线图

### 🚀 P0（生存服刚需）
1. **专属容器绑定与保护插件兼容**（Container Linker + `PlayerInteractEvent` 校验）
2. **工具低耐久防爆保护 + 挖掘自动切最佳工具**（Durability Guard & Auto-Tool）
3. **智能战斗与刷怪塔模式**（对齐武器满蓄力冷却、自动索敌黑白名单、不误伤玩家/村民/宠物）

### 🎯 P1（差异化生产力）
4. **通用满包自动卸货引擎 & 条件规则触发器**（矿工/刷怪塔/农夫全职业通用存箱）
5. **无物品“职业预设模板” & 假人分组批量管理**
6. **TPS/MSPT 自适应降频 & 128 格刷怪球粒子预览**
7. **智能跟随 (`/ffp follow`) & 轻量动作宏录制回放**

### 🌐 P2（商业化与长期演进）
8. **Vault / PlayerPoints 经济扣费 & 动态权限配额**（`fastfakeplayer.limit.<N>`）
9. **全链路审计日志 & 主人事件告警**（ActionBar / Discord Webhook）
10. **NMS 共享基类重构 + Folia 区域调度预适配**
