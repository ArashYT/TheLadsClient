#version 330

// Motion Blur (ScreenEffects26): this frame with BlendFactor of the last finished one kept.
uniform sampler2D InSampler;
uniform sampler2D PrevSampler;

layout(std140) uniform LadsMotion {
    float BlendFactor;
};

in vec2 texCoord;

out vec4 fragColor;

void main() {
    vec3 current = texture(InSampler, texCoord).rgb;
    vec3 previous = texture(PrevSampler, texCoord).rgb;
    fragColor = vec4(mix(current, previous, BlendFactor), 1.0);
}
