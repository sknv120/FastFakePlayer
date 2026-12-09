# FastFakePlayer (FFP) `beta1.2` 开发大纲（生存服生产与战斗增强版）

> 规划日期：2026-12-09  
> 基线版本：`beta1.1`（commit `59cebfa`）  
> 目标版本：`beta1.2`（Paper / Purpur `1.21.1 / 1.21.4 / 1.21.8 / 1.21.11` 通用单 JAR）

---

## 一、版本定位

`beta1.1` 已完成安全防刷物、NMS 重生与底层稳定性加固。`beta1.2` 将聚焦**生存服挂机生产与刷怪塔高频刚需**，打造 4 个核心生产力模块，让假人真正具备“不爆装备、不乱翻箱、能刷怪塔、全职业自动卸货”的实用闭环：

1. **专属容器绑定系统（Container Linker）**
2. **工具低耐久防爆保护 & 自动切最佳工具（Durability Guard & Auto-Tool）**
3. **智能战斗与刷怪塔索敌模式（Smart Combat）**
4. **全职业通用满包自动存箱 & 轻量智能跟随（Auto-Store & Follow，可选加餐）**

---

## 二、功能模块详细设计

### 模块 1：专属容器绑定系统（Container Linker）

解决 `beta1.1` 仅靠半径自动搜箱时可能“补错箱/存错箱”的问题，赋予每个假人精准的物流节点。

- **绑定角色类型（`BoundContainerRole`）**：
  - `SUPPLY`（仅补货取物）
  - `DEPOSIT`（仅战利品存箱）
  - `BOTH`（取货与存箱通用，默认）
- **零道具交互式绑定**：
  - 指令：`/ffp restock <bot> bind [supply|deposit|both]`（或箱子菜单「容器补货」界面一键按钮）
  - 玩家进入 30 秒绑定等待状态，**右键点击**目标容器（箱子 / 陷阱箱 / 木桶 / 潜影盒）即可绑定：
    - 校验同世界 + 领地/锁箱保护 `PlayerInteractEvent`；
    - 重复点击已绑定容器或潜行+右键可解绑；
    - 大箱子自动归一到统一位置避免重复记录；
    - 绑定成功播放提示音并在箱子上方显示绿色粒子标记。
  - 管理指令：
    - `/ffp restock <bot> list`：列出已绑定容器坐标、类型与距离（可选粒子高亮）；
    - `/ffp restock <bot> unbind <index|all>`：移除单个或全部绑定。
- **调度策略（`config.yml` 可配）**：
  - `restock.max-bound-containers: 8`（单假人绑定上限）
  - `restock.bind-only-mode: false`：
    - `false`（默认）：**优先**从已绑定容器取货/存箱，找不到时再按半径回退扫描附近合法容器；
    - `true`（严格模式）：**仅允许**读写已绑定容器，彻底杜绝碰周围其他箱子。
- **持久化**：
  - `BotProfileData` 新增 `boundContainers` 列表（`world, x, y, z, role`）；
  - SQLite 自动 `ALTER TABLE` 无损追加 `bound_containers_json`，YAML/JSON 同步读写。

---

### 模块 2：工具低耐久防爆保护 & 自动切最佳工具

解决挂机挖矿、刷怪、钓鱼时极品附魔工具（下界合金镐/剑/钓鱼竿）意外打爆的痛点。

#### 2.1 低耐久防爆保护（`tool_guard`）
- **触发时机**：在 `ActionEngine`（`MINE` / `ATTACK` / `USE`）与 `AutoFishService`（`FISH`）执行前检测主手物品：
  - 若物品实现 `Damageable` 且 `maxDurability > 0` 且剩余耐久 `maxDurability - damage <= threshold`（默认 `15`，可在 `config.yml` 配置 `tool-guard.min-remaining-durability`）：
    1. **第一步（背包替补）**：从假人背包（`0..35`）查找同类材质（优先 `isSimilar` 相似附魔/工具）且剩余耐久 `> threshold` 的工具自动切换或交换至主手；
    2. **第二步（容器补货）**：若背包无备品，且假人开启 `container_restock`，立即请求附近/绑定补货箱拉取同类高耐久工具；
    3. **第三步（安全停手 + 主人告警）**：若仍无安全备品，立刻**停止该破坏性动作**（避免最后一击爆掉工具），释放挖掘进度，并向在线主人发送聊天提示（带冷却防刷屏）。
- **防误判**：支持对无耐久物品（方块、空手）与带有 `Unbreakable` 标签的物品直接放行。

#### 2.2 挖掘自动切最佳工具（`auto_tool`）
- **触发时机**：假人执行 `MINE` 动作且准星命中非空气方块时，仅当目标方块类型变化（或主手为空/触发低耐久保护）时执行一次工具评估，避免每 Tick 反复切槽。
- **评分策略**：
  - 使用 Paper/Bukkit 原生 `Block#isPreferredTool(ItemStack)` 与 `ItemStack` 挖掘速度/工具材质等级（优先匹配正确工具类型：镐/斧/锹/锄/剪刀，其次优先高效率附魔与更高等级材质，同时严格避开已低于防爆阈值的残血工具）；
  - 优先切换快捷栏 `0..8`；若最佳工具在主背包 `9..35`，安全克隆交换至当前快捷栏并同步刷新 `invsee` GUI。

---

### 模块 3：智能战斗与刷怪塔索敌模式（Smart Combat）

让假人成为开箱即用的刷怪塔/猪灵塔/小黑塔挂机利器，同时防止误伤友军与宠物。

- **战斗目标模式（`BotCombatMode`）**：
  - `NONE`（仅攻击准星正前方目标，保持现有 `beta1.1` 行为）
  - `HOSTILE`（自动索敌周围敌对怪物：僵尸、骷髅、苦力怕、末影人、烈焰人、猪灵蛮兵、史莱姆、监守者等 `Enemy` / `Monster`）
  - `ANIMALS`（仅被动动物：牛/猪/羊/鸡等农场模式）
  - `ALL_MOBS`（除保护对象外的所有生物）
- **全局防误伤保护（`config.yml` 可配）**：
  - 默认永不主动锁敌：真实玩家、其他假人、村民、流浪商人、铁傀儡（可配）、已驯服宠物（`Tameable#isTamed()`）、盔甲架、带自定义名称（命名牌）的生物（`protect-named-mobs: true`）。
- **核心行为逻辑（`CombatService`）**：
  - 当假人处于 `ATTACK`（`CONTINUOUS` 或 `INTERVAL`）模式且 `combatMode != NONE` 时：
    1. 每 `4 Tick`（可配）在攻击可达范围内（`min(combat.search-radius, interaction-reach)`）扫描最近、视线无方块遮挡的合法目标；
    2. 自动将假人视角平滑/精准瞄准目标中心（`boundingBox.center`）；
    3. 与 `ActionEngine` 协同：对齐武器满蓄力冷却（`getAttackStrengthScale(0.5f) >= 1.0f`）挥剑攻击，完整触发原版**横扫之刃**、**击退**、**抢夺附魔**与经验球掉落；
    4. 与 `tool_guard` 联动，自动保护主手武器不爆耐久。
- **指令与菜单入口**：
  - 指令：`/ffp combat <bot> <none|hostile|animals|all_mobs>`
  - 箱子控制台：新增「智能索敌模式」一键循环切换按钮，直观显示当前目标策略。

---

### 模块 4（可选加餐）：全职业通用满包自动存箱 & 轻量智能跟随

#### 4.1 全职业通用满包自动存箱（`auto_store`）
- 当前 `beta1.1` 的满包存箱仅在钓鱼服务 `AutoFishService` 中触发；
- `beta1.2` 可将其提升为 `ContainerRestockService` 的**全职业通用能力**：
  - 新增单假人开关 `auto_store`（兼容保留 `fish_auto_store` 语义，矿工/刷怪塔/钓鱼全生效）；
  - 当假人背包空位 `<= auto-store.free-slots-threshold`（默认 `2`）且空闲/未处于物流锁时，自动触发存箱：
    - 优先存入已绑定的 `DEPOSIT` / `BOTH` 容器，否则回退附近合法容器；
    - **智能保留清单**：当前手持物品、盔甲与副手、补货模板物品、可安全食用的熟食/植物食物、所有工具/武器/盾牌/图腾/火把（可配置保护集合）。

#### 4.2 轻量智能跟随（`/ffp follow`）
- 指令：`/ffp follow <bot> [player|stop]`（默认跟随执行指令的玩家自己）；
- 基于现有 3D A* 寻路，每 10 Tick 检查目标距离：
  - 距离 `> 3.5` 格且 `<= nav.max-search-distance` 时自动寻路靠近并在 `2.2` 格处停步；
  - 超过最大寻路距离或跨世界时暂停等待并提示（不越权强行传送）。

---

## 三、架构与文件改动清单

| 层级 | 涉及文件 | 改动摘要 |
|---|---|---|
| **API (`fastfakeplayer-api`)** | `BotSettings.java`, `BotProfileData.java`, 新增 `BotCombatMode.java` / `BoundContainer.java`, `NmsBotBridge.java` | 新增 `toolGuard` / `autoTool` / `autoStore` / `combatMode` 配置及 `boundContainers` 字段；NMS 桥接如需精确攻速/实体瞄准可复用现有 `attack(true)` 与 `setRotation`（**无需大改 4 个 NMS 模块，保持低风险**） |
| **Core 服务 (`fastfakeplayer-core`)** | 新增 `ToolGuardService.java`, `CombatService.java`, `ContainerBindManager.java`, `FollowService.java`；升级 `ContainerRestockService.java`, `ActionEngine.java`, `AutoFishService.java`, `BotManager.java` | 串联防爆耐久校验、自动切工具、智能索敌、交互式箱子绑定与通用满包存箱 |
| **持久化 (`storage`)** | `SqliteBotStorage.java`, `YamlBotStorage.java`, `JsonBotStorage.java` | SQLite 自动迁移新列（`tool_guard`, `auto_tool`, `auto_store`, `combat_mode`, `bound_containers_json`），100% 向下兼容 `beta1.1` 旧存档 |
| **GUI 与指令** | `BotMenuGuiManager.java`, `FastFakePlayerCommands.java`, `FakePlayerListener.java` | 控制台新增工具防爆/自动切工具/通用存箱/索敌模式按钮；补货菜单新增「右键绑定容器」入口；新增 `/ffp restock bind|unbind|list`、`/ffp combat`、`/ffp follow`；监听玩家右键容器完成绑定 |
| **配置与 PAPI** | `config.yml`, `messages.yml`, `plugin.yml`, `FastFakePlayerExpansion.java` | 新增对应配置项、中文消息、权限节点及 PAPI 变量（如 `%ffp_bot_combat_<name>%`、`%ffp_bot_bound_chests_<name>%`） |

---

## 四、实施顺序与验收标准

1. **阶段 1（API 与持久化层）**：扩展 `BotSettings` / `BotProfileData` / `BotCombatMode` / `BoundContainer`，完成 SQLite/YAML/JSON 向下兼容迁移。
2. **阶段 2（专属容器绑定 + 通用满包存箱）**：实现 `ContainerBindManager`、监听绑定、粒子反馈、升级 `ContainerRestockService` 绑定优先/严格模式与全职业自动存箱。
3. **阶段 3（工具防爆与自动切工具）**：实现 `ToolGuardService` 并接入 `ActionEngine` 与 `AutoFishService`。
4. **阶段 4（智能战斗索敌 + 轻量跟随）**：实现 `CombatService` 与 `FollowService`，接入 `BotManager.onTick()`。
5. **阶段 5（指令、箱子菜单 GUI、PAPI 与配置）**：补齐全部命令、Tab 补全、GUI 按钮权限校验与消息。
6. **阶段 6（云端编译验证 & 发布 `beta1.2`）**：推送 GitHub Actions 编译验证 4 版本通用 JAR，下载至 `/storage/emulated/0/jiarenDev/build/libs/FastFakePlayer-beta1.2.jar` 并发布 Pre-release。

---

## 五、已确认设计决策（2026-12-09）

1. **功能范围**：全部 4 个模块一并实现（专属容器绑定 + 工具防爆/自动工具 + 智能战斗索敌 + 全职业通用满包自动存箱 & `/ffp follow` 跟随）。
2. **容器绑定策略**：默认 `bind-only-mode: false`（已绑定容器最高优先，未找到时回退附近半径扫描；管理员可在 `config.yml` 切换为严格仅绑定模式）。
3. **工具低耐久防爆阈值**：支持**单假人独立配置**（默认 15），提供箱子菜单「工具防爆设置」子界面（按钮 ±5 / ±1、预设档位 5/15/30、以及**聊天栏拦截自定义任意数值**）与指令配置。
4. **智能战斗保护与自定义**：默认全保护（玩家、假人、村民/流浪商人、铁傀儡、已驯服宠物、盔甲架、命名牌生物），并在箱子菜单「智能战斗与保护」子界面支持玩家**独立开关各项保护**、**预设怪物点击切换**以及**聊天栏拦截自定义白名单/黑名单生物（支持中英文实体名）**。
