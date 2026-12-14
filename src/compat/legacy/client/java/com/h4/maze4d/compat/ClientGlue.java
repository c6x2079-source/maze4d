package com.h4.maze4d.compat;

import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelRenderEvents;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.gizmos.DrawableGizmoPrimitives;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.resources.Identifier;

import java.util.function.Consumer;

/**
 * 客户端事件挂载兼容层 —— 26.2 / 26.3（legacy）。
 *
 * <ul>
 *   <li>{@code HudElement#extractRenderState} 多一个 {@code DeltaTracker} 参数；</li>
 *   <li>世界渲染事件的上下文是 {@code LevelRenderContext}（26.4 才拆出 {@code LevelSubmitContext}）；</li>
 *   <li>gizmo 已用 {@code submit(...)} 提交；</li>
 *   <li>F1 隐藏界面状态已在 {@code Minecraft.gui.hud}。</li>
 * </ul>
 */
public final class ClientGlue {
	private ClientGlue() {}

	/** 世界渲染回调用的中立上下文：绘制用 gizmos，收尾调 submit() */
	public record SubmitCtx(DrawableGizmoPrimitives gizmos,
							SubmitNodeCollector collector,
							CameraRenderState camera) {
		public void submit() {
			if (camera == null) return; // 该帧相机状态尚未抽取：跳过本帧（不伪造相机，避免错位）
			gizmos.submit(collector, camera, false);
		}
	}

	public static void registerHud(Identifier id, Consumer<GuiGraphicsExtractor> fn) {
		HudElementRegistry.addLast(id, (gui, deltaTracker) -> fn.accept(gui));
	}

	public static void registerGizmos(Consumer<SubmitCtx> fn) {
		LevelRenderEvents.BEFORE_GIZMOS.register(ctx -> fn.accept(new SubmitCtx(
				new DrawableGizmoPrimitives(),
				ctx.submitNodeCollector(),
				ctx.levelState().cameraRenderState)));
	}

	public static boolean hudHidden() {
		return Minecraft.getInstance().gui.hud.isHidden();
	}
}
