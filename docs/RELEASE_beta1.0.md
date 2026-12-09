# FastFakePlayer (FFP) `beta1.0`

**FastFakePlayer** 首个公测版本发布！单通用 JAR 原生适配 **Paper / Purpur 1.21.x**（内置 **1.21.1 / 1.21.4 / 1.21.8 / 1.21.11** 四个独立 Mojang 映射 NMS 模块，并自动兼容区间小版本）。

> **运行环境要求**
> - 服务端：Paper / Purpur **1.21.1 – 1.21.11**（Java 21）
> - 必需前置：**[CommandAPI](https://modrinth.com/plugin/commandapi)**（Paper 11.1+ / 12.1.0）
> - 可选软依赖：PlaceholderAPI、AuthMe、CatSeedLogin、LibreLogin、LoginSecurity

---

## 核心功能亮点

- **真实 `ServerPlayer` 假人引擎**
  - 支持区块加载、刷怪半径触发、红石/实体/容器交互、生存模式真实挖掘进度与物理移动。
  - 根命令 `/fastfakeplayer`，别名 `/ffp`。
- **三层沉浸式箱子菜单 (`/ffp menu`)**
  - **假人总览菜单**：分页显示在线假人头像与状态（左键进控制台，右键直达实时背包）。
  - **单假人专属控制台**：一键开关全部动作、自动钓鱼、立即进食、定点寻路、多点巡逻与 10 项个性化开关。
  - **容器补货选物菜单 (`/ffp restock <bot> menu`)**：直接点击玩家自己背包即可无损复制补货模板（不消耗玩家真实物品），自由调整目标数量。
- **双模式附近容器自动补货**
  - 在 `config.yml` 通过 `restock.walk-to-container` 切换：
    - `true`：暂停动作 -> A* 寻路走到附近箱子/木桶/潜影盒/漏斗取货 -> 自动走回原工作位并还原视角继续工作。
    - `false`：不移动位置，在配置半径内直接抽取补货。
- **3D A* 寻路与多点循环巡逻**
  - 支持 `/ffp goto <bot> <here|坐标|stop>` 避障寻路（爬台阶、自动开门、躲岩浆/深坑）与 `/ffp patrol <bot> <add|start|stop|clear|list>` 多点巡逻。
- **自动吃东西 & 进阶自动钓鱼**
  - **自动进食**：支持手动动作与低饱食/回血后台托管，自动避开负面食物，吃完切回原手持槽位。
  - **进阶自动钓鱼**：监听 `PlayerFishEvent.State.BITE` 上钩瞬间收抛竿 + 断竿自动补杆 + 背包快满自动把鱼获存进附近容器。
- **PlaceholderAPI & 集中前缀配置**
  - 安装 PlaceholderAPI 自动注册 `%ffp_count%`、`%ffp_bot_state_<name>%` 等 17 个占位符。
  - `config.yml` 中 `prefixes` 集中控制聊天消息前缀、假人名称前后缀及 Scoreboard Team 头顶 NameTag 前后缀。
- **可切换三后端持久化**
  - `storage.type` 支持 **`sqlite`**（默认）、**`yaml`**、**`json`** 自由切换，无损保存 1.21.x 物品组件背包、补货清单与巡逻点；支持常驻假人重启自动恢复。

---

## 安装方式
1. 下载下方附件 **`FastFakePlayer-beta1.0.jar`**。
2. 与 **CommandAPI** 一并放入服务端 `plugins/` 文件夹后重启服务器即可。
