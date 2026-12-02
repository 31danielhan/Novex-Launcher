package dev.novex.client;

import net.minecraft.client.renderer.GlStateManager;
import net.minecraft.client.renderer.Tessellator;
import net.minecraft.client.renderer.WorldRenderer;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.client.renderer.vertex.DefaultVertexFormats;
import org.lwjgl.opengl.GL11;

/** One texture for Gfx.image: re-made when the size changes, re-uploaded when the pixels do. */
final class Picture {
	private static DynamicTexture texture;
	private static int width, height, version = Integer.MIN_VALUE;

	private Picture() {}

	static void draw(int[] argb, int w, int h, int ver, float x, float y, float scale) {
		if (texture == null || width != w || height != h) {
			if (texture != null) texture.deleteGlTexture();
			texture = new DynamicTexture(w, h);
			width = w;
			height = h;
			version = Integer.MIN_VALUE;
		}
		if (ver != version) {
			System.arraycopy(argb, 0, texture.getTextureData(), 0, w * h);
			texture.updateDynamicTexture();
			version = ver;
		}
		GlStateManager.enableBlend();
		GlStateManager.tryBlendFuncSeparate(770, 771, 1, 0);
		GlStateManager.enableTexture2D();
		GlStateManager.bindTexture(texture.getGlTextureId());
		GlStateManager.color(1, 1, 1, 1);
		GlStateManager.pushMatrix();
		GlStateManager.translate(x, y, 0);
		GlStateManager.scale(scale, scale, 1);
		Tessellator t = Tessellator.getInstance();
		WorldRenderer wr = t.getWorldRenderer();
		wr.begin(GL11.GL_QUADS, DefaultVertexFormats.POSITION_TEX);
		wr.pos(0, 0, 0).tex(0, 0).endVertex();
		wr.pos(0, h, 0).tex(0, 1).endVertex();
		wr.pos(w, h, 0).tex(1, 1).endVertex();
		wr.pos(w, 0, 0).tex(1, 0).endVertex();
		t.draw();
		GlStateManager.popMatrix();
	}

	/** Mask textures for Gfx.mask, by key and orientation (bit 0 mirrors left-right, bit 1 up-down). */
	private static final java.util.Map<Long, DynamicTexture> MASKS = new java.util.HashMap<Long, DynamicTexture>();

	static void mask(int key, int size, dev.novex.client.core.Gfx.MaskSource source, float x1, float y1, float x2, float y2,
			boolean fx, boolean fy, int color) {
		long k = ((long) key << 2) | (fx ? 1 : 0) | (fy ? 2 : 0);
		DynamicTexture texture = MASKS.get(k);
		if (texture == null) {
			int[] px = source.pixels();
			texture = new DynamicTexture(size, size);
			int[] data = texture.getTextureData();
			for (int y = 0; y < size; y++)
				for (int x = 0; x < size; x++) data[y * size + x] = px[(fy ? size - 1 - y : y) * size + (fx ? size - 1 - x : x)];
			texture.updateDynamicTexture();
			MASKS.put(k, texture);
		}
		GlStateManager.enableBlend();
		GlStateManager.tryBlendFuncSeparate(770, 771, 1, 0);
		GlStateManager.enableTexture2D();
		GlStateManager.bindTexture(texture.getGlTextureId());
		GlStateManager.color((color >> 16 & 0xFF) / 255f, (color >> 8 & 0xFF) / 255f, (color & 0xFF) / 255f, (color >>> 24) / 255f);
		Tessellator t = Tessellator.getInstance();
		WorldRenderer wr = t.getWorldRenderer();
		wr.begin(GL11.GL_QUADS, DefaultVertexFormats.POSITION_TEX);
		wr.pos(x1, y1, 0).tex(0, 0).endVertex();
		wr.pos(x1, y2, 0).tex(0, 1).endVertex();
		wr.pos(x2, y2, 0).tex(1, 1).endVertex();
		wr.pos(x2, y1, 0).tex(1, 0).endVertex();
		t.draw();
		GlStateManager.color(1, 1, 1, 1);
	}
}
