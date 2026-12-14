package com.h4.maze4d.compat;

import com.mojang.blaze3d.platform.InputConstants;

/**
 * 键位类型兼容层 —— 26.3 及更新（flags/keyboard）。
 *
 * <p>这一代 {@code InputConstants.Type} 的键名从 {@code KEYSYM} 改成了 {@code KEYBOARD}。</p>
 */
public final class KeyTypeCompat {
	private KeyTypeCompat() {}

	public static InputConstants.Type keyType() {
		return InputConstants.Type.KEYBOARD;
	}
}
