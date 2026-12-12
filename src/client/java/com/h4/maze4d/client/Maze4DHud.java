package com.h4.maze4d.client;

import com.h4.maze4d.core.MazeSession;
import com.h4.maze4d.core.PlatformBuilder;
import com.h4.maze4d.core.SelectionManager;
import com.h4.maze4d.gen.Anchor;
import com.h4.maze4d.gen.ConnectionGraph;
import com.h4.maze4d.gen.MazeLayer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;

import java.util.List;

/**
 * B 档幽灵预览 · 第一版：HUD「四维罗盘」。
 * 四维视角激活时，在屏幕右侧绘制：
 *  - 12 楔形色环：每个楔形一个色点 = 目标层墙体材质的颜色，当前朝向的楔形放大高亮；
 *  - 罗盘内部：目标层迷宫的实时小地图（墙 = 层色，锚点 = 白色，本次跳转落点 = 黄色）；
 *  - 白色虚线指针 = 当前朝向；正方向容差带内显示「留在本层」。
 * 世界内的半透明幽灵方块渲染（B 档完全体）待 1.21.11 新渲染架构调研后追加。
 *
 * 单人限定：直接从整合服务端读会话数据，无需网络包。
 */
public final class Maze4DHud {
	/** 换层电梯门光幕时长 */
	private static final long FADE_MS = 1000;
	private static int lastLayer = -1;
	private static long fadeStartMs = -1;

	private static final int RADAR_R = 62;          // 罗盘半径（px）
	private static final int MAP_CELL = 2;          // 小地图每格像素（32 格 → 64px）
	private static final int DOT_R = 54;            // 楔形色点所在半径
	private static final int ALPHA = 0xD0;          // 色点/墙体 alpha

	private Maze4DHud() {}

	public static void render(GuiGraphics gui) {
		Minecraft mc = Minecraft.getInstance();
		if (mc.player == null || mc.level == null) return;
		MinecraftServer server = mc.getSingleplayerServer();
		if (server == null) return;
		ServerLevel sLevel = server.getLevel(mc.player.level().dimension());
		if (sLevel == null) return;
		MazeSession session = MazeSession.peek(sLevel);
		if (session == null) return;

		SelectionManager.ArmedState st = SelectionManager.armedState();
		if (st != null && !st.player().equals(mc.player.getUUID())) st = null;

		// ---- 分割光幕：中心线强度=距楔形边界接近度；换层时电梯门 1s 向两侧展开 ----
		int displayed = (st != null) ? st.layer() : session.currentLayer;
		if (displayed != lastLayer) {
			lastLayer = displayed;
			fadeStartMs = System.currentTimeMillis();
		}
		if (st != null) {
			float yaw = SelectionManager.normalizeYaw(mc.player.getYRot());
			if (!SelectionManager.isCardinal(yaw)) {
				int wedge = SelectionManager.wedgeOf(yaw);
				float center = wedge * 30f + 15f;
				float prox = Math.min(1f, Math.abs(SelectionManager.wrapDeg(yaw - center)) / 15f);
				if (prox > 0.06) {
					double tt = System.currentTimeMillis() * 0.06;
					int cx2 = gui.guiWidth() / 2;
					int jx = (int) (Math.sin(tt) * 2 * prox);
					int lw = 1 + (int) (3 * prox);
					int a = (int) (0x55 + 0xAA * prox);
					gui.fill(cx2 + jx - lw, 0, cx2 + jx + lw, gui.guiHeight(), (a << 24) | 0x9ADFFF);
					gui.fill(cx2 + jx - 1, 0, cx2 + jx + 1, gui.guiHeight(),
							(Math.min(255, a + 60) << 24) | 0xE8FFFF);
				}
			}
		}
		if (fadeStartMs >= 0) {
			long t = System.currentTimeMillis() - fadeStartMs;
			if (t < FADE_MS) {
				double p = t / (double) FADE_MS;
				int w2 = gui.guiWidth(), h2 = gui.guiHeight();
				int half = (int) ((w2 / 2) * p);
				int edgeL = w2 / 2 - half, edgeR = w2 / 2 + half;
				double tt = System.currentTimeMillis() * 0.05;
				if (edgeL > 0) gui.fill(0, 0, edgeL, h2, 0xB4080810);
				if (edgeR < w2) gui.fill(edgeR, 0, w2, h2, 0xB4080810);
				// 门缝辉光（抖动随关门程度衰减）
				for (int yseg = 0; yseg < h2; yseg += 8) {
					int jl = (int) (Math.sin(tt + yseg * 0.15) * 3 * (1 - p));
					int jr = (int) (Math.cos(tt + yseg * 0.13) * 3 * (1 - p));
					gui.fill(edgeL - 2 + jl, yseg, edgeL + 2 + jl, yseg + 8, 0xFFE8FFFF);
					gui.fill(edgeR - 2 + jr, yseg, edgeR + 2 + jr, yseg + 8, 0xFFE8FFFF);
				}
			} else {
				fadeStartMs = -1;
			}
		}

		if (!session.assistOn) return;
		if (st == null) return;
		float yaw = SelectionManager.normalizeYaw(mc.player.getYRot());
		int wedge = SelectionManager.wedgeOf(yaw);
		// 选择映射永远从「原层原锚点」计算（预览-确立模型）
		ConnectionGraph.Target target = session.graph().target(st.originLayer(), st.originAnchor(), wedge);
		int viewLayer = st.layer(); // 当前预览（眼中所见）的层
		MazeLayer layer = session.layer(viewLayer);

		int cx = gui.guiWidth() - RADAR_R - 26;
		int cy = Math.max(RADAR_R + 30, gui.guiHeight() / 2 - 80);

		// 背景
		gui.fill(cx - RADAR_R - 6, cy - RADAR_R - 6, cx + RADAR_R + 6, cy + RADAR_R + 20, 0x60000000);

		// ---- 罗盘内部：目标层迷宫小地图（纹理缓存：换层才重绘，每帧只 blit 一张图） ----
		int n = session.size;
		int draw = 64;
		int ox = cx - draw / 2, oy = cy - draw / 2;
		int wallColor = (ALPHA << 24) | (PlatformBuilder.wallColor(viewLayer) & 0xFFFFFF);
		net.minecraft.resources.Identifier mapId = ensureRadarId(layer, viewLayer, n, wallColor);
		gui.blit(net.minecraft.client.renderer.RenderPipelines.GUI_TEXTURED, mapId,
				ox, oy, 0f, 0f, draw, draw, n, n);
		double cell = (double) draw / n;
		// 出口红点（仅出口层的通关金块位置）
		if (viewLayer == session.exitLayer) {
			int[] ex = session.exitGold();
			if (ex[0] >= 0) {
				gui.fill((int) (ox + ex[0] * cell) - 1, (int) (oy + ex[1] * cell) - 1,
						(int) (ox + ex[0] * cell) + 2, (int) (oy + ex[1] * cell) + 2, 0xFFFF2222);
			}
		}

		// 锚点标记（黄芯 = 锁存落点锚点；紫芯 = 密封口袋锚点）
		List<Anchor> anchors = layer.anchors();
		int targetAnchor = (st.latchLayer() == st.layer() && st.latchAnchor() >= 0)
				? st.latchAnchor() : st.anchorIndex();
		for (int i = 0; i < anchors.size(); i++) {
			Anchor a = anchors.get(i);
			int ax = (int) (ox + a.x() * cell), az = (int) (oy + a.z() * cell);
			int s = (int) (2 * cell);
			if (i == targetAnchor) {
				gui.fill(ax - 2, az - 2, ax + s + 2, az + s + 2, 0xFFFFFFFF); // 白框
				gui.fill(ax - 1, az - 1, ax + s + 1, az + s + 1, 0xFFFFDD33); // 黄芯 = 落点
			} else {
				gui.fill(ax, az, ax + s, az + s, 0xB0FFFFFF); // 口袋锚点不特殊标注
			}
		}

		// ---- 12 楔形色环 ----
		for (int k = 0; k < 12; k++) {
			ConnectionGraph.Target t = session.graph().target(st.originLayer(), st.originAnchor(), k);
			int color = (ALPHA << 24) | (PlatformBuilder.wallColor(t.layer()) & 0xFFFFFF);
			double[] p = polar(cx, cy, DOT_R, k * 30 + 15);
			int size = (k == wedge) ? 5 : 3;
			if (k == wedge) {
				gui.fill((int) p[0] - size - 1, (int) p[1] - size - 1, (int) p[0] + size + 2, (int) p[1] + size + 2, 0xFFFFFFFF);
			}
			gui.fill((int) p[0] - size, (int) p[1] - size, (int) p[0] + size + 1, (int) p[1] + size + 1, color);
		}

		// ---- 分割线（30° 一条虚线；正方向四条更亮更长） ----
		for (int b = 0; b < 12; b++) {
			float angle = b * 30; // 分割线在 30° 整数倍
			boolean isCardinalLine = (b % 3) == 0;
			int c = isCardinalLine ? 0x90FFFFFF : 0x50AAAAAA;
			double from = isCardinalLine ? RADAR_R - 20 : RADAR_R - 12;
			for (double r = from; r <= RADAR_R - 2; r += 4) {
				double[] p = polarAngleFromYaw(cx, cy, r, angle);
				gui.fill((int) p[0], (int) p[1], (int) p[0] + (isCardinalLine ? 2 : 1), (int) p[1] + (isCardinalLine ? 2 : 1), c);
			}
		}

		// ---- 朝向指针（虚线，指向当前偏航） ----
		for (double r = 12; r <= RADAR_R - 6; r += 5) {
			double[] p = polarAngleFromYaw(cx, cy, r, yaw);
			gui.fill((int) p[0], (int) p[1], (int) p[0] + 2, (int) p[1] + 2, 0xFFFFFFFF);
		}

		// ---- 文字标签 ----
		Font font = mc.font;
		String label;
		int labelColor;
		if (st.latchLayer() < 0) {
			label = "未选择：走出留在第 %d 层".formatted(st.originLayer() + 1);
			labelColor = 0xFF66DD66;
		} else if (st.latchLayer() == st.originLayer() && st.latchAnchor() == st.originAnchor()) {
			label = "已选本层：走出留在第 %d 层".formatted(st.originLayer() + 1);
			labelColor = 0xFF66DD66;
		} else {
			label = "已选 → 走出确立：第 %d 层 · 锚点 %d".formatted(
					st.latchLayer() + 1, st.latchAnchor() + 1);
			labelColor = 0xFFDDDDDD;
		}
		gui.drawString(font, label, cx - font.width(label) / 2, cy + RADAR_R + 8, labelColor);
		String cur = "预览：第 %d 层 · %s ｜ 确立：第 %d 层%s".formatted(
				st.layer() + 1, PlatformBuilder.wallName(st.layer()), st.originLayer() + 1,
				session.mode == MazeSession.Mode.HARD ? " ｜§c作弊协助§7" : "");
		gui.drawString(font, cur, cx - font.width(cur) / 2, cy - RADAR_R - 4, 0xFFAAAAAA);
	}

	// ---- 小地图纹理缓存 ----
	private static net.minecraft.client.renderer.texture.DynamicTexture radarTex;
	private static net.minecraft.resources.Identifier radarId;
	private static int radarN = -1;
	private static int radarLayer = -1;
	private static int radarWall = 0;

	/** 取小地图纹理 id：尺寸/层/墙色变化时才重绘（1px = 1 格，最近邻放大） */
	private static net.minecraft.resources.Identifier ensureRadarId(
			MazeLayer layer, int layerIndex, int n, int wallColor) {
		net.minecraft.client.Minecraft mc = net.minecraft.client.Minecraft.getInstance();
		if (radarTex == null || radarN != n) {
			if (radarTex != null) {
				radarTex.close();
			}
			radarTex = new net.minecraft.client.renderer.texture.DynamicTexture("maze4d_radar", n, n, false);
			radarId = net.minecraft.resources.Identifier.fromNamespaceAndPath("maze4d", "radar");
			mc.getTextureManager().register(radarId, radarTex);
			radarLayer = -1;
			radarN = n;
		}
		if (radarLayer != layerIndex || radarWall != wallColor) {
			com.mojang.blaze3d.platform.NativeImage img = radarTex.getPixels();
			int abgr = toAbgr(wallColor);
			for (int x = 0; x < n; x++) {
				for (int z = 0; z < n; z++) {
					img.setPixelABGR(x, z, layer.isWall(x, z) ? abgr : 0);
				}
			}
			radarTex.upload();
			radarLayer = layerIndex;
			radarWall = wallColor;
		}
		return radarId;
	}

	/** ARGB → ABGR（NativeImage.setPixelABGR 的通道序） */
	private static int toAbgr(int argb) {
		int a = (argb >>> 24) & 0xFF;
		int r = (argb >>> 16) & 0xFF;
		int g = (argb >>> 8) & 0xFF;
		int b = argb & 0xFF;
		return (a << 24) | (b << 16) | (g << 8) | r;
	}

	/** 楔形中心角（0=南/+Z 的 MC 偏航系）→ 屏幕坐标（北上） */
	private static double[] polar(int cx, int cy, double r, double mcYawAngle) {
		return polarAngleFromYaw(cx, cy, r, mcYawAngle);
	}

	/** MC 偏航角（0=南,90=西,180=北,270=东）→ 以正北为上、顺时针的屏幕坐标 */
	private static double[] polarAngleFromYaw(int cx, int cy, double r, double mcYaw) {
		double theta = Math.toRadians(mcYaw - 180.0);
		return new double[] { cx + r * Math.sin(theta), cy - r * Math.cos(theta) };
	}
}
