#version 330
#extension GL_ARB_separate_shader_objects : require

// Novex's glass panels, after WalksyLib's liquid glass (Walksy, MIT): a rounded shape worked out
// exactly per pixel, filled with a frosted tint, with a thin rim light on the side facing the light,
// a gentle brightening toward the edge (fresnel), a faint dark line on the far edge and a soft sheen
// at the top. The blurred game behind shows through the tint.
//
// The shape comes in through the texture coordinates: the whole part of u is the corner radius in
// screen pixels, the whole part of v the style (0 panel, 1 card); the fractions run 0 to 1 across.
layout(std140) uniform DynamicTransforms {
    mat4 ModelViewMat;
    mat4 TextureMat;
    vec4 ColorModulator;
    vec3 ModelOffset;
};

uniform sampler2D Sampler0;

layout(location = 0) in vec2 texCoord0;
layout(location = 1) in vec4 vertexColor;

layout(location = 0) out vec4 fragColor;

void main() {
    vec2 whole = floor(texCoord0 + 1e-4);
    vec2 local = texCoord0 - whole;
    float radius = whole.x;
    float style = whole.y;
    // Screen pixels per unit of local coordinates: the shape's size on screen.
    vec2 size = 1.0 / max(vec2(abs(dFdx(texCoord0.x)), abs(dFdy(texCoord0.y))), vec2(1e-6));
    vec2 p = local * size;
    vec2 hs = size * 0.5;
    float r = min(radius, min(hs.x, hs.y));
    vec2 q = abs(p - hs) - (hs - r);
    // Signed distance to the rounded outline in pixels: negative inside.
    vec2 corner = max(q, 0.0);
    vec2 squared = corner * corner;
    // A quartic superellipse matches the client's corner masks. Keep round caps on pills.
    float cornerDistance = r >= min(hs.x, hs.y) - 0.5
        ? length(corner)
        : sqrt(sqrt(dot(squared, squared)));
    float d = cornerDistance + min(max(q.x, q.y), 0.0) - r;
    float coverage = clamp(0.5 - d, 0.0, 1.0);
    if (coverage <= 0.0) {
        discard;
    }
    float inside = -d;

    // Which way the edge faces, for lighting from the top left.
    vec2 n = normalize((p - hs) / max(hs, vec2(1.0)) + vec2(1e-5));
    vec2 light = normalize(vec2(-0.55, -0.85));
    float facing = dot(n, light);

    float strength = style < 0.5 ? 1.0 : 0.7;
    // A one-pixel rim light, strongest where the edge faces the light.
    float rimLine = exp(-inside * inside / 1.4);
    float rim = rimLine * (0.35 + 0.65 * max(facing, 0.0)) * 0.75 * strength;
    // A faint dark line on the edge facing away.
    float dark = rimLine * max(-facing, 0.0) * 0.07 * strength;
    // Glass reflects more toward its edge.
    float fresnel = exp(-inside / 9.0) * 0.12 * strength;
    // A soft sheen across the top.
    float sheen = (1.0 - smoothstep(0.0, 0.45, local.y)) * 0.06 * strength;

    vec4 tint = vertexColor;
    vec3 rgb = tint.rgb;
    rgb = mix(rgb, vec3(1.0), clamp(rim + fresnel + sheen, 0.0, 1.0));
    rgb = mix(rgb, vec3(0.0), dark);
    float alpha = clamp(tint.a + rim * 0.6 + fresnel * 0.5 + sheen * 0.4 + dark, 0.0, 1.0);
    fragColor = vec4(rgb, alpha * coverage) * ColorModulator;
}
