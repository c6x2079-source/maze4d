package com.h4.maze4d.compat;

import com.mojang.blaze3d.vertex.PoseStack;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelRenderEvents;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.gizmos.DrawableGizmoPrimitives;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.resources.Identifier;

import java.util.function.Consumer;

/**
 * 客户端事件挂载兼容层 —— 26.1 线（legacy2）。
 *
 * <p>与 26.2/26.3 的两点差别：</p>
 * <ul>
 *   <li>gizmo 还没有 {@code submit(...)}，仍是老式
 *       {@code render(PoseStack, MultiBufferSource, CameraRenderState, Matrix4fc)}；</li>
 *   <li>F1 隐藏界面状态还在 {@code Minecraft.options.hideGui}（{@code Gui} 尚未挂 {@code hud} 字段）。</li>
 * </ul>
 */
public final class ClientGlue {
	private ClientGlue() {}

	/** 世界渲染回调用的中立上下文：绘制用 gizmos，收尾调 submit() */
	public record SubmitCtx(DrawableGizmoPrimitives gizmos,
							CameraRenderState camera,
							PoseStack poseStack,
							MultiBufferSource bufferSource) {
		public void submit() {
			if (camera == null) return; // 该帧相机状态尚未抽取：跳过本帧（不伪造相机，避免错位）
			// 老接口自己拿投影矩阵：CameraRenderState 上就有
			gizmos.render(poseStack, bufferSource, camera, camera.projectionMatrix);
		}
	}

	public static void registerHud(Identifier id, Consumer<GuiGraphicsExtractor> fn) {
		HudElementRegistry.addLast(id, (gui, deltaTracker) -> fn.accept(gui));
	}

	public static void registerGizmos(Consumer<SubmitCtx> fn) {
		LevelRenderEvents.BEFORE_GIZMOS.register(ctx -> fn.accept(new SubmitCtx(
				new DrawableGizmoPrimitives(),
				ctx.levelState().cameraRenderState,
				ctx.poseStack(),
				ctx.bufferSource())));
	}

	public static boolean hudHidden() {
		return Minecraft.getInstance().options.hideGui;
	}
}
