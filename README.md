# SMP3 Core

Minecraft 26.3 / Fabric Loader 0.19.5 / Java 25 SMP3 核心模组，提供商店、每日签到、每日任务、抽奖、通宝/咖啡印章经济以及性能相关工具。

服务器与玩家客户端安装同一个模组 JAR，并安装 Fabric API、Fuji。服务器上的玩家权限由 LuckPerms 提供。

部署前移除旧 Daily Quests（mod ID：`dailyquests`）和 Gacha（mod ID: `gacha`），本模组已声明冲突。

命令和配置见 [Wiki](https://github.com/SJMC-Dev/smp3core/wiki)。

## 铁砧工艺

铁砧落地时，服务器按下表顺序匹配配方，每次只执行第一条匹配的配方。客户端可选装 JEI 查看服务器当前启用的配方。

| 配方类型 | 材料 | 效果 |
| --- | --- | --- |
| `smp3:anvil/compaction` | 上层 `input_a`、下层 `input_b` | 消耗上层方块，替换下层方块 |
| `smp3:anvil/daub` | 上层 `medium`、下层 `target` | 保留上层方块，替换下层方块 |
| `smp3:anvil/item_inject` | 方块 `target` 和落点处的掉落物 `ingredient` | 从一组掉落物中消耗 `count` 个物品，替换方块。数量默认为 1 |
| `smp3:anvil/block_smash` | 方块 `input` | 替换铁砧正下方的方块 |

材料可填写 ID 或以 `#` 开头的标签。产物 `result` 填写方块 ID。要修改内置配方，在数据包中按[原路径](src/main/resources/data/smp3/recipe/anvil)放置同名 JSON 文件，再执行 `/reload`。

感谢 [AnvilCraft](https://github.com/Anvil-Dev/AnvilCraft) 提供的灵感。

## 构建与测试

```bash
./gradlew build
./gradlew verifyDailyQuests
./gradlew runGameTest
./gradlew runClientGameTest
```

`build` 包含规则验证与 Fabric 服务端 GameTest。客户端 GameTest 在图形会话中单独运行。产物为 `build/libs/smp3-*.jar`。

Java 格式配置为 `.clang-format`，使用 clang-format 23；执行 `./gradlew checkJavaFormat` 检查，使用 `clang-format -i <文件>` 格式化编辑过的 Java 文件。

格式检查单独运行，常规构建无需安装格式工具；服务与 UI 的源码依赖检查随 `verifyDailyQuests` 和 `build` 执行。

| 目录 | 内容 |
| --- | --- |
| `src/main` | 服务端功能、公共消息与发布资源 |
| `src/client` | 客户端 HUD、动画状态与显示设置 |
| `src/test` | Java 原生断言：任务规则、经济恢复、日期与公告校验、模块依赖边界 |
| `src/gametest` | Fabric 服务端与客户端集成测试：事件、GUI、存档、HUD 同步、面板交互与实际截图 |

测试代码和测试模组元数据不进入发布 JAR。

Gradle 为 IDEA/Loom 的运行环境提供 Fuji 14.12.0（26.3 版本）；Fuji 不内嵌进本模组发布包。

