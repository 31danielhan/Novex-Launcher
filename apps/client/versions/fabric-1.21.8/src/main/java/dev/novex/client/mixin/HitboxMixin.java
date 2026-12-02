package dev.novex.client.mixin;

import dev.novex.client.core.NovexCore;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(net.minecraft.client.renderer.entity.EntityRenderDispatcher.class)
abstract class HitboxMixin {
	@Inject(method = "renderHitboxes", at = @At("HEAD"), cancellable = true)
	private void novexBox(com.mojang.blaze3d.vertex.PoseStack pose,
			net.minecraft.client.renderer.entity.state.EntityRenderState entity,
			net.minecraft.client.renderer.entity.state.HitboxesRenderState state,
			net.minecraft.client.renderer.MultiBufferSource buffers, CallbackInfo ci) {
		if (!NovexCore.config.hitboxes) return;
		if (!state.hitboxes().isEmpty() && NovexCore.config.hitboxOpacity > 0) {
			var box = state.hitboxes().get(0);
			var lines = buffers.getBuffer(net.minecraft.client.renderer.RenderType.lines());
			pose.pushPose();
			pose.translate(box.offsetX(), box.offsetY(), box.offsetZ());
			net.minecraft.client.renderer.ShapeRenderer.renderLineBox(pose, lines,
					box.x0(), box.y0(), box.z0(), box.x1(), box.y1(), box.z1(),
					NovexCore.hitboxChannel(16), NovexCore.hitboxChannel(8), NovexCore.hitboxChannel(0), NovexCore.hitboxChannel(24));
			pose.popPose();
		}
		ci.cancel();
	}
}
