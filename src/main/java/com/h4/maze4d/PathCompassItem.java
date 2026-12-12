package com.h4.maze4d;

import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.item.Item;

/**
 * 进度罗盘：针指向当前进度目标（本层目标站金块 / 跨层时指向能传过去的锚点）。
 * 指向靠服务端每 tick 重写 lodestone_tracker 组件（1.21.11 罗盘针是数据驱动的）；
 * 踩过第一站后加附魔光泽 + 改名，作为"换形态"。
 *
 * <p>1.21.11：Item 构造前必须 Properties.setId(key)，否则 "Item id not set"；
 * 因此实例在 register() 里懒构造（与 GuideBookItem 同一模式）。</p>
 */
public class PathCompassItem extends Item {
	/** 注册后赋值 */
	public static PathCompassItem COMPASS;

	public PathCompassItem(ResourceKey<Item> key) {
		super(new Item.Properties().setId(key).stacksTo(1));
	}

	public static PathCompassItem register(Identifier id) {
		ResourceKey<Item> key = ResourceKey.create(Registries.ITEM, id);
		COMPASS = new PathCompassItem(key);
		Registry.register(BuiltInRegistries.ITEM, key, COMPASS);
		return COMPASS;
	}
}
