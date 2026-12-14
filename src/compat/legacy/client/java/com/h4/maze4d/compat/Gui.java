package com.h4.maze4d.compat;

import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.resources.Identifier;

/**
 * GUI 兼容层 —— 26.3 及更早（legacy）。
 *
 * <p>这一代 {@code blit} 的首参是裸的 {@code RenderPipeline}，
 * 管线常量在 {@code net.minecraft.client.renderer.RenderPipelines} 上。</p>
 */
public final class Gui {
	private Gui() {}

	public static void blitTexture(GuiGraphicsExtractor g, Identifier texture,
								   int x, int y, float u, float v, int w, int h, int texW, int texH) {
		g.blit(net.minecraft.client.renderer.RenderPipelines.GUI_TEXTURED,
				texture, x, y, u, v, w, h, texW, texH);
	}
}
