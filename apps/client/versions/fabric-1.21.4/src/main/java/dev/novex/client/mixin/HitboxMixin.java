package dev.novex.client.mixin;

import dev.novex.client.core.NovexCore;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(net.minecraft.client.renderer.entity.EntityRenderDispatcher.class)
abstract class HitboxMixin {
	@Inject(method = "renderHitbox", at = @At("HEAD"), cancellable = true)
	private static void novexBox(com.mojang.blaze3d.vertex.PoseStack pose, com.mojang.blaze3d.vertex.VertexConsumer lines,
			net.minecraft.world.entity.Entity entity, float delta, float red, float green, float blue, CallbackInfo ci) {
		if (!NovexCore.config.hitboxes) return;
		if (NovexCore.config.hitboxOpacity > 0) {
			var box = entity.getBoundingBox().move(-entity.getX(), -entity.getY(), -entity.getZ());
			net.minecraft.client.renderer.ShapeRenderer.renderLineBox(pose, lines, box,
					NovexCore.hitboxChannel(16), NovexCore.hitboxChannel(8), NovexCore.hitboxChannel(0), NovexCore.hitboxChannel(24));
		}
		ci.cancel();
	}
}
