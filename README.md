# FastFakePlayer (FFP)

面向 **Paper / Purpur 系 1.21.x** 的高性能生电/通用真假人插件。底层使用 Gradle 多模块隔离 NMS 适配，打包为**单个通用 JAR**，覆盖 **Paper 1.21.1 / 1.21.4 / 1.21.8 / 1.21.11**（并自动兼容区间小版本）。

- **根命令**：`/fastfakeplayer`（别名 `/ffp`）
- **必需前置**：[CommandAPI](https://modrinth.com/plugin/commandapi)（11.1+ / 12.1.0，支持 1.20.6 ~ 1.21.11）
- **可选软依赖**：PlaceholderAPI、AuthMe、CatSeedLogin、LibreLogin、LoginSecurity
- **运行要求**：Paper / Purpur 1.21.x + Java 21

---

## 核心特性

1. **真实 `ServerPlayer` 假人**：支持区块加载、刷怪半径触发、红石/容器/实体交互、攻击、生存模式真实挖掘进度与物理下落移动。
2. **三层沉浸式箱子菜单 (`/ffp menu`)**：假人总览列表 -> 单假人专属控制台 -> 容器自动补货模板选物菜单（直接点击玩家背包无损添加模板，调整数量与开关），外加 54 格实时同步背包 GUI (`/ffp invsee`)。
3. **双模式附近容器自动补货**：`config.yml` 支持自由切换 **A* 寻路走去附近容器取货并自动走回原位恢复动作**，或 **半径内轻量直取**；基于 `Chunk#getTileEntities()` 高性能扫描附近容器（箱子/大箱子/木桶/潜影盒/漏斗等）。
4. **3D A* 寻路与多点巡逻**：支持 `/ffp goto` 定点避障寻路（爬 1 格台阶、自动开门、躲岩浆与深坑）、`/ffp patrol` 多点循环巡逻，以及与补货/存箱系统自动联动往返。
5. **自动吃东西 & 进阶自动钓鱼**：
   - 自动吃东西：支持手动动作与低饱食/回血后台托管，自动过滤负面食物、暂停当前动作进食并切回原槽位恢复工作。
   - 自动钓鱼：监听 `PlayerFishEvent.State.BITE` 上钩瞬间收抛竿，断竿自动从背包或附近容器补杆，背包快满时自动把鱼获存进附近容器。
6. **PlaceholderAPI 软集成**：自动注册 `%ffp_*%` 占位符族，并在 Tab 样式中支持 PAPI 解析。
7. **集中前缀配置与正版皮肤**：`config.yml` 统一管理聊天消息前缀、假人名称前后缀及计分板 Team 头顶 NameTag 前后缀；异步拉取 Mojang/Ashcon 正版皮肤并带本地 TTL 缓存。
8. **可切换三后端持久化**：在 `config.yml` 自由切换 **`sqlite`**（含自动平滑迁移）、**`yaml`** 或 **`json`**，完整持久化假人位置、1.21.x 物品组件背包、补货清单与巡逻路径点。

---

## 文档导航

- 架构与 1.21.x NMS 适配说明：[docs/ARCHITECTURE.md](docs/ARCHITECTURE.md)
- 指令、菜单、占位符、权限与配置手册：[docs/COMMANDS_AND_CONFIG.md](docs/COMMANDS_AND_CONFIG.md)

---

## 构建说明

### 方式一：GitHub Actions 云端自动编译（推荐）
将本目录推送至 GitHub 仓库后，`.github/workflows/build.yml` 会自动使用 Java 21 + Gradle 8.14.2 编译全部 4 个 NMS 模块并打包为单通用 JAR：
- 在仓库 **Actions -> Build FastFakePlayer -> Artifacts** 下载 `FastFakePlayer-Universal-JAR`。
- 推送 `v*` 标签（如 `git tag v1.0.0 && git push --tags`）时自动发布 GitHub Release。

### 方式二：本地编译（需 Java 21 + Gradle 8.14+，建议 ≥ 4GB 可用内存）
```bash
gradle build :fastfakeplayer-dist:jar
```
构建产物输出路径：`fastfakeplayer-dist/build/libs/FastFakePlayer-1.0.0.jar`。
