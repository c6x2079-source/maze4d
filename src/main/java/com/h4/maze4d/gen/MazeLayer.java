package com.h4.maze4d.gen;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * 一层已生成好的「区域化」迷宫（不可变）。
 *
 * <p>方块坐标 x / z 都落在 [0, size)。{@link #isWall(int, int)} 越界时返回 true，
 * 便于调用方直接做无符号保护。</p>
 *
 * <p><b>区域化结构</b>：整层被切成 K 个<b>互不连通</b>的矩形区域
 * （{@link #regions()}，K 由尺寸决定：2×2 区块 → 1、3×3 → 3、4×4 → 4、5×5 → 5、
 * 6×6 → 6、7×7 → 7，见 {@link MazeGen#regionCountForSize(int)}）。
 * 每个区域内部是一套独立的完美迷宫（2 宽走廊 + 1 厚墙，递归回溯，无环），
 * 区域之间隔着 ≥1 单元格厚的墙 mass（mass 内全部是墙块，没有任何走廊）。
 * 区域之间<b>只能靠四维传送</b>（{@link ConnectionGraph}）往来，走不过去。</p>
 *
 * <p><b>spawn 区域</b>：恰有一个区域 {@link Region#isSpawn()} 为 true，它包含整层中心格；
 * 中央十字锚点（{@link #anchors()} 下标 0，openMask 恒为 15）落在其中，
 * {@link #spawnX()} / {@link #spawnZ()} 就是它的 2×2 地板西北角。</p>
 *
 * <p><b>两套坐标</b>：
 * <ul>
 *   <li><b>方块坐标</b>：{@link #isWall}、{@link Anchor#x()}、{@link #spawnX()}、
 *       {@link Region#goldX()}、{@link #regionOfBlock}；</li>
 *   <li><b>单元格坐标</b>：{@link Region#cellX1()} 等四个边界、{@link #regionOfCell}、
 *       {@link #inAnyRegion}。一个单元格 = 2×2 地板 + 周围 1 厚墙，节距 3。</li>
 * </ul>
 * 用 {@link #blockOfCell(int)} / {@link #cellOfBlock(int)} 互转。</p>
 *
 * <p>{@link #wallSegments()} 是一份「每个墙块恰好被覆盖一次」的行程编码：
 * 每行内把连续墙块压成 [x1, z1, x2, z2]，端点为闭区间；本实现只用横向段，
 * 因此线段天然同行（z1 == z2），调用方按行实例化即可。</p>
 *
 * <p>锚点表布局：下标 0 = 中央十字锚点（spawn 区域），其余按 (z, x) 升序；
 * 每个区域至少 2 个锚点，{@link #anchorRegion(int)} 给出锚点所属区域。</p>
 */
public final class MazeLayer {

    /**
     * 一个矩形区域。
     *
     * <p><b>坐标约定</b>：cellX1 / cellZ1 / cellX2 / cellZ2 是<b>单元格</b>坐标（闭区间，
     * 取值 0..{@link MazeLayer#cellCount()}-1）；goldX / goldZ 是<b>方块</b>坐标
     * （金块所在单元格 2×2 地板的西北角，与 {@link Anchor#x()} / {@link MazeLayer#spawnX()}
     * 同一约定，外层可以直接拿去放金块 / 配箱子）。</p>
     *
     * @param id 区域号 0..K-1，等于它在 {@link MazeLayer#regions()} 里的下标
     * @param cellX1 西北角单元格 x（含）
     * @param cellZ1 西北角单元格 z（含）
     * @param cellX2 东南角单元格 x（含）
     * @param cellZ2 东南角单元格 z（含）
     * @param goldX 金块格 2×2 地板西北角 x（方块坐标）：该区域内距「区域入口锚点」
     *        BFS 最远的死路格。入口锚点 = 该区域在锚点表里最靠前的那个锚点
     *        （spawn 区域恒为下标 0 的中央十字锚点）
     * @param goldZ 金块格 2×2 地板西北角 z（方块坐标）
     * @param hasTreasure 该区域是否掷中宝箱（spawn 区域恒 false；gen 只输出标记，
     *        箱子由外层放置，与 gold 格配对）
     * @param isSpawn 是否出生区域（含整层中心格与中央十字锚点；每层恰有一个）
     */
    public record Region(int id, int cellX1, int cellZ1, int cellX2, int cellZ2,
                         int goldX, int goldZ, boolean hasTreasure, boolean isSpawn) {
    }


    private final int size;
    private final int layerIndex;
    /** 每边单元格数（size = 3*cellCount - 1 + 2*border）。 */
    private final int cellCount;
    /** 四周边界墙厚度（方块）。 */
    private final int border;
    private final boolean[] walls; // 索引 z * size + x，true = 墙
    private final List<Anchor> anchors;
    /** 与 anchors 等长：第 i 个锚点所属区域 id。 */
    private final int[] anchorRegions;
    private final List<Region> regions;
    /** 单元格 → 区域 id；-1 = 墙 mass / 缝隙 / 越界。 */
    private final int[] cellRegion;
    private final int spawnX;
    private final int spawnZ;
    private final int spawnRegionId;
    private final boolean anchorStaggerSatisfied;
    private final List<int[]> wallSegments;

    MazeLayer(int size, int layerIndex, int cellCount, int border, boolean[] walls,
              List<Anchor> anchors, int[] anchorRegions, List<Region> regions,
              int spawnX, int spawnZ, boolean anchorStaggerSatisfied) {
        this.size = size;
        this.layerIndex = layerIndex;
        this.cellCount = cellCount;
        this.border = border;
        this.walls = walls.clone();
        this.anchors = List.copyOf(anchors);
        this.regions = List.copyOf(regions);
        this.spawnX = spawnX;
        this.spawnZ = spawnZ;
        this.anchorStaggerSatisfied = anchorStaggerSatisfied;

        // 构造期硬约束：不合规直接拒绝，避免把坏层交出去（重型校验在 MazeGen.validate 里）
        if (this.anchors.isEmpty()) {
            throw new IllegalArgumentException("锚点表为空");
        }
        if (!this.anchors.get(0).center()) {
            throw new IllegalArgumentException("anchors().get(0) 必须是中央十字锚点");
        }
        if (anchorRegions.length != this.anchors.size()) {
            throw new IllegalArgumentException("anchorRegions 长度与锚点数不一致");
        }
        if (this.regions.isEmpty()) {
            throw new IllegalArgumentException("区域表为空");
        }
        this.cellRegion = new int[cellCount * cellCount];
        Arrays.fill(this.cellRegion, -1);
        int spawnId = -1;
        for (int i = 0; i < this.regions.size(); i++) {
            Region r = this.regions.get(i);
            if (r.id() != i) {
                throw new IllegalArgumentException("区域 id 必须等于下标：regions[" + i + "].id=" + r.id());
            }
            if (r.cellX1() < 0 || r.cellZ1() < 0 || r.cellX2() >= cellCount || r.cellZ2() >= cellCount
                    || r.cellX1() > r.cellX2() || r.cellZ1() > r.cellZ2()) {
                throw new IllegalArgumentException("区域矩形越界或反向: " + r);
            }
            if (r.isSpawn()) {
                if (spawnId >= 0) {
                    throw new IllegalArgumentException("出现第二个 spawn 区域");
                }
                spawnId = i;
            }
            for (int cz = r.cellZ1(); cz <= r.cellZ2(); cz++) {
                for (int cx = r.cellX1(); cx <= r.cellX2(); cx++) {
                    if (this.cellRegion[cz * cellCount + cx] >= 0) {
                        throw new IllegalArgumentException("区域矩形重叠于单元格 (" + cx + "," + cz + ")");
                    }
                    this.cellRegion[cz * cellCount + cx] = i;
                }
            }
        }
        if (spawnId < 0) {
            throw new IllegalArgumentException("没有 spawn 区域");
        }
        this.spawnRegionId = spawnId;
        for (int i = 0; i < anchorRegions.length; i++) {
            int rid = anchorRegions[i];
            if (rid < 0 || rid >= this.regions.size()) {
                throw new IllegalArgumentException("锚点 " + i + " 的区域号越界: " + rid);
            }
        }
        this.anchorRegions = anchorRegions.clone();
        this.wallSegments = buildWallSegments();
    }

    /** 平台边长（方块数）。 */
    public int size() {
        return size;
    }

    /** 层号 0..11。 */
    public int layerIndex() {
        return layerIndex;
    }

    /** 每边单元格数（一个单元格 = 2×2 地板 + 1 厚墙，节距 3）。 */
    public int cellCount() {
        return cellCount;
    }

    /** true = 墙（MC 侧实体化为 3 格高墙），false = 可通行地面。越界恒 true。 */
    public boolean isWall(int x, int z) {
        if (x < 0 || z < 0 || x >= size || z >= size) {
            return true; // 界外一律按墙处理
        }
        return walls[z * size + x];
    }

    /**
     * 锚点路口：get(0) 恒为中央十字锚点（在 spawn 区域里），其余按 (z, x) 升序。
     * 每个区域至少 2 个锚点，所属区域见 {@link #anchorRegion(int)}。
     */
    public List<Anchor> anchors() {
        return anchors;
    }

    /** 出生点 x（= 中央锚点 2×2 地板西北角 x）。 */
    public int spawnX() {
        return spawnX;
    }

    /** 出生点 z（= 中央锚点 2×2 地板西北角 z）。 */
    public int spawnZ() {
        return spawnZ;
    }

    /**
     * 全部副锚点是否都避开了生成时传入的 forbiddenAnchorPositions（跨层错位）。
     * false 表示候选坐标已穷尽、为凑够锚点而放宽了错位要求。
     */
    public boolean anchorStaggerSatisfied() {
        return anchorStaggerSatisfied;
    }

    /** 行程编码的墙段 [x1, z1, x2, z2]，端点闭区间；每个墙块恰好出现一次。 */
    public List<int[]> wallSegments() {
        return wallSegments;
    }

    // ------------------------------------------------------------------ 区域 API

    /**
     * 全部区域（按 id 升序，id == 下标）。区域之间互不连通，恰有一个
     * {@link Region#isSpawn()} 为 true。
     */
    public List<Region> regions() {
        return regions;
    }

    /**
     * <b>单元格</b>坐标 → 区域 id。落在区域之间的墙 mass / 缝隙、或越界时返回 -1。
     * 单元格坐标用 {@link #cellOfBlock(int)} 从方块坐标换算。
     */
    public int regionOfCell(int x, int z) {
        if (x < 0 || z < 0 || x >= cellCount || z >= cellCount) {
            return -1;
        }
        return cellRegion[z * cellCount + x];
    }

    /**
     * <b>方块</b>坐标 → 区域 id（区域内部的走廊墙、以及区域最外圈那条墙线也算该区域）。
     * 落在区域之间的墙 mass / 缝隙、平台边界墙或越界时返回 -1。
     * 判定方式 = 该方块所在节距窗口（{@link #cellOfBlock}）的单元格属于哪个区域，
     * 因此渲染分色时每个区域的方块是完整的一片，不会缺边。
     */
    public int regionOfBlock(int x, int z) {
        if (x < border || z < border) {
            return -1;
        }
        int cx = cellOfBlock(x);
        int cz = cellOfBlock(z);
        if (cx >= cellCount || cz >= cellCount) {
            return -1; // 平台边界墙
        }
        return regionOfCell(cx, cz);
    }

    /** 第 anchorIndex 个锚点所属的区域 id。下标越界抛 IllegalArgumentException。 */
    public int anchorRegion(int anchorIndex) {
        if (anchorIndex < 0 || anchorIndex >= anchorRegions.length) {
            throw new IllegalArgumentException("anchorIndex 越界: " + anchorIndex
                    + "（本层共 " + anchorRegions.length + " 个锚点）");
        }
        return anchorRegions[anchorIndex];
    }

    /**
     * 该<b>单元格</b>是否落在某个区域里且确实可通行（= {@link #regionOfCell} ≥ 0 且 2×2 地板非墙）。
     * 墙 mass / 缝隙 / 越界一律 false。
     */
    public boolean inAnyRegion(int x, int z) {
        if (regionOfCell(x, z) < 0) {
            return false;
        }
        int bx = blockOfCell(x);
        int bz = blockOfCell(z);
        return !isWall(bx, bz) && !isWall(bx + 1, bz) && !isWall(bx, bz + 1) && !isWall(bx + 1, bz + 1);
    }

    /** spawn 区域的 id（每层恰有一个）。 */
    public int spawnRegionId() {
        return spawnRegionId;
    }

    /** 单元格下标 → 该单元格 2×2 地板西北角的方块坐标。 */
    public int blockOfCell(int cell) {
        return border + 3 * cell;
    }

    /** 方块坐标 → 所在单元格的节距窗口下标（对地板与墙线都成立）。 */
    public int cellOfBlock(int block) {
        return Math.floorDiv(block - border, 3);
    }

    // ------------------------------------------------------------------ 内部

    private List<int[]> buildWallSegments() {
        List<int[]> segments = new ArrayList<>();
        for (int z = 0; z < size; z++) {
            int x = 0;
            while (x < size) {
                if (!isWall(x, z)) {
                    x++;
                    continue;
                }
                int x1 = x;
                while (x + 1 < size && isWall(x + 1, z)) {
                    x++;
                }
                segments.add(new int[]{x1, z, x, z});
                x++;
            }
        }
        return List.copyOf(segments);
    }
}
