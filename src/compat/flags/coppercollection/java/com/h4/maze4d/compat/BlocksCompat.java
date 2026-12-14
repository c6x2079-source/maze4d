package com.h4.maze4d.compat;

import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;

/**
 * 方块兼容层 —— 26.2 及更新（flags/coppercollection）。
 *
 * <p>26.2 起铜块按风化态打包成 {@code WeatheringCopperCollection}，不再有
 * {@code OXIDIZED_CUT_COPPER} 这类独立字段，改用
 * {@code CUT_COPPER.weathering().oxidized()} 取值。</p>
 */
public final class BlocksCompat {
	private BlocksCompat() {}

	/** 第 12 层的氧化切制铜块 */
	public static Block oxidizedCutCopper() {
		return Blocks.CUT_COPPER.weathering().oxidized();
	}
}
