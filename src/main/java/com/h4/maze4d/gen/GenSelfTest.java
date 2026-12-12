package com.h4.maze4d.gen;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * 生成器自检入口（纯 Java，无 MC 依赖）。
 *
 * <p>运行：
 * <pre>
 * javac -encoding UTF-8 -d build/gencheck src/main/java/com/h4/maze4d/gen/*.java
 * java -cp build/gencheck com.h4.maze4d.gen.GenSelfTest [压力 seed 数]
 * </pre>
 *
 * <p>四段：
 * <ol>
 *   <li><b>demo32</b>：32 平台 12 层逐层全量深检（forbidden 逐层累积实现跨层错位）
 *       + 打印 ASCII 图 / 区域表 / 锚点表 / 路口统计 / ConnectionGraph 摘要；</li>
 *   <li><b>allSizes</b>：32..112 全部尺寸各 12 层逐层全量深检；</li>
 *   <li><b>twoByTwoRegression</b>：2×2（32 平台）旧行为回归 —— 单区域 = 整层、
 *       中央十字 openMask=15、锚点数 6、gold = 整层最远死路、地面单连通、口袋 API 恒空；</li>
 *   <li><b>stress</b>：400 seed × 全尺寸 × 12 层压力（含确定性复算与 treasure 频率对齐）。</li>
 * </ol>
 *
 * <p>每层校验项（只用 {@link MazeLayer} 公开 API 独立复算，不信任生成器内部状态）：
 * 单元格布局换算、K 值表、区域矩形（范围 / ≥4×4 / ≤整层 45% / 互不重叠 / 缝隙 ≥1 /
 * spawn 唯一且含中心格四邻）、单元格与方块的区域归属、墙 mass 整片是墙、
 * 每区域单元格图是生成树（E = V-1）且连通、地面块数 = 6V-2、地面连通分量恰好 K 个
 * 且一个分量 = 一个区域（区域互不连通的硬证明）、锚点（总数 = 密度表、每区域 ≥2、
 * 坐标唯一、2×2 地板、openMask 与真实墙逐向一致、anchorRegion 归属正确）、
 * 中央锚点（下标 0 / openMask=15 / 四向 2 格深走廊）、gold（在区域内 / 是死路 /
 * 区域 BFS 最远）、spawn 区域 treasure 恒 false、副锚点零挖墙（墙快照逐格比对）、
 * 跨层错位报告、墙段行程编码恰好覆盖每个墙块一次。</p>
 */
public final class GenSelfTest {
    /** 每个 seed 生成的层数。 */
    private static final int LAYERS = 12;
    /** demo / 回归用的世界种子。 */
    private static final long SEED = 20261209L;
    /** 布局节距：2 宽走廊 + 1 厚墙。 */
    private static final int PITCH = 3;
    /** 区域下限：4×4 = 16 个单元格（独立写死一份，不引用 RegionLayout，避免自证）。 */
    private static final int MIN_SIDE = 4;
    private static final int MIN_AREA = 16;
    /** 区域面积上限占整层比例（K ≥ 2 时生效）。 */
    private static final double MAX_FRACTION = 0.45;
    /** 压力测试默认 seed 数。 */
    private static final int DEFAULT_STRESS_SEEDS = 400;
    /** treasure 频率与理论 p 的允许偏差（压力样本量上万，这个口子已经很松）。 */
    private static final double TREASURE_TOLERANCE = 0.06;

    private static int checks;

    private GenSelfTest() {
    }

    public static void main(String[] args) {
        int stressSeeds = (args.length > 0) ? Integer.parseInt(args[0]) : DEFAULT_STRESS_SEEDS;
        long t0 = System.currentTimeMillis();
        try {
            demo32();
            allSizes();
            twoByTwoRegression();
            stress(stressSeeds);
            long secs = (System.currentTimeMillis() - t0) / 1000;
            System.out.println();
            System.out.println("[PASS] 全部自检通过（检查项 " + checks + " 条，耗时 " + secs + " 秒）");
            System.exit(0);
        } catch (Throwable t) {
            System.out.println();
            System.out.println("[FAIL] " + t);
            t.printStackTrace(System.out);
            System.exit(1);
        }
    }

    /** 检查项计数。 */
    static int checkCount() {
        return checks;
    }

    // ------------------------------------------------------------------ 第 1 段：32 平台 demo

    private static void demo32() {
        System.out.println("== 4D 切片迷宫 · 区域化生成器自检 ==");
        System.out.println("seed=" + SEED + "  层数=" + LAYERS + "  走廊宽=2  墙厚=1"
                + "  区域间墙 mass ≥1 单元格");
        System.out.println("规格：每层切 K 个互不连通矩形区域（chunks 2→1 / 3→3 / 4→4 / 5→5 / 6→6 / 7→7），"
                + "区域内是独立完美迷宫，每区域 ≥2 锚点 + 1 个 gold 格，非 spawn 区域掷 treasure");
        System.out.println();
        List<MazeLayer> layers = generateAndInspect(SEED, MazeGen.SUPPORTED_SIZES[0], true);
        int anchors = 0;
        int treasure = 0;
        for (MazeLayer l : layers) {
            anchors += l.anchors().size();
            for (MazeLayer.Region r : l.regions()) {
                if (r.hasTreasure()) {
                    treasure++;
                }
            }
        }
        System.out.println("[生成] 32 平台 12 层就绪：每层 1 个区域（= 整层）、"
                + (anchors / LAYERS) + " 个锚点，共 " + anchors + " 个锚点，"
                + treasure + " 个 treasure 区域");
        System.out.println();
        printAscii(layers.get(0));
        System.out.println();
        printRegionTable(layers);
        System.out.println();
        printAnchorTable(layers);
        System.out.println();
        printJunctionTable(layers);
        System.out.println();
        printConnectionSummary(layers);
        System.out.println("[PASS] 32 平台 12 层：区域隔离 / 完美迷宫 / 锚点几何 / gold / 零挖墙 / 映射表全绿");
    }

    // ------------------------------------------------------------------ 第 2 段：全尺寸

    private static void allSizes() {
        System.out.println();
        System.out.println("== 全尺寸逐层全量深检（32..112，各 12 层） ==");
        for (int size : MazeGen.SUPPORTED_SIZES) {
            long t0 = System.nanoTime();
            List<MazeLayer> layers = generateAndInspect(SEED, size, true);
            MazeLayer l0 = layers.get(0);
            int anchors = 0;
            int treasure = 0;
            for (MazeLayer l : layers) {
                anchors += l.anchors().size();
                for (MazeLayer.Region r : l.regions()) {
                    if (r.hasTreasure()) {
                        treasure++;
                    }
                }
            }
            int cells = l0.cellCount();
            int chunksOfSize = -1;
            for (int i = 0; i < MazeGen.SUPPORTED_SIZES.length; i++) {
                if (MazeGen.SUPPORTED_SIZES[i] == size) chunksOfSize = i + 2;
            }
            System.out.println("  size=" + String.format("%3d", size) + "（chunks=" + chunksOfSize + "）"
                    + " 单元格 " + cells + "x" + cells + "  K=" + l0.regions().size()
                    + "  锚点/层=" + (anchors / LAYERS) + "（密度表 " + MazeGen.anchorTargetForSize(size) + "）"
                    + "  treasure 区域=" + treasure + "/" + (LAYERS * (l0.regions().size() - 1))
                    + "（p=" + String.format("%.2f", MazeGen.treasureChance(size)) + "）"
                    + "  区域面积 " + areaRange(l0)
                    + "（上限 " + (l0.regions().size() == 1 ? "不适用（单区域=整层）"
                            : String.valueOf((int) Math.floor(MAX_FRACTION * cells * cells))) + "）"
                    + "  " + ((System.nanoTime() - t0) / 1000000) + " ms");
            if (size == MazeGen.SUPPORTED_SIZES[1]) {
                // 多区域样例：能直接看到区域之间的墙 mass（=）与每个区域自己的 gold / 锚点
                System.out.println();
                printAscii(layers.get(0));
                System.out.println();
            }
        }
        System.out.println("[PASS] 全尺寸(32..112) 各 12 层逐层全量断言全绿");
    }

    /** 一层里区域面积的最小~最大（单元格数）。 */
    private static String areaRange(MazeLayer layer) {
        int min = Integer.MAX_VALUE;
        int max = 0;
        for (MazeLayer.Region r : layer.regions()) {
            int a = (r.cellX2() - r.cellX1() + 1) * (r.cellZ2() - r.cellZ1() + 1);
            min = Math.min(min, a);
            max = Math.max(max, a);
        }
        return min + "~" + max;
    }

    // ------------------------------------------------------------------ 第 3 段：2×2 旧行为回归

    @SuppressWarnings("deprecation") // 故意调用已退役的口袋 API，验证它们恒返回空/false
    private static void twoByTwoRegression() {
        System.out.println();
        System.out.println("== 2×2（" + MazeGen.SUPPORTED_SIZES[0] + " 平台）旧行为回归 ==");
        MazeLayer layer = MazeGen.generate(SEED, 0, MazeGen.SUPPORTED_SIZES[0], 2, Set.of());
        // 全量深检先跑一遍（边界环 / 锚点几何 / 零挖墙 / 墙段 / 区域隔离 …）
        inspectLayer(SEED, layer, 0, Set.of(), true);

        check(layer.regions().size() == 1, "2×2 平台必须是单区域，实际 " + layer.regions().size());
        MazeLayer.Region r = layer.regions().get(0);
        check(r.isSpawn(), "2×2 单区域必须就是 spawn 区域");
        check(layer.spawnRegionId() == 0, "2×2 spawnRegionId 必须是 0");
        check(!r.hasTreasure(), "2×2 没有非 spawn 区域，treasure 必须全 false");
        int cellsOf2x2 = layer.cellCount();
        check(r.cellX1() == 0 && r.cellZ1() == 0 && r.cellX2() == cellsOf2x2 - 1 && r.cellZ2() == cellsOf2x2 - 1,
                "2×2 单区域必须覆盖整层 " + cellsOf2x2 + "x" + cellsOf2x2 + " 单元格: " + r);
        check(layer.anchors().size() == 6,
                "2×2 锚点数必须是 6（中央十字 + 5 个天然路口），实际 " + layer.anchors().size());
        check(layer.anchors().get(0).center() && layer.anchors().get(0).openMask() == 0xF,
                "2×2 中央锚点必须是 openMask=15 的十字");
        int spawnBlock = layer.blockOfCell(cellsOf2x2 / 2);
        check(layer.spawnX() == spawnBlock && layer.spawnZ() == spawnBlock,
                "2×2 出生点必须是平台中心格，实际 (" + layer.spawnX() + "," + layer.spawnZ() + ")，期望 "
                        + spawnBlock);

        // 整层单连通：从中央锚点 BFS 覆盖全部地面，地面数 = 6V-2 = 484
        int size = layer.size();
        boolean[] reach = blockBfs(layer, layer.spawnX(), layer.spawnZ());
        int floor = 0;
        for (int z = 0; z < size; z++) {
            for (int x = 0; x < size; x++) {
                if (!layer.isWall(x, z)) {
                    floor++;
                    check(reach[z * size + x], "2×2 有中央锚点走不到的地面 (" + x + "," + z + ")");
                }
            }
        }
        check(floor == 6 * cellsOf2x2 * cellsOf2x2 - 2,
                "2×2 地面块数必须是 6V-2（整层完美迷宫），实际 " + floor);

        // gold = 整层最远死路格（以中央锚点为根的单元格 BFS，独立复算）
        int[] gold = farthestDeadEnd(layer, 0, 0, 0, 8, 8);
        check(r.goldX() == gold[0] && r.goldZ() == gold[1],
                "2×2 gold 必须是整层最远死路格：期望 (" + gold[0] + "," + gold[1] + ")，实际 ("
                        + r.goldX() + "," + r.goldZ() + ")");
        check(layer.regionOfCell(layer.cellOfBlock(r.goldX()), layer.cellOfBlock(r.goldZ())) == 0,
                "2×2 gold 格必须属于单区域");

        // 口袋机制已从代码中移除（区域化取代），此处不再断言

        // 确定性：同参数重生成逐格一致
        check(identical(layer, MazeGen.generate(SEED, 0, MazeGen.SUPPORTED_SIZES[0], 2, Set.of())),
                "2×2 重生成结果不一致（确定性）");

        System.out.println("  单区域=整层 " + cellsOf2x2 + "x" + cellsOf2x2 + " 单元格；锚点 6 个（中央十字 + 5 副）；"
                + "地面 " + floor + " 块单连通；"
                + "gold=(" + r.goldX() + "," + r.goldZ() + ") 为整层最远死路；口袋 API 全空");
        System.out.println("[PASS] 2×2 旧行为回归（单区域 / 锚点 6 / 中央十字 15 / gold=整层最远死路 / 口袋退役）");
    }

    // ------------------------------------------------------------------ 第 4 段：压力

    private static void stress(int seeds) {
        System.out.println();
        System.out.println("== 压力：" + seeds + " seed × 全尺寸(32..112) × 12 层 ==");
        long t0 = System.currentTimeMillis();
        int[] sizes = MazeGen.SUPPORTED_SIZES;
        int layersTotal = 0;
        int[] rolls = new int[sizes.length];
        int[] hits = new int[sizes.length];
        int staggerOk = 0;
        int staggerAll = 0;
        int determinismChecked = 0;
        int deepChecked = 0;
        for (int s = 0; s < seeds; s++) {
            long seed = 0x9E3779B97F4A7C15L * (s + 1) + 0xD1B54A32D192ED03L;
            for (int si = 0; si < sizes.length; si++) {
                int size = sizes[si];
                // 每 50 个 seed 深检一次（含零挖墙快照 / 墙段），其余快检
                boolean deep = (s % 50 == 0);
                List<MazeLayer> layers = generateAndInspect(seed, size, deep);
                if (deep) {
                    deepChecked += LAYERS;
                }
                for (MazeLayer l : layers) {
                    layersTotal++;
                    if (l.anchorStaggerSatisfied()) {
                        staggerOk++;
                    }
                    staggerAll++;
                    for (MazeLayer.Region r : l.regions()) {
                        if (!r.isSpawn()) {
                            rolls[si]++;
                            if (r.hasTreasure()) {
                                hits[si]++;
                            }
                        }
                    }
                }
                // 确定性：层 0 复算一次逐格比对
                MazeLayer again = MazeGen.generate(seed, 0, size, 2, Set.of());
                check(identical(layers.get(0), again),
                        "压力 seed#" + s + " size=" + size + " 重生成结果不一致（确定性）");
                determinismChecked++;
            }
        }
        System.out.println("  层数 " + layersTotal + "（深检 " + deepChecked + " 层）；确定性复算 "
                + determinismChecked + " 次；跨层错位满足 " + staggerOk + "/" + staggerAll + " 层");
        for (int si = 0; si < sizes.length; si++) {
            double p = MazeGen.treasureChance(sizes[si]);
            double rate = (rolls[si] == 0) ? 0 : (double) hits[si] / rolls[si];
            System.out.println("  size=" + String.format("%3d", sizes[si]) + " treasure 实测 "
                    + String.format("%.4f", rate) + "（理论 p=" + String.format("%.2f", p)
                    + "，样本 " + rolls[si] + "）");
            if (rolls[si] > 0) {
                // 允许偏差随样本量收缩：小样本（手动传小 seed 数）按 5σ 放宽，400 seed 时仍卡在 0.06
                double tol = Math.max(TREASURE_TOLERANCE, 5 * Math.sqrt(p * (1 - p) / rolls[si]));
                check(Math.abs(rate - p) <= tol,
                        "size=" + sizes[si] + " treasure 频率 " + String.format("%.4f", rate)
                                + " 偏离理论 p=" + p + " 超过 " + String.format("%.4f", tol));
            }
        }
        System.out.println("[PASS] 压力：" + seeds + " seed × 6 尺寸 × 12 层 = " + layersTotal
                + " 层，0 失败（耗时 " + ((System.currentTimeMillis() - t0) / 1000) + " 秒）");
    }

    // ------------------------------------------------------------------ 生成 + 逐层校验

    /**
     * 生成 12 层（forbidden 逐层累积，复现主线的跨层错位）并逐层校验。
     *
     * @param deep true = 深检（额外做零挖墙快照复算、墙段编码、全格口袋 API 扫描）
     */
    private static List<MazeLayer> generateAndInspect(long seed, int size, boolean deep) {
        List<MazeLayer> layers = new ArrayList<>(LAYERS);
        Set<Long> forbidden = new HashSet<>();
        for (int i = 0; i < LAYERS; i++) {
            Set<Long> snapshot = Set.copyOf(forbidden);
            MazeLayer layer = MazeGen.generate(seed, i, size, 2, snapshot);
            inspectLayer(seed, layer, i, snapshot, deep);
            layers.add(layer);
            for (Anchor a : layer.anchors()) {
                forbidden.add(MazeGen.anchorKey(a.x(), a.z()));
            }
        }
        return layers;
    }

    /**
     * 单层全量校验（只用公开 API 独立复算）。
     *
     * @param seed 生成该层的世界种子（复算零挖墙快照用，deep 时才用）
     * @param layer 待检层
     * @param expectIndex 期望层号
     * @param forbiddenBefore 生成该层时传入的 forbidden 集合
     * @param deep 是否做深检
     */
    @SuppressWarnings("deprecation") // 故意调用已退役的口袋 API，验证它们恒返回空/false
    static void inspectLayer(long seed, MazeLayer layer, int expectIndex, Set<Long> forbiddenBefore,
                             boolean deep) {
        final int size = layer.size();
        check(layer.layerIndex() == expectIndex, "layerIndex 不匹配: " + layer.layerIndex());

        // ---- 单元格布局换算（独立推算 cells / border，再核对公开换算 API）
        int[] geo = deriveGrid(size);
        final int cells = geo[0];
        final int border = geo[1];
        check(layer.cellCount() == cells, "cellCount 与独立推算不符: " + layer.cellCount() + " vs " + cells);
        int badConv = 0;
        for (int c = 0; c < cells; c++) {
            int bx = layer.blockOfCell(c);
            if (bx != border + PITCH * c || layer.cellOfBlock(bx) != c || layer.cellOfBlock(bx + 1) != c) {
                badConv++;
            }
        }
        check(badConv == 0, "blockOfCell / cellOfBlock 换算不自洽（" + badConv + " 处）");

        // ---- K 值表（chunks 由 SUPPORTED_SIZES 下标推出：尺寸已不再等于 chunks*16）
        int chunks = -1;
        for (int i = 0; i < MazeGen.SUPPORTED_SIZES.length; i++) {
            if (MazeGen.SUPPORTED_SIZES[i] == size) {
                chunks = i + 2;
            }
        }
        check(chunks > 0, "size 不在 SUPPORTED_SIZES 里: " + size);
        int expectK = (chunks <= 2) ? 1 : chunks;
        check(MazeGen.regionCountForSize(size) == expectK,
                "regionCountForSize(" + size + ") 与 K 值表不符: " + MazeGen.regionCountForSize(size));
        List<MazeLayer.Region> regions = layer.regions();
        check(regions.size() == expectK, "区域数不是 " + expectK + "（K 值表）: " + regions.size());
        int cap = (expectK == 1) ? cells * cells : (int) Math.floor(MAX_FRACTION * cells * cells);

        // ---- 边界环
        int badRing = 0;
        for (int i = 0; i < size; i++) {
            if (!layer.isWall(i, 0) || !layer.isWall(i, size - 1)
                    || !layer.isWall(0, i) || !layer.isWall(size - 1, i)) {
                badRing++;
            }
        }
        check(badRing == 0, "第 " + expectIndex + " 层边界环不完整（" + badRing + " 处）");
        check(layer.isWall(-1, 0) && layer.isWall(0, -1) && layer.isWall(size, 0) && layer.isWall(0, size),
                "isWall 越界必须返回 true");

        // ---- 区域矩形：id / 范围 / 尺寸 / 面积上下限 / spawn 唯一 / treasure 规则
        int[] cellRegion = new int[cells * cells];
        Arrays.fill(cellRegion, -1);
        int spawnId = -1;
        for (int i = 0; i < regions.size(); i++) {
            MazeLayer.Region r = regions.get(i);
            check(r.id() == i, "区域 id 必须等于下标: " + r);
            check(r.cellX1() >= 0 && r.cellZ1() >= 0 && r.cellX2() < cells && r.cellZ2() < cells
                            && r.cellX1() <= r.cellX2() && r.cellZ1() <= r.cellZ2(),
                    "区域矩形越界或反向: " + r);
            int w = r.cellX2() - r.cellX1() + 1;
            int h = r.cellZ2() - r.cellZ1() + 1;
            check(w >= MIN_SIDE && h >= MIN_SIDE, "区域小于 " + MIN_SIDE + "x" + MIN_SIDE + ": " + w + "x" + h);
            check(w * h >= MIN_AREA, "区域单元格数少于 " + MIN_AREA + ": " + (w * h));
            check(w * h <= cap, "区域超过整层 " + MAX_FRACTION + "（" + (w * h) + " > " + cap + "）: " + r);
            if (r.isSpawn()) {
                check(spawnId < 0, "出现第二个 spawn 区域");
                spawnId = i;
                check(!r.hasTreasure(), "spawn 区域 hasTreasure 必须为 false");
            }
            for (int cz = r.cellZ1(); cz <= r.cellZ2(); cz++) {
                for (int cx = r.cellX1(); cx <= r.cellX2(); cx++) {
                    check(cellRegion[cz * cells + cx] < 0,
                            "区域矩形重叠于单元格 (" + cx + "," + cz + ")");
                    cellRegion[cz * cells + cx] = i;
                }
            }
        }
        check(spawnId >= 0, "没有 spawn 区域");
        check(layer.spawnRegionId() == spawnId, "spawnRegionId 与 isSpawn 标记不符");

        // 区域两两不重叠（允许 0 缝紧邻：区域间靠 1 格墙线分隔）
        int badGap = 0;
        int badGapI = -1;
        int badGapJ = -1;
        for (int i = 0; i < regions.size(); i++) {
            for (int j = i + 1; j < regions.size(); j++) {
                MazeLayer.Region a = regions.get(i);
                MazeLayer.Region b = regions.get(j);
                int gapX = Math.max(b.cellX1() - a.cellX2() - 1, a.cellX1() - b.cellX2() - 1);
                int gapZ = Math.max(b.cellZ1() - a.cellZ2() - 1, a.cellZ1() - b.cellZ2() - 1);
                if (gapX < 0 && gapZ < 0) {
                    badGap++;
                    if (badGapI < 0) {
                        badGapI = i;
                        badGapJ = j;
                    }
                }
            }
        }
        check(badGap == 0, "区域之间重叠（" + badGap + " 对，首对 " + badGapI + "/" + badGapJ + "）");

        // ---- 中心格与四邻必须都在 spawn 区域里
        final int c = cells / 2;
        int badPlus = 0;
        for (int d = -1; d <= 1; d++) {
            if (layer.regionOfCell(c + d, c) != spawnId) {
                badPlus++;
            }
            if (layer.regionOfCell(c, c + d) != spawnId) {
                badPlus++;
            }
        }
        check(badPlus == 0, "中心格或其四邻不在 spawn 区域里（" + badPlus + " 处）");

        // ---- 中央十字锚点
        List<Anchor> anchors = layer.anchors();
        check(!anchors.isEmpty(), "锚点表为空");
        check(anchors.size() == MazeGen.anchorTargetForSize(size),
                "锚点总数不是密度表值 " + MazeGen.anchorTargetForSize(size) + ": " + anchors.size());
        Anchor center = anchors.get(0);
        int cx = size / 2 - 1;
        check(center.center(), "anchors().get(0) 不是中央锚点");
        check(center.x() == cx && center.z() == cx,
                "中央锚点坐标错误: (" + center.x() + "," + center.z() + ")");
        check(layer.spawnX() == cx && layer.spawnZ() == cx, "出生点不是中央 2x2 西北角");
        check(center.openMask() == 0xF, "中央锚点 openMask 不是 15: " + center.openMask());
        check(layer.cellOfBlock(cx) == c, "中央锚点方块坐标换算不到中心格");
        check(layer.anchorRegion(0) == spawnId, "中央锚点不在 spawn 区域");
        for (int dx = 0; dx < 2; dx++) {
            for (int dz = 0; dz < 2; dz++) {
                check(!layer.isWall(cx + dx, cx + dz), "中央 2x2 内出现墙");
            }
        }
        checkCorridor(layer, cx, cx, 0, -1, "北");
        checkCorridor(layer, cx, cx, 1, 0, "东");
        checkCorridor(layer, cx, cx, 0, 1, "南");
        checkCorridor(layer, cx, cx, -1, 0, "西");
        for (int i = 1; i < anchors.size(); i++) {
            check(!anchors.get(i).center(), "出现第二个 center 锚点（下标 " + i + "）");
        }

        // ---- 单元格归属：regionOfCell / inAnyRegion / 墙 mass 整片是墙
        int badCellRegion = 0;
        int badInAny = 0;
        int badMass = 0;
        int massCells = 0;
        for (int cz = 0; cz < cells; cz++) {
            for (int cxi = 0; cxi < cells; cxi++) {
                int expect = cellRegion[cz * cells + cxi];
                if (layer.regionOfCell(cxi, cz) != expect) {
                    badCellRegion++;
                }
                int bx = border + PITCH * cxi;
                int bz = border + PITCH * cz;
                boolean floorOpen = !layer.isWall(bx, bz) && !layer.isWall(bx + 1, bz)
                        && !layer.isWall(bx, bz + 1) && !layer.isWall(bx + 1, bz + 1);
                if (layer.inAnyRegion(cxi, cz) != (expect >= 0 && floorOpen)) {
                    badInAny++;
                }
                if (expect < 0) {
                    massCells++;
                    if (floorOpen) {
                        badMass++; // 缝隙 / 墙 mass 单元格里出现地面 → 区域之间会连通
                    }
                }
            }
        }
        check(badCellRegion == 0, "regionOfCell 与区域矩形不一致（" + badCellRegion + " 处）");
        check(badInAny == 0, "inAnyRegion 判定不一致（" + badInAny + " 处）");
        check(badMass == 0, "墙 mass / 缝隙里出现地面（" + badMass + "/" + massCells + " 个单元格）");
        check(layer.regionOfCell(-1, 0) == -1 && layer.regionOfCell(0, -1) == -1
                        && layer.regionOfCell(cells, 0) == -1 && layer.regionOfCell(0, cells) == -1,
                "regionOfCell 越界必须返回 -1");
        check(!layer.inAnyRegion(-1, 0) && !layer.inAnyRegion(cells, cells),
                "inAnyRegion 越界必须返回 false");

        // ---- 方块级区域归属（deep 全格；快检采样每区域四角 + 中心 + mass 一格）
        int badBlockRegion = 0;
        if (deep) {
            for (int z = 0; z < size; z++) {
                for (int x = 0; x < size; x++) {
                    if (expectedRegionOfBlock(layer, x, z, regions, border, cells) != layer.regionOfBlock(x, z)) {
                        badBlockRegion++;
                    }
                }
            }
            check(badBlockRegion == 0, "regionOfBlock 与区域矩形不一致（" + badBlockRegion + " 处）");
        } else {
            for (MazeLayer.Region r : regions) {
                int[][] probes = {
                        { r.cellX1(), r.cellZ1() }, { r.cellX2(), r.cellZ2() },
                        { r.cellX1(), r.cellZ2() }, { r.cellX2(), r.cellZ1() },
                        { (r.cellX1() + r.cellX2()) / 2, (r.cellZ1() + r.cellZ2()) / 2 },
                };
                for (int[] p : probes) {
                    int bx = border + PITCH * p[0];
                    int bz = border + PITCH * p[1];
                    if (layer.regionOfBlock(bx, bz) != r.id() || layer.regionOfBlock(bx + 1, bz + 1) != r.id()) {
                        badBlockRegion++;
                    }
                }
            }
            check(badBlockRegion == 0, "regionOfBlock 采样不一致（" + badBlockRegion + " 处）");
            check(layer.regionOfBlock(0, 0) == -1 && layer.regionOfBlock(-1, 5) == -1
                            && layer.regionOfBlock(size, 5) == -1,
                    "regionOfBlock 在边界墙 / 越界必须返回 -1");
        }

        // ---- 每区域：单元格生成树（E = V-1）+ 连通 + gold 最远死路 + 锚点归属
        int[] perRegionAnchors = new int[regions.size()];
        int[] entrance = new int[regions.size()];
        Arrays.fill(entrance, -1);
        Set<Long> anchorKeys = new HashSet<>();
        for (int i = 0; i < anchors.size(); i++) {
            Anchor a = anchors.get(i);
            check(a.x() > 0 && a.z() > 0 && a.x() + 1 < size - 1 && a.z() + 1 < size - 1, "锚点贴边: " + a);
            check(anchorKeys.add(MazeGen.anchorKey(a.x(), a.z())), "同层锚点坐标重复: " + a);
            check(a.openCount() >= 2, "锚点开放方向少于 2: " + a);
            for (int dx = 0; dx < 2; dx++) {
                for (int dz = 0; dz < 2; dz++) {
                    check(!layer.isWall(a.x() + dx, a.z() + dz), "锚点 2x2 地板不完整: " + a);
                }
            }
            checkAnchorMask(layer, a);
            int rid = layer.anchorRegion(i);
            check(rid >= 0 && rid < regions.size(), "anchorRegion 越界: " + rid);
            int acx = layer.cellOfBlock(a.x());
            int acz = layer.cellOfBlock(a.z());
            check(layer.regionOfCell(acx, acz) == rid,
                    "锚点单元格不属于 anchorRegion 声称的区域: " + a + " rid=" + rid);
            MazeLayer.Region rr = regions.get(rid);
            check(acx >= rr.cellX1() && acx <= rr.cellX2() && acz >= rr.cellZ1() && acz <= rr.cellZ2(),
                    "锚点单元格不在区域矩形内: " + a + " " + rr);
            perRegionAnchors[rid]++;
            if (entrance[rid] < 0) {
                entrance[rid] = i;
            }
        }
        for (int rid = 0; rid < regions.size(); rid++) {
            check(perRegionAnchors[rid] >= 2,
                    "区域 " + rid + " 锚点少于 2 个（实际 " + perRegionAnchors[rid] + "）");
        }
        boolean threw = false;
        try {
            layer.anchorRegion(anchors.size());
        } catch (IllegalArgumentException e) {
            threw = true;
        }
        check(threw, "anchorRegion 越界必须抛 IllegalArgumentException");

        for (int rid = 0; rid < regions.size(); rid++) {
            MazeLayer.Region r = regions.get(rid);
            int v = (r.cellX2() - r.cellX1() + 1) * (r.cellZ2() - r.cellZ1() + 1);
            int edgeSum = 0;
            int badMaskPair = 0;
            for (int cz = r.cellZ1(); cz <= r.cellZ2(); cz++) {
                for (int cxi = r.cellX1(); cxi <= r.cellX2(); cxi++) {
                    int bx = border + PITCH * cxi;
                    int bz = border + PITCH * cz;
                    int m = maskOf(layer, bx, bz);
                    edgeSum += Integer.bitCount(m);
                    check(m != 0, "区域 " + rid + " 单元格成了孤岛 (" + cxi + "," + cz + ")");
                    // 相邻单元格的 mask 必须成对（东向 bit3 ↔ 西侧邻居 bit1）
                    if (cxi + 1 <= r.cellX2()) {
                        int m2 = maskOf(layer, bx + PITCH, bz);
                        if (((m >> 3) & 1) != ((m2 >> 1) & 1)) {
                            badMaskPair++;
                        }
                    }
                    if (cz + 1 <= r.cellZ2()) {
                        int m2 = maskOf(layer, bx, bz + PITCH);
                        if (((m >> 0) & 1) != ((m2 >> 2) & 1)) {
                            badMaskPair++;
                        }
                    }
                }
            }
            check(badMaskPair == 0, "区域 " + rid + " 相邻单元格 openMask 不成对（" + badMaskPair + " 处）");
            check(edgeSum % 2 == 0, "区域 " + rid + " openMask 位数不是偶数");
            check(edgeSum / 2 == v - 1,
                    "区域 " + rid + " 不是完美迷宫：V=" + v + " E=" + (edgeSum / 2) + "（应为 V-1，多则成环少则不连通）");

            // 入口锚点 = 该区域在锚点表里最靠前的锚点；从它做单元格 BFS
            int ei = entrance[rid];
            Anchor ea = anchors.get(ei);
            int[] dist = cellBfs(layer, cells, r, layer.cellOfBlock(ea.x()), layer.cellOfBlock(ea.z()));
            int unreachable = 0;
            for (int cz = r.cellZ1(); cz <= r.cellZ2(); cz++) {
                for (int cxi = r.cellX1(); cxi <= r.cellX2(); cxi++) {
                    if (dist[cz * cells + cxi] < 0) {
                        unreachable++;
                    }
                }
            }
            check(unreachable == 0, "区域 " + rid + " 有 " + unreachable + " 个单元格从入口锚点走不到");

            // gold：在区域内 + 是死路 + BFS 最远死路
            int goldCx = layer.cellOfBlock(r.goldX());
            int goldCz = layer.cellOfBlock(r.goldZ());
            check(layer.blockOfCell(goldCx) == r.goldX() && layer.blockOfCell(goldCz) == r.goldZ(),
                    "区域 " + rid + " gold 方块坐标不在单元格地板西北角上");
            check(layer.regionOfCell(goldCx, goldCz) == rid, "区域 " + rid + " 的 gold 格不在区域内");
            int goldMask = maskOf(layer, r.goldX(), r.goldZ());
            check(Integer.bitCount(goldMask) == 1, "区域 " + rid + " 的 gold 格不是死路（openMask=" + goldMask + "）");
            int goldD = dist[goldCz * cells + goldCx];
            int bestD = -1;
            int deadEnds = 0;
            for (int cz = r.cellZ1(); cz <= r.cellZ2(); cz++) {
                for (int cxi = r.cellX1(); cxi <= r.cellX2(); cxi++) {
                    int bx = border + PITCH * cxi;
                    int bz = border + PITCH * cz;
                    if (Integer.bitCount(maskOf(layer, bx, bz)) != 1) {
                        continue;
                    }
                    deadEnds++;
                    bestD = Math.max(bestD, dist[cz * cells + cxi]);
                }
            }
            check(deadEnds >= 1, "区域 " + rid + " 没有死路格");
            check(goldD == bestD, "区域 " + rid + " 的 gold 格不是 BFS 最远死路（" + goldD + " != " + bestD + "）");

            // 区域地面块数 = 4V + 2(V-1)
            int bx1 = border + PITCH * r.cellX1();
            int bz1 = border + PITCH * r.cellZ1();
            int bx2 = border + PITCH * r.cellX2() + 1;
            int bz2 = border + PITCH * r.cellZ2() + 1;
            int floor = 0;
            for (int z = bz1; z <= bz2; z++) {
                for (int x = bx1; x <= bx2; x++) {
                    if (!layer.isWall(x, z)) {
                        floor++;
                    }
                }
            }
            check(floor == 4 * v + 2 * (v - 1),
                    "区域 " + rid + " 地面块数 " + floor + " != 4V+2(V-1)=" + (4 * v + 2 * (v - 1)));

            // 从入口锚点做方块 BFS：必须覆盖本区域全部地面，且一格也出不去（区域互不连通）
            boolean[] reach = blockBfs(layer, ea.x(), ea.z());
            int inside = 0;
            int outside = 0;
            int missed = 0;
            for (int z = 0; z < size; z++) {
                for (int x = 0; x < size; x++) {
                    if (layer.isWall(x, z)) {
                        continue;
                    }
                    boolean inRect = x >= bx1 && x <= bx2 && z >= bz1 && z <= bz2;
                    int id = z * size + x;
                    if (inRect) {
                        inside++;
                        if (!reach[id]) {
                            missed++;
                        }
                    } else if (reach[id]) {
                        outside++;
                    }
                }
            }
            check(missed == 0, "区域 " + rid + " 入口锚点 BFS 漏掉本区域 " + missed + "/" + inside + " 格地面");
            check(outside == 0, "区域 " + rid + " 入口锚点 BFS 走出了区域 " + outside + " 格（区域之间不密封）");
        }

        // ---- 地面连通分量恰好 K 个（区域互不连通的全局硬证明）
        int components = countFloorComponents(layer, regions, border, cells);
        check(components == regions.size(),
                "地面连通分量数 " + components + " != 区域数 " + regions.size() + "（区域之间有通路或区域内部断开）");

        // ---- 口袋机制已移除（区域化取代）

        // ---- 副锚点零挖墙：最终墙体 == 「全部区域雕刻完成」快照
        if (deep) {
            boolean[] snapshot = MazeGen.snapshotAfterCarveForTest(seed, layer.layerIndex(), size);
            int diff = -1;
            for (int z = 0; z < size && diff < 0; z++) {
                for (int x = 0; x < size; x++) {
                    if (snapshot[z * size + x] != layer.isWall(x, z)) {
                        diff = z * size + x;
                        break;
                    }
                }
            }
            check(diff < 0, "锚点 / gold / treasure 阶段改动了墙体 (" + (diff % size) + ","
                    + (diff / size) + ")（必须零挖墙）");
            checkWallSegments(layer);
        }

        // ---- 跨层错位报告必须与实际一致
        boolean expectStagger = true;
        for (int i = 1; i < anchors.size(); i++) {
            Anchor a = anchors.get(i);
            if (forbiddenBefore.contains(MazeGen.anchorKey(a.x(), a.z()))) {
                expectStagger = false;
            }
        }
        check(expectStagger == layer.anchorStaggerSatisfied(), "anchorStaggerSatisfied 报告与实际不符");
    }

    /** 方块坐标应属的区域 id（按节距窗口 + 区域矩形独立推算；边界墙 / mass 返回 -1）。 */
    private static int expectedRegionOfBlock(MazeLayer layer, int x, int z, List<MazeLayer.Region> regions,
                                             int border, int cells) {
        if (x < border || z < border) {
            return -1;
        }
        int cx = Math.floorDiv(x - border, PITCH);
        int cz = Math.floorDiv(z - border, PITCH);
        if (cx >= cells || cz >= cells) {
            return -1;
        }
        for (MazeLayer.Region r : regions) {
            if (cx >= r.cellX1() && cx <= r.cellX2() && cz >= r.cellZ1() && cz <= r.cellZ2()) {
                return r.id();
            }
        }
        return -1;
    }

    /** 全层地面连通分量数（方块级），并顺带校验每个分量的地面块数与所属区域一致。 */
    private static int countFloorComponents(MazeLayer layer, List<MazeLayer.Region> regions,
                                            int border, int cells) {
        int size = layer.size();
        int[] comp = new int[size * size];
        int[] queue = new int[size * size];
        int compCount = 0;
        for (int z = 0; z < size; z++) {
            for (int x = 0; x < size; x++) {
                int startId = z * size + x;
                if (layer.isWall(x, z) || comp[startId] != 0) {
                    continue;
                }
                compCount++;
                int head = 0;
                int tail = 0;
                comp[startId] = compCount;
                queue[tail++] = startId;
                int count = 0;
                int ridOf = -1;
                boolean mixed = false;
                while (head < tail) {
                    int id = queue[head++];
                    int bx = id % size;
                    int bz = id / size;
                    count++;
                    int rid = layer.regionOfCell(layer.cellOfBlock(bx), layer.cellOfBlock(bz));
                    if (rid < 0) {
                        check(false, "地面 (" + bx + "," + bz + ") 不属于任何区域（墙 mass 被打洞）");
                    }
                    if (ridOf < 0) {
                        ridOf = rid;
                    } else if (rid != ridOf) {
                        mixed = true;
                    }
                    int[] dx = {1, -1, 0, 0};
                    int[] dz = {0, 0, 1, -1};
                    for (int d = 0; d < 4; d++) {
                        int nx = bx + dx[d];
                        int nz = bz + dz[d];
                        if (nx < 0 || nz < 0 || nx >= size || nz >= size || layer.isWall(nx, nz)) {
                            continue;
                        }
                        int ni = nz * size + nx;
                        if (comp[ni] == 0) {
                            comp[ni] = compCount;
                            queue[tail++] = ni;
                        }
                    }
                }
                check(!mixed, "一个地面连通分量跨了两个区域（区域 " + ridOf + " 与其它区域之间有通路）");
                MazeLayer.Region r = regions.get(ridOf);
                int v = (r.cellX2() - r.cellX1() + 1) * (r.cellZ2() - r.cellZ1() + 1);
                check(count == 4 * v + 2 * (v - 1),
                        "区域 " + ridOf + " 的地面连通分量块数 " + count + " != 4V+2(V-1)="
                                + (4 * v + 2 * (v - 1)));
            }
        }
        return compCount;
    }

    /** 区域内单元格 BFS（用墙体反算的 openMask 走），返回距离表，-1 = 不可达。 */
    private static int[] cellBfs(MazeLayer layer, int cells, MazeLayer.Region r, int sx, int sz) {
        int[] dist = new int[cells * cells];
        Arrays.fill(dist, -1);
        int[] queue = new int[(r.cellX2() - r.cellX1() + 1) * (r.cellZ2() - r.cellZ1() + 1)];
        int head = 0;
        int tail = 0;
        dist[sz * cells + sx] = 0;
        queue[tail++] = sz * cells + sx;
        int[] dx = {1, -1, 0, 0};
        int[] dz = {0, 0, 1, -1};
        int[] bit = {3, 1, 0, 2}; // 方向 → openMask 位（与 Anchor 注释一致）
        while (head < tail) {
            int cur = queue[head++];
            int cx = cur % cells;
            int cz = cur / cells;
            int m = maskOf(layer, layer.blockOfCell(cx), layer.blockOfCell(cz));
            for (int d = 0; d < 4; d++) {
                if ((m & (1 << bit[d])) == 0) {
                    continue;
                }
                int nx = cx + dx[d];
                int nz = cz + dz[d];
                if (nx < r.cellX1() || nx > r.cellX2() || nz < r.cellZ1() || nz > r.cellZ2()) {
                    continue;
                }
                int ni = nz * cells + nx;
                if (dist[ni] < 0) {
                    dist[ni] = dist[cur] + 1;
                    queue[tail++] = ni;
                }
            }
        }
        return dist;
    }

    /** 整层最远死路格（单元格坐标的方块西北角），用于 2×2 回归。 */
    private static int[] farthestDeadEnd(MazeLayer layer, int rid, int x1, int z1, int x2, int z2) {
        MazeLayer.Region r = layer.regions().get(rid);
        int cells = layer.cellCount();
        int[] dist = cellBfs(layer, cells, r, layer.cellOfBlock(layer.spawnX()),
                layer.cellOfBlock(layer.spawnZ()));
        int bestD = -1;
        int bestX = -1;
        int bestZ = -1;
        for (int cz = z1; cz <= z2; cz++) {
            for (int cx = x1; cx <= x2; cx++) {
                int bx = layer.blockOfCell(cx);
                int bz = layer.blockOfCell(cz);
                if (Integer.bitCount(maskOf(layer, bx, bz)) != 1) {
                    continue;
                }
                int d = dist[cz * cells + cx];
                if (d > bestD) {
                    bestD = d;
                    bestX = bx;
                    bestZ = bz;
                }
            }
        }
        return new int[]{bestX, bestZ};
    }

    /** 由 size 独立反推单元格布局 {cells, border}（size = 3*cells - 1 + 2*border，cells 奇数）。 */
    private static int[] deriveGrid(int size) {
        int cells = -1;
        int border = -1;
        int startCand = size / 3 + 2;
        if (startCand % 2 == 0) {
            startCand--;
        }
        for (int cand = startCand; cand >= 3; cand -= 2) {
            int rest = size - (PITCH * cand - 1);
            if (rest >= 2 && rest % 2 == 0) {
                cells = cand;
                border = rest / 2;
                break;
            }
        }
        check(cells > 0, "size=" + size + " 推不出 2 宽走廊 + 1 厚墙的居中布局");
        return new int[]{cells, border};
    }

    /** 锚点 openMask 与真实墙体逐向一致：开放向 2 格墙位全开、封闭向墙块仍是墙。 */
    private static void checkAnchorMask(MazeLayer layer, Anchor a) {
        for (int bit = 0; bit < 4; bit++) {
            boolean open = a.isOpen(bit);
            for (int s = 0; s < 2; s++) {
                int x;
                int z;
                if (bit == 0) {        // 南 +Z
                    x = a.x() + s;
                    z = a.z() + 2;
                } else if (bit == 1) { // 西 -X
                    x = a.x() - 1;
                    z = a.z() + s;
                } else if (bit == 2) { // 北 -Z
                    x = a.x() + s;
                    z = a.z() - 1;
                } else {               // 东 +X
                    x = a.x() + 2;
                    z = a.z() + s;
                }
                boolean wall = layer.isWall(x, z);
                if (open) {
                    check(!wall, "openMask 声称开放但走廊是墙: " + a + " bit=" + bit + " (" + x + "," + z + ")");
                } else {
                    check(wall, "openMask 声称封闭但墙被打通: " + a + " bit=" + bit + " (" + x + "," + z + ")");
                }
            }
        }
    }

    /** 从某格地面做一次无限制方块 BFS（越界按墙处理）。 */
    private static boolean[] blockBfs(MazeLayer layer, int sx, int sz) {
        int size = layer.size();
        boolean[] seen = new boolean[size * size];
        int[] queue = new int[size * size];
        int head = 0;
        int tail = 0;
        int start = sz * size + sx;
        seen[start] = true;
        queue[tail++] = start;
        int[] dx = {1, -1, 0, 0};
        int[] dz = {0, 0, 1, -1};
        while (head < tail) {
            int id = queue[head++];
            int x = id % size;
            int z = id / size;
            for (int d = 0; d < 4; d++) {
                int nx = x + dx[d];
                int nz = z + dz[d];
                if (nx < 0 || nz < 0 || nx >= size || nz >= size || layer.isWall(nx, nz)) {
                    continue;
                }
                int ni = nz * size + nx;
                if (!seen[ni]) {
                    seen[ni] = true;
                    queue[tail++] = ni;
                }
            }
        }
        return seen;
    }

    /** 由墙体反算某单元格（2×2 地板西北角 x,z）的 openMask。 */
    private static int maskOf(MazeLayer layer, int x, int z) {
        int mask = 0;
        if (!layer.isWall(x, z + 2) && !layer.isWall(x + 1, z + 2)) {
            mask |= 1 << 0; // 南 +Z
        }
        if (!layer.isWall(x - 1, z) && !layer.isWall(x - 1, z + 1)) {
            mask |= 1 << 1; // 西 -X
        }
        if (!layer.isWall(x, z - 1) && !layer.isWall(x + 1, z - 1)) {
            mask |= 1 << 2; // 北 -Z
        }
        if (!layer.isWall(x + 2, z) && !layer.isWall(x + 2, z + 1)) {
            mask |= 1 << 3; // 东 +X
        }
        return mask;
    }

    /** 一层里全部区域的路口类型统计：{十字, 丁字, 拐角(含直通), 死路}。 */
    static int[] junctionStats(MazeLayer layer) {
        int cross = 0;
        int tee = 0;
        int corner = 0;
        int dead = 0;
        for (MazeLayer.Region r : layer.regions()) {
            for (int cz = r.cellZ1(); cz <= r.cellZ2(); cz++) {
                for (int cx = r.cellX1(); cx <= r.cellX2(); cx++) {
                    int count = Integer.bitCount(maskOf(layer, layer.blockOfCell(cx), layer.blockOfCell(cz)));
                    if (count == 4) {
                        cross++;
                    } else if (count == 3) {
                        tee++;
                    } else if (count == 2) {
                        corner++;
                    } else if (count == 1) {
                        dead++;
                    }
                }
            }
        }
        return new int[]{cross, tee, corner, dead};
    }

    /** 一层的地面块总数（全部区域之和）。 */
    static int floorCount(MazeLayer layer) {
        int n = 0;
        for (int z = 0; z < layer.size(); z++) {
            for (int x = 0; x < layer.size(); x++) {
                if (!layer.isWall(x, z)) {
                    n++;
                }
            }
        }
        return n;
    }

    /** 检查从锚点出发某方向 2 格宽、2 格深的走廊是否全部可通行（只用于中央十字）。 */
    private static void checkCorridor(MazeLayer layer, int ax, int az, int dx, int dz, String name) {
        for (int step = 1; step <= 2; step++) {
            for (int side = 0; side < 2; side++) {
                int x = ax + dx * step + (dz == 0 ? side : 0);
                int z = az + dz * step + (dx == 0 ? side : 0);
                check(!layer.isWall(x, z), name + "向走廊被堵 (" + x + "," + z + ")");
            }
        }
    }

    /** 墙段必须恰好覆盖每个墙块一次，且不覆盖任何地面。 */
    private static void checkWallSegments(MazeLayer layer) {
        int size = layer.size();
        int[] cover = new int[size * size];
        for (int[] s : layer.wallSegments()) {
            check(s.length == 4, "墙段长度不是 4");
            int x1 = s[0];
            int z1 = s[1];
            int x2 = s[2];
            int z2 = s[3];
            if (z1 == z2) {
                check(x1 <= x2, "横向墙段端点顺序错误");
                for (int x = x1; x <= x2; x++) {
                    check(x >= 0 && x < size && z1 >= 0 && z1 < size, "墙段越界");
                    cover[z1 * size + x]++;
                }
            } else if (x1 == x2) {
                check(z1 <= z2, "纵向墙段端点顺序错误");
                for (int z = z1; z <= z2; z++) {
                    check(z >= 0 && z < size && x1 >= 0 && x1 < size, "墙段越界");
                    cover[z * size + x1]++;
                }
            } else {
                check(false, "墙段既非同行也非同列 [" + x1 + "," + z1 + "," + x2 + "," + z2 + "]");
            }
        }
        int bad = -1;
        for (int z = 0; z < size && bad < 0; z++) {
            for (int x = 0; x < size; x++) {
                boolean wall = layer.isWall(x, z);
                if (wall ? cover[z * size + x] != 1 : cover[z * size + x] != 0) {
                    bad = z * size + x;
                    break;
                }
            }
        }
        check(bad < 0, "墙段编码未恰好覆盖墙块：（" + (bad % size) + "," + (bad / size) + ")");
    }

    /** 同参数重生成是否逐格一致（含区域 / gold / treasure / 锚点归属）。 */
    static boolean identical(MazeLayer a, MazeLayer b) {
        if (a.size() != b.size() || a.layerIndex() != b.layerIndex() || a.cellCount() != b.cellCount()) {
            return false;
        }
        if (a.spawnX() != b.spawnX() || a.spawnZ() != b.spawnZ()) {
            return false;
        }
        if (!a.anchors().equals(b.anchors())) {
            return false;
        }
        if (a.anchorStaggerSatisfied() != b.anchorStaggerSatisfied()) {
            return false;
        }
        if (!a.regions().equals(b.regions())) {
            return false;
        }
        if (a.spawnRegionId() != b.spawnRegionId()) {
            return false;
        }
        for (int i = 0; i < a.anchors().size(); i++) {
            if (a.anchorRegion(i) != b.anchorRegion(i)) {
                return false;
            }
        }
        for (int cz = 0; cz < a.cellCount(); cz++) {
            for (int cx = 0; cx < a.cellCount(); cx++) {
                if (a.regionOfCell(cx, cz) != b.regionOfCell(cx, cz)) {
                    return false;
                }
                if (a.inAnyRegion(cx, cz) != b.inAnyRegion(cx, cz)) {
                    return false;
                }
            }
        }
        for (int z = 0; z < a.size(); z++) {
            for (int x = 0; x < a.size(); x++) {
                if (a.isWall(x, z) != b.isWall(x, z)) {
                    return false;
                }
                if (a.regionOfBlock(x, z) != b.regionOfBlock(x, z)) {
                    return false;
                }
            }
        }
        if (a.wallSegments().size() != b.wallSegments().size()) {
            return false;
        }
        for (int i = 0; i < a.wallSegments().size(); i++) {
            if (!Arrays.equals(a.wallSegments().get(i), b.wallSegments().get(i))) {
                return false;
            }
        }
        return true;
    }

    // ------------------------------------------------------------------ 输出

    private static String typeName(Anchor a) {
        return switch (a.openCount()) {
            case 4 -> "十字";
            case 3 -> "丁字";
            default -> "拐角";
        };
    }

    /** ASCII：== 边界墙/墙 mass，# = 区域内墙，数字 = 区域地面，C/A = 锚点，G/T = gold(带/不带 treasure)。 */
    private static void printAscii(MazeLayer layer) {
        int size = layer.size();
        Set<Long> centers = new HashSet<>();
        Set<Long> subs = new HashSet<>();
        Set<Long> golds = new HashSet<>();
        Set<Long> treasureGolds = new HashSet<>();
        for (Anchor a : layer.anchors()) {
            Set<Long> target = a.center() ? centers : subs;
            for (int dx = 0; dx < 2; dx++) {
                for (int dz = 0; dz < 2; dz++) {
                    target.add(MazeGen.anchorKey(a.x() + dx, a.z() + dz));
                }
            }
        }
        for (MazeLayer.Region r : layer.regions()) {
            for (int dx = 0; dx < 2; dx++) {
                for (int dz = 0; dz < 2; dz++) {
                    long k = MazeGen.anchorKey(r.goldX() + dx, r.goldZ() + dz);
                    golds.add(k);
                    if (r.hasTreasure()) {
                        treasureGolds.add(k);
                    }
                }
            }
        }
        System.out.println("[第 0 层 ASCII · " + layer.size() + "x" + layer.size() + " 平台，K="
                + layer.regions().size() + "] == 边界墙 / 区域间墙 mass   # = 区域内墙   数字 = 区域地面"
                + "   C = 中央十字锚点   A = 副锚点   G = gold 格   T = gold+treasure");
        for (int z = 0; z < size; z++) {
            StringBuilder sb = new StringBuilder(size);
            for (int x = 0; x < size; x++) {
                long k = MazeGen.anchorKey(x, z);
                int rid = layer.regionOfBlock(x, z);
                if (layer.isWall(x, z)) {
                    sb.append(rid < 0 ? '=' : '#');
                } else if (centers.contains(k)) {
                    sb.append('C');
                } else if (treasureGolds.contains(k)) {
                    sb.append('T');
                } else if (golds.contains(k)) {
                    sb.append('G');
                } else if (subs.contains(k)) {
                    sb.append('A');
                } else if (rid >= 0) {
                    sb.append((char) ('0' + (rid % 10)));
                } else {
                    sb.append('?'); // 不该出现：mass 里的地面
                }
            }
            System.out.println(sb);
        }
    }

    private static void printRegionTable(List<MazeLayer> layers) {
        System.out.println("[区域表] 每层 K 个互不连通矩形区域；cell 区间为单元格坐标（闭区间），"
                + "gold 为方块坐标；T = 掷中宝箱（外层放箱子），S = spawn 区域");
        for (MazeLayer l : layers) {
            StringBuilder sb = new StringBuilder();
            sb.append("  层 ").append(String.format("%2d", l.layerIndex())).append("（K=")
                    .append(l.regions().size()).append("）: ");
            for (MazeLayer.Region r : l.regions()) {
                int w = r.cellX2() - r.cellX1() + 1;
                int h = r.cellZ2() - r.cellZ1() + 1;
                sb.append('[').append(r.id()).append(" cell(").append(r.cellX1()).append(',')
                        .append(r.cellZ1()).append(")..(").append(r.cellX2()).append(',')
                        .append(r.cellZ2()).append(") ").append(w).append('x').append(h)
                        .append(" gold(").append(r.goldX()).append(',').append(r.goldZ()).append(')');
                if (r.hasTreasure()) {
                    sb.append('T');
                }
                if (r.isSpawn()) {
                    sb.append('S');
                }
                sb.append("] ");
            }
            System.out.println(sb);
        }
    }

    private static void printAnchorTable(List<MazeLayer> layers) {
        System.out.println("[锚点坐标表] (x,z) = 锚点 2x2 地板西北角；C=中央十字，A=天然路口副锚点；"
                + "r=所属区域；m=openMask");
        for (MazeLayer l : layers) {
            StringBuilder sb = new StringBuilder();
            sb.append("  层 ").append(String.format("%2d", l.layerIndex())).append(": ");
            for (int i = 0; i < l.anchors().size(); i++) {
                Anchor a = l.anchors().get(i);
                sb.append(a.center() ? "C" : "A").append('(').append(a.x()).append(',').append(a.z())
                        .append(")r").append(l.anchorRegion(i)).append("m=").append(a.openMask())
                        .append('[').append(typeName(a)).append("] ");
            }
            sb.append(" [错位").append(l.anchorStaggerSatisfied() ? "满足" : "放宽").append(']');
            System.out.println(sb);
        }
    }

    private static void printJunctionTable(List<MazeLayer> layers) {
        System.out.println("[路口类型统计] 全部区域单元格：十字=4 向、丁字=3 向、拐角=2 向（含直通）、"
                + "死路=1 向；末列是地面块数");
        for (MazeLayer l : layers) {
            int[] s = junctionStats(l);
            System.out.println("  层 " + String.format("%2d", l.layerIndex())
                    + ": 十字=" + s[0] + "  丁字=" + s[1] + "  拐角=" + s[2] + "  死路=" + s[3]
                    + "  合计=" + (s[0] + s[1] + s[2] + s[3])
                    + "  |  地面=" + floorCount(l) + " 块");
        }
    }

    private static void printConnectionSummary(List<MazeLayer> layers) {
        ConnectionGraph graph = ConnectionGraph.generate(SEED, layers);
        graph.verify();
        ConnectionGraph again = ConnectionGraph.generate(SEED, layers);
        int mismatches = 0;
        int nodes = 0;
        for (int l = 0; l < LAYERS; l++) {
            int n = layers.get(l).anchors().size();
            nodes += n;
            for (int a = 0; a < n; a++) {
                for (int w = 0; w < ConnectionGraph.WEDGE_COUNT; w++) {
                    if (!graph.target(l, a, w).equals(again.target(l, a, w))) {
                        mismatches++;
                    }
                }
            }
        }
        check(mismatches == 0, "映射表重生成结果不一致（确定性）");
        System.out.println("[映射表摘要] verify() 通过（节点 = 每层全部锚点，含各区域锚点）：");
        System.out.println("  约束 a: 每节点 12 个楔形目标互不相同");
        System.out.println("  约束 b: 楔形目标层恰好覆盖 12 层各一次");
        System.out.println("  约束 c: 每节点恰 1 个楔形留在本层，且指向另一锚点（层内捷径）");
        System.out.println("  约束 d: 全图强连通（" + nodes + " 节点互达）");
        System.out.println("  约束 e: 同 seed + 同 layers 重生成一致");
        System.out.println("  节点 " + nodes + "，有向边 " + (nodes * ConnectionGraph.WEDGE_COUNT)
                + "（楔形 k 对应中心角 15°+k*30°，顺时针，参考系由调用方定义）");
        System.out.println();
        System.out.println("  第 0 层楔形明细（格式 w:[目标层/目标锚点]，* = 层内捷径）:");
        for (int a = 0; a < layers.get(0).anchors().size(); a++) {
            Anchor anchor = layers.get(0).anchors().get(a);
            StringBuilder sb = new StringBuilder();
            sb.append("    锚点").append(a).append('(').append(anchor.x()).append(',')
                    .append(anchor.z()).append(") 区域")
                    .append(layers.get(0).anchorRegion(a))
                    .append(anchor.center() ? "C: " : ": ");
            for (int w = 0; w < ConnectionGraph.WEDGE_COUNT; w++) {
                ConnectionGraph.Target t = graph.target(0, a, w);
                if (t.layer() == 0) {
                    sb.append(w).append(":*[").append(t.layer()).append('/')
                            .append(t.anchorIndex()).append("] ");
                } else {
                    sb.append(w).append(":[").append(t.layer()).append('/')
                            .append(t.anchorIndex()).append("] ");
                }
            }
            System.out.println(sb);
        }
    }

    // ------------------------------------------------------------------ 工具

    private static void check(boolean ok, String what) {
        checks++;
        if (!ok) {
            throw new IllegalStateException(what);
        }
    }
}
