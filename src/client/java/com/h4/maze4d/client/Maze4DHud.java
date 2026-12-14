package com.h4.maze4d.client;

import com.h4.maze4d.core.MazeSession;
import com.h4.maze4d.core.PlatformBuilder;
import com.h4.maze4d.core.SelectionManager;
import com.h4.maze4d.gen.Anchor;
import com.h4.maze4d.gen.ConnectionGraph;
import com.h4.maze4d.gen.MazeLayer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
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

	public static void render(GuiGraphicsExtractor gui) {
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

		// 地图尺寸随迷宫放大：64px 装不下 112 格（每格不足 1 像素），任何降采样都会让形状失真。
		// 这里保证至少 1 像素/格，面板与色环半径跟着一起放大，避免重叠。
		int n = session.size;
		int draw = Math.max(64, Math.min(112, n));
		int radarR = Math.max(RADAR_R, draw / 2 + 12);
		int dotR = radarR - 8;

		int cx = gui.guiWidth() - radarR - 26;
		int cy = Math.max(radarR + 30, gui.guiHeight() / 2 - 80);

		// 背景
		gui.fill(cx - radarR - 6, cy - radarR - 6, cx + radarR + 6, cy + radarR + 20, 0x60000000);

		// ---- 罗盘内部：目标层迷宫小地图 ----
		int ox = cx - draw / 2, oy = cy - draw / 2;
		int wallColor = (ALPHA << 24) | (PlatformBuilder.wallColor(viewLayer) & 0xFFFFFF);
		// 26.1 起 DynamicTexture / TextureManager#register 被移除（纹理改为 GpuTextureView 体系），
		// 小地图不再走「离屏纹理 + blit」，改为直接 fill。
		//
		// 绘制规则（两次踩坑后确定）：
		//  1) 必须按**真实迷宫格**画，不能做「一格采样一个像素」或「区间 OR」——
		//     前者丢格变虚线，后者把墙膨胀、走廊挤没，都和真实迷宫对不上；
		//  2) 但也不能一格一个 quad（O(size²)，越大越卡），所以把同一行连续的墙合并成一段。
		// 结果：几何完全忠实，每帧 quad 只有几十到几百。
		double cell = (double) draw / n;
		for (int mz = 0; mz < n; mz++) {
			int gz1 = oy + (int) (mz * cell);
			int gz2 = Math.max(gz1 + 1, oy + (int) Math.ceil((mz + 1) * cell));
			int runStart = -1;
			for (int mx = 0; mx <= n; mx++) {
				boolean wall = mx < n && layer.isWall(mx, mz);
				if (wall) {
					if (runStart < 0) runStart = mx;
				} else if (runStart >= 0) {
					int gx1 = ox + (int) (runStart * cell);
					int gx2 = Math.max(gx1 + 1, ox + (int) Math.ceil(mx * cell));
					gui.fill(gx1, gz1, gx2, gz2, wallColor);
					runStart = -1;
				}
			}
		}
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
			double[] p = polar(cx, cy, dotR, k * 30 + 15);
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
			double from = isCardinalLine ? radarR - 20 : radarR - 12;
			for (double r = from; r <= radarR - 2; r += 4) {
				double[] p = polarAngleFromYaw(cx, cy, r, angle);
				gui.fill((int) p[0], (int) p[1], (int) p[0] + (isCardinalLine ? 2 : 1), (int) p[1] + (isCardinalLine ? 2 : 1), c);
			}
		}

		// ---- 朝向指针（虚线，指向当前偏航） ----
		for (double r = 12; r <= radarR - 6; r += 5) {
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
		// 居中显示，但收拢到屏幕内：罗盘贴着屏幕右侧，长文本居中后会顶出右边缘被切掉
		int labelW = font.width(label);
		gui.text(font, label, clampX(cx - labelW / 2, labelW, gui.guiWidth()), cy + radarR + 8, labelColor);
		String cur = "预览：第 %d 层 · %s ｜ 确立：第 %d 层%s".formatted(
				st.layer() + 1, PlatformBuilder.wallName(st.layer()), st.originLayer() + 1,
				session.mode == MazeSession.Mode.HARD ? " ｜§c作弊协助§7" : "");
		int curW = font.width(cur);
		gui.text(font, cur, clampX(cx - curW / 2, curW, gui.guiWidth()), cy - radarR - 4, 0xFFAAAAAA);
	}

	/** 把居中的文本 x 收拢到屏幕内（左右各留 4px），避免贴边被裁切 */
	private static int clampX(int x, int width, int guiWidth) {
		int max = guiWidth - width - 4;
		if (x > max) x = max;
		if (x < 4) x = 4;
		return x;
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
