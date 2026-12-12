package com.h4.maze4d.core;

import com.h4.maze4d.Maze4DMod;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

/**
 * 客户端 → 服务端 的动作包（GUI 按钮 / 键位专用通道）。
 * 绕开本环境不可靠的「客户端命令执行」族通道（sendCommand / RunCommand 点击事件 /
 * performPrefixedCommand 直调均实测被吞或报错），走 Fabric 自定义载荷——
 * 所有 MOD GUI 的标准可靠通道。
 *
 * action：1=ARM 四维视角  2=ASSIST 辅助开关  3=ENTER  4=EXIT  5=GEN_EASY(arg=区块数)
 *         6=GEN_HARD(arg=区块数)  7=GOTO(arg=层号1-12)  8=CLEAR
 */
public record Maze4DPayload(int action, int arg) implements CustomPacketPayload {
	public static final CustomPacketPayload.Type<Maze4DPayload> TYPE =
			new CustomPacketPayload.Type<>(Maze4DMod.id("action"));

	public static final StreamCodec<RegistryFriendlyByteBuf, Maze4DPayload> CODEC = StreamCodec.composite(
			ByteBufCodecs.INT, Maze4DPayload::action,
			ByteBufCodecs.INT, Maze4DPayload::arg,
			Maze4DPayload::new);

	@Override
	public Type<? extends CustomPacketPayload> type() {
		return TYPE;
	}
}
