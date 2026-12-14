package com.h4.maze4d.client;

import com.h4.maze4d.core.MazeSession;
import com.h4.maze4d.Maze4DMod;
import com.h4.maze4d.core.PlatformBuilder;
import com.h4.maze4d.core.SelectionManager;
import com.h4.maze4d.compat.ClientGlue;
import com.h4.maze4d.gen.Anchor;
import com.h4.maze4d.gen.ConnectionGraph;
import com.h4.maze4d.gen.MazeLayer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.gizmos.DrawableGizmoPrimitives;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.gizmos.TextGizmo;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.phys.Vec3;

import java.util.List;

/**
 * 世界内视觉（原版 1.21.11 Gizmos 原语直写渲染缓冲，单人限定）：
 *  - 连线色标（简单模式或辅助 UI 开启时，常显）：用过的传送链接在出发锚点的楔形地扇
 *    与到达锚点的反向楔形地扇染同色——「这条通道两个口同色」，辅助记忆；
 *  - 四维视角内（武装时）：12 分割线 + 朝向指针 + 预览层悬浮文字。
 */
public final class MazeGhostRenderer {
	private static final double LINE_Y = 1.03;
	private static final double INNER = 2.2;
	private static final double OUTER = 12.0;
	private static final double POINTER_LEN = 13.0;
	private static final double LINK_INNER = 1.2;
	private static final double LINK_OUTER = 4.5;
	/** 超立方体每锚点旋转相位（变速不跳帧） */
	private static final java.util.Map<Long, double[]> HC_PHASE = new java.util.HashMap<>();
	private static long hcLastMs = -1;
	private static boolean hcArmedLast = false;
	private static long hcFadeStartMs = -1;
	/** 超立方体渲染耗时统计（每 600 个绘制帧打一条，便于跨版本横向对比） */
	private static long hcNanos;
	private static int hcFrames;
	private static int hcAnchors;

	private MazeGhostRenderer() {}

	public static void render(ClientGlue.SubmitCtx ctx) {
		Minecraft mc = Minecraft.getInstance();
		if (mc.player == null || mc.level == null) return;
		// F1「隐藏界面」状态位置各版本不同（Options.hideGui / gui.hud.isHidden），经 ClientGlue 归一
		if (ClientGlue.hudHidden()) return;
		MinecraftServer server = mc.getSingleplayerServer();
		if (server == null) return;
		ServerLevel sLevel = server.getLevel(mc.player.level().dimension());
		if (sLevel == null) return;
		MazeSession session = MazeSession.peek(sLevel);
		if (session == null) return;

		SelectionManager.ArmedState st = SelectionManager.armedState();
		boolean armed = st != null && st.player().equals(mc.player.getUUID());
		boolean assist = (session.mode == MazeSession.Mode.EASY) || session.assistOn;

		// 图元容器由各版本的上下文提供（26.1 与 26.2+ 的提交方式不同）
		DrawableGizmoPrimitives g = ctx.gizmos();

		// 界锚超立方体过渡：按 R = 迅速放大→消失→四维视角接管；取消 = 反向缩回淡入
		long nowMs0 = System.currentTimeMillis();
		if (armed != hcArmedLast) {
			hcArmedLast = armed;
			hcFadeStartMs = nowMs0;
		}
		double q = Math.max(0.0, Math.min(1.0, (nowMs0 - hcFadeStartMs) / 500.0));
		double hcAlpha;
		double hcScaleMul;
		boolean hcDraw = true;
		if (armed) {
			if (q >= 1.0) {
				hcDraw = false;
				hcAlpha = 0;
				hcScaleMul = 1;
			} else {
				hcScaleMul = 1.0 + 9.0 * q;                        // 放大到约 16 格（一个区块）
				hcAlpha = q < 0.7 ? 1.0 : 1.0 - (q - 0.7) / 0.3;   // 末段消失
			}
		} else {
			hcScaleMul = 1.0;                 // 取消武装：原大小线性淡入，不再巨块缩回
			hcAlpha = Math.min(1.0, q / 1.0); // 500ms 线性淡入
		}
		if (hcDraw && hcAlpha > 0.02) {
			long hc0 = System.nanoTime();
			addHypercubes(g, session, mc.player, hcAlpha, hcScaleMul);
			hcTick(System.nanoTime() - hc0);
		}

		if (assist) {
			addLinkMarks(g, session);
		}

		if (armed) {
			float yaw = SelectionManager.normalizeYaw(mc.player.getYRot());
			Anchor anchor = session.layer(st.layer()).anchors().get(st.anchorIndex());
			double ax = session.minX + anchor.x() + 1.0;
			double az = session.minZ + anchor.z() + 1.0;
			double ly = session.platformY + LINE_Y;

			// 12 楔形环装置（落点色 + 指针）；分割线与扇区全息已退役（光幕电梯门接管过渡表现）

			// 朝向指针
			Vec3 tip = polar(ax, az, POINTER_LEN, yaw, ly);
			g.addLine(new Vec3(ax, ly, az), tip, 0xFFFFFFFF, 4f);
			g.addPoint(tip, 0xFFFFFFFF, 6f);

			// 中心摘要
			String summary = "预览：第 %d 层 · %s".formatted(st.layer() + 1,
					PlatformBuilder.wallName(st.layer()));
			g.addText(new Vec3(ax, session.platformY + 4.8, az), summary,
					TextGizmo.Style.forColorAndCentered(0xFFFFFFFF).withScale(1.3f));
		}

		// 提交（各版本 API 不同，细节封装在 ClientGlue.SubmitCtx#submit）
		ctx.submit();
	}

	/**
	 * C 路线扇区全息：武装时，12 个楔形扇区各自的目标层（全轮盘映射）若与当前预览层不同，
	 * 就在该扇区角度范围内、半径 7 格内，把目标层的墙画成半透明墙壳全息（四侧竖面）。
	 * 本预览层由真实方块呈现，不画全息。性能：每层扫描 (2R)² 格，墙格才出 4 面片。
	 */
	private static void addSectorHolograms(DrawableGizmoPrimitives g, MazeSession session,
										   SelectionManager.ArmedState st) {
		MazeLayer preview = session.layer(st.layer());
		Anchor pa = preview.anchors().get(st.anchorIndex());
		double acx = pa.x() + 1.0, acz = pa.z() + 1.0;   // 锚点中心（局部格坐标）
		int R = 7;
		double y0 = session.platformY + 0.05;
		double y1 = session.platformY + 3.0;
		for (int w = 0; w < 12; w++) {
			ConnectionGraph.Target t = session.graph().target(st.originLayer(), st.originAnchor(), w);
			if (t.layer() == st.layer()) continue;
			MazeLayer L = session.layer(t.layer());
			int color = 0x2E000000 | (PlatformBuilder.wallColor(t.layer()) & 0xFFFFFF);
			double a0 = w * 30.0, a1 = a0 + 30.0;
			int x0 = (int) Math.max(0, acx - R), x1 = (int) Math.min(session.size - 1, acx + R);
			int z0 = (int) Math.max(0, acz - R), z1 = (int) Math.min(session.size - 1, acz + R);
			for (int x = x0; x <= x1; x++) {
				for (int z = z0; z <= z1; z++) {
					if (!L.isWall(x, z)) continue;
					double dx = x + 0.5 - acx, dz = z + 0.5 - acz;
					if (dx * dx + dz * dz > R * R) continue;
					double ang = SelectionManager.normalizeYaw((float) Math.toDegrees(Math.atan2(-dx, dz)));
					if (ang < a0 || ang >= a1) continue;
					double wx = session.minX + x, wz = session.minZ + z;
					// 四侧竖面墙壳
					g.addQuad(new Vec3(wx, y0, wz), new Vec3(wx + 1, y0, wz), new Vec3(wx + 1, y1, wz), new Vec3(wx, y1, wz), color);
					g.addQuad(new Vec3(wx, y0, wz + 1), new Vec3(wx + 1, y0, wz + 1), new Vec3(wx + 1, y1, wz + 1), new Vec3(wx, y1, wz + 1), color);
					g.addQuad(new Vec3(wx, y0, wz), new Vec3(wx, y0, wz + 1), new Vec3(wx, y1, wz + 1), new Vec3(wx, y1, wz), color);
					g.addQuad(new Vec3(wx + 1, y0, wz), new Vec3(wx + 1, y0, wz + 1), new Vec3(wx + 1, y1, wz + 1), new Vec3(wx + 1, y1, wz), color);
				}
			}
		}
	}

	/** 细方筒（共享截面框架版）：v1→v2，sideU/upU 为调用方给定的单位截面轴 → 分段关节连续 */
	private static void addTubeF(DrawableGizmoPrimitives g, Vec3 v1, Vec3 v2, int color,
								 double th, Vec3 sideU, Vec3 upU) {
		Vec3 side = sideU.scale(th);
		Vec3 up = upU.scale(th);
		Vec3 a1 = v1.add(side).subtract(up), a2 = v1.add(side).add(up);
		Vec3 a3 = v1.subtract(side).add(up), a4 = v1.subtract(side).subtract(up);
		Vec3 b1 = v2.add(side).subtract(up), b2 = v2.add(side).add(up);
		Vec3 b3 = v2.subtract(side).add(up), b4 = v2.subtract(side).subtract(up);
		g.addQuad(a1, a2, b2, b1, color);
		g.addQuad(a2, a3, b3, b2, color);
		g.addQuad(a3, a4, b4, b3, color);
		g.addQuad(a4, a1, b1, b4, color);
	}

	/**
	 * 界锚上方的四维超立方体（tesseract）线框：16 顶点 4D 双旋转（XW + YZ 面）→
	 * 透视投影到 3D → 32 条边画「外晕+亮芯」双色线；四组边（按旋转轴）白/青/品红/金交叉。
	 * 近处（站上去）放大放高，远处缩小；>28 格不画（性能+不剧透）。
	 */
	private static void addHypercubes(DrawableGizmoPrimitives g, MazeSession session,
									  net.minecraft.world.entity.player.Player player,
									  double alpha, double scaleMul) {
		MazeLayer layer = session.layer(session.currentLayer);
		long nowMs = System.currentTimeMillis();
		double nowSec = nowMs / 1000.0;
		double dt = hcLastMs < 0 ? 0.016 : Math.min(0.1, (nowMs - hcLastMs) / 1000.0);
		hcLastMs = nowMs;
		for (Anchor a : layer.anchors()) {
			double ax = session.minX + a.x() + 1.0;
			double az = session.minZ + a.z() + 1.0;
			double dist = Math.hypot(player.getX() - ax, player.getZ() - az);
			if (dist > 28) continue;
			// 距离分级 LOD：近处保留电弧分段与双层光晕，远处退化为单段单层。
			// 每个锚点满配是 32 边 × 4 段 × 2 层 × 4 面 = 1024 quad，28 格内最多十几个锚点，
			// 每帧上万 quad 是持续掉帧的主因，这里按可见度砍量。
			int segs = dist <= 9.0 ? 4 : (dist <= 18.0 ? 2 : 1);
			boolean halo = dist <= 18.0;
			hcAnchors++;
			// 尺寸恒定（最初测试认可的大小）× 过渡缩放；边粗另算
			double scale = 0.85 * scaleMul;
			// 高度恒定：界锚上方 2.3 格（第一帧的高度）
			double cy = session.platformY + 2.3;
			// 转速 = 距离的线性函数：站上(≤1.2格)×8 → 4.5 格外 ×1；放大过渡期间锁基础速防跳
			double u = Math.max(0.0, Math.min(1.0, (4.5 - dist) / (4.5 - 1.2)));
			double mult = scaleMul > 1.01 ? 1.0 : 1.0 + 7.0 * u;
			double[] ph = HC_PHASE.computeIfAbsent(((long) a.x() << 16) | (a.z() & 0xFFFF), k -> new double[2]);
			ph[0] += dt * 0.9 * mult;
			ph[1] += dt * 0.63 * mult;
			double a1 = ph[0] + a.x() * 0.35;
			double[][] p = new double[16][3];
			for (int i = 0; i < 16; i++) {
				double x = ((i & 1) != 0) ? 1 : -1;
				double y = ((i & 2) != 0) ? 1 : -1;
				double z = ((i & 4) != 0) ? 1 : -1;
				double w = ((i & 8) != 0) ? 1 : -1;
				// XW + ZW 同角双平面旋转：w 同时搅动两个水平轴 → 任何朝向都有横向内外翻动
				double rx = x * Math.cos(a1) - w * Math.sin(a1);
				double rw = x * Math.sin(a1) + w * Math.cos(a1);
				double rz = z * Math.cos(a1) - rw * Math.sin(a1);
				double rw2 = z * Math.sin(a1) + rw * Math.cos(a1);
				double ry = y;
				// 加强透视对比：w 深度对缩放的影响更大
				double s = 1.0 / (2.6 - rw2 * 0.85);
				p[i][0] = rx * s;
				p[i][1] = ry * s;
				p[i][2] = rz * s;
			}
			// 边粗 = 距离函数：越远越粗、靠近变细（与转速反向的同一条线性曲线）
			double thMul = 1.8 - 1.2 * u;
			int haloA = (int) (0x8C * alpha) & 0xFF;
			int coreA = (int) (0xFF * alpha) & 0xFF;
			// 顶点辉光补角（0.18.7 版观感）：像素点随边粗曲线缩放
			float ptHalo = (float) (9.0 * thMul);
			float ptCore = (float) (4.5 * thMul);
			for (int i = 0; i < 16; i++) {
				Vec3 vp = new Vec3(ax + p[i][0] * scale, cy + p[i][1] * scale, az + p[i][2] * scale);
				if (halo) g.addPoint(vp, 0x66E8FFFF, ptHalo);
				g.addPoint(vp, 0xFFFFFFFF, ptCore);
			}
			for (int i = 0; i < 16; i++) {
				for (int b = 0; b < 4; b++) {
					int j = i ^ (1 << b);
					if (j < i) continue;
					int color = switch (b) {
						case 0 -> 0xFFFFFFFF;
						case 1 -> 0xFF66E0FF;
						case 2 -> 0xFFFF66CC;
						default -> 0xFFFFCC66;
					};
					Vec3 v1 = new Vec3(ax + p[i][0] * scale, cy + p[i][1] * scale, az + p[i][2] * scale);
					Vec3 v2 = new Vec3(ax + p[j][0] * scale, cy + p[j][1] * scale, az + p[j][2] * scale);
					// 整条边共享截面框架 → 分段关节连续不断裂
					Vec3 dirW = v2.subtract(v1);
					double len = dirW.length();
					if (len < 1e-6) continue;
					dirW = dirW.scale(1.0 / len);
					Vec3 upRef = Math.abs(dirW.y) > 0.9 ? new Vec3(1, 0, 0) : new Vec3(0, 1, 0);
					Vec3 sideU = dirW.cross(upRef).normalize();
					Vec3 upU = sideU.cross(dirW).normalize();
					// 电弧折线点：端点锚定，中段沿本边截面轴微抖
					double seed = i * 31 + b * 7;
					Vec3[] pts = new Vec3[segs + 1];
					pts[0] = v1;
					pts[segs] = v2;
					for (int s2 = 1; s2 < segs; s2++) {
						double f = s2 / (double) segs;
						double amp = 0.035 * scale * Math.sin(Math.PI * f);
						double t1 = nowSec * 13 + seed + s2 * 2.1;
						double t2 = nowSec * 17 + seed * 1.3 + s2 * 1.7;
						Vec3 base = v1.lerp(v2, f);
						Vec3 off = sideU.scale(Math.sin(t1) * amp).add(upU.scale(Math.cos(t2) * amp));
						pts[s2] = base.add(off);
					}
					for (int s2 = 0; s2 < segs; s2++) {
						if (halo) {
							addTubeF(g, pts[s2], pts[s2 + 1], (color & 0x00FFFFFF) | (haloA << 24),
									0.050 * thMul, sideU, upU);
						}
						addTubeF(g, pts[s2], pts[s2 + 1], (color & 0x00FFFFFF) | (coreA << 24),
								0.025 * thMul, sideU, upU);
					}
				}
			}
		}
	}

	/** 累计超立方体每帧耗时，每 600 帧汇报一次（跨版本对比性能用） */
	private static void hcTick(long ns) {
		hcNanos += ns;
		hcFrames++;
		if (hcFrames >= 600) {
			Maze4DMod.LOGGER.info("[maze4d] 超立方体渲染：{} 帧均 {} μs/帧，均 {} 个锚点",
					hcFrames, hcNanos / hcFrames / 1000L, hcAnchors / hcFrames);
			hcNanos = 0;
			hcFrames = 0;
			hcAnchors = 0;
		}
	}

	/** 用过的传送链接：出发楔形 + 到达锚点的反向楔形，同色地扇 */
	private static void addLinkMarks(DrawableGizmoPrimitives g, MazeSession session) {
		MazeLayerCur cur = new MazeLayerCur(session.layer(session.currentLayer));
		List<MazeSession.Link> links = session.links;
		for (MazeSession.Link l : links) {
			int color = 0x8C000000 | (MazeSession.LINK_COLORS[l.colorIdx()] & 0xFFFFFF);
			if (l.fromLayer() == session.currentLayer) {
				Anchor a = cur.layer.anchors().get(l.fromAnchor());
				sector(g, session, a, l.wedge() * 30.0 + 15.0, color);
			}
			if (l.toLayer() == session.currentLayer) {
				int rw = session.returnWedge(session.currentLayer, l.toAnchor(), l.fromLayer(), l.fromAnchor());
				if (rw >= 0) {
					Anchor b = cur.layer.anchors().get(l.toAnchor());
					sector(g, session, b, rw * 30.0 + 15.0, color);
				}
			}
		}
	}

	private static void sector(DrawableGizmoPrimitives g, MazeSession session, Anchor a, double centerAngle, int color) {
		double ax = session.minX + a.x() + 1.0;
		double az = session.minZ + a.z() + 1.0;
		double ly = session.platformY + LINE_Y;
		for (int seg = 0; seg < 2; seg++) {
			double a1 = centerAngle - 15.0 + seg * 15.0;
			double a2 = a1 + 15.0;
			g.addQuad(polar(ax, az, LINK_INNER, a1, ly), polar(ax, az, LINK_OUTER, a1, ly),
					polar(ax, az, LINK_OUTER, a2, ly), polar(ax, az, LINK_INNER, a2, ly), color);
		}
	}

	/** 小包装：避免在热路径反复取 anchors（仅为可读性） */
	private record MazeLayerCur(com.h4.maze4d.gen.MazeLayer layer) {}

	/** MC 偏航角（0=南+Z, 90=西-X, 180=北-Z, 270=东+X）→ 世界坐标 */
	private static Vec3 polar(double cx, double cz, double r, double mcYawDeg, double y) {
		double rad = Math.toRadians(mcYawDeg);
		return new Vec3(cx - Math.sin(rad) * r, y, cz + Math.cos(rad) * r);
	}
}
