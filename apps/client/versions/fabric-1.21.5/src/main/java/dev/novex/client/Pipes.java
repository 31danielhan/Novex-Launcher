package dev.novex.client;

import com.mojang.blaze3d.pipeline.RenderPipeline;
import java.util.HashMap;
import java.util.Map;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.client.renderer.RenderStateShard;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.TriState;

/**
 * Render types for Novex's shaders on this version, where the GUI draws through render types: each
 * texture gets one with the right pipeline (sharp text or glass) and filtering.
 */
final class Pipes {
	static final RenderPipeline SDF = RenderPipeline.builder(RenderPipelines.GUI_TEXTURED_SNIPPET)
			.withLocation(ResourceLocation.fromNamespaceAndPath("novex-client", "pipeline/sdf_text"))
			.withFragmentShader(ResourceLocation.fromNamespaceAndPath("novex-client", "core/sdf_text"))
			.build();
	static final RenderPipeline GLASS = RenderPipeline.builder(RenderPipelines.GUI_TEXTURED_SNIPPET)
			.withLocation(ResourceLocation.fromNamespaceAndPath("novex-client", "pipeline/glass"))
			.withFragmentShader(ResourceLocation.fromNamespaceAndPath("novex-client", "core/glass"))
			.build();
	private static final Map<ResourceLocation, RenderType> TYPES = new HashMap<ResourceLocation, RenderType>();

	private Pipes() {}

	/** The render type for a texture: glass for the white pixel, sharp text (read smoothly) otherwise. */
	static RenderType type(ResourceLocation id) {
		RenderType t = TYPES.get(id);
		if (t == null) {
			boolean glass = id.getPath().equals("white");
			t = RenderType.create("novex_" + id.getPath(), 1536, glass ? GLASS : SDF,
					RenderType.CompositeState.builder()
							.setTextureState(new RenderStateShard.TextureStateShard(id, glass ? TriState.FALSE : TriState.TRUE, false))
							.createCompositeState(false));
			TYPES.put(id, t);
		}
		return t;
	}
}
