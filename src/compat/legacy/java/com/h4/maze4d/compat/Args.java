package com.h4.maze4d.compat;

import com.mojang.brigadier.arguments.ArgumentType;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.context.CommandContext;

/**
 * 命令参数兼容层 —— 26.3 及更早（legacy 版本）。
 *
 * <p>这一代 MC 没有 {@code net.minecraft.commands.arguments.IntegerArgument / StringArgument}
 * 这层包装类，直接用 Brigadier 的 {@code *ArgumentType} 即可。</p>
 *
 * <p>26.4 起改用 {@link net.minecraft.commands.arguments.IntegerArgument}，
 * 见 {@code src/compat/modern/} 下的同名类；构建时由 {@code -Pcompat_set=} 选择目录。</p>
 */
public final class Args {
	private Args() {}

	public static ArgumentType<String> word() {
		return StringArgumentType.word();
	}

	public static ArgumentType<Integer> integer(int min, int max) {
		return IntegerArgumentType.integer(min, max);
	}

	public static String getString(CommandContext<?> ctx, String name) {
		return StringArgumentType.getString(ctx, name);
	}

	public static int getInteger(CommandContext<?> ctx, String name) {
		return IntegerArgumentType.getInteger(ctx, name);
	}
}
