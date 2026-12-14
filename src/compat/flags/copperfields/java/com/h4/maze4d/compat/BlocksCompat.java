package com.h4.maze4d.compat;

import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;

/**
 * 方块兼容层 —— 26.1 线及更早（flags/copperfields）。
 *
 * <p>这一代铜块还是独立字段 {@code Blocks.OXIDIZED_CUT_COPPER}，
 * 到 26.2 才改成 {@code WeatheringCopperCollection}。</p>
 */
public final class BlocksCompat {
	private BlocksCompat() {}

	/** 第 12 层的氧化切制铜块 */
	public static Block oxidizedCutCopper() {
		return Blocks.OXIDIZED_CUT_COPPER;
	}
}
