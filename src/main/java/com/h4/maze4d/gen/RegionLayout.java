package com.h4.maze4d.gen;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Random;

/**
 * 区域划分：把 n×n 个单元格用「guillotine 直切 + 1~2 单元格缝隙」切成 K 个互不连通的矩形区域。
 *
 * <p><b>约束</b>（与手绘规格一一对应）：
 * <ul>
 *   <li>每个区域 ≥ {@value #MIN_SIDE}×{@value #MIN_SIDE} 个单元格（面积 ≥ {@value #MIN_AREA}）；</li>
 *   <li>每个区域面积 ≤ maxArea（= 整层单元格数 × 45%；K=1 时由调用方传整层面积关掉该上限）；</li>
 *   <li>区域之间<b>允许 0 缝紧邻</b>：分隔只剩格子之间那 1 格墙线（视觉 1 格厚）；
 *       早期版本要求 1~2 格空隙，但因 1 格空隙在方块尺度=4 格厚墙，已取消；
 *       区域矩形互不重叠即可，未覆盖单元格整片保持墙；</li>
 *   <li>中心格 (center, center) 与它的四邻必须落在<b>同一个</b>区域里（= spawn 区域）。
 *       这样「中央强制十字」才能在不打通任何区域间墙 mass 的前提下四向全开。</li>
 * </ul>
 *
 * <p><b>算法</b>：随机化 DFS（候选切法洗牌 + 均衡优先，预算 {@value #RANDOM_BUDGET} 个节点）
 * 得到形状多样的划分；预算用尽或搜不到解时退回同一套候选的确定性穷尽 DFS
 * （预算 {@value #FALLBACK_BUDGET}）。两者都失败才抛异常 —— 已核对 32..112 全部尺寸
 * 都存在可行解，兜底不会触发。</p>
 *
 * <p><b>确定性</b>：候选顺序只由传入的 Random 决定，同 seed 同层号必然得到同一套划分。</p>
 */
final class RegionLayout {

    /** 区域最小边长（单元格）：4×4 = 16 格，规格下限。 */
    static final int MIN_SIDE = 4;
    /** 区域最小面积（单元格数）。 */
    static final int MIN_AREA = MIN_SIDE * MIN_SIDE;
    /** 缝隙宽度候选（单元格）：规格要求 1~2。 */
    private static final int[] GAP_CHOICES = { 1, 2 };
    /** 随机化 DFS 的节点预算；用尽转确定性兜底。 */
    private static final int RANDOM_BUDGET = 60000;
    /** 确定性兜底 DFS 的节点预算。 */
    private static final int FALLBACK_BUDGET = 4000000;

    /** 切法候选排序：左右两块区域数越均衡越优先（并列保留洗牌后的随机次序）。 */
    private static final Comparator<int[]> BY_BALANCE = Comparator.comparingInt(c -> c[4]);
    /** 输出排序：按 (z1, x1)，让区域 id 在图上从上到下、从左到右递增，便于人眼对照。 */
    private static final Comparator<Rect> BY_Z1_THEN_X1 =
            Comparator.comparingInt((Rect r) -> r.z1()).thenComparingInt(Rect::x1);

    private RegionLayout() {
    }

    /** 区域矩形（单元格坐标，闭区间）。 */
    record Rect(int x1, int z1, int x2, int z2) {
        int w() {
            return x2 - x1 + 1;
        }

        int h() {
            return z2 - z1 + 1;
        }

        int area() {
            return w() * h();
        }

        boolean contains(int cx, int cz) {
            return cx >= x1 && cx <= x2 && cz >= z1 && cz <= z2;
        }
    }

    /**
     * 切出 k 个区域。
     *
     * @param n 每边单元格数
     * @param k 区域数（≥1）
     * @param maxArea 单区域面积上限（单元格数）；K=1 时请传 n*n 关掉上限
     * @param center 中心单元格下标（= n/2），它与其四邻必须同区
     * @param rnd 随机源（决定划分形状）
     * @return 按 (z1, x1) 排序的区域矩形，size == k
     */
    static List<Rect> partition(int n, int k, int maxArea, int center, Random rnd) {
        if (k < 1) {
            throw new IllegalArgumentException("区域数必须 ≥1，收到 " + k);
        }
        if (k == 1) {
            // 2×2 特例：单区域 = 整层（保持旧行为）
            List<Rect> one = new ArrayList<>(1);
            one.add(new Rect(0, 0, n - 1, n - 1));
            return one;
        }
        // 首选零缝隙满铺切分：区域完全铺满整层，除了 1 格墙线没有任何 mass
        List<Rect> tiled = tile(n, k, maxArea, center, rnd);
        if (tiled != null) {
            return tiled;
        }
        // 优先自由矩形打包：区域错落互咬、mass 呈 L/T 形（手绘参考图观感）
        List<Rect> packed = pack(n, k, maxArea, center, rnd);
        if (packed != null) {
            return packed;
        }
        Rect root = new Rect(0, 0, n - 1, n - 1);
        List<Rect> out = search(root, k, maxArea, center, rnd, RANDOM_BUDGET);
        if (out == null) {
            // 随机流没搜到解：换确定性顺序穷尽搜索（同 seed 结果稳定）
            out = search(root, k, maxArea, center, null, FALLBACK_BUDGET);
        }
        if (out == null) {
            throw new IllegalStateException("生成失败：n=" + n + " 切不出 " + k
                    + " 个满足约束的区域（每区域 ≥" + MIN_SIDE + "×" + MIN_SIDE + "、面积 ≤"
                    + maxArea + "、缝隙 1~2、中心格四邻同区）");
        }
        out.sort(BY_Z1_THEN_X1);
        return out;
    }

    /** 膨胀：贪心扩展每个区域，尽量填满图纸（只剩 1~2 格缝 + 凹口 mass） */
    private static void inflate(List<Rect> placed, int n, int maxArea, int center, Random rnd) {
        int guard = 0;
        boolean grew = true;
        while (grew && guard++ < 4000) {
            grew = false;
            for (int i = 0; i < placed.size(); i++) {
                boolean spawn = placed.get(i).contains(center, center);
                for (int t = 0; t < 4; t++) {
                    Rect r = placed.get(i);
                    int d = rnd.nextInt(4);
                    Rect c;
                    switch (d) {
                        case 0 -> c = new Rect(r.x1(), r.z1(), r.x2() + 1, r.z2());
                        case 1 -> c = new Rect(r.x1() - 1, r.z1(), r.x2(), r.z2());
                        case 2 -> c = new Rect(r.x1(), r.z1(), r.x2(), r.z2() + 1);
                        default -> c = new Rect(r.x1(), r.z1() - 1, r.x2(), r.z2());
                    }
                    if (c.x1() < 0 || c.z1() < 0 || c.x2() >= n || c.z2() >= n) continue;
                    if ((long) c.area() > maxArea) continue;
                    if (!spawn && touchesPlus(c, center)) continue;
                    boolean ok = true;
                    for (int j = 0; j < placed.size(); j++) {
                        if (j == i) continue;
                        Rect p = placed.get(j);
                        boolean overlap = !(c.x2() < p.x1() || p.x2() < c.x1()
                                || c.z2() < p.z1() || p.z2() < c.z1());
                        int gx = Math.max(0, Math.max(p.x1() - c.x2() - 1, c.x1() - p.x2() - 1));
                        int gz = Math.max(0, Math.max(p.z1() - c.z2() - 1, c.z1() - p.z2() - 1));
                        if (overlap) {
                            ok = false;
                            break;
                        }
                    }
                    if (ok) {
                        placed.set(i, c);
                        grew = true;
                    }
                }
            }
        }
    }

    /** 零缝隙满铺切分：递归直切（无缝隙），区域铺满整层；失败返回 null */
    private static List<Rect> tile(int n, int k, int maxArea, int center, Random rnd) {
        List<Rect> out = new ArrayList<>(k);
        int[] budget = { 20000 };
        if (!splitTile(new Rect(0, 0, n - 1, n - 1), k, maxArea, center, rnd, out, budget)) {
            return null;
        }
        out.sort(BY_Z1_THEN_X1);
        return out;
    }

    private static boolean splitTile(Rect r, int k, int maxArea, int center, Random rnd,
                                     List<Rect> out, int[] budget) {
        if (budget[0]-- <= 0) {
            return false;
        }
        if (k == 1) {
            if (r.area() < MIN_AREA || r.area() > maxArea) {
                return false;
            }
            out.add(r);
            return true;
        }
        // 收集可行切法（无缝隙 + 不切开中心十字 + 面积上下限）
        List<int[]> cuts = new ArrayList<>();
        for (int axis = 0; axis < 2; axis++) {
            int len = axis == 0 ? r.w() : r.h();
            for (int cut = MIN_SIDE; cut <= len - MIN_SIDE; cut++) {
                int lineEnd = (axis == 0 ? r.x1() : r.z1()) + cut - 1;
                if (lineEnd == center - 1 || lineEnd == center) {
                    continue; // 不能把中心格与四邻切开
                }
                int leftArea = axis == 0 ? cut * r.h() : r.w() * cut;
                int rightArea = r.w() * r.h() - leftArea;
                for (int kl = 1; kl < k; kl++) {
                    int kr = k - kl;
                    // 每块下限 MIN_AREA、上限 maxArea → 子树总量边界
                    if (leftArea >= MIN_AREA * kl && leftArea <= maxArea * kl
                            && rightArea >= MIN_AREA * kr && rightArea <= maxArea * kr) {
                        cuts.add(new int[] { axis, cut, kl });
                    }
                }
            }
        }
        shuffle(cuts, rnd);
        for (int[] c : cuts) {
            Rect a;
            Rect b;
            if (c[0] == 0) {
                a = new Rect(r.x1(), r.z1(), r.x1() + c[1] - 1, r.z2());
                b = new Rect(r.x1() + c[1], r.z1(), r.x2(), r.z2());
            } else {
                a = new Rect(r.x1(), r.z1(), r.x2(), r.z1() + c[1] - 1);
                b = new Rect(r.x1(), r.z1() + c[1], r.x2(), r.z2());
            }
            int save = out.size();
            if (splitTile(a, c[2], maxArea, center, rnd, out, budget)
                    && splitTile(b, k - c[2], maxArea, center, rnd, out, budget)) {
                return true;
            }
            while (out.size() > save) {
                out.remove(out.size() - 1);
            }
        }
        return false;
    }

    /** 中心十字（中心格+四邻）是否被 r 碰到（spawn 专属，其他区域不得沾染） */
    private static boolean touchesPlus(Rect r, int center) {
        return r.contains(center, center) || r.contains(center - 1, center) || r.contains(center + 1, center)
                || r.contains(center, center - 1) || r.contains(center, center + 1);
    }

    /**
     * 自由矩形打包：spawn 区必须含中心十字；其余区随机尺寸随机落位，
     * 与已放区域留 ≥1 单元格缝、不碰中心十字、面积上下限内。
     * 多轮重启；全部失败返回 null（调用方回退 guillotine）。
     */
    private static List<Rect> pack(int n, int k, int maxArea, int center, Random rnd) {
        for (int restart = 0; restart < 240; restart++) {
            List<Rect> placed = new ArrayList<>(k);
            // ---- spawn 区：含中心十字 ----
            Rect spawn = null;
            for (int t = 0; t < 200 && spawn == null; t++) {
                int w = MIN_SIDE + rnd.nextInt(Math.max(1, n - MIN_SIDE + 1));
                int h = MIN_SIDE + rnd.nextInt(Math.max(1, n - MIN_SIDE + 1));
                if ((long) w * h > maxArea || w * h < MIN_AREA) {
                    continue;
                }
                int loX = Math.max(0, center + 2 - w);   // sx ≤ center-1 且 sx+w-1 ≥ center+1
                int hiX = Math.min(n - w, center - 1);
                int loZ = Math.max(0, center + 2 - h);
                int hiZ = Math.min(n - h, center - 1);
                if (loX > hiX || loZ > hiZ) {
                    continue;
                }
                int sx = loX + rnd.nextInt(hiX - loX + 1);
                int sz = loZ + rnd.nextInt(hiZ - loZ + 1);
                spawn = new Rect(sx, sz, sx + w - 1, sz + h - 1);
            }
            if (spawn == null) {
                continue;
            }
            placed.add(spawn);
            boolean ok = true;
            for (int i = 1; i < k && ok; i++) {
                Rect r = null;
                int bestScore = Integer.MAX_VALUE;
                for (int t = 0; t < 500; t++) {
                    int w = MIN_SIDE + rnd.nextInt(n - MIN_SIDE + 1);
                    int h = MIN_SIDE + rnd.nextInt(n - MIN_SIDE + 1);
                    if ((long) w * h > maxArea || w * h < MIN_AREA) {
                        continue;
                    }
                    int x = rnd.nextInt(n - w + 1);
                    int z = rnd.nextInt(n - h + 1);
                    Rect c = new Rect(x, z, x + w - 1, z + h - 1);
                    if (touchesPlus(c, center)) {
                        continue;
                    }
                    boolean free = true;
                    int score = 0; // 与已放区域的最宽轴向缝（≥1）；取最紧者
                    for (Rect p : placed) {
                        boolean overlap = !(c.x2() < p.x1() || p.x2() < c.x1()
                                || c.z2() < p.z1() || p.z2() < c.z1());
                        int gx = Math.max(0, Math.max(p.x1() - c.x2() - 1, c.x1() - p.x2() - 1));
                        int gz = Math.max(0, Math.max(p.z1() - c.z2() - 1, c.z1() - p.z2() - 1));
                        if (overlap) {
                            free = false; // 只禁重叠：允许 0 缝紧邻（分隔=格子间 1 格墙线，视觉 1 格厚）
                            break;
                        }
                        score = Math.max(score, Math.max(gx, gz));
                    }
                    if (!free) {
                        continue;
                    }
                    if (score < bestScore) {
                        bestScore = score;
                        r = c;
                        if (score <= 2) {
                            break; // 够紧就收手
                        }
                    }
                }
                if (r == null) {
                    ok = false;
                } else {
                    placed.add(r);
                }
            }
            if (ok) {
                inflate(placed, n, maxArea, center, rnd);
                placed.sort(BY_Z1_THEN_X1);
                return placed;
            }
        }
        return null;
    }

    /** rnd == null 表示确定性候选顺序（兜底）。搜到解返回叶子列表，否则返回 null。 */
    private static List<Rect> search(Rect root, int k, int maxArea, int center, Random rnd, int budget) {
        int[] left = { budget };
        List<Rect> out = new ArrayList<>(k);
        return split(root, k, maxArea, center, rnd, left, out) ? out : null;
    }

    /** 递归直切：把 r 切成 count 个区域，结果追加到 out。 */
    private static boolean split(Rect r, int count, int maxArea, int center, Random rnd,
                                 int[] budget, List<Rect> out) {
        if (budget[0]-- <= 0) {
            return false; // 预算耗尽：当作本支失败，交给上一层换候选（最终可能整体转兜底）
        }
        if (count == 1) {
            if (!leafOk(r, maxArea, center)) {
                return false;
            }
            out.add(r);
            return true;
        }
        List<int[]> cands = candidates(r, count, maxArea, center);
        if (rnd != null) {
            shuffle(cands, rnd);
        }
        cands.sort(BY_BALANCE); // 稳定排序：均衡切分优先，随机次序只在并列里生效
        for (int[] cd : cands) {
            Rect a;
            Rect b;
            if (cd[0] == 0) { // 竖直切：缝隙是 cd[1] 起的 cd[2] 列
                a = new Rect(r.x1(), r.z1(), cd[1] - 1, r.z2());
                b = new Rect(cd[1] + cd[2], r.z1(), r.x2(), r.z2());
            } else { // 水平切
                a = new Rect(r.x1(), r.z1(), r.x2(), cd[1] - 1);
                b = new Rect(r.x1(), cd[1] + cd[2], r.x2(), r.z2());
            }
            List<Rect> sub = new ArrayList<>(count);
            if (split(a, cd[3], maxArea, center, rnd, budget, sub)
                    && split(b, count - cd[3], maxArea, center, rnd, budget, sub)) {
                out.addAll(sub);
                return true;
            }
        }
        return false;
    }

    /**
     * 枚举 r 的全部合法切法：{axis, gapStart, gapWidth, countA, balance}。
     * axis 0 = 竖直（缝隙占若干列）、1 = 水平（缝隙占若干行）。
     */
    private static List<int[]> candidates(Rect r, int count, int maxArea, int center) {
        List<int[]> cands = new ArrayList<>();
        boolean centerIn = r.contains(center, center);
        for (int axis = 0; axis < 2; axis++) {
            int len = (axis == 0) ? r.w() : r.h();
            int lo = (axis == 0) ? r.x1() : r.z1();
            int other = (axis == 0) ? r.h() : r.w();
            for (int gap : GAP_CHOICES) {
                // 缝隙左右各至少留 MIN_SIDE 列/行
                for (int gs = lo + MIN_SIDE; gs + gap - 1 <= lo + len - 1 - MIN_SIDE; gs++) {
                    if (centerIn && gapHitsPlus(gs, gap, center)) {
                        continue; // 缝隙不能吃掉中心格或它的四邻，否则 spawn 区域做不出十字
                    }
                    int la = gs - lo;                 // 前一块沿切向的长度
                    int lb = lo + len - (gs + gap);   // 后一块沿切向的长度
                    for (int ca = 1; ca < count; ca++) {
                        int cb = count - ca;
                        if (!canHold(la, other, ca, maxArea) || !canHold(lb, other, cb, maxArea)) {
                            continue;
                        }
                        cands.add(new int[]{axis, gs, gap, ca, Math.abs(ca - cb)});
                    }
                }
            }
        }
        return cands;
    }

    /** 必要可行性剪枝：side×other 的矩形能否装下 count 个区域（不保证充分，交给 DFS）。 */
    private static boolean canHold(int side, int other, int count, int maxArea) {
        if (side < MIN_SIDE || other < MIN_SIDE) {
            return false;
        }
        long area = (long) side * other;
        if (area < (long) count * MIN_AREA) {
            return false; // 总面积不够
        }
        if (count == 1) {
            return area <= maxArea; // 单区域还得压得住 45% 上限
        }
        if (area > (long) count * maxArea) {
            return false; // 就算全切开也会有区域超上限
        }
        // 至少一个方向能再切一刀（两块 + 1 缝隙）
        return side >= 2 * MIN_SIDE + 1 || other >= 2 * MIN_SIDE + 1;
    }

    /** 缝隙 [gs, gs+gap-1] 是否压在中心格或它的四邻所在的那一行/列上。 */
    private static boolean gapHitsPlus(int gs, int gap, int center) {
        for (int i = 0; i < gap; i++) {
            int p = gs + i;
            if (p >= center - 1 && p <= center + 1) {
                return true;
            }
        }
        return false;
    }

    /** 叶子（= 一个区域）是否合法：边长、面积上下限、含中心格时必须连四邻一起吃下。 */
    private static boolean leafOk(Rect r, int maxArea, int center) {
        if (r.w() < MIN_SIDE || r.h() < MIN_SIDE) {
            return false;
        }
        int area = r.area();
        if (area < MIN_AREA || area > maxArea) {
            return false;
        }
        return !r.contains(center, center) || containsPlus(r, center);
    }

    /** 矩形是否同时包含中心格与它的四邻。 */
    static boolean containsPlus(Rect r, int center) {
        return r.contains(center - 1, center) && r.contains(center + 1, center)
                && r.contains(center, center - 1) && r.contains(center, center + 1);
    }

    private static void shuffle(List<int[]> list, Random rnd) {
        for (int i = list.size() - 1; i > 0; i--) {
            int j = rnd.nextInt(i + 1);
            int[] tmp = list.get(i);
            list.set(i, list.get(j));
            list.set(j, tmp);
        }
    }
}
