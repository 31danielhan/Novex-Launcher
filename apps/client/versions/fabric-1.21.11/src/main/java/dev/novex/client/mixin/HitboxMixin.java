package dev.novex.client.mixin;

import dev.novex.client.core.NovexCore;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(net.minecraft.client.renderer.debug.EntityHitboxDebugRenderer.class)
abstract class HitboxMixin {
	@Inject(method = "showHitboxes", at = @At("HEAD"), cancellable = true)
	private void novexBox(net.minecraft.world.entity.Entity entity, float delta, boolean server, CallbackInfo ci) {
		if (!NovexCore.config.hitboxes) return;
		if (!server && NovexCore.config.hitboxOpacity > 0) {
			var box = entity.getBoundingBox().move(entity.getPosition(delta).subtract(entity.position()));
			net.minecraft.gizmos.Gizmos.cuboid(box, net.minecraft.gizmos.GizmoStyle.stroke(NovexCore.hitboxArgb()));
		}
		ci.cancel();
	}
}
