package com.h4.maze4d.compat;

import com.mojang.blaze3d.platform.InputConstants;

/**
 * 键位类型兼容层 —— 26.2 及更早（flags/keysym）。
 *
 * <p>这一代 {@code InputConstants.Type} 的键名仍是 {@code KEYSYM}（26.3 起改名 KEYBOARD）。</p>
 */
public final class KeyTypeCompat {
	private KeyTypeCompat() {}

	public static InputConstants.Type keyType() {
		return InputConstants.Type.KEYSYM;
	}
}
