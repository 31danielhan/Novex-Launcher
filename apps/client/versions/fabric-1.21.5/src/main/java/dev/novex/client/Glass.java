package dev.novex.client;

import com.mojang.blaze3d.platform.NativeImage;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.client.renderer.RenderStateShard;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.util.TriState;

/**
 * Glass panels drawn by a shader (see shaders/core/glass.fsh), after WalksyLib's liquid glass by
 * Walksy (MIT): one quad per shape, its rounded outline, rim light and sheen worked out per pixel.
 */
final class Glass {
	/** The pipeline reads a texture, though the shader doesn't use it: a single white pixel. */
	private static final ResourceLocation WHITE = ResourceLocation.fromNamespaceAndPath("novex-client", "white");
	/** Quads are drawn this many units across, so the texture coordinates carry the shape exactly. */
	private static final int UNIT = 1000;
	private static boolean made;

	private Glass() {}

	/**
	 * A glass shape over (x1, y1)-(x2, y2) in the current drawing units, with corners `radiusPx`
	 * screen pixels round, tinted `color`. Style 0 is a panel, 1 a card (a gentler rim).
	 */
	static void draw(GuiGraphics g, float x1, float y1, float x2, float y2, int radiusPx, int style, int color) {
		if (!made) {
			made = true;
			NativeImage white = new NativeImage(1, 1, false);
			white.setPixel(0, 0, 0xFFFFFFFF);
			Minecraft.getInstance().getTextureManager().register(WHITE, new DynamicTexture(() -> "Novex white", white));
		}
		if (x2 <= x1 || y2 <= y1) return;
		g.pose().pushPose();
		g.pose().translate(x1, y1, 0);
		g.pose().scale((x2 - x1) / UNIT, (y2 - y1) / UNIT, 1);
		// The whole parts of u and v carry the radius and style; see glass.fsh.
		g.blit(Pipes::type, WHITE, 0, 0, Math.max(0, radiusPx) * UNIT, style * UNIT, UNIT, UNIT, UNIT, UNIT, color);
		g.pose().popPose();
	}
}
