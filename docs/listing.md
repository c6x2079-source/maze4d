# Maze4D 发布材料（Modrinth / CurseForge / MC百科）

## 基本信息（各平台通用）
- 名称：**Maze4D**（中文名：四维切片迷宫）
- 一句话：12 层迷宫悬浮在天空，站在旋转的超立方体锚点上进入四维视角，转动视角预览其它层的切片，走出走廊即传送。
- 类型：Fabric 模组（服务端 + 客户端）
- 支持版本：**Minecraft 1.21.11**
- 依赖：**Fabric Loader ≥ 0.20.1**、**Fabric API**（运行需 Java 21+）
- 许可：**CC0-1.0**
- 源码：https://github.com/c6x2079-source/maze4d
- 下载（v0.21.3）：https://github.com/c6x2079-source/maze4d/releases/tag/v0.21.3
  - maze4d-0.21.3.jar（163,555 B，sha256 5DBD7489…994BB）
- 图标：`docs/icon-512.png`
- 截图：`docs/screenshots/maze-4x4.jpg`、`docs/screenshots/maze-overview.jpg`

## 中文简介（CurseForge / MC百科用）
四维切片迷宫：12 层迷宫垂直叠放在天空，每层被切成若干互不连通的独立区域。站在悬浮的旋转超立方体（锚点）上按 R 进入四维视角，转动视角预览其它层的「切片」，走出任意走廊即确立传送。

- 面积与尺寸：2×2 ~ 7×7 区块（34/46/64/82/94/112 格，每层 1~7 个区域）
- 进度树：全 12 层的区域组成一棵树，出口藏在最深叶
- 金块三来源：出口 / 进度站 / 宝藏，均配有附魔金苹果宝箱
- 两种模式：简单（有地图记录与辅助 UI）/ 困难（无地图，开辅助记为作弊）
- 图鉴书：第一页引导 + 12 页迷雾地图、区域完成盖章
- 进度罗盘：进迷宫自动发放，指向当前目标站
- 生存可合成图鉴书：上=泥土/草方块、左=末地石、中=书、下=地狱岩

## English description (Modrinth)
Maze4D turns the fourth dimension into a playable mechanic for Fabric (1.21.11). Twelve maze layers are stacked in the sky; each layer is split into disconnected regions, so you can only travel between them through anchor points — rotating tesseracts. Stand on one, press `R`, rotate your view to preview slices of other layers, then walk out of the corridor to commit the teleport.

- Sizes: 2×2 up to 7×7 chunks (34–112 blocks, 1–7 regions per layer)
- Progression: a tree over all regions of all 12 layers; the true exit gold block sits in the deepest leaf
- Three kinds of gold blocks (exit / progress station / treasure), each with an enchanted golden apple chest
- Easy mode records a fog-of-war map; Hard mode has no map
- Guide book with a page of intro and 12 fog-of-war map pages; a progress compass points at your current target
- Craftable in survival: dirt/grass block on top, end stone left, book center, netherrack bottom

**Requirements**: Minecraft 1.21.11, Fabric Loader ≥ 0.20.1, Fabric API.

## 标签建议（Modrinth categories）
`adventure`, `game-mechanics`（可再加 `worldgen`）；loaders: `Fabric`；game version: `1.21.11`

## 各平台待办（需要我的账号登录）
1. **Modrinth**：New project → 填名称/简介/图标/截图 → 版本页上传 jar，填 1.21.11 + Fabric、依赖 Fabric API → 发布
2. **CurseForge**：New Project → 上传 jar → 填同样的信息（审核需要时间）
3. **MC百科**：搜索是否已有条目 → 无则「申请添加模组」，填名称/作者/支持版本/前置/下载地址（用 GitHub Release 或 Modrinth 链接），等待编辑审核