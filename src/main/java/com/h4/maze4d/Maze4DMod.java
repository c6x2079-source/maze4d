package com.h4.maze4d;

import com.h4.maze4d.core.GameplayTick;
import com.h4.maze4d.core.Maze4DCommands;
import com.h4.maze4d.core.MazeExit;
import com.h4.maze4d.core.MazeSession;
import com.h4.maze4d.core.PlatformBuilder;
import com.h4.maze4d.core.SelectionManager;
import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.event.player.PlayerBlockBreakEvents;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * 4D 切片迷宫模组主入口。
 * 设计文档：D:\4D模组参考\设计评估-4D迷宫.md
 */
public class Maze4DMod implements ModInitializer {
	public static final String MOD_ID = "maze4d";
	public static final Logger LOGGER = LoggerFactory.getLogger(MOD_ID);

	@Override
	public void onInitialize() {
		GuideBookItem.register(id("guide_book"));
		PathCompassItem.register(id("path_compass"));

		// 创造模式物品栏：独立「四维迷宫」标签（只放图鉴书）
		net.minecraft.world.item.CreativeModeTab mazeTab =
				net.fabricmc.fabric.api.creativetab.v1.FabricCreativeModeTab.builder()
						.title(net.minecraft.network.chat.Component.literal("四维迷宫"))
						.icon(() -> new net.minecraft.world.item.ItemStack(GuideBookItem.GUIDE_BOOK))
						.displayItems((params, output) -> output.accept(GuideBookItem.GUIDE_BOOK))
						.build();
		net.minecraft.core.Registry.register(
				net.minecraft.core.registries.BuiltInRegistries.CREATIVE_MODE_TAB,
				net.minecraft.resources.ResourceKey.create(
						net.minecraft.core.registries.Registries.CREATIVE_MODE_TAB, id("maze4d_group")),
				mazeTab);

		// 界锚方块 + 物品
		WarpAnchorBlock.register(id("warp_anchor"));
		net.minecraft.core.Registry.register(net.minecraft.core.registries.BuiltInRegistries.ITEM,
				id("warp_anchor"), new net.minecraft.world.item.BlockItem(WarpAnchorBlock.BLOCK,
						new net.minecraft.world.item.Item.Properties()
								.setId(net.minecraft.resources.ResourceKey.create(
										net.minecraft.core.registries.Registries.ITEM, id("warp_anchor")))));

		CommandRegistrationCallback.EVENT.register((dispatcher, registryAccess, environment) ->
				Maze4DCommands.register(dispatcher));
		// 四维视角选择的服务端驱动：动作栏刷新 + 走出判定
		ServerTickEvents.END_SERVER_TICK.register(SelectionManager::tick);
		// 出口金块踩踏判定（通关）
		ServerTickEvents.END_SERVER_TICK.register(MazeExit::tick);
		// 足迹记录 + 整层完成事件
		ServerTickEvents.END_SERVER_TICK.register(GameplayTick::tick);

		// GUI/键位动作包接收（绕开不可靠的客户端命令通道）
		net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry.serverboundPlay()
				.register(com.h4.maze4d.core.Maze4DPayload.TYPE, com.h4.maze4d.core.Maze4DPayload.CODEC);
		net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking.registerGlobalReceiver(
				com.h4.maze4d.core.Maze4DPayload.TYPE,
				(payload, context) -> com.h4.maze4d.core.Maze4DCommands.dispatch(
						context.player(), payload.action(), payload.arg()));

		// M4 防挖穿：生存模式下禁止破坏迷宫平台范围内的方块（创造模式放行）
		PlayerBlockBreakEvents.BEFORE.register((world, player, pos, state, blockEntity) -> {
			if (!(world instanceof ServerLevel serverLevel)) return true;
			if (player.isCreative()) return true;
			MazeSession session = MazeSession.get(serverLevel);
			if (session == null) return true;
			boolean inside = pos.getX() >= session.minX && pos.getX() < session.minX + session.size
					&& pos.getZ() >= session.minZ && pos.getZ() < session.minZ + session.size
					&& pos.getY() >= session.platformY && pos.getY() <= session.platformY + PlatformBuilder.CEILING_HEIGHT;
			if (!inside) return true;
			player.sendOverlayMessage(Component.literal("迷宫结构不可破坏（创造模式除外）").withStyle(ChatFormatting.RED));
			return false;
		});

		LOGGER.info("Maze4D 已加载：/maze4d book 获取启动器书");
	}

	public static Identifier id(String path) {
		return Identifier.fromNamespaceAndPath(MOD_ID, path);
	}
}
