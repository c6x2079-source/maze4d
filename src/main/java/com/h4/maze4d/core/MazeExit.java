package com.h4.maze4d.core;

import com.h4.maze4d.Maze4DMod;
import com.h4.maze4d.gen.MazeLayer;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;

import java.util.Set;

/**
 * 迷宫出口（终点）判定与宝箱落位。
 *
 * <p>区域化之后出口不再靠"整层最远死路 BFS"：每个区域的 gold 格由生成器给出
 * （{@link com.h4.maze4d.gen.MazeLayer.Region#goldX()}），金块分三类——
 * 通关出口（{@code session.exitLayer+exitRegion}）、进度路径站、宝藏缓存；
 * 踩到出口金块通关，踩到其余金块只给提示。</p>
 */
public final class MazeExit {
	private MazeExit() {}

	/** 出口金块旁第一个非墙邻格（宝箱位）；死路出口必有一个开放邻格 */
	public static int[] chestCell(MazeLayer layer, int[] exit) {
		int[][] dirs = { {0, 1}, {1, 0}, {0, -1}, {-1, 0} };
		int size = layer.size();
		for (int[] d : dirs) {
			int x = exit[0] + d[0], z = exit[1] + d[1];
			if (x < 0 || z < 0 || x >= size || z >= size) continue;
			if (!layer.isWall(x, z)) return new int[] { x, z };
		}
		return new int[] { exit[0], exit[1] };
	}

	/** 死路格数量（可通行且四邻可通行数 == 1 的方块数） */
	public static int countDeadEnds(MazeLayer layer) {
		int size = layer.size();
		int count = 0;
		for (int z = 1; z < size - 1; z++) {
			for (int x = 1; x < size - 1; x++) {
				if (layer.isWall(x, z)) continue;
				int open = 0;
				if (!layer.isWall(x + 1, z)) open++;
				if (!layer.isWall(x - 1, z)) open++;
				if (!layer.isWall(x, z + 1)) open++;
				if (!layer.isWall(x, z - 1)) open++;
				if (open == 1) count++;
			}
		}
		return count;
	}

	/** 服务端每 tick：踩金块判定 */
	public static void tick(MinecraftServer server) {
		for (ServerPlayer player : server.getPlayerList().getPlayers()) {
			ServerLevel level = player.level();
			MazeSession session = MazeSession.peek(level);
			if (session == null || session.solved) continue;
			if (player.getY() < session.platformY + 0.5 || player.getY() > session.platformY + 2.5) continue;
			int lx = (int) Math.floor(player.getX()) - session.minX;
			int lz = (int) Math.floor(player.getZ()) - session.minZ;
			if (lx < 0 || lz < 0 || lx >= session.size || lz >= session.size) continue;
			int kind = session.goldAt(session.currentLayer, lx, lz);
			if (kind == 0) continue;
			if (kind == 2) {
				if (System.currentTimeMillis() - session.lastTreasureMsgMs > 3000) {
					session.lastTreasureMsgMs = System.currentTimeMillis();
					int region = session.layer(session.currentLayer).regionOfBlock(lx, lz);
					if (session.isPathNode(session.currentLayer, region)) {
						player.displayClientMessage(Component.literal(
								"🧭 进度站达成！下一目标已更新（罗盘实装后生效）"
						).withStyle(ChatFormatting.AQUA), true);
					} else {
						player.displayClientMessage(Component.literal(
								"宝藏缓存：箱子在旁；这里不是逃离出口"
						).withStyle(ChatFormatting.GOLD), true);
					}
				}
				continue;
			}
			// kind == 1：通关！
			session.solved = true;
			long secs = (System.currentTimeMillis() - session.runStartMs) / 1000;
			player.sendSystemMessage(Component.literal(
					"🏆 通关！用时 %d 分 %d 秒，走过 %d 个层。/maze4d enter 可再挑战（重置计时）"
							.formatted(secs / 60, secs % 60, session.visitedLayers.size())
			).withStyle(ChatFormatting.GOLD));
			Maze4DMod.LOGGER.info("迷宫通关：用时 {}s，visited 层 {}", secs, session.visitedLayers);
			if (session.returnPos != null && session.returnDim != null) {
				ServerLevel rl = server.getLevel(session.returnDim);
				if (rl != null) {
					player.teleportTo(rl, session.returnPos.x, session.returnPos.y, session.returnPos.z,
							Set.of(), player.getYRot(), player.getXRot(), false);
				}
			}
		}
	}
}
