package com.h4.maze4d.compat;

import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

/**
 * 界面兼容基类 —— 26.4 及更新（modern）。
 *
 * <p>26.4 把 {@code Screen#extractRenderState} 收敛成单参
 * {@code (GuiGraphicsExtractor)}；子类只实现 {@link #drawScreen} 即可。</p>
 */
public abstract class CompatScreen extends Screen {
	protected CompatScreen(Component title) {
		super(title);
	}

	@Override
	public void extractRenderState(GuiGraphicsExtractor gui) {
		super.extractRenderState(gui);
		drawScreen(gui);
	}

	/** 版本无关的绘制入口（背景与控件已由父类画好） */
	protected abstract void drawScreen(GuiGraphicsExtractor gui);
}
