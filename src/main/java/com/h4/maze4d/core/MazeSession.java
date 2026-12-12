package com.h4.maze4d.core;

import com.h4.maze4d.gen.Anchor;
import com.h4.maze4d.gen.ConnectionGraph;
import com.h4.maze4d.gen.MazeGen;
import com.h4.maze4d.gen.MazeLayer;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 一次迷宫会话的运行时状态（每个维度一份）。
 * 持有全部 12 层迷宫数据、层间连接映射表、足迹/完成度/链接记录与难度模式。
 * 落盘见 Maze4DState（12 层与映射表由 seed 确定性重建，不落盘）。
 */
public class MazeSession {
	public static final int LAYER_COUNT = 12;

	/** 难度模式 */
	public enum Mode { EASY, HARD }

	/** 传送链接记录（简单模式连线色 + 图鉴色例） */
	public record Link(int fromLayer, int fromAnchor, int wedge, int toLayer, int toAnchor, int colorIdx) {}

	public static final com.mojang.serialization.Codec<Link> LINK_CODEC =
			com.mojang.serialization.codecs.RecordCodecBuilder.create(inst -> inst.group(
					com.mojang.serialization.Codec.INT.fieldOf("fl").forGetter(Link::fromLayer),
					com.mojang.serialization.Codec.INT.fieldOf("fa").forGetter(Link::fromAnchor),
					com.mojang.serialization.Codec.INT.fieldOf("w").forGetter(Link::wedge),
					com.mojang.serialization.Codec.INT.fieldOf("tl").forGetter(Link::toLayer),
					com.mojang.serialization.Codec.INT.fieldOf("ta").forGetter(Link::toAnchor),
					com.mojang.serialization.Codec.INT.fieldOf("c").forGetter(Link::colorIdx)
			).apply(inst, Link::new));

	/** 连线色调色板（12 色） */
	public static final int[] LINK_COLORS = {
			0xFF5555, 0xFFAA00, 0xFFFF55, 0x55FF55, 0x55FFFF, 0x5555FF,
			0xAA55FF, 0xFF55AA, 0xAAFFAA, 0xFFAAFF, 0xAAAAFF, 0xFF8855,
	};

	private static final Map<ResourceKey<Level>, MazeSession> SESSIONS = new HashMap<>();

	public final ResourceKey<Level> dimension;
	public final int size;      // 平台边长（方块）：34/46/64/82/94/112
	public final int minX;      // 平台西北角方块坐标
	public final int minZ;
	public final int platformY; // 地板所在 Y
	public final long seed;
	public int currentLayer;    // 当前实体化的层号 0..11
	public final Mode mode;     // 难度（生成时选定）
	public boolean assistOn;    // 辅助 UI 开关（简单默认开；困难默认关，可开=作弊标记）
	public boolean assistUsed;  // 困难模式下是否打开过辅助

	/** 玩家进入前的位置（逃生用），可为 null */
	public Vec3 returnPos;
	public ResourceKey<Level> returnDim;

	/** 通关出口所在层（进度树最深叶，由映射表决定） */
	public int exitLayer;
	/** 出口层内的出口区域 id */
	public int exitRegion;
	/** 本局是否已通关 */
	public boolean solved;
	/** 宝藏提示节流时间戳 */
	public long lastTreasureMsgMs;
	/** 本局开始时间（enter 时重置） */
	public long runStartMs;
	/** 本局到访过的层 */
	public final Set<Integer> visitedLayers = new LinkedHashSet<>();

	/** 每层足迹位图（size*size bit，按 1024 上限用 16 long；size>32 时按需扩展） */
	private final long[][] visited = new long[LAYER_COUNT][];
	/** 每层「视线见过」位图（迷雾揭示基准：射线可达即记录） */
	private final long[][] seen = new long[LAYER_COUNT][];
	/** 每层最近 4 格足迹环（地图绿迹滑动窗口；完整足迹仍用 visited 判完成） */
	private final int[][] trail = new int[LAYER_COUNT][4];
	private final int[] trailHead = new int[LAYER_COUNT];
	private final int[] trailLen = new int[LAYER_COUNT];
	/** 已完成（踩满主区可达格）的层 */
	public final Set<Integer> completedLayers = new LinkedHashSet<>();
	/** 已完成区域：key = layer*16+region */
	public final Set<Long> completedRegions = new LinkedHashSet<>();
	/** 有过足迹的区域：key = layer*16+region（图鉴揭示该区锚点用） */
	public final Set<Long> visitedRegions = new LinkedHashSet<>();
	/** 已使用的传送链接 */
	public final List<Link> links = new ArrayList<>();

	/** B 路线：邻层副本（-1 = 无；A=+X 下一层，B=-X 上一层；copyOffsetY 共用） */
	public int copyLayer = -1;
	public int copyLayerB = -1;
	public int copyOffsetX = 0;
	public int copyOffsetY = 0;
	public int copyOffsetZ = 0;

	/** 主区可达格缓存（完成判定用）：key = layer*16+region */
	private final Map<Long, long[]> reachableCache = new HashMap<>();
	/** 各层出口格缓存（已退役：金块改区域制，见 goldCells） */
	private final Map<Integer, List<int[]>> goldCache = new HashMap<>();

	/** 全部 12 层迷宫（错位生成） */
	private final List<MazeLayer> layers;
	/** 层间连接映射表 */
	private final ConnectionGraph graph;

	public MazeSession(ResourceKey<Level> dimension, int size, int minX, int minZ, int platformY, long seed, Mode mode) {
		this.dimension = dimension;
		this.size = size;
		this.minX = minX;
		this.minZ = minZ;
		this.platformY = platformY;
		this.seed = seed;
		this.currentLayer = 0;
		this.mode = mode;
		this.assistOn = (mode == Mode.EASY);
		int words = (size * size + 63) / 64;
		for (int i = 0; i < LAYER_COUNT; i++) {
			visited[i] = new long[words];
			seen[i] = new long[words];
		}

		// 逐层生成，锚点错位：每层的锚点避开之前所有层已占用的坐标
		this.layers = new ArrayList<>(LAYER_COUNT);
		Set<Long> forbidden = new HashSet<>();
		for (int i = 0; i < LAYER_COUNT; i++) {
			MazeLayer layer = MazeGen.generate(seed, i, size, PlatformBuilder.CORRIDOR_WIDTH, forbidden);
			layers.add(layer);
			for (Anchor a : layer.anchors()) {
				forbidden.add(MazeGen.anchorKey(a.x(), a.z()));
			}
		}
		this.graph = ConnectionGraph.generate(seed, layers);
		// 出口 = 进度树最深叶（层+区域）
		this.exitLayer = graph.exitLayer();
		this.exitRegion = graph.exitRegion();
	}

	public static MazeSession get(ServerLevel level) {
		MazeSession s = SESSIONS.get(level.dimension());
		if (s == null) {
			// 尝试从落盘数据恢复（重启后 12 层与映射表由 seed 确定性重建）
			Maze4DState st = level.getDataStorage().get(Maze4DState.TYPE);
			if (st != null && st.valid && MazeGen.isSupportedSize(st.size)) {
				s = new MazeSession(level.dimension(), st.size, st.minX, st.minZ, st.platformY, st.seed,
						"hard".equals(st.mode) ? Mode.HARD : Mode.EASY);
				s.currentLayer = st.currentLayer;
				s.assistUsed = st.assistUsed;
				s.assistOn = st.assistOn;
				for (int i = 0; i < LAYER_COUNT && i < st.visited.size(); i++) {
					long[] src = st.visited.get(i);
					System.arraycopy(src, 0, s.visited[i], 0, Math.min(src.length, s.visited[i].length));
				}
				for (int i = 0; i < LAYER_COUNT && i < st.seen.size(); i++) {
					long[] src = st.seen.get(i);
					System.arraycopy(src, 0, s.seen[i], 0, Math.min(src.length, s.seen[i].length));
				}
				for (Integer v : st.completed) {
					s.completedRegions.add(v.longValue());
				}
				for (int i = 0; i < LAYER_COUNT; i++) {
					if (s.layerRegionsComplete(i)) s.completedLayers.add(i);
				}
				s.links.addAll(st.links);
				s.exitLayer = st.exitLayer / 16;
				s.exitRegion = st.exitLayer % 16;
				if (st.ret != null && st.ret.has()) {
					s.returnPos = new Vec3(st.ret.x(), st.ret.y(), st.ret.z());
					s.returnDim = ResourceKey.create(net.minecraft.core.registries.Registries.DIMENSION,
							net.minecraft.resources.Identifier.parse(st.ret.dim()));
				}
				SESSIONS.put(level.dimension(), s);
			}
		}
		return s;
	}

	/** 仅查内存，不触发落盘加载（渲染线程用） */
	public static MazeSession peek(ServerLevel level) {
		return SESSIONS.get(level.dimension());
	}

	public static void put(ServerLevel level, MazeSession session) {
		SESSIONS.put(level.dimension(), session);
		persist(level, session);
	}

	/** 会话字段变化后落盘 */
	public static void persist(ServerLevel level, MazeSession session) {
		Maze4DState st = level.getDataStorage().computeIfAbsent(Maze4DState.TYPE);
		st.loadFrom(session);
		st.setDirty();
	}

	public static void remove(ServerLevel level) {
		SESSIONS.remove(level.dimension());
		Maze4DState st = level.getDataStorage().get(Maze4DState.TYPE);
		if (st != null && st.valid) {
			st.valid = false;
			st.setDirty();
		}
	}

	public MazeLayer layer(int layerIndex) {
		return layers.get(layerIndex);
	}

	public ConnectionGraph graph() {
		return graph;
	}

	/** 玩家出生点 = 第 0 层中央锚点 */
	public int spawnX() { return layers.get(0).spawnX(); }
	public int spawnZ() { return layers.get(0).spawnZ(); }

	public double centerX() { return minX + size / 2.0; }
	public double centerZ() { return minZ + size / 2.0; }

	/** 按局部坐标找玩家所站的锚点（容差 2 格），返回锚点序号，找不到返回 -1 */
	public int anchorAt(int localX, int localZ) {
		List<Anchor> anchors = layer(currentLayer).anchors();
		for (int i = 0; i < anchors.size(); i++) {
			Anchor a = anchors.get(i);
			if (localX >= a.x() - 2 && localX <= a.x() + 3 && localZ >= a.z() - 2 && localZ <= a.z() + 3) {
				return i;
			}
		}
		return -1;
	}

	/** 某层金块表：{x, z, kind}，kind 1=通关出口金块、2=进度站/宝藏金块（配箱）；
	 *  放置条件：出口区 / 进度路径节点 / 宝藏掷中 */
	public List<int[]> goldCells(int layerIndex) {
		return goldCache.computeIfAbsent(layerIndex, i -> {
			List<int[]> out = new ArrayList<>();
			for (MazeLayer.Region r : layer(i).regions()) {
				boolean isExit = (i == exitLayer && r.id() == exitRegion);
				boolean onPath = isPathNode(i, r.id());
				if (isExit || onPath || r.hasTreasure()) {
					out.add(new int[] { r.goldX(), r.goldZ(), isExit ? 1 : 2 });
				}
			}
			return out;
		});
	}

	/** 是否进度路径节点（根→出口链上） */
	public boolean isPathNode(int layerIndex, int region) {
		for (int[] n : graph.progressionPath()) {
			if (n[0] == layerIndex && n[1] == region) return true;
		}
		return false;
	}

	/** 罗盘目标方块坐标：当前进度节点在本层 → 其金块；跨层 → 本层能传过去的锚点 */
	public net.minecraft.core.BlockPos compassTargetBlock() {
		List<int[]> path = graph.progressionPath();
		int idx = progressIndex();
		int[] node = path.get(idx);
		if (node[0] == currentLayer) {
			MazeLayer.Region r = layer(node[0]).regions().get(node[1]);
			return new net.minecraft.core.BlockPos(minX + r.goldX() + 1, platformY + 1, minZ + r.goldZ() + 1);
		}
		MazeLayer cur = layer(currentLayer);
		for (int a = 0; a < cur.anchors().size(); a++) {
			for (int w = 0; w < 12; w++) {
				ConnectionGraph.Target t = graph.target(currentLayer, a, w);
				if (t.layer() == node[0] && layer(node[0]).anchorRegion(t.anchorIndex()) == node[1]) {
					Anchor an = cur.anchors().get(a);
					return new net.minecraft.core.BlockPos(minX + an.x() + 1, platformY + 1, minZ + an.z() + 1);
				}
			}
		}
		return new net.minecraft.core.BlockPos(minX + size / 2, platformY + 1, minZ + size / 2);
	}

	/** 当前进度目标节点索引：路径上第一个金块未踩过的节点 */
	public int progressIndex() {
		List<int[]> path = graph.progressionPath();
		for (int i = 0; i < path.size(); i++) {
			int[] n = path.get(i);
			MazeLayer.Region r = layer(n[0]).regions().get(n[1]);
			if (!isVisited(n[0], r.goldX(), r.goldZ())) return i;
		}
		return path.size() - 1;
	}

	/** 通关出口金块位置 {x,z}（仅出口层有意义） */
	public int[] exitGold() {
		for (int[] g : goldCells(exitLayer)) {
			if (g[2] == 1) return g;
		}
		return new int[] { -1, -1 };
	}

	/** 某层某格金块种类：0 无、1 出口、2 宝藏 */
	public int goldAt(int layerIndex, int x, int z) {
		for (int[] g : goldCells(layerIndex)) {
			if (g[0] == x && g[1] == z) return g[2];
		}
		return 0;
	}

	// ---------------------------------------------------------------- 足迹与完成度

	/** 记录足迹；返回 0=无、1=区域刚完成、2=整层刚完成 */
	public int markVisited(int layerIndex, int x, int z) {
		int id = z * size + x;
		long[] bits = visited[layerIndex];
		int w = id >> 6, b = id & 63;
		if ((bits[w] & (1L << b)) != 0) {
			return 0;
		}
		bits[w] |= (1L << b);
		// 滑动窗口绿迹：最近 4 格
		int h = trailHead[layerIndex];
		trail[layerIndex][h] = id;
		trailHead[layerIndex] = (h + 1) & 3;
		if (trailLen[layerIndex] < 4) trailLen[layerIndex]++;
		int region = layer(layerIndex).regionOfBlock(x, z);
		if (region < 0) return 0;
		long key = (long) layerIndex * 16 + region;
		visitedRegions.add(key);
		if (completedRegions.contains(key)) return 0;
		long[] walk = regionWalkable(layerIndex, region);
		for (int i = 0; i < walk.length; i++) {
			if ((walk[i] & ~bits[i]) != 0) {
				return 0;
			}
		}
		completedRegions.add(key);
		if (layerRegionsComplete(layerIndex)) {
			completedLayers.add(layerIndex);
			return 2;
		}
		return 1;
	}

	/** 该区域是否有过足迹 */
	public boolean regionVisited(int layerIndex, int region) {
		return visitedRegions.contains((long) layerIndex * 16 + region);
	}

	/** 该层所有区域是否都已完成 */
	public boolean layerRegionsComplete(int layerIndex) {
		for (MazeLayer.Region r : layer(layerIndex).regions()) {
			if (!completedRegions.contains((long) layerIndex * 16 + r.id())) return false;
		}
		return true;
	}

	public boolean isVisited(int layerIndex, int x, int z) {
		int id = z * size + x;
		return (visited[layerIndex][id >> 6] & (1L << (id & 63))) != 0;
	}

	/** 是否属于「最近 4 格」绿迹窗口（地图显示用） */
	public boolean isTrail(int layerIndex, int x, int z) {
		int id = z * size + x;
		int[] ring = trail[layerIndex];
		for (int i = 0; i < trailLen[layerIndex]; i++) {
			if (ring[i] == id) return true;
		}
		return false;
	}

	/** 该层是否有任意足迹 */
	public boolean anyVisited(int layerIndex) {
		for (long w : visited[layerIndex]) {
			if (w != 0) return true;
		}
		return false;
	}

	public long[] visitedBits(int layerIndex) {
		return visited[layerIndex];
	}

	/** 视线揭示：记录一格为「见过」 */
	public void markSeen(int layerIndex, int x, int z) {
		int id = z * size + x;
		seen[layerIndex][id >> 6] |= 1L << (id & 63);
	}

	public boolean isSeen(int layerIndex, int x, int z) {
		if (x < 0 || z < 0 || x >= size || z >= size) return false;
		int id = z * size + x;
		return (seen[layerIndex][id >> 6] & (1L << (id & 63))) != 0;
	}

	/** 该层是否有任意视线记录 */
	public boolean anySeen(int layerIndex) {
		for (long w : seen[layerIndex]) {
			if (w != 0) return true;
		}
		return false;
	}

	public long[] seenBits(int layerIndex) {
		return seen[layerIndex];
	}

	/** 区域可走格位图（完成判定基准；排除该层金块旁的箱子格） */
	public long[] regionWalkable(int layerIndex, int region) {
		return reachableCache.computeIfAbsent((long) layerIndex * 16 + region, key -> {
			MazeLayer layer = layer(layerIndex);
			int sz = layer.size();
			MazeLayer.Region r = layer.regions().get(region);
			int words = (sz * sz + 63) / 64;
			long[] reach = new long[words];
			int bx1 = layer.blockOfCell(r.cellX1()), bz1 = layer.blockOfCell(r.cellZ1());
			int bx2 = layer.blockOfCell(r.cellX2()) + 2, bz2 = layer.blockOfCell(r.cellZ2()) + 2;
			for (int x = bx1; x < bx2; x++) {
				for (int z = bz1; z < bz2; z++) {
					if (x < 0 || z < 0 || x >= sz || z >= sz) continue;
					if (layer.isWall(x, z)) continue;
					if (layer.regionOfBlock(x, z) != region) continue;
					int cid = z * sz + x;
					reach[cid >> 6] |= 1L << (cid & 63);
				}
			}
			for (int[] g : goldCells(layerIndex)) {
				int[] cc = MazeExit.chestCell(layer, g);
				int cid = cc[1] * sz + cc[0];
				if (cid >= 0 && cid < sz * sz) reach[cid >> 6] &= ~(1L << (cid & 63));
			}
			return reach;
		});
	}

	/** 记录一次传送链接并分配颜色；同一起点楔形复用同色 */
	public Link recordLink(int fromLayer, int fromAnchor, int wedge, int toLayer, int toAnchor) {
		for (Link l : links) {
			if (l.fromLayer() == fromLayer && l.fromAnchor() == fromAnchor && l.wedge() == wedge) {
				return l;
			}
		}
		Link link = new Link(fromLayer, fromAnchor, wedge, toLayer, toAnchor, links.size() % LINK_COLORS.length);
		links.add(link);
		return link;
	}

	/** 查「从 (layer,anchor) 出发回到 (fromLayer,fromAnchor)」的楔形号（反向连线色用），无则 -1 */
	public int returnWedge(int layer, int anchor, int fromLayer, int fromAnchor) {
		for (int w = 0; w < 12; w++) {
			ConnectionGraph.Target t = graph.target(layer, anchor, w);
			if (t.layer() == fromLayer && t.anchorIndex() == fromAnchor) {
				return w;
			}
		}
		return -1;
	}

	public static MazeSession findAny(MinecraftServer server) {
		for (Map.Entry<ResourceKey<Level>, MazeSession> e : SESSIONS.entrySet()) {
			return e.getValue();
		}
		return null;
	}
}
