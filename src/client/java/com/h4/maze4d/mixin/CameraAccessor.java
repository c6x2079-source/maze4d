package com.h4.maze4d.mixin;

import net.minecraft.client.Camera;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Invoker;

/**
 * B 路线透视 pass 需要临时平移主相机：Camera 的 setter 是 protected，用 Invoker 暴露。
 */
@Mixin(Camera.class)
public interface CameraAccessor {
	@Invoker("setPosition")
	void callSetPosition(Vec3 pos);

	@Invoker("setRotation")
	void callSetRotation(float yaw, float pitch);
}
