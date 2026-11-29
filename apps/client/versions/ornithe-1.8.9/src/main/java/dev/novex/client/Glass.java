package dev.novex.client;

import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import net.minecraft.client.renderer.GlStateManager;
import net.minecraft.client.renderer.OpenGlHelper;
import net.minecraft.client.renderer.Tessellator;
import net.minecraft.client.renderer.WorldRenderer;
import net.minecraft.client.renderer.vertex.DefaultVertexFormats;
import org.lwjgl.BufferUtils;
import org.lwjgl.opengl.GL11;

/**
 * Glass panels on 1.8.9, after WalksyLib's liquid glass by Walksy (MIT): the same shader as on newer
 * versions, in the GLSL this version's OpenGL runs, compiled the first time it's drawn. One quad per
 * shape; the rounded outline, rim light and sheen are worked out per pixel. If the shader can't be
 * made, callers draw plain rounded shapes instead.
 */
final class Glass {
	private static final String VERTEX = "#version 120\n"
			+ "varying vec2 uv;\nvarying vec4 col;\n"
			+ "void main() {\n    gl_Position = gl_ModelViewProjectionMatrix * gl_Vertex;\n"
			+ "    uv = gl_MultiTexCoord0.xy;\n    col = gl_Color;\n}\n";
	private static final String FRAGMENT = "#version 120\n"
			+ "\n"
			+ "varying vec2 uv;\n"
			+ "varying vec4 col;\n"
			+ "\n"
			+ "void main() {\n"
			+ "    vec2 whole = floor(uv + 1e-4);\n"
			+ "    vec2 local = uv - whole;\n"
			+ "    float radius = whole.x;\n"
			+ "    float style = whole.y;\n"
			+ "    // Screen pixels per unit of local coordinates: the shape's size on screen.\n"
			+ "    vec2 size = 1.0 / max(vec2(abs(dFdx(uv.x)), abs(dFdy(uv.y))), vec2(1e-6));\n"
			+ "    vec2 p = local * size;\n"
			+ "    vec2 hs = size * 0.5;\n"
			+ "    float r = min(radius, min(hs.x, hs.y));\n"
			+ "    vec2 q = abs(p - hs) - (hs - r);\n"
			+ "    // Signed distance to the rounded outline in pixels: negative inside.\n"
			+ "    float d = length(max(q, 0.0)) + min(max(q.x, q.y), 0.0) - r;\n"
			+ "    float coverage = clamp(0.5 - d, 0.0, 1.0);\n"
			+ "    if (coverage <= 0.0) {\n"
			+ "        discard;\n"
			+ "    }\n"
			+ "    float inside = -d;\n"
			+ "\n"
			+ "    // Which way the edge faces, for lighting from the top left.\n"
			+ "    vec2 n = normalize((p - hs) / max(hs, vec2(1.0)) + vec2(1e-5));\n"
			+ "    vec2 light = normalize(vec2(-0.55, -0.85));\n"
			+ "    float facing = dot(n, light);\n"
			+ "\n"
			+ "    float strength = style < 0.5 ? 1.0 : 0.7;\n"
			+ "    // A one-pixel rim light, strongest where the edge faces the light.\n"
			+ "    float rimLine = exp(-inside * inside / 1.4);\n"
			+ "    float rim = rimLine * (0.35 + 0.65 * max(facing, 0.0)) * 0.75 * strength;\n"
			+ "    // A faint dark line on the edge facing away.\n"
			+ "    float dark = rimLine * max(-facing, 0.0) * 0.07 * strength;\n"
			+ "    // Glass reflects more toward its edge.\n"
			+ "    float fresnel = exp(-inside / 9.0) * 0.12 * strength;\n"
			+ "    // A soft sheen across the top.\n"
			+ "    float sheen = (1.0 - smoothstep(0.0, 0.45, local.y)) * 0.06 * strength;\n"
			+ "\n"
			+ "    vec4 tint = col;\n"
			+ "    vec3 rgb = tint.rgb;\n"
			+ "    rgb = mix(rgb, vec3(1.0), clamp(rim + fresnel + sheen, 0.0, 1.0));\n"
			+ "    rgb = mix(rgb, vec3(0.0), dark);\n"
			+ "    float alpha = clamp(tint.a + rim * 0.6 + fresnel * 0.5 + sheen * 0.4 + dark, 0.0, 1.0);\n"
			+ "    gl_FragColor = vec4(rgb, alpha * coverage);\n"
			+ "}\n"
			+ "";

	private static boolean tried;
	private static int program;

	private Glass() {}

	private static int shader(int type, String source) {
		int id = OpenGlHelper.glCreateShader(type);
		byte[] bytes = source.getBytes(StandardCharsets.UTF_8);
		ByteBuffer buffer = BufferUtils.createByteBuffer(bytes.length);
		buffer.put(bytes).flip();
		OpenGlHelper.glShaderSource(id, buffer);
		OpenGlHelper.glCompileShader(id);
		if (OpenGlHelper.glGetShaderi(id, 0x8B81) == 0) {
			throw new IllegalStateException(OpenGlHelper.glGetShaderInfoLog(id, 4096));
		}
		return id;
	}

	private static boolean ready() {
		if (tried) return program != 0;
		tried = true;
		try {
			if (!OpenGlHelper.shadersSupported) return false;
			int p = OpenGlHelper.glCreateProgram();
			OpenGlHelper.glAttachShader(p, shader(0x8B31, VERTEX));
			OpenGlHelper.glAttachShader(p, shader(0x8B30, FRAGMENT));
			OpenGlHelper.glLinkProgram(p);
			if (OpenGlHelper.glGetProgrami(p, 0x8B82) == 0) throw new IllegalStateException("link failed");
			program = p;
		} catch (Throwable t) {
			System.err.println("[Novex] Glass isn't available, using plain panels: " + t);
		}
		return program != 0;
	}

	/**
	 * A glass shape over (x1, y1)-(x2, y2) in GUI units, with corners `radiusPx` screen pixels round,
	 * tinted `color`. Style 0 is a panel, 1 a card. Returns false when the shader isn't available.
	 */
	static boolean draw(float x1, float y1, float x2, float y2, int radiusPx, int style, int color) {
		if (!ready()) return false;
		if (x2 <= x1 || y2 <= y1) return true;
		float a = (color >>> 24) / 255f, r = (color >> 16 & 0xFF) / 255f, g = (color >> 8 & 0xFF) / 255f, b = (color & 0xFF) / 255f;
		// The whole parts of u and v carry the radius and style; see the fragment shader.
		float u0 = Math.max(0, radiusPx), v0 = style;
		GlStateManager.enableBlend();
		GlStateManager.tryBlendFuncSeparate(770, 771, 1, 0);
		GlStateManager.disableTexture2D();
		OpenGlHelper.glUseProgram(program);
		Tessellator t = Tessellator.getInstance();
		WorldRenderer wr = t.getWorldRenderer();
		wr.begin(GL11.GL_QUADS, DefaultVertexFormats.POSITION_TEX_COLOR);
		wr.pos(x1, y1, 0).tex(u0, v0).color(r, g, b, a).endVertex();
		wr.pos(x1, y2, 0).tex(u0, v0 + 1).color(r, g, b, a).endVertex();
		wr.pos(x2, y2, 0).tex(u0 + 1, v0 + 1).color(r, g, b, a).endVertex();
		wr.pos(x2, y1, 0).tex(u0 + 1, v0).color(r, g, b, a).endVertex();
		t.draw();
		OpenGlHelper.glUseProgram(0);
		GlStateManager.enableTexture2D();
		return true;
	}
}
