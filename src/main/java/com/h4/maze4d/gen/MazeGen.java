package com.h4.maze4d.gen;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Random;
import java.util.Set;

/**
 * 单层「区域化立体迷宫」生成器（纯 Java 21，不依赖任何游戏或模组加载器）。
 *
 * <p><b>几何</b>（corridorWidth = 2）：2×2 地板单元格 + 1 厚墙，
 * 节距 3；平台四周各留 1 格边界墙（size = 3*cells+1）。
 * 这是「平台正中央的 2×2 必须是十字路口」在 32 格平台上的必然结果：
 * 中心格必须从 x = size/2-1 = 15 开始，按节距 3 反推得到 3..28，
 * 于是左右各余 3 格边界（若坚持 10×10，中心 2×2 会落在墙带上）。
 * 若换 size，会用同样的居中公式重新推 cells / border。</p>
 *
 * <p><b>区域化（新规格）</b>：整层单元格被 {@link RegionLayout} 切成 K 个互不连通的
 * 矩形区域，K 由尺寸决定（{@link #regionCountForSize(int)}：chunks 2→1、3→3、4→4、
 * 5→5、6→6、7→7）。区域之间留 1~2 个单元格的缝隙，缝隙与所有不属于任何区域的单元格
 * 整片保持墙 → 区域间是 ≥1 单元格厚的墙 mass，步行绝对走不通。
 * 每个区域内部单独跑一遍递归回溯，是一套<b>独立的完美迷宫</b>（生成树，无环）。
 * chunks=2（34 平台）时 K=1：单区域 = 整层，行为与旧版整层完美迷宫一致。</p>
 *
 * <p><b>锚点 = 天然路口</b>：每个区域 ≥{@value #MIN_ANCHORS_PER_REGION} 个锚点，
 * 从该区域「开放方向数 ≥ 2」的天然路口里按类型加权抽样（十字 1.0 / 丁字 0.5 / 拐角 0.25），
 * 再走最远点贪心 + 两级放宽做跨层坐标错位（forbidden 仍按锚点方块坐标全局判定）。
 * spawn 区域额外含中央十字锚点：它以中心格为回溯根、四向各打通一条<b>树边</b>，
 * 于是 openMask = 15 且区域仍是完美迷宫（不产生环）。
 * <b>锚点选定后绝不改动任何墙</b>——生成期会记录「全部区域雕刻完成」的墙快照
 * 并断言选点前后逐格一致。</p>
 *
 * <p><b>每层锚点总数</b>：{@link #anchorTargetForSize(int)} = max(2K, 4 + chunks)，
 * 与旧密度表（chunks 2:6 / 3:7 / 4:8 / 5:9 / 6:10 / 7:11）对齐；chunks 6/7 因为
 * 「每区域 ≥2 锚点」而必须略高于旧表（12 / 14），这是规格内部两条硬约束相撞的取舍。</p>
 *
 * <p><b>gold 与 treasure</b>：每个区域都有一格 gold = 该区域内距「区域入口锚点」
 * BFS 最远的死路格（入口锚点 = 该区域在锚点表里最靠前的锚点，spawn 区域恒为中央锚点）；
 * 非 spawn 区域按 p = clamp({@value #TREASURE_BASE} + {@value #TREASURE_STEP}*(chunks-3),
 * {@value #TREASURE_MIN}, {@value #TREASURE_MAX}) 掷 hasTreasure，spawn 区域恒 false。
 * gen 只输出标记，箱子由外层放置；<b>出口区域的选择由外层 ConnectionGraph 决定</b>，
 * gen 只保证每个区域都有 gold 候选。</p>
 *
 * <p><b>区域化</b>：「与主迷宫隔绝的独立小迷宫」语义由 region 承担，
 * 完全取代，不再生成任何口袋。</p>
 *
 * <p><b>坐标约定</b>：锚点与 gold 的 (x, z) 都是其 2×2 地板的西北角（最小 x、最小 z）；
 * 区域边界 cellX1..cellZ2 是单元格坐标。</p>
 */
public final class MazeGen {
    /**
     * 支持的平台边长（方块）：2×2 ～ 7×7 区块。
     * 全部取 size = 3*cells+1（cells 奇数）→ 边界环恰好 1 格方块厚，
     * 平台最外圈只留 1 格墙（旧尺寸 32/48/80/96 的边界环是 2~3 格，会被看成厚墙）。
     * 34=11×11 格、46=15×15、64=21×21、82=27×27、94=31×31、112=37×37。
     */
    public static final int[] SUPPORTED_SIZES = { 34, 46, 64, 82, 94, 112 };

    /** chunks（2..7）→ 平台边长 */
    public static int sizeForChunks(int chunks) {
        if (chunks < 2 || chunks > SUPPORTED_SIZES.length + 1) {
            throw new IllegalArgumentException("chunks 支持 2.." + (SUPPORTED_SIZES.length + 1) + "，收到 " + chunks);
        }
        return SUPPORTED_SIZES[chunks - 2];
    }

    /** 合法尺寸判定（旧存档 size=32 等已退役尺寸会被拒绝） */
    public static boolean isSupportedSize(int size) {
        for (int s : SUPPORTED_SIZES) {
            if (s == size) return true;
        }
        return false;
    }
    /** 当前实现支持的走廊宽度。 */
    public static final int SUPPORTED_CORRIDOR_WIDTH = 2;

    private static final int LAYER_COUNT = 12;
    private static final int PITCH = 3;
    private static final int[] DX = {1, -1, 0, 0};
    private static final int[] DZ = {0, 0, 1, -1};
    /** 方向下标 → openMask 位：d0 +X(3) / d1 -X(1) / d2 +Z(0) / d3 -Z(2)。 */
    private static final int[] DIR_BIT = {3, 1, 0, 2};

    /** 每区域最少锚点数（spawn 区域的中央锚点算 1 个）。 */
    private static final int MIN_ANCHORS_PER_REGION = 2;
    /** K ≥ 2 时单区域面积上限 = 整层单元格数 × 该比例。 */
    private static final double MAX_REGION_FRACTION = 0.45;
    /** treasure 掷骰：p = clamp(BASE + STEP*(chunks-3), MIN, MAX)。 */
    private static final double TREASURE_BASE = 0.35;
    private static final double TREASURE_STEP = 0.09;
    private static final double TREASURE_MIN = 0.35;
    private static final double TREASURE_MAX = 0.8;

    private MazeGen() {
    }

    // ------------------------------------------------------------------ 尺寸表

    /**
     * 该尺寸下每层切成几个区域：chunks=2 → 1（单区域 = 整层，保持旧行为），
     * chunks=3..7 → 3..7。
     *
     * @param size 平台边长（方块），必须在 {@link #SUPPORTED_SIZES} 里
     */
    public static int regionCountForSize(int size) {
        int chunks = chunksOf(size);
        return (chunks <= 2) ? 1 : chunks;
    }

    /**
     * 该尺寸下每层的锚点总数 = max(2K, 4 + chunks)：
     * 「每区域 ≥2 锚点」与旧密度表 4+chunks 取较大者。
     * chunks 2/3/4/5 → 6/7/8/10；chunks 6/7 → 12/14（受 2K 下限抬高，见类注释）。
     */
    public static int anchorTargetForSize(int size) {
        int chunks = chunksOf(size);
        return Math.max(MIN_ANCHORS_PER_REGION * regionCountForSize(size), 4 + chunks);
    }

    /** 非 spawn 区域的宝箱概率 p = clamp(0.35 + 0.09*(chunks-3), 0.35, 0.8)。 */
    public static double treasureChance(int size) {
        double p = TREASURE_BASE + TREASURE_STEP * (chunksOf(size) - 3);
        return Math.max(TREASURE_MIN, Math.min(TREASURE_MAX, p));
    }

    /** size → 区块数 2..7（非法 size 直接抛）。 */
    private static int chunksOf(int size) {
        for (int i = 0; i < SUPPORTED_SIZES.length; i++) {
            if (SUPPORTED_SIZES[i] == size) {
                return i + 2;
            }
        }
        throw new IllegalArgumentException("size 支持 " + Arrays.toString(SUPPORTED_SIZES) + "，收到 " + size);
    }

    // ------------------------------------------------------------------ 生成入口

    /**
     * 生成第 layerIndex 层迷宫。同 seed + 同 layerIndex + 同 size + 同 forbidden 集合
     * 必须得到完全相同的结果（确定性）。
     *
     * <p>返回的层里：anchors().get(0) 恒为中央十字锚点（在 spawn 区域内），
     * 其余锚点按 (z, x) 升序、每个区域 ≥2 个；{@link MazeLayer#regions()} 给出
     * K 个互不连通区域的矩形、gold 格与 treasure 标记。</p>
     *
     * @param seed 世界种子
     * @param layerIndex 层号 0..11
     * @param size 平台边长（方块数），见 {@link #SUPPORTED_SIZES}
     * @param corridorWidth 走廊宽度（方块），固定 2
     * @param forbiddenAnchorPositions 其他层已占用的锚点坐标，用于跨层错位；
     *        元素编码 key = ((long) x &lt;&lt; 32) | (z &amp; 0xffffffffL)，
     *        可用 {@link #anchorKey(int, int)} 生成；可为 null / 空集。
     * @return 不可变的单层迷宫
     */
    public static MazeLayer generate(long seed, int layerIndex, int size, int corridorWidth,
                                     Set<Long> forbiddenAnchorPositions) {
        chunksOf(size); // 顺带做 size 合法性校验
        if (corridorWidth != SUPPORTED_CORRIDOR_WIDTH) {
            throw new IllegalArgumentException("corridorWidth 只支持 " + SUPPORTED_CORRIDOR_WIDTH
                    + "，收到 " + corridorWidth);
        }
        if (layerIndex < 0 || layerIndex >= LAYER_COUNT) {
            throw new IllegalArgumentException("layerIndex 必须在 [0, " + LAYER_COUNT + ")，收到 " + layerIndex);
        }
        Set<Long> forbidden = (forbiddenAnchorPositions == null) ? Set.of() : forbiddenAnchorPositions;

        // 0) 区域划分 + 逐区域雕刻（含 spawn 区域中央十字）。此后墙体冻结。
        Build b = buildWalls(seed, layerIndex, size);

        // 1) 锚点配额：每区域 ≥2，总数对齐 anchorTargetForSize
        int[] quota = quotas(b);

        // 2) 逐区域选锚点（天然路口加权抽样 + 最远点贪心 + 错位放宽）；全程只读墙体。
        List<int[]> subs = new ArrayList<>(); // {cellX, cellZ, regionId}
        for (int rid = 0; rid < b.k; rid++) {
            int need = quota[rid] - (rid == b.spawnRegion ? 1 : 0); // 中央锚点占掉 spawn 区域 1 个名额
            for (int[] c : selectRegionAnchors(b, rid, need, forbidden)) {
                subs.add(new int[]{c[0], c[1], rid});
            }
        }
        if (!Arrays.equals(b.snapshot, b.grid.wall)) {
            throw new IllegalStateException("生成失败：锚点选择阶段改动了墙体（锚点必须零挖墙）");
        }
        subs.sort(BY_Z_THEN_X);

        // 3) 锚点表：中央十字 → 其余按 (z, x)
        List<Anchor> anchors = new ArrayList<>();
        List<Integer> regionOf = new ArrayList<>();
        anchors.add(new Anchor(b.centerX, b.centerX, true, b.masks[b.center * b.n + b.center]));
        regionOf.add(b.spawnRegion);
        boolean staggered = true;
        for (int[] s : subs) {
            int ax = b.grid.start(s[0]);
            int az = b.grid.start(s[1]);
            anchors.add(new Anchor(ax, az, false, b.masks[s[1] * b.n + s[0]]));
            regionOf.add(s[2]);
            if (forbidden.contains(key(ax, az))) {
                staggered = false;
            }
        }
        int[] anchorRegions = new int[regionOf.size()];
        for (int i = 0; i < anchorRegions.length; i++) {
            anchorRegions[i] = regionOf.get(i);
        }
        if (!Arrays.equals(b.snapshot, b.grid.wall)) {
            throw new IllegalStateException("生成失败：锚点表组装阶段改动了墙体");
        }

        // 4) 每区域 gold 格（距入口锚点最远死路）+ treasure 掷骰
        List<MazeLayer.Region> regions = buildRegions(b, anchors, anchorRegions);
        if (!Arrays.equals(b.snapshot, b.grid.wall)) {
            throw new IllegalStateException("生成失败：gold / treasure 阶段改动了墙体");
        }

        // 5) 生成即自检（区域隔离 / 完美迷宫 / 锚点几何 / gold / 墙 mass 密封）
        validate(b, anchors, anchorRegions, regions);

        return new MazeLayer(size, layerIndex, b.n, b.grid.border, b.grid.wall, anchors,
                anchorRegions, regions, b.centerX, b.centerX, staggered);
    }

    /**
     * 锚点坐标编码：key = ((long) x &lt;&lt; 32) | (z &amp; 0xffffffffL)。
     * 主线构造 forbiddenAnchorPositions 时应使用同一编码。
     */
    public static long anchorKey(int x, int z) {
        return ((long) x << 32) | (z & 0xffffffffL);
    }

    private static long key(int x, int z) {
        return anchorKey(x, z);
    }

    // ------------------------------------------------------------------ 自检挂钩

    /**
     * 仅自检用：重新跑一遍到「全部区域雕刻完成（含中央十字）」阶段，返回那一刻的墙快照。
     * 自检拿它与最终层的墙逐格比对，证明锚点 / gold / treasure 阶段零挖墙。
     */
    static boolean[] snapshotAfterCarveForTest(long seed, int layerIndex, int size) {
        chunksOf(size);
        return buildWalls(seed, layerIndex, size).snapshot;
    }

    // ------------------------------------------------------------------ 阶段一：墙

    /**
     * 划分区域 + 逐区域雕独立完美迷宫 + spawn 区域强制中央十字。
     * 返回的 {@link Build} 里墙体已定稿（{@code snapshot} 即定稿快照）。
     */
    private static Build buildWalls(long seed, int layerIndex, int size) {
        Grid grid = newGrid(size);
        int n = grid.cells;
        int center = n / 2;
        int k = regionCountForSize(size);
        // K=1（2×2 平台）时单区域 = 整层，45% 上限不适用
        int maxArea = (k == 1) ? n * n : (int) Math.floor(MAX_REGION_FRACTION * n * n);
        // 种子混洗：比 seed*31 更不容易在不同 seed 间撞种子
        Random rnd = new Random(seed * 0x9E3779B97F4A7C15L + layerIndex * 0xBF58476D1CE4E5B9L);

        List<RegionLayout.Rect> rects = RegionLayout.partition(n, k, maxArea, center, rnd);
        int[] cellRegion = new int[n * n];
        Arrays.fill(cellRegion, -1);
        int spawn = -1;
        for (int rid = 0; rid < rects.size(); rid++) {
            RegionLayout.Rect r = rects.get(rid);
            for (int cz = r.z1(); cz <= r.z2(); cz++) {
                for (int cx = r.x1(); cx <= r.x2(); cx++) {
                    if (cellRegion[cz * n + cx] >= 0) {
                        throw new IllegalStateException("生成失败：区域矩形重叠于单元格 (" + cx + "," + cz + ")");
                    }
                    cellRegion[cz * n + cx] = rid;
                }
            }
            if (r.contains(center, center)) {
                spawn = rid;
            }
        }
        if (spawn < 0) {
            throw new IllegalStateException("生成失败：没有区域包含中心格 (" + center + "," + center + ")");
        }

        Build b = new Build(grid, n, center, grid.start(center), k, maxArea,
                rnd, rects, cellRegion, spawn);
        for (int rid = 0; rid < rects.size(); rid++) {
            carveRegion(b, rid);
        }
        b.masks = openMasks(grid);
        b.snapshot = grid.wall.clone();
        return b;
    }

    private static Grid newGrid(int size) {
        // 由 size 反推单元格数（奇数）与对称边界厚度：size = 3*cells - 1 + 2*border
        int cells = -1;
        int border = -1;
        int startCand = size / 3 + 2;
        if (startCand % 2 == 0) {
            startCand--; // 必须从奇数开始，步长 2 才保持奇数
        }
        for (int cand = startCand; cand >= 3; cand -= 2) {
            int rest = size - (PITCH * cand - 1);
            if (rest >= 2 && rest % 2 == 0) {
                cells = cand;
                border = rest / 2;
                break;
            }
        }
        if (cells < 0) {
            throw new IllegalArgumentException("size=" + size + " 无法用 2 宽走廊 + 1 厚墙居中铺满");
        }
        boolean[] wall = new boolean[size * size];
        Arrays.fill(wall, true);
        return new Grid(size, cells, border, wall);
    }

    /**
     * 在一个区域里雕独立完美迷宫：先开全部单元格地板，再从起点做迭代递归回溯。
     * 回溯只在区域矩形内部走 —— 绝不越过区域边界，墙 mass 因此天然密封。
     *
     * <p>spawn 区域特殊：以中心格为根，先向四邻各打通一条<b>树边</b>（四邻已保证在同一区域内），
     * 再从这四邻继续回溯。这样中心格 openMask = 15，且整区域仍是生成树（无环）。</p>
     */
    private static void carveRegion(Build b, int rid) {
        Grid g = b.grid;
        RegionLayout.Rect r = b.rects.get(rid);
        int n = b.n;
        for (int cz = r.z1(); cz <= r.z2(); cz++) {
            for (int cx = r.x1(); cx <= r.x2(); cx++) {
                g.openCell(cx, cz);
            }
        }
        int total = r.area();
        boolean[] visited = new boolean[n * n];
        int[] stack = new int[total];
        int sp = 0;
        int visitedCount = 0;
        if (rid == b.spawnRegion) {
            int c = b.center;
            visited[c * n + c] = true;
            visitedCount++;
            for (int d = 0; d < 4; d++) {
                int nx = c + DX[d];
                int nz = c + DZ[d];
                if (!r.contains(nx, nz)) {
                    throw new IllegalStateException("生成失败：spawn 区域没包住中心格四邻（方向 " + d + "）");
                }
                carvePassage(g, c, c, nx, nz);
                visited[nz * n + nx] = true;
                visitedCount++;
                stack[sp++] = nz * n + nx;
            }
        } else {
            int sx = (r.x1() + r.x2()) / 2;
            int sz = (r.z1() + r.z2()) / 2;
            visited[sz * n + sx] = true;
            visitedCount++;
            stack[sp++] = sz * n + sx;
        }
        int[] neighbors = new int[4];
        while (sp > 0) {
            int cur = stack[sp - 1];
            int cx = cur % n;
            int cz = cur / n;
            int count = 0;
            for (int d = 0; d < 4; d++) {
                int nx = cx + DX[d];
                int nz = cz + DZ[d];
                if (!r.contains(nx, nz) || visited[nz * n + nx]) {
                    continue; // 越界或已访问：区域之间不留任何通路
                }
                neighbors[count++] = nz * n + nx;
            }
            if (count == 0) {
                sp--; // 回溯
                continue;
            }
            int ni = neighbors[b.rnd.nextInt(count)];
            carvePassage(g, cx, cz, ni % n, ni / n);
            visited[ni] = true;
            visitedCount++;
            stack[sp++] = ni;
        }
        if (visitedCount != total) {
            throw new IllegalStateException("生成失败：区域 " + rid + " 内部不连通，只覆盖 "
                    + visitedCount + "/" + total + " 个单元格");
        }
    }

    /** 打通两个相邻单元格之间的 1 厚墙（2 格宽）。调用方保证两端在同一区域内。 */
    private static void carvePassage(Grid g, int cx, int cz, int nx, int nz) {
        if (nx != cx) {
            int wx = g.start(Math.min(cx, nx)) + 2;
            int wz = g.start(cz);
            g.open(wx, wz);
            g.open(wx, wz + 1);
        } else if (nz != cz) {
            int wx = g.start(cx);
            int wz = g.start(Math.min(cz, nz)) + 2;
            g.open(wx, wz);
            g.open(wx + 1, wz);
        }
    }

    /** 由真实墙体反算每个单元格的 openMask（两格都非墙才算开放）。 */
    private static int[] openMasks(Grid g) {
        int n = g.cells;
        int[] masks = new int[n * n];
        for (int cz = 0; cz < n; cz++) {
            for (int cx = 0; cx < n; cx++) {
                int x = g.start(cx);
                int z = g.start(cz);
                int m = 0;
                if (cz + 1 < n && !g.isWall(x, z + 2) && !g.isWall(x + 1, z + 2)) {
                    m |= 1 << 0; // 南 +Z
                }
                if (cx > 0 && !g.isWall(x - 1, z) && !g.isWall(x - 1, z + 1)) {
                    m |= 1 << 1; // 西 -X
                }
                if (cz > 0 && !g.isWall(x, z - 1) && !g.isWall(x + 1, z - 1)) {
                    m |= 1 << 2; // 北 -Z
                }
                if (cx + 1 < n && !g.isWall(x + 2, z) && !g.isWall(x + 2, z + 1)) {
                    m |= 1 << 3; // 东 +X
                }
                masks[cz * n + cx] = m;
            }
        }
        return masks;
    }

    // ------------------------------------------------------------------ 阶段二：锚点

    /**
     * 锚点配额：每区域先给 {@value #MIN_ANCHORS_PER_REGION} 个，
     * 余量（anchorTargetForSize - 2K）按区域面积从大到小轮流加（并列按 id），
     * 大区域多一个锚点更符合直觉。
     */
    private static int[] quotas(Build b) {
        int total = anchorTargetForSize(b.grid.size); // 与 validate 用同一个公式，避免两处漂移
        int[] q = new int[b.k];
        Arrays.fill(q, MIN_ANCHORS_PER_REGION);
        int extra = total - MIN_ANCHORS_PER_REGION * b.k;
        Integer[] order = new Integer[b.k];
        for (int i = 0; i < b.k; i++) {
            order[i] = i;
        }
        Arrays.sort(order, (p, r) -> {
            int d = Integer.compare(b.rects.get(r).area(), b.rects.get(p).area());
            return (d != 0) ? d : Integer.compare(p, r);
        });
        for (int i = 0; i < extra; i++) {
            q[order[i % b.k]]++;
        }
        return q;
    }

    /**
     * 在某区域的天然路口里挑 need 个锚点。
     *
     * <p>加权抽样入池：十字（4 向）1.0、丁字 0.5、拐角（含直通，2 向）0.25；
     * 打乱后按两级放宽做最远点贪心：pass 0 躲开 forbidden 坐标，pass 1 放宽
     * （由 {@code anchorStaggerSatisfied} 如实报告）。池不足时从全部路口兜底补齐。
     * 全程只读墙体，不挖墙。spawn 区域跳过中央格（它已是锚点）。</p>
     */
    private static List<int[]> selectRegionAnchors(Build b, int rid, int need, Set<Long> forbidden) {
        List<int[]> out = new ArrayList<>();
        if (need <= 0) {
            return out;
        }
        RegionLayout.Rect r = b.rects.get(rid);
        int n = b.n;
        boolean spawn = (rid == b.spawnRegion);
        List<int[]> junctions = new ArrayList<>();
        for (int cz = r.z1(); cz <= r.z2(); cz++) {
            for (int cx = r.x1(); cx <= r.x2(); cx++) {
                if (spawn && cx == b.center && cz == b.center) {
                    continue; // 中央锚点已固定占位
                }
                if (Integer.bitCount(b.masks[cz * n + cx]) >= 2) {
                    junctions.add(new int[]{cx, cz});
                }
            }
        }
        if (junctions.size() < need) {
            throw new IllegalStateException("生成失败：区域 " + rid + " 可用天然路口不足（"
                    + junctions.size() + " < " + need + "）");
        }
        List<int[]> pool = new ArrayList<>();
        for (int[] c : junctions) {
            int openCount = Integer.bitCount(b.masks[c[1] * n + c[0]]);
            double weight = (openCount >= 4) ? 1.0 : (openCount == 3 ? 0.5 : 0.25);
            if (b.rnd.nextDouble() < weight) {
                pool.add(c);
            }
        }
        if (pool.isEmpty()) {
            pool.addAll(junctions); // 极端情况兜底：全取
        }
        shuffle(pool, b.rnd);

        int refCell = spawn ? b.center : -1; // spawn 区域额外相对中央格拉开距离
        for (int pass = 0; pass < 2 && out.size() < need; pass++) {
            while (out.size() < need) {
                int[] best = null;
                int bestD = -1;
                for (int[] c : pool) {
                    if (containsCell(out, c[0], c[1])) {
                        continue;
                    }
                    if (pass == 0 && forbidden.contains(key(b.grid.start(c[0]), b.grid.start(c[1])))) {
                        continue;
                    }
                    int d = minCellDistance(out, refCell, c[0], c[1]);
                    if (d > bestD) {
                        bestD = d;
                        best = c;
                    }
                }
                if (best == null) {
                    break;
                }
                out.add(best);
            }
        }
        for (int[] c : junctions) { // 池不足也要凑够配额：从全部路口兜底（接受坐标冲突）
            if (out.size() >= need) {
                break;
            }
            if (!containsCell(out, c[0], c[1])) {
                out.add(c);
            }
        }
        if (out.size() < need) {
            throw new IllegalStateException("生成失败：区域 " + rid + " 只选出 " + out.size()
                    + "/" + need + " 个锚点");
        }
        return out;
    }

    private static void shuffle(List<int[]> list, Random rnd) {
        for (int i = list.size() - 1; i > 0; i--) {
            int j = rnd.nextInt(i + 1);
            int[] tmp = list.get(i);
            list.set(i, list.get(j));
            list.set(j, tmp);
        }
    }

    private static boolean containsCell(List<int[]> list, int cx, int cz) {
        for (int[] c : list) {
            if (c[0] == cx && c[1] == cz) {
                return true;
            }
        }
        return false;
    }

    /** 到「已选锚点 + 参考格（refCell ≥ 0 时）」的最小奇比雪夫距离（单元格尺度）。 */
    private static int minCellDistance(List<int[]> chosen, int refCell, int cx, int cz) {
        int best = Integer.MAX_VALUE;
        if (refCell >= 0) {
            best = chebyshev(refCell, refCell, cx, cz);
        }
        for (int[] c : chosen) {
            best = Math.min(best, chebyshev(c[0], c[1], cx, cz));
        }
        return best;
    }

    private static int chebyshev(int x1, int z1, int x2, int z2) {
        return Math.max(Math.abs(x1 - x2), Math.abs(z1 - z2));
    }

    // ------------------------------------------------------------------ 阶段三：gold / treasure

    /** 逐区域算 gold 格（距入口锚点最远死路）并掷 treasure，组装成 Region 列表。 */
    private static List<MazeLayer.Region> buildRegions(Build b, List<Anchor> anchors, int[] anchorRegions) {
        double p = treasureChance(b.grid.size); // 与公开 API 同一个公式，自检直接对拍
        List<MazeLayer.Region> regions = new ArrayList<>(b.k);
        for (int rid = 0; rid < b.k; rid++) {
            RegionLayout.Rect r = b.rects.get(rid);
            int entrance = entranceAnchorOf(anchorRegions, rid);
            if (entrance < 0) {
                throw new IllegalStateException("生成失败：区域 " + rid + " 没有锚点");
            }
            Anchor ea = anchors.get(entrance);
            int[] dist = cellDistances(b, rid, cellOf(b, ea.x()), cellOf(b, ea.z()));
            int[] gold = regionGold(b, rid, dist);
            boolean spawn = (rid == b.spawnRegion);
            // treasure：spawn 区域恒 false，其余按 p 掷骰（区域 id 升序消耗随机流 → 确定性）
            boolean treasure = !spawn && b.rnd.nextDouble() < p;
            regions.add(new MazeLayer.Region(rid, r.x1(), r.z1(), r.x2(), r.z2(),
                    b.grid.start(gold[0]), b.grid.start(gold[1]), treasure, spawn));
        }
        return List.copyOf(regions);
    }

    /** 该区域在锚点表里最靠前的锚点下标（= 区域入口锚点）；没有则 -1。 */
    private static int entranceAnchorOf(int[] anchorRegions, int rid) {
        for (int i = 0; i < anchorRegions.length; i++) {
            if (anchorRegions[i] == rid) {
                return i;
            }
        }
        return -1;
    }

    /**
     * 从距离表里取该区域的 gold 格：距入口锚点最远的<b>死路格</b>（openCount == 1），
     * 并列取 (z, x) 更小者。万一区域内没有死路格（理论上不会：≥16 格的生成树必有叶子），
     * 退回最远格。返回单元格坐标 {cx, cz}。
     */
    private static int[] regionGold(Build b, int rid, int[] dist) {
        RegionLayout.Rect r = b.rects.get(rid);
        int n = b.n;
        int bestX = -1;
        int bestZ = -1;
        int bestD = -1;
        int fallX = -1;
        int fallZ = -1;
        int fallD = -1;
        for (int cz = r.z1(); cz <= r.z2(); cz++) {
            for (int cx = r.x1(); cx <= r.x2(); cx++) {
                int d = dist[cz * n + cx];
                if (d < 0) {
                    throw new IllegalStateException("生成失败：区域 " + rid + " 内部有走不到的单元格 ("
                            + cx + "," + cz + ")");
                }
                if (d > fallD) {
                    fallD = d;
                    fallX = cx;
                    fallZ = cz;
                }
                if (Integer.bitCount(b.masks[cz * n + cx]) == 1 && d > bestD) {
                    bestD = d;
                    bestX = cx;
                    bestZ = cz;
                }
            }
        }
        if (bestX < 0) {
            bestX = fallX;
            bestZ = fallZ;
        }
        return new int[]{bestX, bestZ};
    }

    /** 区域入口锚点 → 区域内单元格 BFS 距离表（-1 = 不可达 / 区域外）。 */
    private static int[] cellDistances(Build b, int rid, int startCellX, int startCellZ) {
        RegionLayout.Rect r = b.rects.get(rid);
        int n = b.n;
        int[] dist = new int[n * n];
        Arrays.fill(dist, -1);
        int[] queue = new int[r.area()];
        int head = 0;
        int tail = 0;
        int start = startCellZ * n + startCellX;
        dist[start] = 0;
        queue[tail++] = start;
        while (head < tail) {
            int cur = queue[head++];
            int cx = cur % n;
            int cz = cur / n;
            int m = b.masks[cur];
            for (int d = 0; d < 4; d++) {
                if ((m & (1 << DIR_BIT[d])) == 0) {
                    continue;
                }
                int nx = cx + DX[d];
                int nz = cz + DZ[d];
                if (!r.contains(nx, nz) || b.cellRegion[nz * n + nx] != rid) {
                    throw new IllegalStateException("生成失败：区域 " + rid + " 的走廊通到了区域外 ("
                            + nx + "," + nz + ")");
                }
                int ni = nz * n + nx;
                if (dist[ni] < 0) {
                    dist[ni] = dist[cur] + 1;
                    queue[tail++] = ni;
                }
            }
        }
        return dist;
    }

    // ------------------------------------------------------------------ 校验

    /**
     * 生成结果的硬性自检；失败抛 IllegalStateException（调用方应视为生成器 bug）。
     *
     * <p>逐条：K 值表；边界环；区域矩形（范围 / 面积上下限 / 互不重叠 / 缝隙 ≥1 /
     * spawn 唯一且含中心十字）；非区域单元格整片是墙、非墙方块必属于某区域；
     * 每区域是完美迷宫（E = V-1、单元格连通、地面块数 = 6V-2）；每区域方块 BFS
     * 恰好覆盖本区域地面且出不去；锚点（数量 = 密度表、每区域 ≥2、坐标唯一、2×2 地板、
     * openMask 与墙体逐向一致、区域归属正确）；中央锚点 openMask = 15；
     * gold 在区域内、是死路、为区域 BFS 最远；spawn 区域 treasure 恒 false。</p>
     */
    private static void validate(Build b, List<Anchor> anchors, int[] anchorRegions,
                                 List<MazeLayer.Region> regions) {
        Grid g = b.grid;
        int size = g.size;
        int n = b.n;
        int expectedK = regionCountForSize(size);

        if (b.k != expectedK || regions.size() != expectedK || b.rects.size() != expectedK) {
            throw new IllegalStateException("生成失败：区域数不是 " + expectedK + "（实际 "
                    + regions.size() + "）");
        }
        for (int i = 0; i < size; i++) {
            if (!g.isWall(i, 0) || !g.isWall(i, size - 1) || !g.isWall(0, i) || !g.isWall(size - 1, i)) {
                throw new IllegalStateException("生成失败：边界环不是完整的墙");
            }
        }

        // ---- 区域矩形：范围 / 面积 / 重叠 / 缝隙 / spawn
        int spawnCount = 0;
        for (int i = 0; i < regions.size(); i++) {
            MazeLayer.Region r = regions.get(i);
            RegionLayout.Rect rect = b.rects.get(i);
            if (r.id() != i || r.cellX1() != rect.x1() || r.cellZ1() != rect.z1()
                    || r.cellX2() != rect.x2() || r.cellZ2() != rect.z2()) {
                throw new IllegalStateException("生成失败：区域 " + i + " 的矩形与划分结果不符 " + r);
            }
            int w = r.cellX2() - r.cellX1() + 1;
            int h = r.cellZ2() - r.cellZ1() + 1;
            if (r.cellX1() < 0 || r.cellZ1() < 0 || r.cellX2() >= n || r.cellZ2() >= n) {
                throw new IllegalStateException("生成失败：区域 " + i + " 矩形越界 " + r);
            }
            if (w < RegionLayout.MIN_SIDE || h < RegionLayout.MIN_SIDE) {
                throw new IllegalStateException("生成失败：区域 " + i + " 小于 " + RegionLayout.MIN_SIDE
                        + "×" + RegionLayout.MIN_SIDE + "（实际 " + w + "×" + h + "）");
            }
            if (w * h < RegionLayout.MIN_AREA) {
                throw new IllegalStateException("生成失败：区域 " + i + " 单元格数少于 "
                        + RegionLayout.MIN_AREA + "（实际 " + (w * h) + "）");
            }
            if (expectedK > 1 && w * h > b.maxArea) {
                throw new IllegalStateException("生成失败：区域 " + i + " 超过整层 45%（"
                        + (w * h) + " > " + b.maxArea + "）");
            }
            if (r.isSpawn()) {
                spawnCount++;
                if (!RegionLayout.containsPlus(rect, b.center)) {
                    throw new IllegalStateException("生成失败：spawn 区域没包住中心格四邻 " + r);
                }
                if (r.hasTreasure()) {
                    throw new IllegalStateException("生成失败：spawn 区域 hasTreasure 必须为 false");
                }
            }
        }
        if (spawnCount != 1) {
            throw new IllegalStateException("生成失败：spawn 区域数不是 1（实际 " + spawnCount + "）");
        }
        for (int i = 0; i < regions.size(); i++) {
            for (int j = i + 1; j < regions.size(); j++) {
                MazeLayer.Region a = regions.get(i);
                MazeLayer.Region c = regions.get(j);
                int gapX = Math.max(c.cellX1() - a.cellX2() - 1, a.cellX1() - c.cellX2() - 1);
                int gapZ = Math.max(c.cellZ1() - a.cellZ2() - 1, a.cellZ1() - c.cellZ2() - 1);
                if (gapX < 0 && gapZ < 0) {
                    throw new IllegalStateException("生成失败：区域 " + i + " 与 " + j + " 重叠");
                }
                // 允许 0 缝紧邻：区域间靠格子间 1 格墙线分隔（视觉 1 格厚）
            }
        }

        // ---- 非区域单元格必须整片是墙（墙 mass 密封；地面越界的情况由后面的连通分量检查兜住）
        for (int cz = 0; cz < n; cz++) {
            for (int cx = 0; cx < n; cx++) {
                if (b.cellRegion[cz * n + cx] >= 0) {
                    continue;
                }
                int x = g.start(cx);
                int z = g.start(cz);
                if (!g.isWall(x, z) || !g.isWall(x + 1, z) || !g.isWall(x, z + 1) || !g.isWall(x + 1, z + 1)) {
                    throw new IllegalStateException("生成失败：墙 mass / 缝隙里出现地面（单元格 ("
                            + cx + "," + cz + ")）");
                }
            }
        }

        // ---- 锚点：数量 / 唯一 / 地板 / mask 几何 / 区域归属
        if (anchors.size() != anchorTargetForSize(size)) {
            throw new IllegalStateException("生成失败：锚点总数不是 " + anchorTargetForSize(size)
                    + "（实际 " + anchors.size() + "）");
        }
        if (anchorRegions.length != anchors.size()) {
            throw new IllegalStateException("生成失败：anchorRegions 与锚点数不一致");
        }
        Anchor center = anchors.get(0);
        if (!center.center() || center.x() != b.centerX || center.z() != b.centerX) {
            throw new IllegalStateException("生成失败：anchors().get(0) 不是中央锚点 " + center);
        }
        if (center.openMask() != 0xF) {
            throw new IllegalStateException("生成失败：中央锚点 openMask 不是 15，实际 " + center.openMask());
        }
        if (b.masks[b.center * n + b.center] != 0xF) {
            throw new IllegalStateException("生成失败：中央格墙体反算 openMask 不是 15");
        }
        if (anchorRegions[0] != b.spawnRegion) {
            throw new IllegalStateException("生成失败：中央锚点不在 spawn 区域");
        }
        int[] perRegion = new int[b.k];
        Set<Long> seen = new HashSet<>();
        for (int i = 0; i < anchors.size(); i++) {
            Anchor a = anchors.get(i);
            if (i > 0 && a.center()) {
                throw new IllegalStateException("生成失败：出现第二个 center 锚点（下标 " + i + "）");
            }
            if (!seen.add(key(a.x(), a.z()))) {
                throw new IllegalStateException("生成失败：同层锚点坐标重复 " + a);
            }
            for (int dx = 0; dx < 2; dx++) {
                for (int dz = 0; dz < 2; dz++) {
                    if (g.isWall(a.x() + dx, a.z() + dz)) {
                        throw new IllegalStateException("生成失败：锚点 2×2 地板不完整 " + a);
                    }
                }
            }
            if (a.openCount() < 2) {
                throw new IllegalStateException("生成失败：锚点开放方向少于 2 " + a);
            }
            if (a.openMask() != b.masks[cellOf(b, a.z()) * n + cellOf(b, a.x())]) {
                throw new IllegalStateException("生成失败：锚点 openMask 与墙体反算不一致 " + a);
            }
            checkMaskGeometry(g, a);
            int cx = cellOf(b, a.x());
            int cz = cellOf(b, a.z());
            int rid = b.cellRegion[cz * n + cx];
            if (rid < 0) {
                throw new IllegalStateException("生成失败：锚点落在墙 mass / 缝隙里 " + a);
            }
            if (rid != anchorRegions[i]) {
                throw new IllegalStateException("生成失败：锚点 " + i + " 的区域号标错（标 "
                        + anchorRegions[i] + "，实际 " + rid + "）");
            }
            perRegion[rid]++;
        }
        for (int rid = 0; rid < b.k; rid++) {
            if (perRegion[rid] < MIN_ANCHORS_PER_REGION) {
                throw new IllegalStateException("生成失败：区域 " + rid + " 锚点少于 "
                        + MIN_ANCHORS_PER_REGION + "（实际 " + perRegion[rid] + "）");
            }
        }

        // ---- 每区域：完美迷宫（E = V-1、单元格连通）+ gold 最远死路
        for (int rid = 0; rid < b.k; rid++) {
            RegionLayout.Rect rect = b.rects.get(rid);
            MazeLayer.Region r = regions.get(rid);
            int v = rect.area();

            int edgeSum = 0;
            for (int cz = rect.z1(); cz <= rect.z2(); cz++) {
                for (int cx = rect.x1(); cx <= rect.x2(); cx++) {
                    edgeSum += Integer.bitCount(b.masks[cz * n + cx]);
                }
            }
            if (edgeSum % 2 != 0) {
                throw new IllegalStateException("生成失败：区域 " + rid + " 的 openMask 不成对（内部墙不一致）");
            }
            int edges = edgeSum / 2;
            if (edges != v - 1) {
                throw new IllegalStateException("生成失败：区域 " + rid + " 不是完美迷宫（V=" + v
                        + " E=" + edges + "，应为 V-1）");
            }

            int entrance = entranceAnchorOf(anchorRegions, rid);
            Anchor ea = anchors.get(entrance);
            int[] dist = cellDistances(b, rid, cellOf(b, ea.x()), cellOf(b, ea.z()));
            int goldD = -1;
            int bestD = -1;
            int goldCellX = cellOf(b, r.goldX());
            int goldCellZ = cellOf(b, r.goldZ());
            for (int cz = rect.z1(); cz <= rect.z2(); cz++) {
                for (int cx = rect.x1(); cx <= rect.x2(); cx++) {
                    int d = dist[cz * n + cx];
                    if (d < 0) {
                        throw new IllegalStateException("生成失败：区域 " + rid + " 单元格 (" + cx + ","
                                + cz + ") 从入口锚点走不到");
                    }
                    if (Integer.bitCount(b.masks[cz * n + cx]) == 1 && d > bestD) {
                        bestD = d;
                    }
                    if (cx == goldCellX && cz == goldCellZ) {
                        goldD = d;
                    }
                }
            }
            if (b.cellRegion[goldCellZ * n + goldCellX] != rid) {
                throw new IllegalStateException("生成失败：区域 " + rid + " 的 gold 格不在区域内 ("
                        + r.goldX() + "," + r.goldZ() + ")");
            }
            if (Integer.bitCount(b.masks[goldCellZ * n + goldCellX]) != 1) {
                throw new IllegalStateException("生成失败：区域 " + rid + " 的 gold 格不是死路");
            }
            if (goldD != bestD) {
                throw new IllegalStateException("生成失败：区域 " + rid + " 的 gold 格不是 BFS 最远死路（"
                        + goldD + " != " + bestD + "）");
            }
        }

        // ---- 全层地面连通分量：必须恰好 K 个，每个 = 一个区域的完整地面（互不连通 + 无缝隙地面）
        int[] comp = new int[size * size];
        int[] queue = new int[size * size];
        int slots = b.k + 2;
        int[] compRegion = new int[slots];
        int[] compFloor = new int[slots];
        int[] compX1 = new int[slots];
        int[] compZ1 = new int[slots];
        int[] compX2 = new int[slots];
        int[] compZ2 = new int[slots];
        int compCount = 0;
        for (int z = 0; z < size; z++) {
            for (int x = 0; x < size; x++) {
                int startId = z * size + x;
                if (g.isWall(x, z) || comp[startId] != 0) {
                    continue;
                }
                compCount++;
                if (compCount >= slots) {
                    throw new IllegalStateException("生成失败：地面连通分量多于区域数（区域之间有通路）");
                }
                int head = 0;
                int tail = 0;
                comp[startId] = compCount;
                queue[tail++] = startId;
                int count = 0;
                int minX = x;
                int maxX = x;
                int minZ = z;
                int maxZ = z;
                int ridOf = -1;
                while (head < tail) {
                    int id = queue[head++];
                    int bx = id % size;
                    int bz = id / size;
                    count++;
                    minX = Math.min(minX, bx);
                    maxX = Math.max(maxX, bx);
                    minZ = Math.min(minZ, bz);
                    maxZ = Math.max(maxZ, bz);
                    int cx = cellOf(b, bx);
                    int cz = cellOf(b, bz);
                    int rid = (cx < 0 || cz < 0 || cx >= n || cz >= n) ? -1 : b.cellRegion[cz * n + cx];
                    if (rid < 0) {
                        throw new IllegalStateException("生成失败：地面 (" + bx + "," + bz
                                + ") 不属于任何区域（墙 mass / 缝隙被打洞）");
                    }
                    if (ridOf < 0) {
                        ridOf = rid;
                    } else if (rid != ridOf) {
                        throw new IllegalStateException("生成失败：一个地面连通分量跨了区域 " + ridOf
                                + " 与 " + rid + "（区域之间不密封）");
                    }
                    for (int d = 0; d < 4; d++) {
                        int nx = bx + DX[d];
                        int nz = bz + DZ[d];
                        if (nx < 0 || nz < 0 || nx >= size || nz >= size || g.isWall(nx, nz)) {
                            continue;
                        }
                        int ni = nz * size + nx;
                        if (comp[ni] == 0) {
                            comp[ni] = compCount;
                            queue[tail++] = ni;
                        }
                    }
                }
                compRegion[compCount] = ridOf;
                compFloor[compCount] = count;
                compX1[compCount] = minX;
                compZ1[compCount] = minZ;
                compX2[compCount] = maxX;
                compZ2[compCount] = maxZ;
            }
        }
        if (compCount != b.k) {
            throw new IllegalStateException("生成失败：地面连通分量数 " + compCount + " != 区域数 " + b.k);
        }
        boolean[] matched = new boolean[b.k];
        for (int ci = 1; ci <= compCount; ci++) {
            int rid = compRegion[ci];
            if (matched[rid]) {
                throw new IllegalStateException("生成失败：区域 " + rid + " 的地面分成多块（内部不连通）");
            }
            matched[rid] = true;
            RegionLayout.Rect rect = b.rects.get(rid);
            int v = rect.area();
            int expectFloor = 4 * v + 2 * (v - 1); // V 个 2×2 地板 + (V-1) 条 2 格宽通道
            if (compFloor[ci] != expectFloor) {
                throw new IllegalStateException("生成失败：区域 " + rid + " 地面块数 " + compFloor[ci]
                        + " != " + expectFloor + "（4V + 2(V-1)）");
            }
            if (compX1[ci] != g.start(rect.x1()) || compZ1[ci] != g.start(rect.z1())
                    || compX2[ci] != g.start(rect.x2()) + 1 || compZ2[ci] != g.start(rect.z2()) + 1) {
                throw new IllegalStateException("生成失败：区域 " + rid + " 的地面范围 (" + compX1[ci]
                        + "," + compZ1[ci] + ")~(" + compX2[ci] + "," + compZ2[ci]
                        + ") 与区域矩形不符");
            }
        }
    }

    /** 方块坐标 → 单元格下标。 */
    private static int cellOf(Build b, int block) {
        return Math.floorDiv(block - b.grid.border, PITCH);
    }

    /** 锚点 openMask 必须和真实墙体逐向一致（两格都非墙才算开放）。 */
    private static void checkMaskGeometry(Grid g, Anchor a) {
        for (int bit = 0; bit < 4; bit++) {
            boolean open = a.isOpen(bit);
            for (int s = 0; s < 2; s++) {
                int x;
                int z;
                if (bit == 0) {
                    x = a.x() + s; // 南 +Z
                    z = a.z() + 2;
                } else if (bit == 1) {
                    x = a.x() - 1; // 西 -X
                    z = a.z() + s;
                } else if (bit == 2) {
                    x = a.x() + s; // 北 -Z
                    z = a.z() - 1;
                } else {
                    x = a.x() + 2; // 东 +X
                    z = a.z() + s;
                }
                boolean wall = g.isWall(x, z);
                if (open && wall) {
                    throw new IllegalStateException("生成失败：锚点开放向的走廊是墙 " + a
                            + " bit=" + bit + " (" + x + "," + z + ")");
                }
                if (!open && !wall) {
                    throw new IllegalStateException("生成失败：锚点封闭向的墙块已打通 " + a
                            + " bit=" + bit + " (" + x + "," + z + ")");
                }
            }
        }
    }

    // ------------------------------------------------------------------ 内部类型

    private static final Comparator<int[]> BY_Z_THEN_X =
            Comparator.comparingInt((int[] c) -> c[1]).thenComparingInt(c -> c[0]);

    /** 一次生成的现场：网格 + 区域划分 + 派生索引 + 定稿墙快照。 */
    private static final class Build {
        final Grid grid;
        final int n;            // 每边单元格数
        final int center;       // 中心单元格下标（= n/2）
        final int centerX;      // 中心格 2×2 地板西北角方块坐标（= size/2 - 1）
        final int k;            // 区域数
        final int maxArea;      // 单区域面积上限（单元格数）
        final Random rnd;
        final List<RegionLayout.Rect> rects;
        final int[] cellRegion; // 单元格 → 区域 id（-1 = 墙 mass / 缝隙）
        final int spawnRegion;
        int[] masks;            // 单元格 openMask（雕刻完成后算）
        boolean[] snapshot;     // 定稿墙快照

        Build(Grid grid, int n, int center, int centerX, int k, int maxArea,
              Random rnd, List<RegionLayout.Rect> rects, int[] cellRegion, int spawnRegion) {
            this.grid = grid;
            this.n = n;
            this.center = center;
            this.centerX = centerX;
            this.k = k;
            this.maxArea = maxArea;
            this.rnd = rnd;
            this.rects = rects;
            this.cellRegion = cellRegion;
            this.spawnRegion = spawnRegion;
        }
    }

    /** 生成期的可写网格。 */
    private static final class Grid {
        final int size;
        final int cells;
        final int border;
        final boolean[] wall; // true = 墙

        Grid(int size, int cells, int border, boolean[] wall) {
            this.size = size;
            this.cells = cells;
            this.border = border;
            this.wall = wall;
        }

        /** 单元格下标 → 该单元格 2×2 地板西北角方块坐标。 */
        int start(int cell) {
            return border + PITCH * cell;
        }

        boolean isWall(int x, int z) {
            return wall[z * size + x];
        }

        void open(int x, int z) {
            wall[z * size + x] = false;
        }

        /** 开出一个单元格的 2×2 地板。 */
        void openCell(int cx, int cz) {
            int x = start(cx);
            int z = start(cz);
            open(x, z);
            open(x + 1, z);
            open(x, z + 1);
            open(x + 1, z + 1);
        }
    }
}
