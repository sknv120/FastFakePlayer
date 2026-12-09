# FastFakePlayer `beta1.1`（安全与稳定性全面加固版）

本版本基于对 `beta1.0` 的全量源码安全与稳定性审查结果，全面修复了全部 **6 项 Critical**、**8 项 High** 以及核心 **Medium / Low** 级缺陷，重点堵死了背包与存档刷物品漏洞、容器保护越权、死亡重生失效以及高负载下的性能与状态机隐患。

---

## 🔴 严重漏洞与崩溃修复（Critical）

1. **假人实时背包 (`invsee`) 防刷物与防吞物重构**
   - 引入**单假人互斥编辑锁**，同一时间仅允许 1 位管理员/主人编辑同一假人背包。
   - 废除延迟整包覆写与关窗全量覆写，改为**槽位级 CAS 差量同步**，并在每 Tick 最先冲刷待提交点击，彻底消除 `refreshAllOpenGuis` 竞争导致的刷物/吞物问题。
   - 新增**盔甲槽（45-48）装备类型严格校验**，手动安全接管 Shift 快捷转移（仅入主背包 `0-35`），屏蔽 `COLLECT_TO_CURSOR`，并补齐 GUI 内保存/停止按钮的细粒度权限校验。
2. **存档与加载 (`/ffp save` + `/ffp remove` + `/ffp load`) 刷物品闭环**
   - 严格区分**无物品模板保存**与**常驻/管理员完整保存**：普通玩家保存非常驻假人仅保留配置、动作、皮肤、补货清单与巡逻点，不复制背包物品。
   - **加载即消费（Consume-on-Load）**：通过 `/ffp load` 或启动恢复加载含背包存档后，立即异步清空存储中的物品快照，确保物品在实时世界与持久化存储间严格守恒。
   - 假人死亡（非 `keepInventory`）、过期或移除时同步清理持久化存档中的残留物品快照。
3. **附近容器自动补货保护插件兼容与容器白名单**
   - 限制容器补货仅允许读写**箱子、陷阱箱、木桶与各色潜影盒**，不再误抽熔炉、漏斗、发射器、酿造台等机器容器。
   - 新增配置项 `restock.respect-protection-plugins: true`，读写容器前触发 `PlayerInteractEvent` 校验，尊重 WorldGuard / Residence / GriefPrevention / LWC / Bolt 等领地与锁箱插件保护。
4. **`death-policy: RESPAWN` 四版本 NMS 重生修复**
   - 修复原 `FakeBotBridge` 持有已死亡旧 `ServerPlayer` 引用的问题；新增 `NmsBotBridge#respawn()`，重生后自动切换为新实例并重新标记 `clientLoaded` 与实体设置。
5. **连接生命周期与断连清理加固**
   - 四版本 `FakeConnection` 覆写 `disconnect(Component)` 与 `disconnect(DisconnectionDetails)`，同步关闭虚拟通道；`cleanupDetachedBot` 兜底执行 `bridge.disconnect()`，防止外部踢出残留僵尸假人。
6. **新假人原版 `playerdata` 隔离重置**
   - 新增 `NmsBotBridge#resetFreshPlayerState()`，生成或加载假人时显式清理原版 `world/playerdata/<uuid>.dat` 可能残留的背包、末影箱、经验、药水、燃烧与残血状态。

---

## 🟠 高优先级与体验修复（High & Medium）

- **钓鱼自动存箱防死循环**：允许将生鱼战利品（生鳕鱼/生鲑鱼/热带鱼/河豚）正常存入箱子，保留熟食供自动进食；`triggerDepositLoot` 前置冷却检查与可存战利品预检，避免每 Tick 重复扫区块。
- **容器扫描性能优化**：改用 Paper 非快照接口 `chunk.getTileEntities(predicate, false)` 并对大箱子（`DoubleChest`）去重，显著降低 GC 压力。
- **多原因暂停锁 (`PauseReason`)**：将单布尔 `actionsPaused` 升级为多原因集合（`EATING` / `RESTOCKING` / `STORING`），寻路被取消或覆盖时强制触发旧任务清理回调，杜绝假人永久卡死。
- **箱子控制菜单 (`BotMenuGuiManager`) 权限与映射修复**：补齐菜单内每一个按钮对应的独立权限节点校验；使用固定 `slot -> UUID / Material` 映射杜绝列表动态变动点错目标；改用 Paper `PlayerProfile` 渲染假人头颅皮肤。
- **版本路由安全收敛**：移除 `NmsVersionRouter` 对 ABI 不兼容版本（`1.21.2` / `1.21.3` / `1.21.5`）的强制回退，避免运行期 `NoSuchMethodError`。
- **单线程串行异步存储队列**：引入专有单线程 `FFP-Storage` 执行器串行处理 SQLite/YAML/JSON 读写，`/ffp load` 与启动常驻恢复全面异步化；SQLite 增加 `busy_timeout=5000` 与 `closed` 防重连锁；关服有序排空队列后再关闭存储；补全反序列化与读盘异常日志。
- **皮肤服务加固**：无签名统一传 `null` 修复部分皮肤不渲染；新增并发请求合并（in-flight dedup）、失败负缓存（10 分钟）、过期清理、临时文件原子写盘以及 `HttpClient` 优雅关闭。
- **自动进食策略优化**：排除附魔金苹果与普通金苹果避免误消耗珍稀物品，将生肉/生鱼优先级降至最低，限制单次连续进食上限，且保存/移除前自动归位临时换槽工具。
- **战斗、物理、A* 寻路与指令细节**：
  - `interaction-reach` 正式生效并支持热重载；攻击校验实体视线防隔墙打怪，过滤非生物/盔甲架；持续攻击对齐原版武器满蓄力冷却；修正方块挖掘首 Tick 进度偏移。
  - 优化物理步进（保留击退动量、跟随属性移速、修复水下上浮与顶头速度残留）。
  - A* 寻路不再强行开启铁门/铁活板门，修复 `(-1, -1, -1)` 哨兵冲突与对角线高度校验。
  - `/ffp list` 与 `/ffp info` 对非管理者隐藏他人假人坐标；`/ffp load` 禁止普通玩家加载控制台假人存档；`/ffp look here` 与 GUI 校验同世界；`/ffp mount` 仅骑乘空载具；修复钓鱼浮漂实体清理与 `onBotDeath` 的 `ignoreCancelled = true`；强化 AuthMe 延迟二次放行与 PAPI 线程安全。

---

## 📦 安装与兼容说明

- **服务端**：Paper / Purpur **1.21.1 / 1.21.4 / 1.21.6–1.21.11**（Java 21）
- **前置依赖**：必须安装 [CommandAPI](https://modrinth.com/plugin/commandapi)（12.1.0+）；可选安装 PlaceholderAPI、AuthMe / CatSeedLogin / LibreLogin / LoginSecurity。
- **升级建议**：可直接覆盖 `plugins/FastFakePlayer-*.jar`；如需启用/调整容器保护校验开关，可在 `config.yml` 的 `restock` 节点下确认 `respect-protection-plugins: true`。
