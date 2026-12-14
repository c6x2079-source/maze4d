package com.h4.maze4d.compat;

import com.mojang.brigadier.arguments.ArgumentType;
import com.mojang.brigadier.context.CommandContext;
import net.minecraft.commands.arguments.IntegerArgument;
import net.minecraft.commands.arguments.StringArgument;

/**
 * 命令参数兼容层 —— 26.4 及更新（modern 版本）。
 *
 * <p>26.4 起新增了 MC 自己的参数包装类。官方 26.4 移植说明指出：继续使用 Brigadier 的
 * {@code IntegerArgumentType / StringArgumentType} 虽然能编译，但会导致<b>世界加载崩溃</b>，
 * 因此这一代必须换成 {@code IntegerArgument / StringArgument}（方法名一致）。</p>
 *
 * <p>26.3 及更早没有这些类，见 {@code src/compat/legacy/} 下的同名类；
 * 构建时由 {@code -Pcompat_set=} 选择目录。</p>
 */
public final class Args {
	private Args() {}

	public static ArgumentType<String> word() {
		return StringArgument.word();
	}

	public static ArgumentType<Integer> integer(int min, int max) {
		return IntegerArgument.integer(min, max);
	}

	public static String getString(CommandContext<?> ctx, String name) {
		return StringArgument.getString(ctx, name);
	}

	public static int getInteger(CommandContext<?> ctx, String name) {
		return IntegerArgument.getInteger(ctx, name);
	}
}
