package com.h4.maze4d.compat;

import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

/**
 * 界面兼容基类 —— 26.3 及更早（legacy）。
 *
 * <p>这一代 {@code Screen#extractRenderState} 仍是四参
 * {@code (GuiGraphicsExtractor, int mouseX, int mouseY, float partialTick)}，
 * 子类只实现 {@link #drawScreen} 即可，无需关心版本签名。</p>
 */
public abstract class CompatScreen extends Screen {
	protected CompatScreen(Component title) {
		super(title);
	}

	@Override
	public void extractRenderState(GuiGraphicsExtractor gui, int mouseX, int mouseY, float partialTick) {
		super.extractRenderState(gui, mouseX, mouseY, partialTick);
		drawScreen(gui);
	}

	/** 版本无关的绘制入口（背景与控件已由父类画好） */
	protected abstract void drawScreen(GuiGraphicsExtractor gui);
}
