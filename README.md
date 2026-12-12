# Maze4D · 四维切片迷宫

源码与下载：[github.com/c6x2079-source/maze4d](https://github.com/c6x2079-source/maze4d)

> 12 层迷宫悬浮在天空，站在旋转的超立方体上按下 R 进入四维视角，转动视角预览其它层的「切片」，走出走廊即传送到那一层。

![4×4 迷宫平台](docs/screenshots/maze-4x4.jpg)

## 中文

### 这是什么

一个把「第四维」做成可玩机制的 Fabric 模组：12 层迷宫垂直叠放，每层切成若干**互不连通**的独立区域；同层区域之间走不通，只能靠锚点（悬浮的旋转超立方体）在维与层之间穿梭。目标是沿着**进度站**链找到真正的出口金块。

- **四维视角**：站在超立方体上按 `R`，视野进入四维视角；转动视角 = 预览要去的层，**走出任意走廊** = 确立并传送；正对前方停顿 1.5 秒清除选择；再按 `R` 取消。
- **区域化迷宫**：每层 1~7 个区域（按 2×2~7×7 区块），每区至少 2 个锚点；区域内部是独立完美迷宫，区域之间只隔 1 格墙线。
- **进度结构**：全 12 层的区域组成一棵进度树，出口藏在最深叶；金块有三种——出口金块、进度站金块、掷中的宝藏金块，旁边都配一个装了附魔金苹果的箱子。
- **两种模式**：简单模式默认开启地图记录与辅助 UI；困难模式没有地图记录（按 `H` 开启辅助会记为永久作弊标记）。
- **图鉴书**：右键打开，第一页是引导，后面 12 页是迷雾地图（只显示见过的格子）、锚点、金块、区域完成盖章。
- **进度罗盘**：进入迷宫自动发放，指针指向当前目标站（本层 → 金块；跨层 → 能传过去的锚点），踩过第一站后换形态。

### 安装

1. Minecraft **1.21.11**
2. **Fabric Loader ≥ 0.20.1**
3. **Fabric API**（0.141.7+ 已测试）
4. 把 `maze4d-x.y.z.jar` 放进 `mods/` 目录

### 快速开始

1. 打开创造模式物品栏「四维迷宫」标签拿《图鉴书》，或生存合成（见下），或 `/maze4d book`；
2. 右键书 → 选尺寸（2×2 ~ 7×7）→ 生成迷宫；
3. 按「进入迷宫」或 `/maze4d enter` 传送到平台中央；
4. 站到旋转超立方体上按 `R`，转动视角选层，走出走廊确立传送。

**合成表**（有序）：

```
     泥土 或 草方块
末地石    书      （空）
     地狱岩
```

### 命令

| 命令 | 说明 |
|---|---|
| `/maze4d generate [easy\|hard] [2-7]` | 生成迷宫（默认简单、2×2） |
| `/maze4d enter` / `/maze4d exit` | 进入 / 离开迷宫 |
| `/maze4d goto <层>` | 直接传送到指定层 |
| `/maze4d analyze` | 输出区域、锚点、进度站、出口与边缘普查 |
| `/maze4d info` | 当前会话概览 |
| `/maze4d assist` | 辅助 UI 开关（困难模式记为作弊） |
| `/maze4d arm` | 四维视角开关（等同 R 键） |
| `/maze4d book` | 获取图鉴书 |
| `/maze4d clear` | 清除迷宫平台 |

### 按键

- `R`：四维视角（可在按键设置里修改）
- `H`：辅助 UI 开关

### 自定义

图鉴书第一页的文字可以自写：把 `run/config/maze4d/book_page0.txt`（或游戏目录 `config/maze4d/book_page0.txt`）写成你要的内容即可，一行一句，`#` 开头为注释。

### 兼容与已知限制

- 单人游玩为主；局域网/多人未做专门适配。
- 与 **Sodium 0.8.15（1.21.11 Fabric）** 实测无冲突（未做严格帧率基准）。
- 7×7（112 格）平台生成约 0.2 秒，切换层会有一次重建卡顿。
- 本模组会修改地表以上/地下的方块区域（生成悬浮平台），请勿与破坏世界生成类模组混用。

### 许可

CC0 1.0（见 [LICENSE](LICENSE)）。

---

## English

**Maze4D** is a Fabric mod (Minecraft 1.21.11) that turns the fourth dimension into a playable mechanic: twelve maze layers stacked in the sky, each split into disconnected regions. Stand on the rotating tesseract anchor, press `R` to enter the 4D view, rotate your view to preview a slice of another layer, and walk out of the corridor to commit the teleport.

- **4D view**: `R` on an anchor → rotate to preview layers → walk out of any corridor to commit; look straight ahead and pause 1.5 s to clear; press `R` again to cancel.
- **Region mazes**: 1–7 disconnected regions per layer, ≥2 anchors each, perfect mazes inside, separated by single-block walls.
- **Progression**: a tree over all 12 layers' regions; the exit gold block sits in the deepest leaf. Gold blocks come as exit / progress-station / treasure, each with a chest containing an enchanted golden apple.
- **Modes**: Easy records the fog map and assist UI; Hard has no map (pressing `H` flags you as a cheater permanently).
- **Guide book**: right-click to open; page 1 is the intro, the next 12 pages are fog-of-war maps with anchors, gold, and completion stamps.
- **Progress compass**: granted on entering; points at the current target (gold block in this layer, or the anchor that teleports to the target region).

**Requirements**: Minecraft 1.21.11, Fabric Loader ≥ 0.20.1, Fabric API.
**Install**: drop the jar into `mods/`.
**Craft**: dirt or grass block on top, end stone left, book center, netherrack bottom.

Licensed under CC0 1.0.
