package com.h4.maze4d.client;

import com.h4.maze4d.core.MazeSession;
import com.h4.maze4d.core.PlatformBuilder;
import com.h4.maze4d.compat.CompatScreen;
import com.h4.maze4d.compat.Gui;
import com.h4.maze4d.gen.Anchor;
import com.h4.maze4d.gen.MazeLayer;
import com.mojang.blaze3d.platform.InputConstants;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;

import java.util.List;

/**
 * 图鉴书界面（右键图鉴书 / J 键）：原版单页书皮（book.png 原尺寸）+ 逐页翻动 + 战争迷雾地图。
 *
 * 迷雾规则（防传送刷图）：
 *  - 未踏足层：剪影 + 「?」；
 *  - 踏足层：只揭示**走过的路**（绿）与**走过路相邻的墙**（材质色）；其余留白纸；
 *    锚点/金块仅在被踩过后显示；
 *  - 完成层盖「完」印。
 * 页序：0 概览（操作提示仅在此页）| 1..12 各层 | 13 连线色例。滚轮 / ←→ 翻页。
 * 按钮走 C2S 动作包。单人限定。
 */
public class MazeBookScreen extends CompatScreen {
	/** 记忆页码：关书再开停在上次的页（会话内） */
	private static int lastPage = 0;
	/** 生成尺寸选择（先选尺寸再选难度） */
	private static int selChunks = 2;
	/** 尺寸下拉是否展开 */
	private static boolean sizeMenuOpen = false;
	private int mapPage = lastPage;
	private static final int PAGE_MIN = 0, PAGE_MAX = 12;
	/** 第一页文字由玩家自写：config/maze4d/book_page0.txt（UTF-8，一行一条）；无文件则空白 */
	private List<String> page0Lines = List.of();

	// 原版书页（book.png 256×256 中的单页区域，原尺寸绘制）
	private static final int PU = 10, PV = 2, PW = 162, PH = 180;
	private int px, py;        // 页左上
	private int cx0, cy0;      // 页内内容原点
	private int maxW;          // 内容最大宽

	protected MazeBookScreen() {
		super(Component.literal("四维迷宫图鉴"));
	}

	public static void open() {
		// 26.1 起 Minecraft#setScreen 更名为 setScreenAndShow
		Minecraft.getInstance().setScreenAndShow(new MazeBookScreen());
	}

	@Override
	protected void init() {
		super.init();
		page0Lines = loadPage0();
		int cx = width / 2, cy = height / 2;
		px = cx - PW / 2;
		py = cy - PH / 2 - 14;
		cx0 = px + 22;
		cy0 = py + 16;
		maxW = PW - 34;

		int bw = 78;
		int y1 = py + PH + 6, y2 = y1 + 22;
		int x0 = cx - 2 * (bw + 3);
		addRenderableWidget(Button.builder(
				Component.literal("尺寸 %d×%d %s".formatted(selChunks, selChunks, sizeMenuOpen ? "▲" : "▼")),
				b -> { sizeMenuOpen = !sizeMenuOpen; rebuildWidgets(); })
				.bounds(x0, y1, bw, 20).build());
		if (sizeMenuOpen) {
			// 向上展开的尺寸列表：2×2 ～ 7×7
			int rowW = bw;
			for (int i = 0; i < 6; i++) {
				int chunks = 2 + i;
				int by = y1 - 22 * (6 - i);
				int actual = com.h4.maze4d.gen.MazeGen.sizeForChunks(chunks);
				addRenderableWidget(Button.builder(
						Component.literal("%d×%d（%d格）".formatted(chunks, chunks, actual)),
						b -> { selChunks = chunks; sizeMenuOpen = false; rebuildWidgets(); })
						.bounds(x0, by, rowW, 20).build());
			}
		}
		addRenderableWidget(Button.builder(Component.literal("生成·简单"), b -> run(5, selChunks))
				.bounds(x0 + bw + 3, y1, bw, 20).build());
		addRenderableWidget(Button.builder(Component.literal("生成·困难"), b -> run(6, selChunks))
				.bounds(x0 + 2 * (bw + 3), y1, bw, 20).build());
		addRenderableWidget(Button.builder(Component.literal("进入迷宫"), b -> run(3, 0))
				.bounds(x0 + 3 * (bw + 3), y1, bw, 20).build());
		addRenderableWidget(Button.builder(Component.literal("传送出来"), b -> run(4, 0))
				.bounds(x0, y2, bw, 20).build());
		addRenderableWidget(Button.builder(Component.literal("辅助开关"), b -> run(2, 0))
				.bounds(x0 + bw + 3, y2, bw, 20).build());
		addRenderableWidget(Button.builder(Component.literal("分析"), b -> run(9, 0))
				.bounds(x0 + 2 * (bw + 3), y2, bw, 20).build());
		addRenderableWidget(Button.builder(Component.literal("关闭"), b -> onClose())
				.bounds(x0 + 3 * (bw + 3), y2, bw, 20).build());
		addRenderableWidget(Button.builder(Component.literal("<"), b -> page(-1))
				.bounds(px - 24, cy - 24, 20, 20).build());
		addRenderableWidget(Button.builder(Component.literal(">"), b -> page(1))
				.bounds(px + PW + 4, cy - 24, 20, 20).build());
	}

	private void page(int d) {
		mapPage = Math.max(PAGE_MIN, Math.min(PAGE_MAX, mapPage + d));
		lastPage = mapPage;
	}

	private void run(int action, int arg) {
		Maze4DClient.sendAction(action, arg);
	}

	@Override
	public boolean mouseScrolled(double mouseX, double mouseY, double scrollX, double scrollY) {
		if (scrollY != 0) {
			page(scrollY > 0 ? -1 : 1);
			return true;
		}
		return super.mouseScrolled(mouseX, mouseY, scrollX, scrollY);
	}

	@Override
	public boolean keyPressed(net.minecraft.client.input.KeyEvent event) {
		// 不再直接依赖 LWJGL：改用 MC 自己的键码常量
		if (event.key() == InputConstants.KEY_LEFT) { page(-1); return true; }
		if (event.key() == InputConstants.KEY_RIGHT) { page(1); return true; }
		return super.keyPressed(event);
	}

	@Override
	protected void drawScreen(GuiGraphicsExtractor gui) {
		// 原版单页书皮（原尺寸）
		Gui.blitTexture(gui,
				net.minecraft.client.gui.screens.inventory.BookViewScreen.BOOK_LOCATION,
				px, py, PU, PV, PW, PH, 256, 256);

		MazeSession session = peekSession(Minecraft.getInstance());
		boolean hard = session != null && session.mode == MazeSession.Mode.HARD;

		gui.text(font, "%d / %d".formatted(mapPage + 1, PAGE_MAX + 1), px + PW - 40, py + 8, 0xFF554433);

		if (session == null) {
			wrap(gui, "尚未生成迷宫。", cx0, cy0, 0xFF333333);
			wrap(gui, "用下方按钮或聊天命令生成：", cx0, cy0 + 22, 0xFF333333);
			wrap(gui, "/maze4d generate easy|hard [2-5]", cx0, cy0 + 33, 0xFF555555);
			return;
		}
		if (hard && !session.assistOn) {
			wrap(gui, "困难模式：图鉴不记录地图。", cx0, cy0, 0xFF333333);
			wrap(gui, "（辅助开关 = 作弊标记）", cx0, cy0 + 12, 0xFFAA3333);
			return;
		}

		if (mapPage == 0) {
			drawOverview(gui, session);
		} else {
			drawLayerMap(gui, session, mapPage - 1);
		}
	}

	/** 自动换行绘制，返回结束 y */
	private int wrap(GuiGraphicsExtractor gui, String text, int x, int y, int color) {
		StringBuilder cur = new StringBuilder();
		for (int i = 0; i < text.length(); i++) {
			cur.append(text.charAt(i));
			if (font.width(cur.toString()) > maxW) {
				gui.text(font, cur.substring(0, cur.length() - 1), x, y, color);
				cur.setLength(0);
				cur.append(text.charAt(i));
				y += 10;
			}
		}
		if (cur.length() > 0) {
			gui.text(font, cur.toString(), x, y, color);
			y += 10;
		}
		return y;
	}

	/** 第一页默认引导（玩家自写文件 book_page0.txt 存在时优先用文件内容） */
	private static final List<String> DEFAULT_PAGE0 = List.of(
			"找到旋转的超立方体切片。",
			"站在超立方体所在位置。",
			"按下R进入四维视角。",
			"按H调用作弊UI。",
			"简单模式默认开启地图记录。",
			"困难模式没有地图记录与辅助界面。"
	);

	private void drawOverview(GuiGraphicsExtractor gui, MazeSession s) {
		// 第一页：玩家自写优先，否则默认引导
		List<String> lines = page0Lines.isEmpty() ? DEFAULT_PAGE0 : page0Lines;
		int y = cy0;
		for (String line : lines) {
			y = wrap(gui, line, cx0, y, 0xFF232323);
		}
	}

	/** 读取玩家自写的第一页文字（每次开书重读；多路径回退） */
	private List<String> loadPage0() {
		java.util.List<java.nio.file.Path> cands = new java.util.ArrayList<>();
		java.nio.file.Path game = Minecraft.getInstance().gameDirectory.toPath();
		cands.add(game.resolve("config").resolve("maze4d").resolve("book_page0.txt"));
		cands.add(game.resolve("book_page0.txt"));
		if (game.getParent() != null) {
			cands.add(game.getParent().resolve("config").resolve("maze4d").resolve("book_page0.txt"));
		}
		cands.add(java.nio.file.Path.of("config", "maze4d", "book_page0.txt"));
		for (java.nio.file.Path p : cands) {
			try {
				if (java.nio.file.Files.exists(p)) {
					return java.nio.file.Files.readAllLines(p, java.nio.charset.StandardCharsets.UTF_8).stream()
							.filter(l -> !l.isBlank() && !l.startsWith("#"))
							.toList();
				}
			} catch (Exception ignored) {
			}
		}
		return List.of();
	}

	private void drawLayerMap(GuiGraphicsExtractor gui, MazeSession s, int layer) {
		int y = wrap(gui, "第 %d 层 · %s%s".formatted(layer + 1, PlatformBuilder.wallName(layer),
				s.completedLayers.contains(layer) ? " §6✓" : ""), cx0, cy0, 0xFF443322);
		int mapX = cx0, mapY = y + 4, mapPx = Math.min(maxW, 120);
		MazeLayer mz = s.layer(layer);
		if (!s.anySeen(layer)) {
			gui.fill(mapX, mapY, mapX + mapPx, mapY + mapPx, 0xFF3A3A3A);
			gui.outline(mapX, mapY, mapPx, mapPx, 0xFF777777);
			gui.text(font, "？", mapX + mapPx / 2 - 3, mapY + mapPx / 2 - 4, 0xFFCCCCCC);
			wrap(gui, "未踏足：只有剪影。", cx0, mapY + mapPx + 6, 0xFF777777);
			return;
		}
		double cell = mapPx / (double) s.size;
		int wallColor = 0xFF000000 | PlatformBuilder.wallColor(layer);
		for (int x = 0; x < s.size; x++) {
			for (int z = 0; z < s.size; z++) {
				int qx = (int) (mapX + x * cell), qz = (int) (mapY + z * cell);
				int qx2 = (int) (mapX + (x + 1) * cell), qz2 = (int) (mapY + (z + 1) * cell);
				if (!s.isSeen(layer, x, z)) continue; // 没看见过的格子留白纸
				if (mz.isWall(x, z)) {
					gui.fill(qx, qz, Math.max(qx2, qx + 1), Math.max(qz2, qz + 1),
							wallColor);
				} else if (s.isTrail(layer, x, z)) {
					gui.fill(qx, qz, Math.max(qx2, qx + 1), Math.max(qz2, qz + 1), 0xFF77BB77);
				} else {
					gui.fill(qx, qz, Math.max(qx2, qx + 1), Math.max(qz2, qz + 1), 0xFFD8C9A6);
				}
			}
		}
		// 锚点/金块：区域有过足迹即揭示该区全部锚点（避免"区域没锚点"误判）；金块仍需看见
		for (int ai = 0; ai < mz.anchors().size(); ai++) {
			Anchor a = mz.anchors().get(ai);
			boolean seen = s.regionVisited(layer, mz.anchorRegion(ai));
			if (!seen) {
				for (int dx = 0; dx < 2 && !seen; dx++) {
					for (int dz = 0; dz < 2; dz++) {
						if (s.isSeen(layer, a.x() + dx, a.z() + dz)) { seen = true; break; }
					}
				}
			}
			if (!seen) continue;
			int qx = (int) (mapX + a.x() * cell), qz = (int) (mapY + a.z() * cell);
			// 口袋锚点不特殊标注（隐藏支线，让玩家自己发现）
			gui.fill(qx - 1, qz - 1, qx + (int) (2 * cell) + 1, qz + (int) (2 * cell) + 1, 0xFF333333);
		}
		for (int[] gld : s.goldCells(layer)) {
			if (!s.isSeen(layer, gld[0], gld[1])) continue;
			int qx = (int) (mapX + gld[0] * cell), qz = (int) (mapY + gld[1] * cell);
			gui.fill(qx - 1, qz - 1, qx + 2, qz + 2, gld[2] == 1 ? 0xFFFF2222 : 0xFFFFCC00);
		}
		// 图例芯片 + 指北针 + 比例尺
		int ly0 = mapY + mapPx + 4;
		gui.text(font, "▲N", mapX + mapPx - 12, mapY - 9, 0xFF555555);
		chip(gui, mapX, ly0, wallColor, "墙");
		chip(gui, mapX + 26, ly0, 0xFF77BB77, "近迹");
		chip(gui, mapX + 58, ly0, 0xFF333333, "锚");
		chip(gui, mapX + 78, ly0, 0xFFFFCC00, "金");
		gui.fill(mapX, ly0 + 9, mapX + (int) (4 * cell), ly0 + 11, 0xFF555555);
		gui.text(font, "4格", mapX + (int) (4 * cell) + 2, ly0 + 8, 0xFF777777);
		if (s.completedLayers.contains(layer)) {
			gui.outline(mapX + mapPx - 16, mapY + 2, 14, 14, 0xFFAA7722);
			gui.text(font, "完", mapX + mapPx - 13, mapY + 5, 0xFFAA7722);
		}
	}

	private void chip(GuiGraphicsExtractor gui, int x, int y, int color, String label) {
		gui.fill(x, y, x + 5, y + 5, color);
		gui.text(font, label, x + 7, y - 1, 0xFF555555);
	}

	private MazeSession peekSession(Minecraft mc) {
		if (mc.player == null || mc.level == null) return null;
		MinecraftServer server = mc.getSingleplayerServer();
		if (server == null) return null;
		ServerLevel sl = server.getLevel(mc.player.level().dimension());
		return sl == null ? null : MazeSession.peek(sl);
	}

	@Override
	public boolean isPauseScreen() {
		// 不暂停：单玩家下暂停会冻住整合服务端
		return false;
	}
}
