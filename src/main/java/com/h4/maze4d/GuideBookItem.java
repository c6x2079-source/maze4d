package com.h4.maze4d;

import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.Level;

import java.util.function.BiConsumer;

/**
 * 四维迷宫启动器/图鉴书（自定义物品）。
 * 右键打开客户端自定义书界面（迷雾地图 + 按钮）；
 * 客户端入口由 Maze4DClient 通过 SCREEN_OPENER 挂钩注入（main 源集不引用 client 源集）。
 *
 * <p>1.21.11：Item 构造前必须 Properties.setId(key)，否则 "Item id not set"。</p>
 */
public class GuideBookItem extends Item {
	/** 注册后赋值 */
	public static GuideBookItem GUIDE_BOOK;

	/** 客户端初始化时注入：(player, hand) -> 打开书界面 */
	public static BiConsumer<Player, InteractionHand> SCREEN_OPENER = (p, h) -> { };

	public GuideBookItem(ResourceKey<Item> key) {
		super(new Item.Properties().setId(key).stacksTo(1));
	}

	public static GuideBookItem register(Identifier id) {
		ResourceKey<Item> key = ResourceKey.create(Registries.ITEM, id);
		GUIDE_BOOK = new GuideBookItem(key);
		Registry.register(BuiltInRegistries.ITEM, key, GUIDE_BOOK);
		return GUIDE_BOOK;
	}

	@Override
	public InteractionResult use(Level level, Player player, InteractionHand hand) {
		if (level.isClientSide()) {
			SCREEN_OPENER.accept(player, hand);
			return InteractionResult.SUCCESS;
		}
		return InteractionResult.PASS;
	}
}
