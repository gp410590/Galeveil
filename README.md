# 岚铃 · Galeveil

岚铃是一只替换苦力怕外观与声音的风系精灵。它靠近你时会蓄起风压，爆发时仍能造成伤害和击退，周围的方块则会保留下来。

**[下载 1.1.0 安装包（JAR）](https://github.com/gp410590/Galeveil/releases/download/v1.1.0/Galeveil-Forge-1.20.1-1.1.0.jar)** · [实机预览（MP4，16 秒）](https://github.com/gp410590/Galeveil/releases/download/v1.1.0/Galeveil-1.1.0-preview.mp4) · [发行说明](https://github.com/gp410590/Galeveil/releases/tag/v1.1.0)

| 普通形态 | 高压形态 |
| :---: | :---: |
| ![青绿色的岚铃在花园里悬浮](docs/images/normal.png) | ![紫金色的高压岚铃](docs/images/charged.png) |

适用于 **Minecraft Java 版 1.20.1、Forge 47.4.x、Java 17**。单机只需安装一个 JAR。联机时服务端及每位玩家的客户端都要安装同一版本。

## 1.1.0 更新

- 蓄力时从低缓的气流声起步，靠近爆发时风声渐强。声音跟着岚铃移动，蓄力回退、死亡或离开世界时停止。多只同时或分批蓄力会自动降低各自的音量，最多同时播放八个附近的蓄力声。爆发声也收了一些低频。
- 眼睛、星芒和高压风带在待机时跟随环境光，蓄力后逐渐亮起。近距离的风带经过视角时会淡出。远处的岚铃减少细节，降低大量同屏时的绘制开销。
- 保留原版引信、伤害和击退，继续保护建筑。蓄力声由客户端根据生物状态播放，联机双方都需要更新到 1.1.0。

## 安装和卸载

1. 退出游戏，打开目标 Forge 实例的 `mods` 目录。使用 PCL 时，先选中要玩的实例，再打开模组目录。
2. 若已有旧版，先移到模组目录外备份，再放入 `Galeveil-Forge-1.20.1-1.1.0.jar`。请勿把源码压缩包、测试工具或预览文件放入模组目录。
3. 启动游戏，在模组列表中查看「Galeveil | 岚铃」。进入世界后可以用原版苦力怕刷怪蛋查看。无需开新存档，也无需调整生物破坏规则。

卸载时关闭游戏并移出上述 JAR。原有苦力怕仍使用原版实体 ID。模组不新增方块、物品、世界生成条目或存档实体。服务端移除后，苦力怕爆炸将再次遵守原有游戏规则。

## 玩法

- 青绿的岚铃随风起伏，头顶的翅果会转动，双翼、尾带和铜铃随运动摆动。高压形态为紫金配色，身边有细细的旋风。
- 听见风声时尽快拉开距离。普通追击中拉开距离可以让蓄力回退。打火石强制点燃仍会引爆。音效归入「敌对生物」分类，字幕沿用游戏设置。
- 追踪、寻路、碰撞箱、伤害、击退、掉落与雷击强化沿用原版苦力怕。双翼、头饰和风带是视觉装饰，攻击时请瞄准身体中央。它仍沿地表寻路。
- 普通和高压苦力怕的直接爆炸不会破坏方块。画、物品展示框、荧光物品展示框、盔甲架、拴绳结和 TNT 矿车也受到针对性保护。
- 玩家、动物和村民仍会受伤。掉落物、未列出的实体及由其他来源造成的二次伤害不在保护范围内。独立引爆的 TNT、其他生物的爆炸仍按原来的规则结算。
- 模组无需 YSM、GeckoLib 或大型内容包。与 GenshinSlime 1.0.0 同装时，岚铃优先显示。其他同时替换苦力怕渲染或修改爆炸的模组可能存在冲突。

![岚铃在木屋旁释放风压，房屋和花丛保持完好](docs/images/burst.png)

## 快速查看

在允许命令的测试世界中可分别使用以下命令。普通难度下仍有致命危险，建议用创造模式查看。

```mcfunction
/summon minecraft:creeper ~ ~ ~3 {NoAI:1b,PersistenceRequired:1b}
/summon minecraft:creeper ~ ~ ~3 {NoAI:1b,powered:1b,PersistenceRequired:1b}
```

手持打火石对准精灵身体使用，即可检查风压爆发。原版刷怪蛋名称、命令和实体 ID 保留，方便兼容旧世界及指令。

## 设计与资源

岚铃采用原创三维造型。头顶双叶的旋转参考了[加州理工学院介绍的枫树翅果运动](https://www.caltech.edu/about/news/maple-seeds-and-animals-exploit-same-trick-fly-1540)，风带设计参考了[《Physics Today》展示的蒲公英种子涡环](https://physicstoday.aip.org/news/dandelion-seeds-are-optimized-for-wind-based-travel)。模型由 Java 参数曲面构建，使用顶点着色，按距离切换三种精度。声音由 Sound 生成并经过剪辑、调音和 Ogg Vorbis 编码。没有使用《原神》游戏文件或其他模组的美术素材。

## 从源码构建

在源码目录用 JDK 17 运行下列命令。首次构建需要可用的 ForgeGradle 和 Minecraft 开发依赖，Gradle Wrapper 版本为 8.8。

```powershell
.\gradlew.bat build
.\gradlew.bat -Pqa runGameTestServer
.\gradlew.bat -Pqa -PnormalQA runGameTestServer
.\gradlew.bat -Pqa -PhardQA runGameTestServer
```

正式 JAR 位于 `build/libs`。测试世界与测试相机单独编译，正式包中不含测试代码。

- `src/main` 包含模组逻辑、客户端造型、动画、风场、音效和多语言字幕。
- `src/testmod` 包含 10 项 GameTest 及独立测试场地。
- `src/capture` 和 `src/probe` 包含实机拍摄工具。使用 `-Pcapture runClient` 创建独立演示世界，附加 `-Pmovie` 可调用本地 FFmpeg 录制预览。
- `-PreleaseProbe build probeJar` 额外生成仅供测试的相机模组。`tools/Test-Release.ps1` 在 Windows 和 PowerShell 7 下使用已安装的 PCL Forge 47.4.32 实例创建临时测试目录。用 `-Minecraft` 指定 `.minecraft` 根目录，用 `-ProfileName` 指定实例目录名。分别使用 `-Audit`、`-Survival`、`-Movie` 进行声源检查、生存测试和录像。附加 `-WithPack` 可加载三个已知的配套模组。
- `tools/Compare-Fuse.py` 用 Python、NumPy 和 FFmpeg 比较原版及模组内的蓄力声。依次传入本机 Minecraft 的 assets 目录和要比较的各个 JAR 文件。

## 测试与许可

查看 [1.1.0 测试记录](docs/testing-1.1.0.md) 了解音效对比、三档难度测试和兼容性范围。远程多人环境尚未实测。

项目沿用模组元数据中的 **All Rights Reserved（保留所有权利）** 声明。第三方工具和依赖遵循各自的许可。
