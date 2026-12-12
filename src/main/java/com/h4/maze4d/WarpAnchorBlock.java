package com.h4.maze4d;

import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.IntegerProperty;
import net.minecraft.world.level.material.MapColor;

/**
 * 界锚（warp_anchor）：四维视角的进入方块，替换海晶灯。
 *
 * <p>2×2 锚点由 4 个界锚块拼成，corner 属性（0..3 = dx + dz*2）决定顶面铜环弧
 * 朝向，四块拼出完整罗盘环 + 中心悬浮棱晶辉光。亮度 9（比海晶灯低，不抢戏）。</p>
 *
 * <p>判定逻辑不变：SelectionManager 仍按坐标容差识别锚点，与方块种类无关。</p>
 */
public class WarpAnchorBlock extends Block {
	/** 2×2 中的角位：0=(0,0) 1=(1,0) 2=(0,1) 3=(1,1) */
	public static final IntegerProperty CORNER = IntegerProperty.create("corner", 0, 3);

	/** 注册后赋值（1.21.11：构造前必须 Properties.setId） */
	public static WarpAnchorBlock BLOCK;

	public WarpAnchorBlock(net.minecraft.resources.ResourceKey<Block> key) {
		super(BlockBehaviour.Properties.of()
				.setId(key)
				.strength(1.5f, 6.0f)
				.lightLevel(state -> 9)
				.mapColor(MapColor.COLOR_BLACK));
		registerDefaultState(stateDefinition.any().setValue(CORNER, 0));
	}

	public static WarpAnchorBlock register(net.minecraft.resources.Identifier id) {
		net.minecraft.resources.ResourceKey<Block> key =
				net.minecraft.resources.ResourceKey.create(net.minecraft.core.registries.Registries.BLOCK, id);
		BLOCK = new WarpAnchorBlock(key);
		net.minecraft.core.Registry.register(net.minecraft.core.registries.BuiltInRegistries.BLOCK, key, BLOCK);
		return BLOCK;
	}

	@Override
	protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
		builder.add(CORNER);
	}
}
