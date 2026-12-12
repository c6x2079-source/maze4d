# Maze4D 简介文案（各平台通用）

> 复制时按平台字数限制选用：一句话 → 短简介 → 完整简介。中英各一套。

---

## 中文

### 一句话（≤40 字，列表/标签页用）
十二层迷宫叠在天空，用四维视角在层与层之间穿行，找出唯一的出口金块。

### 短简介（≈120 字，搜索卡片/摘要用）
Maze4D 把「第四维」做成玩法：12 层迷宫悬浮在天空，每层被切成若干互不连通的区域，只能靠悬浮的旋转超立方体（锚点）传送。站上锚点按 R 进入四维视角，转动视角预览其它层的切片，走出走廊即传送。沿进度站一路推进，踩到真正的出口金块即通关。

### 完整简介（Modrinth / CurseForge 正文 / MC百科「模组简介」）
**Maze4D —— 四维切片迷宫**

普通迷宫只有前后左右，这里还有「第四维」：十二层迷宫垂直叠放在天空，每层被划分成若干互不连通的独立区域，区域之间无法步行相通，唯一的通道是悬浮的旋转超立方体——锚点。

**怎么玩**
1. 生成迷宫后进入平台中央，站到超立方体上；
2. 按 `R` 进入四维视角，转动视角预览其它层的「切片」；
3. 走出任意走廊即确立传送，落点就是你刚才选中的那一层；
4. 正对前方停顿 1.5 秒可清除选择，再按 `R` 取消并回到原位。

**进度设计**
全 12 层、所有区域的锚点被织成一棵进度树：出生区是根，真正的出口在树的最深叶。金块分三种——出口金块、进度路径上的「站」、以及随机掷中的宝藏金块，旁边都配有一箱附魔金苹果。图鉴书里有 12 页迷雾地图，见过的格子才会显形；进度罗盘会一直指向当前该去的目标（本层是金块，跨层是能传过去的锚点）。

**模式与尺寸**
- 简单模式：默认开启地图记录与辅助 UI；
- 困难模式：没有地图记录，按 `H` 开辅助会被记为永久作弊标记；
- 平台尺寸 2×2 ~ 7×7 区块（34 / 46 / 64 / 82 / 94 / 112 格），越大区域越多、宝藏越多。

**获取方式**
- 创造模式物品栏「四维迷宫」标签直接拿《图鉴书》；
- 生存合成：上=泥土或草方块、左=末地石、中=书、下=地狱岩；
- 或输入 `/maze4d book`。

**安装**
Minecraft **1.21.11** + **Fabric Loader ≥ 0.20.1** + **Fabric API**，把 jar 放进 `mods/` 即可。单人游玩为主，多人未专门适配。

**许可**
CC0 1.0，可自由使用与修改。

---

## English

### One-liner
Twelve mazes stacked in the sky — travel between layers through the fourth dimension and find the one true exit.

### Short description
Maze4D makes the fourth dimension playable: twelve maze layers float in the sky, each split into disconnected regions you can only cross by teleporting through rotating tesseract anchors. Press `R` on an anchor, rotate your view to preview a slice of another layer, then walk out of the corridor to commit the jump. Follow the progress stations to reach the exit gold block.

### Full description
**Maze4D — a four-dimensional slice maze**

Twelve maze layers are stacked above the world. Each layer is divided into several disconnected regions: you cannot walk between them, and the only way through is a floating, rotating tesseract — an anchor.

**How it plays**
1. Enter the platform and stand on a tesseract;
2. Press `R` to enter the 4D view and rotate your view to preview slices of other layers;
3. Walk out of any corridor to commit the teleport — you land on the layer you were previewing;
4. Look straight ahead and pause for 1.5 s to clear the selection, or press `R` again to cancel.

**Progression**
All anchors across all twelve layers form a progression tree: your spawn region is the root and the real exit sits in the deepest leaf. Gold blocks come in three flavours — the exit, the progress-station blocks along the path, and randomly rolled treasure — each with a chest holding an enchanted golden apple. The guide book holds twelve fog-of-war map pages (only what you have seen is drawn), and a progress compass always points at your current target: the gold block in this layer, or the anchor that teleports to the target region.

**Modes and sizes**
- Easy: fog map and assist UI enabled by default;
- Hard: no map; pressing `H` to enable the assist UI permanently flags you as a cheater;
- Platform sizes from 2×2 up to 7×7 chunks (34 / 46 / 64 / 82 / 94 / 112 blocks): bigger means more regions and more treasure.

**Getting the book**
- Creative tab “Maze4D” (only the guide book), or
- Survival: dirt/grass block on top, end stone left, book center, netherrack bottom, or
- `/maze4d book`.

**Install**
Minecraft **1.21.11** + **Fabric Loader ≥ 0.20.1** + **Fabric API**; drop the jar into `mods/`. Built for single player; multiplayer is untested.

**License**
CC0 1.0 — free to use and modify.

---

## 标签 / Tags
`adventure` `game-mechanics` `fabric` `1.21.11` `maze` `puzzle` `4d` `worldgen`

---

## Modrinth Summary 专用（已验证字符数，≤256）

**中文（121 字符）**
Maze4D 把「第四维」做成玩法：12 层迷宫悬浮在天空，每层切成若干互不连通的区域，只能靠悬浮的旋转超立方体（锚点）传送。站上锚点按 R 进入四维视角，转动视角预览其它层的切片，走出走廊即传送。沿进度站一路推进，踩到真正的出口金块即通关。

**English（221 characters）**
Twelve mazes stacked in the sky, each split into disconnected regions linked only by rotating tesseract anchors. Press R, rotate to preview a layer, walk out to teleport, and follow the progress stations to the real exit.

**English short（111 characters）**
Twelve mazes stacked in the sky: travel between layers through the fourth dimension and find the one true exit.

> 注意：Modrinth 的 **Summary** 上限 256 字符；超出会报 `Field summary failed validation with error: length`。完整玩法/安装说明放 **Description 正文**（用本文件上面的「完整简介」/「Full description」）。
---

## English — structured version（与中文「完整简介」逐段对应）

**Maze4D — A Four-Dimensional Slice Maze**

An ordinary maze only has forward, back, left and right. This one also has a fourth dimension: twelve maze layers are stacked vertically in the sky, and each layer is divided into several disconnected regions. You cannot walk from one region to another — the only passage is a floating, rotating tesseract: an anchor.

**How to play**

- After the maze is generated, walk into the centre of the platform and stand on the tesseract;
- Press `R` to enter the 4D view, then rotate your view to preview slices of other layers;
- Walk out of any corridor to commit the teleport — you land on the layer you just selected;
- Look straight ahead and pause for 1.5 s to clear the selection, or press `R` again to cancel and return.

**Progression**

The anchors of every region on all twelve layers form a progression tree: your spawn region is the root, and the real exit sits in the deepest leaf. Gold blocks come in three kinds — the exit gold block, the “stations” along the progression path, and randomly rolled treasure — each accompanied by a chest filled with enchanted golden apples. The guide book contains twelve fog-of-war map pages (only cells you have seen are revealed), and the progress compass always points at your current target: the gold block in this layer, or the anchor that teleports you to the target region.

**Modes and sizes**

- Easy mode: fog map and assist UI enabled by default;
- Hard mode: no map; pressing `H` to enable the assist UI permanently flags you as a cheater;
- Platform sizes range from 2×2 to 7×7 chunks (34, 46, 64, 82, 94, 112 blocks): the larger the platform, the more regions and the more treasure.

**Obtaining the book**

- Take the Guide Book directly from the “Maze4D” tab in the creative inventory;
- Craft it in survival: dirt or grass block on top, end stone on the left, book in the centre, netherrack at the bottom;
- Or run `/maze4d book`.

**Installation**

Minecraft 1.21.11 + Fabric Loader ≥ 0.20.1 + Fabric API. Drop the jar into `mods/`. Designed for single player; multiplayer has not been specifically tested.

**License**

CC0 1.0 — free to use and modify.