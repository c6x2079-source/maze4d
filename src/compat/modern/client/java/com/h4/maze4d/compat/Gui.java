package com.h4.maze4d.compat;

import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.resources.Identifier;

/**
 * GUI 兼容层 —— 26.4 及更新（modern）。
 *
 * <p>26.4 把 GUI 管线常量的类型从 {@code RenderPipeline} 提升为专门的
 * {@code net.minecraft.client.gui.GuiPipeline}；{@code blit} 首参随之改变。</p>
 */
public final class Gui {
	private Gui() {}

	public static void blitTexture(GuiGraphicsExtractor g, Identifier texture,
								   int x, int y, float u, float v, int w, int h, int texW, int texH) {
		g.blit(net.minecraft.client.gui.GuiPipeline.TEXTURED,
				texture, x, y, u, v, w, h, texW, texH);
	}
}
