#version 330
#extension GL_ARB_separate_shader_objects : require

// Novex's sharp text: glyphs stored as distances to their outline (0.5 is the edge), turned into a
// smooth edge one screen pixel wide at any size. After WalksyLib's distance-field text (Walksy, MIT).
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
    float d = texture(Sampler0, texCoord0).a;
    // How much the distance changes across one screen pixel: the width of the soft edge.
    float w = max(fwidth(d), 1e-4) * 0.7;
    // A touch past the true edge reads a little heavier, like text drawn by the system.
    float a = smoothstep(0.47 - w, 0.47 + w, d) * vertexColor.a;
    if (a <= 0.0) {
        discard;
    }
    fragColor = vec4(vertexColor.rgb, a) * ColorModulator;
}
