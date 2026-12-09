# FastFakePlayer (FFP) 指令、权限、占位符与配置手册

## 1. 指令总览

- **根命令**：`/fastfakeplayer`
- **别名**：`/ffp`

| 指令 | 说明 | 所需权限 |
|---|---|---|
| `/ffp menu [假人名]`（别名 `gui`） | 打开箱子菜单（不带参数开假人总览，带参数直接开该假人控制台） | `fastfakeplayer.menu` |
| `/ffp spawn <名称> [皮肤名] [坐标]` | 在自身位置或指定坐标生成假人（可指定正版皮肤） | `fastfakeplayer.spawn` |
| `/ffp spawnat <名称> <世界> <x> <y> <z> [皮肤名]` | 控制台或跨世界按坐标生成假人 | `fastfakeplayer.spawn` |
| `/ffp remove <假人名\|all>`（别名 `kill`） | 移除指定假人（或批量移除） | `fastfakeplayer.remove` |
| `/ffp list [all\|mine]` | 查看当前在线假人列表与坐标、拥有者、实时状态 | `fastfakeplayer.use` |
| `/ffp info <假人名>` | 查看指定假人的详细属性、动作、补货模板、巡逻点与配置项 | `fastfakeplayer.use` |
| `/ffp tp <假人名>` / `/ffp tphere <假人名>` | 传送到假人位置 / 将假人传送到自己当前位置 | `fastfakeplayer.tp` |
| `/ffp invsee <假人名>`（别名 `inv`） | 打开指定假人的 54 格实时同步背包界面 | `fastfakeplayer.invsee` |
| `/ffp slot <假人名> <0-8>` | 切换假人当前选中的快捷栏槽位 | `fastfakeplayer.invsee` |
| `/ffp skin <假人名> <皮肤名>` | 异步拉取并更换假人正版皮肤 | `fastfakeplayer.skin` |
| `/ffp action <假人名> <动作> <once\|continuous\|interval\|stop> [间隔Tick]` | 控制假人执行动作（含 `eat` 与 `fish`） | `fastfakeplayer.action` |
| `/ffp stop <假人名> [动作\|all]` | 停止假人的指定动作或全部动作与寻路 | `fastfakeplayer.action` |
| `/ffp look <假人名> <yaw> <pitch>` | 设置假人精确视角 | `fastfakeplayer.action` |
| `/ffp look <假人名> <here\|north\|south\|east\|west\|up\|down>` | 快捷设置假人朝向 | `fastfakeplayer.action` |
| `/ffp move <假人名> <forward\|backward\|left\|right\|stop>` | 控制假人持续向指定相对方向移动 | `fastfakeplayer.action` |
| `/ffp goto <假人名> <here\|stop\|坐标>` | 启动 3D A* 定点寻路或停止寻路 | `fastfakeplayer.nav` |
| `/ffp patrol <假人名> <add\|start\|stop\|clear\|list> [坐标]` | 管理并启停多点循环巡逻 | `fastfakeplayer.nav` |
| `/ffp restock <假人名> <menu\|now\|addhand\|clear> [数量]` | 打开补货模板选物箱子菜单、立刻补货、添加主手物品或清空 | `fastfakeplayer.restock` |
| `/ffp mount <假人名>` / `/ffp dismount <假人名>` | 骑乘附近载具（矿车/船/动物）或下车 | `fastfakeplayer.action` |
| `/ffp config <假人名> <配置项> <true\|false>` | 动态修改单个假人的行为设置 | `fastfakeplayer.config` |
| `/ffp save [假人名\|all]` | 手动保存假人状态、背包、补货清单与巡逻点 | `fastfakeplayer.save` |
| `/ffp load <已保存名>` | 从存档恢复离线假人 | `fastfakeplayer.spawn` |
| `/ffp reload` | 重载 `config.yml`、`messages.yml` 并刷新头顶与 Tab 前缀 | `fastfakeplayer.admin` |

### 支持的动作类型 (`<动作>`)
- `attack`、`use`、`mine`、`jump`、`sneak`、`sprint`、`drop`、`drop_stack`、`drop_all`、`swap_hands`
- `eat`：从背包挑选安全高营养食物进食
- `fish`：自动钓鱼（监听上钩瞬间收抛竿 + 断竿自动从背包/附近容器补杆 + 满包自动把战利品存进附近容器）

### 支持的单假人配置项 (`<配置项>`)
- `resident`：重启自动恢复常驻（需 `fastfakeplayer.resident`）
- `keep_online`：创建者下线保持在线
- `auto_replenish`：背包内自动补货/补工具
- `container_restock`：启用附近容器自动补货
- `auto_eat`：低饱食/回血自动暂停当前动作进食，吃完自动切回原槽位恢复工作
- `fish_auto_store`：自动钓鱼背包快满时自动把鱼获存进附近容器
- `pickup_items`：允许拾取掉落物
- `invulnerable`：无敌开关（需 `fastfakeplayer.invulnerable`）
- `collidable`：实体碰撞开关
- `skip_sleep`：跳过睡眠人数检测

---

## 2. 箱子菜单（GUI）使用指南

1. **假人总览菜单 (`/ffp menu`)**：分页展示全部/自己名下在线假人头像与实时状态；**左键**进入假人控制台，**右键**直达实时背包。
2. **假人专属控制台 (`/ffp menu <假人名>`)**：一站式切换全部动作、启停自动钓鱼与立即进食、定点寻路与巡逻点管理、行为配置开关、背包入口、容器补货入口与防误触移除。
3. **容器补货选物菜单 (`/ffp restock <假人名> menu` 或从控制台点击箱子图标)**：
   - 直接点击玩家**自己下方背包里的任意物品**，即可无损复制为假人的补货模板（不扣除玩家物品）。
   - 点击上方模板：**左键**增加目标数量，**右键**减少目标数量，**Shift + 左键**移出清单。
   - 触发补货时，依据 `config.yml` 的 `restock.walk-to-container` 自动以「A* 寻路走到容器取货并返岗」或「半径内直接抽取」模式运行。

---

## 3. PlaceholderAPI 占位符列表（软依赖）

安装 `PlaceholderAPI` 后自动注册 `%ffp_*%` 扩展：

| 占位符 | 返回值说明 |
|---|---|
| `%ffp_count%` | 全服当前在线假人总数 |
| `%ffp_limit%` | 全服最大假人上限 |
| `%ffp_player_count%` | 当前玩家名下在线假人数 |
| `%ffp_player_limit%` | 单玩家最大假人上限 |
| `%ffp_is_bot%` | 当前玩家是否为假人 (`true` / `false`) |
| `%ffp_storage%` | 当前生效存储后端 (`sqlite` / `yaml` / `json`) |
| `%ffp_bot_online_<名称>%` | 指定假人是否在线 (`true` / `false`) |
| `%ffp_bot_state_<名称>%` | 假人当前高层状态（空闲/寻路中/巡逻中/容器补货中/自动存箱中/进食中/钓鱼中/执行动作） |
| `%ffp_bot_world_<名称>%` | 假人所在世界名 |
| `%ffp_bot_x_<名称>%` / `_y_` / `_z_` | 假人整数 X / Y / Z 坐标 |
| `%ffp_bot_coords_<名称>%` | 假人拼接坐标 `x, y, z` |
| `%ffp_bot_health_<名称>%` | 假人当前血量（保留 1 位小数） |
| `%ffp_bot_food_<名称>%` | 假人当前饱食度 |
| `%ffp_bot_owner_<名称>%` | 假人拥有者名称 |
| `%ffp_bot_actions_<名称>%` | 假人当前活跃动作列表 |

---

## 4. 前缀与核心配置说明 (`config.yml`)

- **`prefixes` 集中前缀节**：
  - `prefixes.chat`：插件聊天提示统一前缀（MiniMessage 格式，优先于 `messages.yml`）
  - `prefixes.bot-name-prefix` / `prefixes.bot-name-suffix`：假人游戏内名称前后缀
  - `prefixes.nametag-prefix` / `prefixes.nametag-suffix`：通过计分板 Team 渲染在假人头顶 NameTag 与 Tab 的彩色前后缀
- **`storage.type`**：`sqlite` / `yaml` / `json` 自由切换，完整保存背包、补货清单与巡逻点。
- **`restock.walk-to-container`**：`true` 启用寻路往返取货，`false` 启用半径直取。
- **`navigation` / `auto-eat` / `auto-fish`**：可微调 A* 节点上限、巡逻等待时间、饱食触发线、钓鱼重抛延迟与满包存箱阈值。
