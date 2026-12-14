package com.h4.maze4d.compat;

import net.minecraft.util.Prediction;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.ItemStack;

/**
 * 物品栏兼容层 —— 26.3 及更新（flags/prediction）。
 *
 * <p>26.3 起 {@code Inventory#placeItemBackInInventory} 需要显式声明 {@link Prediction}：
 * {@code SERVER_ONLY} = 纯服务端发放，不做客户端预判。</p>
 */
public final class InventoryCompat {
	private InventoryCompat() {}

	public static void placeBack(Inventory inventory, ItemStack stack) {
		inventory.placeItemBackInInventory(stack, Prediction.SERVER_ONLY);
	}
}
