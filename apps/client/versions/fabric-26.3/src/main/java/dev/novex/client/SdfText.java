package dev.novex.client;

import com.mojang.renderpearl.api.pipeline.RenderPipeline;
import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.renderpearl.api.textures.FilterMode;
import dev.novex.client.core.Icons;
import java.io.InputStream;
import java.nio.ByteBuffer;
import java.nio.IntBuffer;
import java.util.HashMap;
import java.util.Map;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.resources.Identifier;
import org.lwjgl.BufferUtils;
import org.lwjgl.stb.STBTTFontinfo;
import org.lwjgl.stb.STBTruetype;
import org.lwjgl.system.MemoryStack;

/**
 * The menu's text and line icons as signed distance fields, the way WalksyLib (by Walksy, MIT) draws
 * its text: each glyph is stored once as distances to its outline, and a small shader turns that
 * into a crisp, anti-aliased edge at whatever size it's drawn. So text and icons stay sharp at any
 * GUI scale, when scaled up for titles and while they animate, instead of stretching a bitmap made
 * for one size.
 *
 * <p>Glyphs are made at startup with STB TrueType, which ships with the game's LWJGL: Inter for text,
 * Novex's Lucide icon font for icons. Strings with characters outside the atlas (Chinese, Japanese,
 * Korean…) go to the game's font instead.
 */
final class SdfText {
	/** Glyphs are made this many pixels tall, with this much room for the distance around them. */
	private static final float PIXELS = 48f;
	private static final int PAD = 6;
	/** The text's size and baseline in GUI pixels, matching the bitmap UI font it replaces. */
	private static final float SIZE = 8.5f, BASELINE = 7.4f;

	private static final RenderPipeline PIPELINE = RenderPipeline.builder(RenderPipelines.GUI_TEXTURED_SNIPPET)
			.withLocation(Identifier.fromNamespaceAndPath("novex-client", "pipeline/sdf_text"))
			.withFragmentShader(Identifier.fromNamespaceAndPath("novex-client", "core/sdf_text"))
			.build();

	static final SdfText TEXT = new SdfText("inter.ttf", "sdf_text", 1024, null);
	static final SdfText ICONS = new SdfText("icons.ttf", "sdf_icons", 512, Icons.ALL);

	private static final class Glyph {
		int u, v, w, h;
		/** Offset of the bitmap from the pen position, and the advance, in atlas pixels. */
		float x, y, advance;
	}

	private final String file;
	private final Identifier id;
	private final int atlas;
	/** The icon codepoints, or null for text (Latin, Latin-1, punctuation and Cyrillic). */
	private final int[] only;
	private boolean tried, ready;
	private final Map<Integer, Glyph> glyphs = new HashMap<Integer, Glyph>();
	private STBTTFontinfo info;
	private ByteBuffer ttf;
	private float scale;

	private SdfText(String file, String id, int atlas, int[] only) {
		this.file = file;
		this.id = Identifier.fromNamespaceAndPath("novex-client", id);
		this.atlas = atlas;
		this.only = only;
	}

	private boolean wanted(int cp) {
		if (only != null) {
			for (int c : only) if (c == cp) return true;
			return false;
		}
		return (cp >= 32 && cp < 127) || (cp >= 160 && cp < 384) || (cp >= 0x400 && cp < 0x460) || (cp >= 0x2010 && cp < 0x2040);
	}

	private boolean ready() {
		if (tried) return ready;
		tried = true;
		try {
			build();
			ready = true;
		} catch (Throwable t) {
			System.err.println("[Novex] Sharp " + file + " isn't available, using the bitmap font: " + t);
		}
		return ready;
	}

	private void build() throws Exception {
		byte[] bytes;
		try (InputStream in = SdfText.class.getResourceAsStream("/assets/novex-client/font/" + file)) {
			if (in == null) throw new IllegalStateException(file + " missing");
			bytes = in.readAllBytes();
		}
		ttf = BufferUtils.createByteBuffer(bytes.length);
		ttf.put(bytes).flip();
		info = STBTTFontinfo.create();
		if (!STBTruetype.stbtt_InitFont(info, ttf)) throw new IllegalStateException("bad font " + file);
		scale = STBTruetype.stbtt_ScaleForPixelHeight(info, PIXELS);
		float onEdge = 128f, perPixel = onEdge / PAD;

		NativeImage image = new NativeImage(atlas, atlas, true);
		image.fillRect(0, 0, atlas, atlas, 0x00FFFFFF);
		int x = 1, y = 1, rowH = 0;
		int last = only != null ? 0xF000 : 0x2040;
		try (MemoryStack stack = MemoryStack.stackPush()) {
			IntBuffer w = stack.mallocInt(1), h = stack.mallocInt(1), xo = stack.mallocInt(1), yo = stack.mallocInt(1);
			IntBuffer adv = stack.mallocInt(1), lsb = stack.mallocInt(1);
			for (int cp = 32; cp < last; cp++) {
				if (!wanted(cp) || STBTruetype.stbtt_FindGlyphIndex(info, cp) == 0 && cp != 32) continue;
				Glyph g = new Glyph();
				STBTruetype.stbtt_GetCodepointHMetrics(info, cp, adv, lsb);
				g.advance = adv.get(0) * scale;
				ByteBuffer sdf = STBTruetype.stbtt_GetCodepointSDF(info, scale, cp, PAD, (byte) onEdge, perPixel, w, h, xo, yo);
				if (sdf != null) {
					int gw = w.get(0), gh = h.get(0);
					if (x + gw + 1 > atlas) {
						x = 1;
						y += rowH + 1;
						rowH = 0;
					}
					if (y + gh + 1 > atlas) {
						STBTruetype.stbtt_FreeSDF(sdf);
						break;
					}
					for (int py = 0; py < gh; py++)
						for (int px = 0; px < gw; px++) {
							int a = sdf.get(py * gw + px) & 0xFF;
							image.setPixel(x + px, y + py, (a << 24) | 0xFFFFFF);
						}
					STBTruetype.stbtt_FreeSDF(sdf);
					g.u = x;
					g.v = y;
					g.w = gw;
					g.h = gh;
					g.x = xo.get(0);
					g.y = yo.get(0);
					x += gw + 1;
					rowH = Math.max(rowH, gh);
				}
				glyphs.put(cp, g);
			}
		}
		// Distances blend between texels, so the atlas is read with linear filtering.
		DynamicTexture texture = new DynamicTexture(() -> "Novex sharp " + file, image) {
			{
				sampler = RenderSystem.getSamplerCache().getClampToEdge(FilterMode.LINEAR);
			}
		};
		Minecraft.getInstance().getTextureManager().register(id, texture);
	}

	/** Whether every character of the string is in the atlas. */
	boolean can(String s) {
		if (!ready()) return false;
		for (int i = 0; i < s.length(); i++) {
			char c = s.charAt(i);
			if (c == '§') {
				i++;
				continue;
			}
			if (!glyphs.containsKey((int) c)) return false;
		}
		return true;
	}

	private float kern(int a, int b) {
		return STBTruetype.stbtt_GetCodepointKernAdvance(info, a, b) * scale;
	}

	/** Width in GUI pixels. */
	float width(String s) {
		float k = SIZE / PIXELS, pen = 0;
		int prev = -1;
		for (int i = 0; i < s.length(); i++) {
			char c = s.charAt(i);
			if (c == '§') {
				i++;
				continue;
			}
			Glyph g = glyphs.get((int) c);
			if (g == null) continue;
			if (prev >= 0) pen += kern(prev, c);
			pen += g.advance;
			prev = c;
		}
		return pen * k;
	}

	/** Draws the string with its top-left at (x, y), the way the game's font places text. */
	void draw(GuiGraphicsExtractor g, String s, float x, float y, int color) {
		color = opaque(color);
		float k = SIZE / PIXELS, pen = 0;
		int prev = -1;
		g.pose().pushMatrix();
		g.pose().translate(x, y + BASELINE);
		g.pose().scale(k, k);
		for (int i = 0; i < s.length(); i++) {
			char c = s.charAt(i);
			if (c == '§') {
				i++;
				continue;
			}
			Glyph gl = glyphs.get((int) c);
			if (gl == null) continue;
			if (prev >= 0) pen += kern(prev, c);
			quad(g, gl, pen + gl.x, gl.y, color);
			pen += gl.advance;
			prev = c;
		}
		g.pose().popMatrix();
	}

	/** Draws one icon centred in a box `box` GUI pixels square at (x, y). Returns false if it's missing. */
	boolean icon(GuiGraphicsExtractor g, int codepoint, float x, float y, float box, int color) {
		if (!ready()) return false;
		Glyph gl = glyphs.get(codepoint);
		if (gl == null || gl.w == 0) return false;
		// The icon font's glyphs fill its em square, made PIXELS tall, so that square maps to the box.
		float k = box / PIXELS;
		g.pose().pushMatrix();
		g.pose().translate(x + box / 2f, y + box / 2f);
		g.pose().scale(k, k);
		quad(g, gl, -gl.w / 2f, -gl.h / 2f, opaque(color));
		g.pose().popMatrix();
		return true;
	}

	private void quad(GuiGraphicsExtractor g, Glyph gl, float x, float y, int color) {
		if (gl.w <= 0) return;
		g.pose().pushMatrix();
		g.pose().translate(x, y);
		g.blit(PIPELINE, id, 0, 0, gl.u, gl.v, gl.w, gl.h, atlas, atlas, color);
		g.pose().popMatrix();
	}

	/** Like the game's font: a colour with no alpha is drawn opaque. */
	private static int opaque(int color) {
		return (color & 0xFC000000) == 0 ? color | 0xFF000000 : color;
	}
}
