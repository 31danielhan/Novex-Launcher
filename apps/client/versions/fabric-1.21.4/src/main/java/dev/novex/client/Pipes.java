package dev.novex.client;

import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.VertexFormat;
import java.util.HashMap;
import java.util.Map;
import net.minecraft.client.renderer.RenderStateShard;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.ShaderDefines;
import net.minecraft.client.renderer.ShaderProgram;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.TriState;

/**
 * Render types for Novex's shaders on this version: shader programs from
 * assets/novex-client/shaders/core/*.json, one render type per texture with the right filtering.
 */
final class Pipes {
	static final ShaderProgram SDF = new ShaderProgram(ResourceLocation.fromNamespaceAndPath("novex-client", "core/sdf_text"),
			DefaultVertexFormat.POSITION_TEX_COLOR, ShaderDefines.EMPTY);
	static final ShaderProgram GLASS = new ShaderProgram(ResourceLocation.fromNamespaceAndPath("novex-client", "core/glass"),
			DefaultVertexFormat.POSITION_TEX_COLOR, ShaderDefines.EMPTY);
	private static final Map<ResourceLocation, RenderType> TYPES = new HashMap<ResourceLocation, RenderType>();

	private Pipes() {}

	/** The render type for a texture: glass for the white pixel, sharp text (read smoothly) otherwise. */
	static RenderType type(ResourceLocation id) {
		RenderType t = TYPES.get(id);
		if (t == null) {
			boolean glass = id.getPath().equals("white");
			t = RenderType.create("novex_" + id.getPath(), DefaultVertexFormat.POSITION_TEX_COLOR, VertexFormat.Mode.QUADS, 1536,
					RenderType.CompositeState.builder()
							.setShaderState(new RenderStateShard.ShaderStateShard(glass ? GLASS : SDF))
							.setTextureState(new RenderStateShard.TextureStateShard(id, glass ? TriState.FALSE : TriState.TRUE, false))
							.setTransparencyState(RenderStateShard.TRANSLUCENT_TRANSPARENCY)
							.setDepthTestState(RenderStateShard.LEQUAL_DEPTH_TEST)
							.createCompositeState(false));
			TYPES.put(id, t);
		}
		return t;
	}
}
