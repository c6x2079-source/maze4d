package com.h4.maze4d.core;

import com.h4.maze4d.Maze4DMod;
import com.h4.maze4d.gen.Anchor;
import com.h4.maze4d.gen.ConnectionGraph;
import com.h4.maze4d.gen.MazeLayer;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;

import java.util.HashMap;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * 4D 视角选择管理（v4：预览-确立分离 + 选择锁存 + 视角连续）。
 *
 * 交互流程：
 *  1. 站在锚点路口（海晶灯 2×2，容差 2 格）按 R：进入四维视角，
 *     视角吸附到该锚点最近的可通行走廊方向（openMask，兼容丁字/拐角）；
 *  2. 转动 = 预览 + 锁存：面向楔形即锁存该楔形目标并真实换块预览（视角连续不吸附）；
 *     一个锚点的 12 楔形一一对应全部 12 层（映射表保证），转一圈遍览不重样；
 *     正方向（±10°）= 预览原层；正方向停顿 1.5s = 清除锁存；
 *  3. 走出路口（>2.2 格）= 确立：有锁存 → 传送到锁存目标并落盘；无锁存 → 留在本层；
 *     确立朝向吸附到目标锚点最近的可通行走廊方向；
 *  4. 再按 R = 取消：换回原层、传回原锚点。
 *
 * 客户端通过 {@link #armedState()} 的不可变快照读取状态（原子配对，防撕裂读）。
 * 仅单人内容。
 */
public final class SelectionManager {
	/** 走出判定半径：超过该值视为走出十字路口（确立）。海晶灯角点距中心 √2≈1.41，
	 *  2.2 = 踏出灯面一两步即确立 */
	private static final double EXIT_RADIUS = 2.2;
	/** 正方向（分割线）容差：±10° 内视为「不选择」 */
	private static final float CARDINAL_TOLERANCE = 10.0f;
	/** 正方向停顿清除选择的时长（tick） */
	private static final int CLEAR_DWELL_TICKS = 30;
	/** 预览切换后的冷却 tick，防连发 */
	private static final int PREVIEW_COOLDOWN = 3;
	/** 楔形数量 */
	public static final int WEDGE_COUNT = 12;
	private static final float WEDGE_SPAN = 360.0f / WEDGE_COUNT;

	private static final Map<UUID, Selection> ARMED = new HashMap<>();

	/**
	 * 客户端渲染线程读取的不可变快照：层/锚点/原点/锁存原子配对发布。
	 */
	public record ArmedState(UUID player, int layer, int anchorIndex,
							 double centerX, double centerZ,
							 int originLayer, int originAnchor,
							 int latchLayer, int latchAnchor) {}

	private static volatile ArmedState STATE;

	/** 渲染线程用：当前四维视角快照（未武装返回 null） */
	public static ArmedState armedState() {
		return STATE;
	}

	private static final class Selection {
		final int originLayer;
		final int originAnchor;
		final float originYaw;
		int previewLayer;
		int anchorIndex;                 // 预览锚点
		final double[] anchorCenter = new double[2]; // 预览锚点中心（世界坐标）
		int lastZone = Integer.MIN_VALUE; // 上次楔形编号（-2 = 正方向）
		int cooldown;
		int lastBarKey = Integer.MIN_VALUE;
		/** 选择锁存：面向楔形即锁存目标；正方向停顿清除；确立后清空 */
		ConnectionGraph.Target latch;
		int latchZone = -3;
		/** 正方向连续停留 tick 数 */
		int cardinalDwell;

		Selection(int layer, int anchor, double cx, double cz, float yaw) {
			this.originLayer = layer;
			this.originAnchor = anchor;
			this.originYaw = yaw;
			this.previewLayer = layer;
			this.anchorIndex = anchor;
			this.anchorCenter[0] = cx;
			this.anchorCenter[1] = cz;
		}
	}

	private SelectionManager() {}

	/** 键位/命令入口：进入四维视角 / 取消并返回原层 */
	public static void toggle(ServerPlayer player) {
		UUID id = player.getUUID();
		if (ARMED.containsKey(id)) {
			cancel(player, ARMED.get(id));
			return;
		}
		MazeSession session = MazeSession.get(player.level());
		if (session == null) {
			player.sendSystemMessage(Component.literal("尚未生成迷宫：先用图鉴书或 /maze4d generate 生成").withStyle(ChatFormatting.RED));
			return;
		}
		int lx = Mth.floor(player.getX()) - session.minX;
		int lz = Mth.floor(player.getZ()) - session.minZ;
		int anchorIdx = session.anchorAt(lx, lz);
		if (anchorIdx < 0) {
			player.sendSystemMessage(Component.literal("需要站在锚点路口（海晶灯地面）上才能进入四维视角").withStyle(ChatFormatting.RED));
			return;
		}
		Anchor a = session.layer(session.currentLayer).anchors().get(anchorIdx);
		// 进入四维视角即吸附到最近的可通行走廊方向（正对路口）
		float snapped = snapToOpen(normalizeYaw(player.getYRot()), a.openMask());
		Selection sel = new Selection(session.currentLayer, anchorIdx,
				session.minX + a.x() + 1.0, session.minZ + a.z() + 1.0, snapped);
		sel.lastZone = -2; // 初始视为正方向（预览=原层）
		ARMED.put(id, sel);
		publish(player, sel);
		teleportTo(player, player.level(), sel.anchorCenter[0], session.platformY + 1.0, sel.anchorCenter[1], snapped);
		player.sendSystemMessage(Component.literal(
				"⟨四维视角⟩ 转动预览并选择 12 层；走出路口 = 确立；正对停顿 1.5s = 清除选择；R = 取消"
		).withStyle(ChatFormatting.LIGHT_PURPLE));
	}

	/** 取消：换回原层、传回原锚点、关闭视角 */
	private static void cancel(ServerPlayer player, Selection sel) {
		ARMED.remove(player.getUUID());
		STATE = null;
		MazeSession session = MazeSession.get(player.level());
		if (session == null) return;
		ServerLevel level = player.level();
		if (sel.previewLayer != sel.originLayer) {
			sweepEntities(level, session);
			PlatformBuilder.swapLayer(level, session, session.layer(sel.previewLayer), session.layer(sel.originLayer));
		}
		Anchor oa = session.layer(sel.originLayer).anchors().get(sel.originAnchor);
		float snapped = snapToOpen(sel.originYaw, oa.openMask());
		teleportTo(player, level, session.minX + oa.x() + 1.0, session.platformY + 1.0, session.minZ + oa.z() + 1.0, snapped);
		player.sendOverlayMessage(Component.literal(
				"已取消：回到第 %d 层".formatted(sel.originLayer + 1)
		).withStyle(ChatFormatting.GRAY));
	}

	public static void disarm(UUID playerId) {
		ARMED.remove(playerId);
		STATE = null;
	}

	/** 服务端每 tick 驱动：锁存/预览切换 + 走出确立 + 动作栏 */
	public static void tick(MinecraftServer server) {
		if (ARMED.isEmpty()) return;
		for (Map.Entry<UUID, Selection> entry : new HashMap<>(ARMED).entrySet()) {
			ServerPlayer player = server.getPlayerList().getPlayer(entry.getKey());
			if (player == null) { ARMED.remove(entry.getKey()); STATE = null; continue; }
			MazeSession session = MazeSession.get(player.level());
			if (session == null) { ARMED.remove(entry.getKey()); STATE = null; continue; }

			Selection sel = entry.getValue();
			double dx = player.getX() - sel.anchorCenter[0];
			double dz = player.getZ() - sel.anchorCenter[1];
			double dist = Math.sqrt(dx * dx + dz * dz);

			if (dist > EXIT_RADIUS) {
				commit(player, session, sel);
				ARMED.remove(entry.getKey());
				STATE = null;
				continue;
			}

			if (sel.cooldown > 0) {
				sel.cooldown--;
			} else {
				// 预览期间视角完全跟随鼠标（连续、不吸附）；楔形判定用原始偏航
				float yaw = normalizeYaw(player.getYRot());
				int zone = isCardinal(yaw) ? -2 : wedgeOf(yaw);
				if (zone == -2) {
					sel.cardinalDwell++;
					if (sel.latch != null && sel.cardinalDwell >= CLEAR_DWELL_TICKS) {
						sel.latch = null;
						sel.latchZone = -3;
						sel.cardinalDwell = 0;
						publish(player, sel);
						player.sendOverlayMessage(Component.literal(
								"选择已清除：现在走出将留在第 %d 层".formatted(session.currentLayer + 1)
						).withStyle(ChatFormatting.GREEN));
					}
				} else {
					sel.cardinalDwell = 0;
				}
				if (zone != sel.lastZone) {
					sel.lastZone = zone;
					if (zone == -2) {
						previewTo(player, session, sel,
								new ConnectionGraph.Target(sel.originLayer, sel.originAnchor), yaw);
					} else {
						ConnectionGraph.Target t =
								session.graph().target(sel.originLayer, sel.originAnchor, zone);
						sel.latch = t; // 面向楔形 = 锁存选择（与走出方向解耦）
						sel.latchZone = zone;
						previewTo(player, session, sel, t, yaw);
					}
				}
			}

			// 动作栏：锁存状态
			int barKey = (sel.latch == null) ? -1 : sel.latch.layer() * 16 + sel.latch.anchorIndex();
			if (sel.lastBarKey != barKey) {
				sel.lastBarKey = barKey;
				if (sel.latch == null) {
					player.sendOverlayMessage(Component.literal(
							"⟨4D⟩ 未选择：转动挑选楔形；现在走出 = 留在第 %d 层".formatted(session.currentLayer + 1)
					).withStyle(ChatFormatting.GREEN));
				} else {
					player.sendOverlayMessage(Component.literal(
							"前进或后退，保持视角不要转动。"
					).withStyle(ChatFormatting.AQUA));
				}
			}
		}
	}

	/** 预览切换：换平台 + 传送到预览锚点；视角保持玩家当前朝向（连续不跳跃）；不落盘、未确立 */
	private static void previewTo(ServerPlayer player, MazeSession session, Selection sel,
								  ConnectionGraph.Target t, float viewYaw) {
		ServerLevel level = player.level();
		if (t.layer() != sel.previewLayer) {
			sweepEntities(level, session);
			// 地板恒为海晶灯、永不改变，换层只处理墙与金块宝箱
			PlatformBuilder.swapLayer(level, session, session.layer(sel.previewLayer), session.layer(t.layer()));
		}
		sel.previewLayer = t.layer();
		sel.anchorIndex = t.anchorIndex();
		MazeLayer layer = session.layer(t.layer());
		Anchor ta = layer.anchors().get(t.anchorIndex());
		sel.anchorCenter[0] = session.minX + ta.x() + 1.0;
		sel.anchorCenter[1] = session.minZ + ta.z() + 1.0;
		sel.cooldown = PREVIEW_COOLDOWN;

		teleportTo(player, level, sel.anchorCenter[0], session.platformY + 1.0, sel.anchorCenter[1], viewYaw);
		publish(player, sel);
	}

	/** 走出确立：有锁存 = 传送到锁存目标并落盘；无锁存 = 留在本层正常进入迷宫 */
	private static void commit(ServerPlayer player, MazeSession session, Selection sel) {
		ServerLevel level = player.level();
		ConnectionGraph.Target dest = sel.latch;
		if (dest == null) {
			Anchor ca = session.layer(session.currentLayer).anchors().get(sel.anchorIndex);
			teleportTo(player, level, player.getX(), player.getY(), player.getZ(),
					snapToOpen(normalizeYaw(player.getYRot()), ca.openMask()));
			player.sendOverlayMessage(Component.literal(
					"留在第 %d 层".formatted(session.currentLayer + 1)
			).withStyle(ChatFormatting.GRAY));
			return;
		}
		MazeLayer destLayer = session.layer(dest.layer());
		session.recordLink(sel.originLayer, sel.originAnchor, sel.latchZone, dest.layer(), dest.anchorIndex());
		if (dest.layer() != sel.previewLayer) {
			// 停在正方向时平台已换回原层显示：确立时补换到锁存层
			sweepEntities(level, session);
			PlatformBuilder.swapLayer(level, session, session.layer(sel.previewLayer), destLayer);
		}
		// 确立到的正好是当前预览层时无需任何动作：墙已经是该层，地板恒为海晶灯
		if (dest.layer() != session.currentLayer) {
			session.currentLayer = dest.layer();
			session.visitedLayers.add(dest.layer());
			MazeSession.persist(level, session);
		}
		Anchor ta = destLayer.anchors().get(dest.anchorIndex());
		float snapped = snapToOpen(normalizeYaw(player.getYRot()), ta.openMask());
		teleportTo(player, level, session.minX + ta.x() + 1.0, session.platformY + 1.0,
				session.minZ + ta.z() + 1.0, snapped);
		if (dest.layer() == sel.originLayer && dest.anchorIndex() == sel.originAnchor) {
			player.sendOverlayMessage(Component.literal(
					"留在第 %d 层".formatted(dest.layer() + 1)
			).withStyle(ChatFormatting.GRAY));
		} else if (dest.layer() == sel.originLayer) {
			player.sendOverlayMessage(Component.literal(
					"确立：本层捷径 → 锚点 %d".formatted(dest.anchorIndex() + 1)
			).withStyle(ChatFormatting.GREEN));
		} else {
			player.sendOverlayMessage(Component.literal(
					"确立：已进入第 %d 层（%s）".formatted(dest.layer() + 1, PlatformBuilder.wallName(dest.layer()))
			).withStyle(ChatFormatting.LIGHT_PURPLE));
		}
		Maze4DMod.LOGGER.info("4D 确立：原第{}层锚{} → 第{}层锚{}",
				sel.originLayer + 1, sel.originAnchor + 1, dest.layer() + 1, dest.anchorIndex() + 1);
	}

	private static void publish(ServerPlayer player, Selection sel) {
		STATE = new ArmedState(player.getUUID(), sel.previewLayer, sel.anchorIndex,
				sel.anchorCenter[0], sel.anchorCenter[1], sel.originLayer, sel.originAnchor,
				sel.latch == null ? -1 : sel.latch.layer(),
				sel.latch == null ? -1 : sel.latch.anchorIndex());
	}

	private static void teleportTo(ServerPlayer player, ServerLevel level, double x, double y, double z, float yaw) {
		player.teleportTo(level, x, y, z, Set.of(), yaw, player.getXRot(), false);
	}

	/** 调试/书用：强制切换到指定层并传送到该层中央锚点 */
	public static void forceGoto(ServerPlayer player, MazeSession session, int layerIndex) {
		ServerLevel level = player.level();
		MazeLayer oldLayer = session.layer(session.currentLayer);
		MazeLayer newLayer = session.layer(layerIndex);
		if (layerIndex != session.currentLayer) {
			sweepEntities(level, session);
			PlatformBuilder.swapLayer(level, session, oldLayer, newLayer);
			session.currentLayer = layerIndex;
			MazeSession.persist(level, session);
		}
		Anchor center = newLayer.anchors().get(0); // get(0) 恒为中央锚点
		teleportTo(player, level,
				session.minX + center.x() + 1.0, session.platformY + 1.0, session.minZ + center.z() + 1.0,
				player.getYRot());
		ARMED.remove(player.getUUID());
		STATE = null;
	}

	/**
	 * 换层前清理平台内的非玩家实体（误入的怪物/掉落物等），
	 * 防止墙体重排后实体被刷进方块里。单人内容：直接丢弃。
	 */
	private static void sweepEntities(ServerLevel level, MazeSession session) {
		net.minecraft.world.phys.AABB box = new net.minecraft.world.phys.AABB(
				session.minX, session.platformY, session.minZ,
				session.minX + session.size,
				session.platformY + PlatformBuilder.CEILING_HEIGHT + 1,
				session.minZ + session.size);
		for (net.minecraft.world.entity.Entity e : level.getEntities((net.minecraft.world.entity.Entity) null, box,
				ent -> !(ent instanceof net.minecraft.world.entity.player.Player))) {
			e.discard();
		}
	}

	// ---------- 角度工具 ----------

	/** 归一化偏航角到 [0,360) */
	public static float normalizeYaw(float yaw) {
		return ((yaw % 360f) + 360f) % 360f;
	}

	/** 是否处于正方向（分割线）容差带内 */
	public static boolean isCardinal(float normYaw) {
		float r = normYaw % 90f;
		return r <= CARDINAL_TOLERANCE || r >= 90f - CARDINAL_TOLERANCE;
	}

	/** 角度差归一到 [-180,180) */
	public static float wrapDeg(float deg) {
		return ((deg + 180f) % 360f + 360f) % 360f - 180f;
	}

	/** 楔形编号：分割线在 30° 整数倍上，楔形 k = [30k, 30k+30) */
	public static int wedgeOf(float normYaw) {
		return (int) (normYaw / WEDGE_SPAN) % WEDGE_COUNT;
	}

	/** 偏航吸附到最近的 90° 倍数 */
	public static float snapToCardinal(float normYaw) {
		float snapped = Math.round(normYaw / 90f) * 90f;
		return snapped % 360f;
	}

	/**
	 * 偏航吸附到锚点最近的可通行走廊方向。
	 * openMask 位序 = MC 偏航正方向：bit0=0°(南)、bit1=90°(西)、bit2=180°(北)、bit3=270°(东)。
	 */
	public static float snapToOpen(float normYaw, int openMask) {
		float best = snapToCardinal(normYaw);
		float bestDiff = 999f;
		for (int bit = 0; bit < 4; bit++) {
			if ((openMask & (1 << bit)) == 0) continue;
			float card = bit * 90f;
			float diff = Math.abs(wrapDeg(normYaw - card));
			if (diff < bestDiff) {
				bestDiff = diff;
				best = card;
			}
		}
		return best;
	}
}
