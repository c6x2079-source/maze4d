package com.h4.maze4d.client;

import com.mojang.blaze3d.platform.InputConstants;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keybinding.v1.KeyBindingHelper;
import net.fabricmc.fabric.api.client.rendering.v1.HudRenderCallback;
import net.fabricmc.fabric.api.client.rendering.v1.world.WorldRenderEvents;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.resources.Identifier;
import org.lwjgl.glfw.GLFW;

/**
 * 客户端入口：注册「四维视角」键位（默认 R）。
 * 按下时向整合服务端发送 /maze4d arm 切换激活状态——
 * 借命令通道实现，无需自定义网络包（单人内容）。
 * M3 阶段将在这里追加 B 档幽灵渲染（12 楔形放射预览）。
 */
public class Maze4DClient implements ClientModInitializer {
	/** 自定义键位分类（翻译键：key.categories.maze4d.selection） */
	private static final KeyMapping.Category CATEGORY =
			KeyMapping.Category.register(Identifier.fromNamespaceAndPath("maze4d", "selection"));

	public static KeyMapping selectKey;
	public static KeyMapping hudKey;

	/** 发送动作包（GUI/键位统一通道） */
	public static void sendAction(int action, int arg) {
		Minecraft mc = Minecraft.getInstance();
		if (mc.player != null) {
			com.h4.maze4d.Maze4DMod.LOGGER.info("[maze4d] 客户端发送动作包: action={} arg={}", action, arg);
			net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking.send(
					new com.h4.maze4d.core.Maze4DPayload(action, arg));
		}
	}

	/**
	 * 单人直连执行服务端命令（备用通道，仅聊天/调试用）。
	 * （书界面按钮与 R/H 键统一走这里。）
	 */
	public static void runServerCommand(String cmd) {
		Minecraft mc = Minecraft.getInstance();
		net.minecraft.server.MinecraftServer server = mc.getSingleplayerServer();
		if (server == null || mc.player == null) {
			com.h4.maze4d.Maze4DMod.LOGGER.warn("[maze4d] runServerCommand 无整合服务端: {}", cmd);
			return;
		}
		net.minecraft.server.level.ServerPlayer sp = server.getPlayerList().getPlayer(mc.player.getUUID());
		if (sp == null) {
			com.h4.maze4d.Maze4DMod.LOGGER.warn("[maze4d] runServerCommand 找不到服务端玩家: {}", cmd);
			return;
		}
		com.h4.maze4d.Maze4DMod.LOGGER.info("[maze4d] 界面执行命令: {}", cmd);
		try {
			server.executeBlocking(() -> {
				try {
					server.getCommands().performPrefixedCommand(sp.createCommandSourceStack(), cmd);
				} catch (Throwable t) {
					com.h4.maze4d.Maze4DMod.LOGGER.error("[maze4d] 服务端执行命令异常: {}", cmd, t);
				}
			});
		} catch (Throwable t) {
			com.h4.maze4d.Maze4DMod.LOGGER.error("[maze4d] 客户端提交命令异常: {}", cmd, t);
		}
	}

	@Override
	public void onInitializeClient() {
		// 图鉴书右键 → 自定义书界面（迷雾地图 + 按钮）
		com.h4.maze4d.GuideBookItem.SCREEN_OPENER = (player, hand) -> {
			com.h4.maze4d.Maze4DMod.LOGGER.info("[maze4d] 图鉴书右键，打开界面");
			MazeBookScreen.open();
		};

		selectKey = KeyBindingHelper.registerKeyBinding(new KeyMapping(
				"key.maze4d.select",
				InputConstants.Type.KEYSYM,
				GLFW.GLFW_KEY_R,
				CATEGORY
		));

		ClientTickEvents.END_CLIENT_TICK.register(client -> {
			while (selectKey.consumeClick()) {
				sendAction(1, 0);
			}
		});

		// B 档幽灵预览 · 第一版：HUD 四维罗盘（含目标层小地图，测试期保留）
		HudRenderCallback.EVENT.register((gui, tickCounter) -> Maze4DHud.render(gui));

		// B 档幽灵渲染 · 世界内版（正式版体验）：目标层三维幽灵墙 + 12 楔形地扇 + 落点光柱
		WorldRenderEvents.BEFORE_TRANSLUCENT.register(MazeGhostRenderer::render);

		// HUD 辅助开关改为服务端命令（困难模式下打开会记作弊标记）
		hudKey = KeyBindingHelper.registerKeyBinding(new KeyMapping(
				"key.maze4d.hud",
				InputConstants.Type.KEYSYM,
				GLFW.GLFW_KEY_H,
				CATEGORY
		));
		ClientTickEvents.END_CLIENT_TICK.register(client -> {
			while (hudKey.consumeClick()) {
				sendAction(2, 0);
			}
		});
	}
}
