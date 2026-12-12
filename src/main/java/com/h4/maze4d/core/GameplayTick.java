package com.h4.maze4d.core;

import com.h4.maze4d.Maze4DMod;
import com.h4.maze4d.gen.MazeLayer;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;

/**
 * 玩法层每 tick 驱动：足迹记录 + 整层完成事件 + 视线迷雾揭示。
 *
 * 迷雾揭示 = 以玩家为圆心的射线检测（半径 10）：视线不被墙挡到的格子全部记入
 * 「见过」位图；挡路的墙格本身记为见过、其后隐藏。站在路口时辐射面最大，
 * 走廊里只露眼前一段——探索感来自「看见」而非「撞到」。
 */
public final class GameplayTick {
	private static final int SEE_RADIUS = 10;
	private static final int REVEAL_PERIOD = 4; // 每 4 tick 扫一次

	private GameplayTick() {}

	public static void tick(MinecraftServer server) {
		boolean revealTick = (server.getTickCount() % REVEAL_PERIOD) == 0;
		for (ServerPlayer player : server.getPlayerList().getPlayers()) {
			ServerLevel level = player.level();
			MazeSession session = MazeSession.peek(level);
			if (session == null) continue;
			double y = player.getY();
			if (y < session.platformY + 0.5 || y > session.platformY + 2.5) continue;
			int lx = Mth.floor(player.getX()) - session.minX;
			int lz = Mth.floor(player.getZ()) - session.minZ;
			if (lx < 0 || lz < 0 || lx >= session.size || lz >= session.size) continue;

			if (revealTick) {
				revealAround(session, lx, lz);
				if (server.getTickCount() % 200 == 0) {
					MazeSession.persist(level, session); // 视线进度定期落盘
				}
			}

			updateCompass(player, session);

			int rc = session.markVisited(session.currentLayer, lx, lz);
			if (rc == 1) {
				int region = session.layer(session.currentLayer).regionOfBlock(lx, lz);
				player.sendSystemMessage(Component.literal(
						"📘 第 %d 层·区域 %d 探索完成！".formatted(session.currentLayer + 1, region + 1)
				).withStyle(ChatFormatting.AQUA));
				Maze4DMod.LOGGER.info("第{}层区域{}完成", session.currentLayer + 1, region + 1);
			} else if (rc == 2) {
				player.sendSystemMessage(Component.literal(
						"📘 第 %d 层探索完成！%s"
								.formatted(session.currentLayer + 1,
										session.mode == MazeSession.Mode.EASY
												? "图鉴书已揭示该层完整地图"
												: "（困难模式：没有地图奖励，靠你的记忆）")
				).withStyle(ChatFormatting.GOLD));
				Maze4DMod.LOGGER.info("第{}层探索完成（mode={}）", session.currentLayer + 1, session.mode);
			}
		}
	}

	/** 进度罗盘：重写 lodestone_tracker 指向当前目标；踩过首站后加光泽换形态 */
	private static void updateCompass(ServerPlayer player, MazeSession session) {
		for (net.minecraft.world.InteractionHand hand : net.minecraft.world.InteractionHand.values()) {
			net.minecraft.world.item.ItemStack stack = player.getItemInHand(hand);
			if (!stack.is(com.h4.maze4d.PathCompassItem.COMPASS)) continue;
			net.minecraft.core.BlockPos target = session.compassTargetBlock();
			net.minecraft.world.item.component.LodestoneTracker cur =
					stack.get(net.minecraft.core.component.DataComponents.LODESTONE_TRACKER);
			boolean stage = session.progressIndex() > 0;
			boolean need = cur == null
					|| cur.target().isEmpty()
					|| !cur.target().get().pos().equals(target)
					|| stage != stack.has(net.minecraft.core.component.DataComponents.ENCHANTMENT_GLINT_OVERRIDE);
			if (!need) continue;
			stack.set(net.minecraft.core.component.DataComponents.LODESTONE_TRACKER,
					new net.minecraft.world.item.component.LodestoneTracker(
							java.util.Optional.of(net.minecraft.core.GlobalPos.of(session.dimension, target)), false));
			if (stage) {
				stack.set(net.minecraft.core.component.DataComponents.ENCHANTMENT_GLINT_OVERRIDE, true);
			} else {
				stack.set(net.minecraft.core.component.DataComponents.ENCHANTMENT_GLINT_OVERRIDE, false);
			}
			int idx = session.progressIndex();
			int total = session.graph().progressionPath().size();
			stack.set(net.minecraft.core.component.DataComponents.CUSTOM_NAME,
					net.minecraft.network.chat.Component.literal(
							"进度罗盘 · 第 %d/%d 站".formatted(idx + 1, total))
							.withStyle(net.minecraft.ChatFormatting.AQUA));
		}
	}

	/** 视线辐射：半径内射线可达格记为「见过」；挡路墙记为见过后停止 */
	private static void revealAround(MazeSession session, int px, int pz) {
		int layer = session.currentLayer;
		MazeLayer mz = session.layer(layer);
		int n = session.size;
		session.markSeen(layer, px, pz);
		for (int dz = -SEE_RADIUS; dz <= SEE_RADIUS; dz++) {
			for (int dx = -SEE_RADIUS; dx <= SEE_RADIUS; dx++) {
				if (dx * dx + dz * dz > SEE_RADIUS * SEE_RADIUS) continue;
				int x = px + dx, z = pz + dz;
				if (x < 0 || z < 0 || x >= n || z >= n) continue;
				int steps = Math.max(Math.abs(dx), Math.abs(dz));
				if (steps <= 1) {
					session.markSeen(layer, x, z);
					continue;
				}
				boolean blocked = false;
				for (int i = 1; i < steps; i++) {
					int xi = px + (dx * i) / steps;
					int zi = pz + (dz * i) / steps;
					if (mz.isWall(xi, zi)) {
						session.markSeen(layer, xi, zi); // 挡路的墙露出这一面
						blocked = true;
						break;
					}
				}
				if (!blocked) {
					session.markSeen(layer, x, z);
				}
			}
		}
		// 视线揭示也落盘（完成/确立等 persist 点会带上）
	}
}
