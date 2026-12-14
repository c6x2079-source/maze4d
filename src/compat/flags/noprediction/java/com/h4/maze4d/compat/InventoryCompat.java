package com.h4.maze4d.compat;

import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.ItemStack;

/**
 * 物品栏兼容层 —— 26.2 及更早（flags/noprediction）。
 *
 * <p>这一代 {@code placeItemBackInInventory} 还是单参重载，没有 {@code Prediction} 概念。</p>
 */
public final class InventoryCompat {
	private InventoryCompat() {}

	public static void placeBack(Inventory inventory, ItemStack stack) {
		inventory.placeItemBackInInventory(stack);
	}
}
