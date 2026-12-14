package com.h4.maze4d.core;

import com.h4.maze4d.Maze4DMod;
import com.h4.maze4d.compat.BlocksCompat;
import com.h4.maze4d.gen.Anchor;
import com.h4.maze4d.gen.MazeLayer;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.levelgen.Heightmap;

import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 悬浮平台的扫描、构建、换层与清除。
 * 结构（自下而上）：
 *   platformY     ：地板（玻璃，透光，避免平台下方变暗刷怪）；锚点路口 2×2 嵌海晶灯（与玻璃齐平）
 *   platformY+1~3 ：迷宫墙（3 格高，每层使用不同的方块材质以便辨识）
 *   platformY+4   ：全覆盖屏障天花板（整个迷宫密封包裹，无法搭柱逃出）
 */
public final class PlatformBuilder {
	/** 默认平台边长（方块）= 2×2 区块；实际尺寸存于 MazeSession.size */
	public static final int DEFAULT_SIZE = 32;
	/** 走廊宽度（方块） */
	public static final int CORRIDOR_WIDTH = 2;
	/** 迷宫墙高 */
	public static final int WALL_HEIGHT = 3;
	/** 平台地板距地面最高点的悬空高度 */
	public static final int GROUND_GAP = 5;
	/** 天花板高度（相对地板）= 墙高 + 1 */
	public static final int CEILING_HEIGHT = WALL_HEIGHT + 1;
	/** 清除边界框的余量 */
	public static final int CLEAR_MARGIN = 3;

	/** 12 层各自的墙体材质（辨识度：每层一种方块） */
	public static final Block[] LAYER_WALLS = {
			Blocks.STONE_BRICKS,             // 第 1 层：石砖
			Blocks.BRICKS,                   // 第 2 层：红砖
			Blocks.SANDSTONE,                // 第 3 层：砂岩
			Blocks.QUARTZ_BLOCK,             // 第 4 层：石英
			Blocks.PRISMARINE,               // 第 5 层：海晶石
			Blocks.NETHER_BRICKS,            // 第 6 层：地狱砖
			Blocks.END_STONE_BRICKS,         // 第 7 层：末地石砖
			Blocks.DEEPSLATE_BRICKS,         // 第 8 层：深板岩砖
			Blocks.POLISHED_BLACKSTONE_BRICKS, // 第 9 层：磨制黑石砖
			Blocks.PURPUR_BLOCK,             // 第 10 层：紫珀
			Blocks.MUD_BRICKS,               // 第 11 层：泥砖
			BlocksCompat.oxidizedCutCopper(), // 第 12 层：氧化铜（26.2 起 API 变了，见兼容层）
	};

	/** 层墙体材质中文名（用于提示信息） */
	public static final String[] LAYER_WALL_NAMES = {
			"石砖", "红砖", "砂岩", "石英", "海晶石", "地狱砖",
			"末地石砖", "深板岩砖", "黑石砖", "紫珀", "泥砖", "氧化铜",
	};

	/** 层代表色（0xRRGGBB，与墙体材质对应，供幽灵渲染/HUD 使用） */
	public static final int[] LAYER_WALL_COLORS = {
			0x7F7F7F, // 石砖
			0x96533E, // 红砖
			0xD8C384, // 砂岩
			0xECE6DF, // 石英
			0x5BA99A, // 海晶石
			0x2C161A, // 地狱砖
			0xDDDCA5, // 末地石砖
			0x4A4A4F, // 深板岩砖
			0x352A31, // 黑石砖
			0xA97CA9, // 紫珀
			0x8F6A4B, // 泥砖
			0x52A68C, // 氧化铜
	};

	public static int wallColor(int layerIndex) {
		return LAYER_WALL_COLORS[layerIndex % LAYER_WALL_COLORS.length];
	}

	private PlatformBuilder() {}

	public static Block wallBlock(int layerIndex) {
		return LAYER_WALLS[layerIndex % LAYER_WALLS.length];
	}

	public static String wallName(int layerIndex) {
		return LAYER_WALL_NAMES[layerIndex % LAYER_WALL_NAMES.length];
	}

	/**
	 * 以玩家所在区块为基准计算平台原点：
	 * 平台 32×32 覆盖玩家区块与其西北相邻区块，平台中心恰为四区块交点（中央基座所在）。
	 */
	public static int[] computeOrigin(Player player, int size) {
		int cx = Mth.floor(player.getX()) >> 4;
		int cz = Mth.floor(player.getZ()) >> 4;
		return new int[] { (cx << 4) - size / 2, (cz << 4) - size / 2 };
	}

	/** 扫描区域内最高点（返回第一个非空气方块的上一格），用于确定悬浮高度 */
	public static int scanTop(ServerLevel level, int minX, int minZ, int size) {
		int top = level.getMinY();
		for (int x = minX; x < minX + size; x++) {
			for (int z = minZ; z < minZ + size; z++) {
				int h = level.getHeight(Heightmap.Types.WORLD_SURFACE, x, z);
				if (h > top) top = h;
			}
		}
		return top;
	}

	/** 平台顶端（含屏障天花板）是否超出建筑上限 */
	public static boolean exceedsBuildLimit(ServerLevel level, int platformY) {
		return platformY + CEILING_HEIGHT > level.getMaxY();
	}

	/** 构建平台并实体化指定层迷宫（地板 + 墙 + 锚点标记 + 天花板） */
	public static void build(ServerLevel level, MazeSession session, MazeLayer layer) {
		int minX = session.minX, minZ = session.minZ, y = session.platformY;
		int size = session.size;
		BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
		Block wall = wallBlock(layer.layerIndex());

		// 地板：整片海晶灯（亮度 15）。
		// 一来平台悬在天空、夜里也是亮的，不会刷怪；二来地板恒定不变，
		// 换层时完全不用再碰它（原本每次换层要重刷 size² 格地板，是最大的一笔写入），
		// 三来整片高亮地板也让迷宫内部看得更清楚。层色提示交给 3 格高的墙承担。
		for (int x = 0; x < size; x++) {
			for (int z = 0; z < size; z++) {
				level.setBlock(pos.set(minX + x, y, minZ + z), Blocks.SEA_LANTERN.defaultBlockState(), Block.UPDATE_CLIENTS);
			}
		}

		// 迷宫墙：3 格高，本层专属材质
		for (int x = 0; x < size; x++) {
			for (int z = 0; z < size; z++) {
				if (layer.isWall(x, z)) {
					for (int dy = 1; dy <= WALL_HEIGHT; dy++) {
						level.setBlock(pos.set(minX + x, y + dy, minZ + z), wall.defaultBlockState(), Block.UPDATE_CLIENTS);
					}
				}
			}
		}

		// 锚点地板 = 玻璃（与走廊一致）；锚点标记由客户端超立方体线框承担，不再放实体方块。
		// （旧存档的界锚方块在 swapLayer 里会被清回玻璃。）

		// 金块+宝箱（区域制）：出口金块与掷中的宝藏金块各配一箱
		for (int[] g : session.goldCells(layer.layerIndex())) {
			level.setBlock(pos.set(minX + g[0], y, minZ + g[1]),
					Blocks.GOLD_BLOCK.defaultBlockState(), Block.UPDATE_CLIENTS);
			int[] cc = MazeExit.chestCell(layer, g);
			placeChest(level, pos, minX + cc[0], y + 1, minZ + cc[1]);
		}

		// 屏障天花板：全覆盖一层，把迷宫整个包裹（墙 3 格 + 天花板 = 密封盒）
		int ceilingY = y + CEILING_HEIGHT;
		if (ceilingY <= level.getMaxY()) {
			for (int x = 0; x < size; x++) {
				for (int z = 0; z < size; z++) {
					level.setBlock(pos.set(minX + x, ceilingY, minZ + z), Blocks.BARRIER.defaultBlockState(), Block.UPDATE_CLIENTS);
				}
			}
		}
	}

	/**
	 * 增量换层：新层的墙全部按本层材质重建（不同层材质必不同，因此凡是新层的墙格都要重刷，
	 * 避免旧层材质残留），旧层独有的墙格清为空气。
	 *
	 * <p>地板恒为整片海晶灯、永不改变，所以这里完全不碰地板——预览期与确立期开销一致，
	 * 不需要再区分「要不要同步地板」。</p>
	 */
	public static void swapLayer(ServerLevel level, MazeSession session, MazeLayer oldLayer, MazeLayer newLayer) {
		int minX = session.minX, minZ = session.minZ, y = session.platformY;
		int size = session.size;
		BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
		Block newWall = wallBlock(newLayer.layerIndex());
		net.minecraft.world.level.block.state.BlockState newWallState = newWall.defaultBlockState();
		long t0 = System.nanoTime();

		// 墙：新层的墙全部重建为本层材质；仅旧层有墙的位置清为空气
		for (int x = 0; x < size; x++) {
			for (int z = 0; z < size; z++) {
				boolean ow = oldLayer.isWall(x, z), nw = newLayer.isWall(x, z);
				if (nw) {
					for (int dy = 1; dy <= WALL_HEIGHT; dy++) {
						level.setBlock(pos.set(minX + x, y + dy, minZ + z), newWallState, Block.UPDATE_CLIENTS);
					}
				} else if (ow) {
					for (int dy = 1; dy <= WALL_HEIGHT; dy++) {
						level.setBlock(pos.set(minX + x, y + dy, minZ + z), Blocks.AIR.defaultBlockState(), Block.UPDATE_CLIENTS);
					}
				}
			}
		}

		// 金块+宝箱差异（区域制）：旧层全撤（复位成海晶灯地板）、新层全放
		for (int[] g : session.goldCells(oldLayer.layerIndex())) {
			level.setBlock(pos.set(minX + g[0], y, minZ + g[1]), Blocks.SEA_LANTERN.defaultBlockState(), Block.UPDATE_CLIENTS);
			int[] oc = MazeExit.chestCell(oldLayer, g);
			level.setBlock(pos.set(minX + oc[0], y + 1, minZ + oc[1]), Blocks.AIR.defaultBlockState(), Block.UPDATE_CLIENTS);
		}
		for (int[] g : session.goldCells(newLayer.layerIndex())) {
			level.setBlock(pos.set(minX + g[0], y, minZ + g[1]), Blocks.GOLD_BLOCK.defaultBlockState(), Block.UPDATE_CLIENTS);
			int[] nc = MazeExit.chestCell(newLayer, g);
			placeChest(level, pos, minX + nc[0], y + 1, minZ + nc[1]);
		}

		// 性能观测：换层是热路径，大尺寸下单次开销值得盯住
		long ms = (System.nanoTime() - t0) / 1_000_000L;
		if (ms >= 8) {
			Maze4DMod.LOGGER.info("[maze4d] swapLayer {}→{} 用时 {}ms", 
					oldLayer.layerIndex() + 1, newLayer.layerIndex() + 1, ms);
		}
	}

	/** 放箱并装入附魔金苹果 ×1（放置后回读校验，失败落日志） */
	private static void placeChest(ServerLevel level, BlockPos.MutableBlockPos pos, int x, int y, int z) {
		level.setBlock(pos.set(x, y, z), Blocks.CHEST.defaultBlockState(), Block.UPDATE_CLIENTS | Block.UPDATE_NEIGHBORS);
		net.minecraft.world.level.block.state.BlockState st = level.getBlockState(pos);
		if (!st.is(Blocks.CHEST)) {
			// 重试一次（状态被邻接更新吃掉等情况）
			level.setBlock(pos.set(x, y, z), Blocks.CHEST.defaultBlockState(), 3);
			st = level.getBlockState(pos);
		}
		boolean filled = false;
		if (level.getBlockEntity(pos) instanceof net.minecraft.world.level.block.entity.ChestBlockEntity chest) {
			chest.setItem(0, new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.ENCHANTED_GOLDEN_APPLE));
			chest.setChanged(); // 标脏：确保内容落盘且开箱不触发任何战利品表
			filled = !chest.getItem(0).isEmpty();
		}
		// 换层包风暴下客户端可能漏渲染：强制补发一次方块更新
		net.minecraft.world.level.block.state.BlockState st2 = level.getBlockState(pos);
		level.sendBlockUpdated(pos, st2, st2, Block.UPDATE_CLIENTS);
		Maze4DMod.LOGGER.info("[maze4d] 宝箱放置 ({},{},{}) state={} 装填={}", x, y, z, st.getBlock(), filled);
	}

	/** 锚点 2×2 格 → corner 属性（dx + dz*2） */
	private static Map<Long, Integer> anchorCells(MazeLayer layer) {
		Map<Long, Integer> cells = new HashMap<>();
		List<Anchor> anchors = layer.anchors();
		for (Anchor a : anchors) {
			for (int dx = 0; dx < 2; dx++) {
				for (int dz = 0; dz < 2; dz++) {
					cells.put((((long) (a.x() + dx)) << 32) | (long) (a.z() + dz), dx + dz * 2);
				}
			}
		}
		return cells;
	}

	/** 清除平台（恢复为空气），按记录的边界框 */
	public static void clear(ServerLevel level, MazeSession session) {
		int minX = session.minX, minZ = session.minZ, y = session.platformY;
		int size = session.size;
		int top = Math.min(y + CEILING_HEIGHT + CLEAR_MARGIN, level.getMaxY());
		BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
		for (int x = 0; x < size; x++) {
			for (int z = 0; z < size; z++) {
				for (int by = y; by <= top; by++) {
					BlockPos p = pos.set(minX + x, by, minZ + z);
					if (!level.getBlockState(p).isAir()) {
						level.setBlock(p, Blocks.AIR.defaultBlockState(), Block.UPDATE_CLIENTS);
					}
				}
			}
		}
	}
}
