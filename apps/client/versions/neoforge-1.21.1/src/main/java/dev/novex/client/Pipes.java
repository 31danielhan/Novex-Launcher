package dev.novex.client;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.BufferUploader;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.Tesselator;
import com.mojang.blaze3d.vertex.VertexFormat;
import net.neoforged.neoforge.client.event.RegisterShadersEvent;
import net.neoforged.bus.api.IEventBus;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.ShaderInstance;
import net.minecraft.resources.ResourceLocation;
import org.joml.Matrix4f;

/**
 * Novex's shaders on this version: shader programs from assets/novex-client/shaders/core/*.json,
 * registered at startup, and textured quads drawn with them.
 */
final class Pipes {
	static ShaderInstance SDF, GLASS;

	private Pipes() {}

	/** Registers the shaders with the game; called once at startup with the mod's event bus. */
	static void register(IEventBus modBus) {
		modBus.addListener((RegisterShadersEvent e) -> {
			try {
				e.registerShader(new ShaderInstance(e.getResourceProvider(), ResourceLocation.fromNamespaceAndPath("novex-client", "sdf_text"), DefaultVertexFormat.POSITION_TEX_COLOR), s -> SDF = s);
				e.registerShader(new ShaderInstance(e.getResourceProvider(), ResourceLocation.fromNamespaceAndPath("novex-client", "glass"), DefaultVertexFormat.POSITION_TEX_COLOR), s -> GLASS = s);
			} catch (java.io.IOException ex) {
				System.err.println("[Novex] Couldn't load the menu shaders: " + ex);
			}
		});
	}

	/** A quad with this shader and texture, in the current drawing units. Skipped until the shader loads. */
	static void quad(GuiGraphics g, ShaderInstance shader, ResourceLocation texture, float x, float y, float w, float h,
			float u0, float v0, float u1, float v1, int color) {
		if (shader == null) return;
		// What GuiGraphics has queued goes first, so this lands on top of it.
		g.flush();
		int a = color >>> 24, r = color >> 16 & 0xFF, gr = color >> 8 & 0xFF, bl = color & 0xFF;
		RenderSystem.setShader(() -> shader);
		RenderSystem.setShaderTexture(0, texture);
		RenderSystem.enableBlend();
		RenderSystem.defaultBlendFunc();
		Matrix4f m = g.pose().last().pose();
		BufferBuilder b = Tesselator.getInstance().begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_TEX_COLOR);
		b.addVertex(m, x, y, 0).setUv(u0, v0).setColor(r, gr, bl, a);
		b.addVertex(m, x, y + h, 0).setUv(u0, v1).setColor(r, gr, bl, a);
		b.addVertex(m, x + w, y + h, 0).setUv(u1, v1).setColor(r, gr, bl, a);
		b.addVertex(m, x + w, y, 0).setUv(u1, v0).setColor(r, gr, bl, a);
		BufferUploader.drawWithShader(b.buildOrThrow());
		RenderSystem.disableBlend();
	}
}
