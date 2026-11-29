package dev.novex.client.mixin;

import dev.novex.client.core.NovexCore;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(net.minecraft.client.renderer.entity.RenderManager.class)
abstract class HitboxMixin {
	@Inject(method = "renderDebugBoundingBox", at = @At("HEAD"), cancellable = true)
	private void novexBox(net.minecraft.entity.Entity entity, double x, double y, double z, float yaw, float delta, CallbackInfo ci) {
		if (!NovexCore.config.hitboxes) return;
		net.minecraft.util.AxisAlignedBB box = entity.getEntityBoundingBox()
				.offset(x - entity.posX, y - entity.posY, z - entity.posZ);
		int color = NovexCore.hitboxArgb();
		net.minecraft.client.renderer.GlStateManager.depthMask(false);
		net.minecraft.client.renderer.GlStateManager.disableTexture2D();
		net.minecraft.client.renderer.GlStateManager.enableBlend();
		net.minecraft.client.renderer.GlStateManager.tryBlendFuncSeparate(770, 771, 1, 0);
		net.minecraft.client.renderer.RenderGlobal.drawOutlinedBoundingBox(box,
				(color >> 16) & 255, (color >> 8) & 255, color & 255, color >>> 24);
		net.minecraft.client.renderer.GlStateManager.disableBlend();
		net.minecraft.client.renderer.GlStateManager.enableTexture2D();
		net.minecraft.client.renderer.GlStateManager.depthMask(true);
		ci.cancel();
	}
}
