package dev.novex.client;

import dev.novex.client.core.Gfx;
import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.blaze3d.systems.RenderSystem;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.resources.ResourceLocation;

/** One texture for Gfx.image: re-made when the size changes, re-uploaded when the pixels do. */
final class Picture {
	private static final ResourceLocation ID = ResourceLocation.fromNamespaceAndPath("novex-client", "picture");
	private static DynamicTexture texture;
	private static int width, height, version = Integer.MIN_VALUE;

	private Picture() {}

	static void draw(GuiGraphics g, int[] argb, int w, int h, int ver, float x, float y, float scale) {
		Minecraft mc = Minecraft.getInstance();
		if (texture == null || width != w || height != h) {
			if (texture != null) mc.getTextureManager().release(ID);
			texture = new DynamicTexture(w, h, false);
			mc.getTextureManager().register(ID, texture);
			width = w;
			height = h;
			version = Integer.MIN_VALUE;
		}
		if (ver != version) {
			NativeImage image = texture.getPixels();
			for (int py = 0; py < h; py++)
				for (int px = 0; px < w; px++) {
					int c = argb[py * w + px];
					image.setPixelRGBA(px, py, (c & 0xFF00FF00) | (c >> 16 & 0xFF) | (c & 0xFF) << 16);
				}
			texture.upload();
			version = ver;
		}
		g.pose().pushPose();
		g.pose().translate(x, y, 0);
		g.pose().scale(scale, scale, 1);
		RenderSystem.enableBlend();
		RenderSystem.defaultBlendFunc();
		g.blit(ID, 0, 0, 0, 0, w, h, w, h);
		RenderSystem.disableBlend();
		g.pose().popPose();
	}

	/** Mask textures for Gfx.mask, by key and orientation (bit 0 mirrors left-right, bit 1 up-down). */
	private static final java.util.Map<Long, ResourceLocation> MASKS = new java.util.HashMap<Long, ResourceLocation>();

	private static ResourceLocation maskTexture(int key, int size, Gfx.MaskSource source, boolean fx, boolean fy) {
		long k = ((long) key << 2) | (fx ? 1 : 0) | (fy ? 2 : 0);
		ResourceLocation id = MASKS.get(k);
		if (id != null) return id;
		int[] px = source.pixels();
		DynamicTexture texture = new DynamicTexture(size, size, false);
		NativeImage image = texture.getPixels();
		for (int y = 0; y < size; y++)
			for (int x = 0; x < size; x++) {
				int c = px[(fy ? size - 1 - y : y) * size + (fx ? size - 1 - x : x)];
				image.setPixelRGBA(x, y, (c & 0xFF00FF00) | (c >> 16 & 0xFF) | (c & 0xFF) << 16);
			}
		texture.upload();
		id = ResourceLocation.fromNamespaceAndPath("novex-client", "mask_" + Long.toHexString(k));
		Minecraft.getInstance().getTextureManager().register(id, texture);
		MASKS.put(k, id);
		return id;
	}

	static void mask(GuiGraphics g, int key, int size, Gfx.MaskSource source, float x1, float y1, float x2, float y2, boolean fx,
			boolean fy, int color) {
		ResourceLocation id = maskTexture(key, size, source, fx, fy);
		g.pose().pushPose();
		g.pose().translate(x1, y1, 0);
		g.pose().scale((x2 - x1) / size, (y2 - y1) / size, 1);
		RenderSystem.enableBlend();
		RenderSystem.defaultBlendFunc();
		RenderSystem.setShaderColor((color >> 16 & 0xFF) / 255f, (color >> 8 & 0xFF) / 255f, (color & 0xFF) / 255f, (color >>> 24) / 255f);
		g.blit(id, 0, 0, 0, 0, size, size, size, size);
		RenderSystem.setShaderColor(1, 1, 1, 1);
		RenderSystem.disableBlend();
		g.pose().popPose();
	}
}
