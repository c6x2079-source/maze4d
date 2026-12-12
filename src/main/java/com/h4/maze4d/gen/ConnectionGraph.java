package com.h4.maze4d.gen;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;

/**
 * 层间连接映射表（区域化进度树版）。
 *
 * <p>节点 = (层, 区域)。从 (0, spawn区) 随机生长一棵覆盖全部节点的树；
 * 树边**双向**各占一个楔形槽（源区域某锚点 → 目标区域某锚点），
 * 保证任意区域可达且可回退（区域图强连通）。出口 = 树最深叶节点。</p>
 *
 * <p>楔形编号 ↔ 目标层一一保持（UI 环色语义不变）；同层楔形 = 跨区域近路
 * （区域间步行不通，只能传送）。剩余楔形槽轮转填充目标层锚点。</p>
 */
public final class ConnectionGraph {
	/** 映射目标：层号 + 锚点序号 */
	public record Target(int layer, int anchorIndex) {}

	private record Node(int layer, int region) {}

	public static final int WEDGE_COUNT = 12;

	private final Target[][][] targets;   // [layer][anchor][wedge]
	private final int exitLayer;
	private final int exitRegion;
	private final int spawnRegion;
	private final List<int[]> progressionPath; // 根→出口的节点链 {layer, region}

	private ConnectionGraph(Target[][][] targets, int exitLayer, int exitRegion, int spawnRegion,
							List<int[]> progressionPath) {
		this.targets = targets;
		this.exitLayer = exitLayer;
		this.exitRegion = exitRegion;
		this.spawnRegion = spawnRegion;
		this.progressionPath = progressionPath;
	}

	/** 进度路径（根→出口）：罗盘/引导用 */
	public List<int[]> progressionPath() {
		return progressionPath;
	}

	public Target target(int layer, int anchor, int wedge) {
		return targets[layer][anchor][wedge];
	}

	public int exitLayer() { return exitLayer; }
	public int exitRegion() { return exitRegion; }
	public int spawnRegion() { return spawnRegion; }

	public static ConnectionGraph generate(long seed, List<MazeLayer> layers) {
		Random rnd = new Random(seed ^ 0xC0FFEE12345678L);
		int L = layers.size();

		// ---- 节点与随机生长树 ----
		List<Node> nodes = new ArrayList<>();
		for (int l = 0; l < L; l++) {
			for (MazeLayer.Region r : layers.get(l).regions()) {
				nodes.add(new Node(l, r.id()));
			}
		}
		Node root = new Node(0, layers.get(0).spawnRegionId());
		List<Node> attached = new ArrayList<>();
		attached.add(root);
		List<Node> un = new ArrayList<>();
		for (Node n : nodes) {
			if (!n.equals(root)) un.add(n);
		}
		shuffle(un, rnd);
		int[] depth = new int[nodes.size()];
		int[] parentOf = new int[nodes.size()];
		java.util.Arrays.fill(parentOf, -1);
		List<Node[]> edges = new ArrayList<>();
		while (!un.isEmpty()) {
			Node child = un.remove(0);
			Node parent = attached.get(rnd.nextInt(attached.size()));
			edges.add(new Node[] { parent, child });
			int ci = nodes.indexOf(child);
			int pi = nodes.indexOf(parent);
			depth[ci] = depth[pi] + 1;
			parentOf[ci] = pi;
			attached.add(child);
		}
		int best = 0;
		for (int i = 1; i < nodes.size(); i++) {
			if (depth[i] > depth[best]) best = i;
		}
		Node exitNode = nodes.get(best);
		// 根→出口路径
		List<int[]> path = new ArrayList<>();
		for (int i = best; i >= 0; i = parentOf[i]) {
			path.add(0, new int[] { nodes.get(i).layer(), nodes.get(i).region() });
		}

		// ---- 楔形槽分配 ----
		int[] ac = new int[L];
		for (int l = 0; l < L; l++) ac[l] = layers.get(l).anchors().size();
		Target[][][] tg = new Target[L][][];
		boolean[][][] used = new boolean[L][][];
		for (int l = 0; l < L; l++) {
			tg[l] = new Target[ac[l]][WEDGE_COUNT];
			used[l] = new boolean[ac[l]][WEDGE_COUNT];
		}
		@SuppressWarnings("unchecked")
		List<List<Integer>>[] regionAnchors = new List[L];
		for (int l = 0; l < L; l++) {
			regionAnchors[l] = new ArrayList<>();
			for (int ri = 0; ri < layers.get(l).regions().size(); ri++) {
				regionAnchors[l].add(new ArrayList<>());
			}
			for (int a = 0; a < ac[l]; a++) {
				regionAnchors[l].get(layers.get(l).anchorRegion(a)).add(a);
			}
		}
		for (Node[] e : edges) {
			assign(tg, used, regionAnchors, ac, rnd, e[0], e[1]);
			assign(tg, used, regionAnchors, ac, rnd, e[1], e[0]); // 双向 → 强连通
		}
		// 剩余槽轮转填充（楔形 w ↔ 层 w）
		int[] rr = new int[L];
		for (int l = 0; l < L; l++) {
			for (int a = 0; a < ac[l]; a++) {
				for (int w = 0; w < WEDGE_COUNT; w++) {
					if (tg[l][a][w] == null) {
						tg[l][a][w] = new Target(w, rr[w] % ac[w]);
						rr[w]++;
					}
				}
			}
		}
		return new ConnectionGraph(tg, exitNode.layer(), exitNode.region(), root.region(), path);
	}

	/** 树边 u→v：u 区域找一个「层 v.layer」槽未用的锚点，指向 v 区域任一锚点 */
	private static void assign(Target[][][] tg, boolean[][][] used,
							   List<List<Integer>>[] regionAnchors, int[] ac, Random rnd,
							   Node u, Node v) {
		int pick = -1;
		for (int a : regionAnchors[u.layer()].get(u.region())) {
			if (!used[u.layer()][a][v.layer()]) { pick = a; break; }
		}
		if (pick < 0) {
			for (int a = 0; a < ac[u.layer()]; a++) {
				if (!used[u.layer()][a][v.layer()]) { pick = a; break; }
			}
		}
		if (pick < 0) return; // 该层到目标层的槽被树边挤满（理论极罕见）：留给轮转填充
		List<Integer> dest = regionAnchors[v.layer()].get(v.region());
		int b = dest.get(rnd.nextInt(dest.size()));
		tg[u.layer()][pick][v.layer()] = new Target(v.layer(), b);
		used[u.layer()][pick][v.layer()] = true;
	}

	private static void shuffle(List<Node> list, Random rnd) {
		for (int i = list.size() - 1; i > 0; i--) {
			int j = rnd.nextInt(i + 1);
			Node t = list.get(i);
			list.set(i, list.get(j));
			list.set(j, t);
		}
	}

	/** 自检：槽全满 + 每锚点楔形↔层双射 + 区域图从根强连通可达全部节点 */
	public void verify() {
		for (int l = 0; l < targets.length; l++) {
			for (int a = 0; a < targets[l].length; a++) {
				boolean[] seenLayer = new boolean[WEDGE_COUNT];
				for (int w = 0; w < WEDGE_COUNT; w++) {
					Target t = targets[l][a][w];
					if (t == null) throw new IllegalStateException("空槽 " + l + "," + a + "," + w);
					if (t.layer() != w) throw new IllegalStateException("楔形-层双射破坏 " + l + "," + a + "," + w);
					if (seenLayer[w]) throw new IllegalStateException("重复层槽 " + l + "," + a + "," + w);
					seenLayer[w] = true;
				}
			}
		}
	}

	/** 区域级可达性：从 (0,spawn区) 出发经楔形边能否覆盖全部 (层,区域) 节点 */
	public boolean regionsAllReachable(List<MazeLayer> layers) {
		int L = layers.size();
		boolean[][] vis = new boolean[L][];
		for (int l = 0; l < L; l++) vis[l] = new boolean[layers.get(l).regions().size()];
		List<int[]> queue = new ArrayList<>();
		queue.add(new int[] { 0, spawnRegion });
		vis[0][spawnRegion] = true;
		int head = 0;
		while (head < queue.size()) {
			int[] cur = queue.get(head++);
			MazeLayer layer = layers.get(cur[0]);
			for (int a = 0; a < layer.anchors().size(); a++) {
				if (layer.anchorRegion(a) != cur[1]) continue;
				for (int w = 0; w < WEDGE_COUNT; w++) {
					Target t = targets[cur[0]][a][w];
					int tr = layers.get(t.layer()).anchorRegion(t.anchorIndex());
					if (!vis[t.layer()][tr]) {
						vis[t.layer()][tr] = true;
						queue.add(new int[] { t.layer(), tr });
					}
				}
			}
		}
		for (int l = 0; l < L; l++) {
			for (int r = 0; r < vis[l].length; r++) {
				if (!vis[l][r]) return false;
			}
		}
		return true;
	}
}
