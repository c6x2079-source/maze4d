package com.h4.maze4d.core;

import com.h4.maze4d.Maze4DMod;
import com.h4.maze4d.gen.MazeGen;
import com.h4.maze4d.gen.MazeLayer;
import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import net.minecraft.ChatFormatting;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;

/**
 * 全部玩法动作的服务端实现（玩家消息直发，不依赖 CommandSourceStack）。
 * 三个入口共用：聊天命令 / 自定义载荷包（GUI 按钮、键位）/ 调试。
 */
public final class Maze4DCommands {
	private Maze4DCommands() {}

	// ---------------------------------------------------------------- 载荷分发

	/** 自定义载荷入口（服务端线程） */
	public static void dispatch(ServerPlayer player, int action, int arg) {
		Maze4DMod.LOGGER.info("[maze4d] 服务端收到动作包: action={} arg={}", action, arg);
		try {
			switch (action) {
				case 1 -> SelectionManager.toggle(player);
				case 2 -> actAssist(player);
				case 3 -> actEnter(player);
				case 4 -> actExit(player);
				case 5 -> actGenerate(player, MazeSession.Mode.EASY, arg);
				case 6 -> actGenerate(player, MazeSession.Mode.HARD, arg);
				case 7 -> actGoto(player, arg);
				case 8 -> actClear(player);
				case 9 -> actAnalyze(player);
				default -> player.sendSystemMessage(Component.literal("未知动作 " + action).withStyle(ChatFormatting.RED));
			}
			Maze4DMod.LOGGER.info("[maze4d] 动作包执行完毕: action={}", action);
		} catch (Throwable t) {
			Maze4DMod.LOGGER.error("[maze4d] 动作包执行异常: action={}", action, t);
		}
	}

	// ---------------------------------------------------------------- 命令树

	public static void register(CommandDispatcher<CommandSourceStack> dispatcher) {
		dispatcher.register(Commands.literal("maze4d")
				.then(Commands.literal("book").executes(ctx -> giveBook(ctx.getSource())))
				.then(Commands.literal("generate")
						.executes(ctx -> wrap(ctx.getSource(), p -> actGenerate(p, MazeSession.Mode.EASY, 2)))
						.then(Commands.argument("mode", StringArgumentType.word())
								.executes(ctx -> {
									MazeSession.Mode m = parseMode(StringArgumentType.getString(ctx, "mode"));
									return wrap(ctx.getSource(), p -> actGenerate(p, m, 2));
								})
								.then(Commands.argument("chunks", IntegerArgumentType.integer(2, 7))
										.executes(ctx -> {
											MazeSession.Mode m = parseMode(StringArgumentType.getString(ctx, "mode"));
											int c = IntegerArgumentType.getInteger(ctx, "chunks");
											return wrap(ctx.getSource(), p -> actGenerate(p, m, c));
										}))))
				.then(Commands.literal("enter").executes(ctx -> wrap(ctx.getSource(), Maze4DCommands::actEnter)))
				.then(Commands.literal("exit").executes(ctx -> wrap(ctx.getSource(), Maze4DCommands::actExit)))
				.then(Commands.literal("clear").executes(ctx -> wrap(ctx.getSource(), Maze4DCommands::actClear)))
				.then(Commands.literal("info").executes(ctx -> wrap(ctx.getSource(), Maze4DCommands::actInfo)))
				.then(Commands.literal("arm").executes(ctx -> wrap(ctx.getSource(), SelectionManager::toggle)))
				.then(Commands.literal("assist").executes(ctx -> wrap(ctx.getSource(), Maze4DCommands::actAssist)))
				.then(Commands.literal("analyze").executes(ctx -> wrap(ctx.getSource(), Maze4DCommands::actAnalyze)))
				.then(Commands.literal("goto")
						.then(Commands.argument("layer", IntegerArgumentType.integer(1, MazeSession.LAYER_COUNT))
								.executes(ctx -> {
									int l = IntegerArgumentType.getInteger(ctx, "layer");
									return wrap(ctx.getSource(), p -> actGoto(p, l));
								}))));
	}

	private interface PlayerAction {
		void run(ServerPlayer player);
	}

	private static int wrap(CommandSourceStack source, PlayerAction action) throws CommandSyntaxException {
		action.run(source.getPlayerOrException());
		return 1;
	}

	private static MazeSession.Mode parseMode(String s) {
		return "hard".equalsIgnoreCase(s) ? MazeSession.Mode.HARD : MazeSession.Mode.EASY;
	}

	private static int giveBook(CommandSourceStack source) throws CommandSyntaxException {
		ServerPlayer player = source.getPlayerOrException();
		player.getInventory().placeItemBackInInventory(new ItemStack(com.h4.maze4d.GuideBookItem.GUIDE_BOOK));
		player.sendSystemMessage(Component.literal("已获得《四维迷宫图鉴》：右键打开操作界面（旧版成书请丢弃）").withStyle(ChatFormatting.LIGHT_PURPLE));
		return 1;
	}

	// ---------------------------------------------------------------- 动作实现

	public static void actAssist(ServerPlayer player) {
		MazeSession session = MazeSession.get(player.level());
		if (session == null) {
			player.sendSystemMessage(Component.literal("尚未生成迷宫").withStyle(ChatFormatting.RED));
			return;
		}
		session.assistOn = !session.assistOn;
		if (session.assistOn && session.mode == MazeSession.Mode.HARD && !session.assistUsed) {
			session.assistUsed = true;
			player.sendSystemMessage(Component.literal(
					"⚠ 困难模式已启用辅助 UI：本局将被标记为「作弊协助」").withStyle(ChatFormatting.RED));
		}
		MazeSession.persist(player.level(), session);
		player.sendSystemMessage(Component.literal(
				"辅助 UI：%s".formatted(session.assistOn ? "开" : "关")).withStyle(ChatFormatting.GRAY));
	}

	public static void actGenerate(ServerPlayer player, MazeSession.Mode mode, int chunks) {
		Maze4DMod.LOGGER.info("[maze4d] actGenerate 进入 mode={} chunks={}", mode, chunks);
		ServerLevel level = player.level();
		int size = MazeGen.sizeForChunks(chunks);

		MazeSession old = MazeSession.get(level);
		Maze4DMod.LOGGER.info("[maze4d] actGenerate 旧会话={}", old == null ? "无" : ("minX=" + old.minX));
		if (old != null) {
			PlatformBuilder.clear(level, old);
			MazeSession.remove(level);
			SelectionManager.disarm(player.getUUID());
			player.sendSystemMessage(Component.literal("已清除旧迷宫平台").withStyle(ChatFormatting.GRAY));
		}

		int[] origin = PlatformBuilder.computeOrigin(player, size);
		int minX = origin[0], minZ = origin[1];
		int top = PlatformBuilder.scanTop(level, minX, minZ, size);
		int platformY = top + PlatformBuilder.GROUND_GAP;

		if (PlatformBuilder.exceedsBuildLimit(level, platformY)) {
			player.sendSystemMessage(Component.literal("无法生成：所在位置太高，迷宫顶端将超过建筑上限（请到低处再试）").withStyle(ChatFormatting.RED));
			return;
		}

		long t0 = System.currentTimeMillis();
		// 迷宫种子 = 世界种子 ^ 每次生成新随机（同世界重复生成不同迷宫）；落盘后重启按它重建
		long seed = level.getSeed() ^ new java.util.Random().nextLong();
		MazeSession session = new MazeSession(level.dimension(), size, minX, minZ, platformY, seed, mode);
		PlatformBuilder.build(level, session, session.layer(0));
		MazeSession.put(level, session);
		long ms = System.currentTimeMillis() - t0;
		Maze4DMod.LOGGER.info("[maze4d] actGenerate 构建完成，准备发消息");

		player.sendSystemMessage(Component.literal(
				"迷宫已生成（%s模式 %d×%d区块）：12 层就绪（%d ms），悬浮于 (%d, %d) 上空，地板 Y=%d。本层锚点 %d 个。J 键开图鉴"
						.formatted(mode == MazeSession.Mode.HARD ? "困难" : "简单", chunks, chunks,
								ms, minX, minZ, platformY, session.layer(0).anchors().size())
		).withStyle(ChatFormatting.GREEN));
		Maze4DMod.LOGGER.info("迷宫生成于 {} ({}, {}) size={} Y={} seed={} 用时 {}ms",
				level.dimension().identifier(), minX, minZ, size, platformY, seed, ms);
	}

	public static void actEnter(ServerPlayer player) {
		ServerLevel level = player.level();
		MazeSession session = MazeSession.get(level);
		if (session == null) {
			player.sendSystemMessage(Component.literal("尚未生成迷宫：先 /maze4d generate 或图鉴界面生成").withStyle(ChatFormatting.RED));
			return;
		}
		session.returnPos = player.position();
		session.returnDim = level.dimension();
		session.runStartMs = System.currentTimeMillis();
		session.visitedLayers.clear();
		session.visitedLayers.add(session.currentLayer);
		session.solved = false;
		MazeSession.persist(level, session);

		MazeLayer layer = session.layer(session.currentLayer);
		double x = session.minX + layer.spawnX() + 1.0;
		double z = session.minZ + layer.spawnZ() + 1.0;
		player.teleportTo(level, x, session.platformY + 1.0, z, java.util.Set.of(), 0f, 0f, false);
		boolean hasCompass = player.getInventory().contains(new ItemStack(com.h4.maze4d.PathCompassItem.COMPASS));
		if (!hasCompass) {
			player.getInventory().placeItemBackInInventory(new ItemStack(com.h4.maze4d.PathCompassItem.COMPASS));
		}
		player.sendSystemMessage(Component.literal(
				"已传送至第 %d 层中央基座（%s墙）。站在海晶灯上按 R：转动预览 12 层，走出路口确立"
						.formatted(session.currentLayer + 1, PlatformBuilder.wallName(session.currentLayer))
		).withStyle(ChatFormatting.AQUA));
	}

	public static void actExit(ServerPlayer player) {
		var server = player.level().getServer();
		MazeSession session = MazeSession.get(player.level());
		if (session == null) session = MazeSession.findAny(server);
		if (session == null) {
			player.sendSystemMessage(Component.literal("没有进行中的迷宫会话").withStyle(ChatFormatting.RED));
			return;
		}
		SelectionManager.disarm(player.getUUID());
		if (session.returnPos == null || session.returnDim == null) {
			ServerLevel level = server.getLevel(session.dimension);
			if (level == null) {
				player.sendSystemMessage(Component.literal("迷宫所在维度已不存在").withStyle(ChatFormatting.RED));
				return;
			}
			int gx = Mth.floor(session.centerX()), gz = Mth.floor(session.centerZ());
			int groundY = level.getHeight(net.minecraft.world.level.levelgen.Heightmap.Types.WORLD_SURFACE, gx, gz);
			player.teleportTo(level, gx + 0.5, groundY, gz + 0.5, java.util.Set.of(), player.getYRot(), player.getXRot(), false);
			player.sendSystemMessage(Component.literal("没有记录返回点，已传送到平台下方地面").withStyle(ChatFormatting.YELLOW));
			return;
		}
		ServerLevel level = server.getLevel(session.returnDim);
		if (level == null) {
			player.sendSystemMessage(Component.literal("返回维度已不存在").withStyle(ChatFormatting.RED));
			return;
		}
		Vec3 p = session.returnPos;
		player.teleportTo(level, p.x, p.y, p.z, java.util.Set.of(), player.getYRot(), player.getXRot(), false);
		session.returnPos = null;
		MazeSession.persist(level, session);
		player.sendSystemMessage(Component.literal("已返回进入前的位置").withStyle(ChatFormatting.YELLOW));
	}

	public static void actClear(ServerPlayer player) {
		ServerLevel level = player.level();
		MazeSession session = MazeSession.get(level);
		if (session == null) {
			player.sendSystemMessage(Component.literal("当前维度没有迷宫").withStyle(ChatFormatting.RED));
			return;
		}
		PlatformBuilder.clear(level, session);
		MazeSession.remove(level);
		SelectionManager.disarm(player.getUUID());
		player.sendSystemMessage(Component.literal("迷宫平台已清除").withStyle(ChatFormatting.GRAY));
	}

	public static void actGoto(ServerPlayer player, int layerNo) {
		MazeSession session = MazeSession.get(player.level());
		if (session == null) {
			player.sendSystemMessage(Component.literal("尚未生成迷宫").withStyle(ChatFormatting.RED));
			return;
		}
		SelectionManager.forceGoto(player, session, layerNo - 1);
		player.sendSystemMessage(Component.literal(
				"已切换到第 %d 层（%s墙）".formatted(layerNo, PlatformBuilder.wallName(layerNo - 1))
		).withStyle(ChatFormatting.LIGHT_PURPLE));
	}

	public static void actInfo(ServerPlayer player) {
		MazeSession session = MazeSession.get(player.level());
		if (session == null) {
			player.sendSystemMessage(Component.literal("当前维度没有迷宫会话。/maze4d book 获取启动器书").withStyle(ChatFormatting.GRAY));
			return;
		}
		MazeLayer layer = session.layer(session.currentLayer);
		player.sendSystemMessage(Component.literal(
				"迷宫会话：%s模式 尺寸%d 原点(%d,%d) 地板Y=%d 当前层=%d/12（%s墙） 本层锚点=%d 出口层=%d 完成=%d/12 链接=%d"
						.formatted(session.mode == MazeSession.Mode.HARD ? "困难" : "简单", session.size,
								session.minX, session.minZ, session.platformY,
								session.currentLayer + 1, PlatformBuilder.wallName(session.currentLayer),
								layer.anchors().size(), session.exitLayer + 1,
								session.completedLayers.size(), session.links.size())
		).withStyle(ChatFormatting.GRAY));
	}

	public static void actAnalyze(ServerPlayer player) {
		MazeSession session = MazeSession.get(player.level());
		if (session == null) {
			player.sendSystemMessage(Component.literal("尚未生成迷宫").withStyle(ChatFormatting.RED));
			return;
		}
		MazeLayer cur = session.layer(session.currentLayer);
		int treasures = 0;
		for (int[] g : session.goldCells(session.currentLayer)) {
			if (g[2] == 2) treasures++;
		}
		player.sendSystemMessage(Component.literal(
				"【第 %d 层·%s】区域 %d 个 · 锚点 %d 个 · 宝藏金块 %d · 死路 %d"
						.formatted(session.currentLayer + 1, PlatformBuilder.wallName(session.currentLayer),
								cur.regions().size(), cur.anchors().size(), treasures,
								MazeExit.countDeadEnds(cur))
		).withStyle(ChatFormatting.GRAY));

		StringBuilder sb = new StringBuilder("锚点（区域归属）：");
		for (int i = 0; i < cur.anchors().size(); i++) {
			sb.append(i + 1).append("(区").append(cur.anchorRegion(i) + 1).append(") ");
		}
		player.sendSystemMessage(Component.literal(sb.toString()).withStyle(ChatFormatting.GRAY));

		StringBuilder rb = new StringBuilder("区域：");
		for (com.h4.maze4d.gen.MazeLayer.Region r : cur.regions()) {
			int an = 0;
			for (int i = 0; i < cur.anchors().size(); i++) {
				if (cur.anchorRegion(i) == r.id()) an++;
			}
			rb.append(r.id() + 1).append("(锚").append(an)
					.append(session.isPathNode(session.currentLayer, r.id()) ? ",站" : "")
					.append(r.hasTreasure() ? ",宝" : "")
					.append(session.currentLayer == session.exitLayer && r.id() == session.exitRegion ? ",出口" : "")
					.append(") ");
		}
		player.sendSystemMessage(Component.literal(rb.toString()).withStyle(ChatFormatting.GRAY));

		player.sendSystemMessage(Component.literal(
				"【真出口】第 %d 层·区域 %d 的金块（进度树最深叶）；区域间步行不通，靠锚点楔形传送推进"
						.formatted(session.exitLayer + 1, session.exitRegion + 1)
		).withStyle(ChatFormatting.AQUA));

		// 世界侧边缘普查：平台最外 3 圈各圈在 y+1..y+3 的实心块数（诊断"厚边"用）
		ServerLevel lv = player.level();
		StringBuilder eb = new StringBuilder("边缘普查（每圈实心块数，y+1..y+3）：");
		for (int ring = 0; ring < 3; ring++) {
			int solid = 0;
			for (int dy = 1; dy <= 3; dy++) {
				for (int t = ring; t < session.size - ring; t++) {
					int[][] pts = {
							{ session.minX + t, session.minZ + ring },
							{ session.minX + t, session.minZ + session.size - 1 - ring },
							{ session.minX + ring, session.minZ + t },
							{ session.minX + session.size - 1 - ring, session.minZ + t }
					};
					for (int[] p : pts) {
						if (!lv.getBlockState(new net.minecraft.core.BlockPos(p[0], session.platformY + dy, p[1])).isAir()) {
							solid++;
						}
					}
				}
			}
			eb.append(" 圈").append(ring).append('=').append(solid);
		}
		player.sendSystemMessage(Component.literal(eb.toString()).withStyle(ChatFormatting.DARK_GRAY));

		long secs = session.runStartMs == 0 ? 0 : Math.max(0, (System.currentTimeMillis() - session.runStartMs) / 1000);
		player.sendSystemMessage(Component.literal(
				"【本局】已访 %d 层 %s；%s%s"
						.formatted(session.visitedLayers.size(), session.visitedLayers,
								session.runStartMs == 0 ? "尚未 enter 开局" : ("用时 " + secs + " 秒"),
								session.solved ? "；已通关" : "")
		).withStyle(ChatFormatting.GRAY));
	}
}
