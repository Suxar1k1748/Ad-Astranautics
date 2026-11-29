#version 150

uniform sampler2D Sampler0;
uniform float GameTime;

in vec2 texCoord;
in vec4 vertexColor;
in vec4 screenPos;

out vec4 fragColor;

float hash12(vec2 p) {
    vec3 p3 = fract(vec3(p.xyx) * 0.1031);
    p3 += dot(p3, p3.yzx + 33.33);
    return fract((p3.x + p3.y) * p3.z);
}

float valueNoise2(vec2 p) {
    vec2 i = floor(p);
    vec2 f = fract(p);
    f = f * f * (3.0 - 2.0 * f);
    return mix(
        mix(hash12(i), hash12(i + vec2(1.0, 0.0)), f.x),
        mix(hash12(i + vec2(0.0, 1.0)), hash12(i + vec2(1.0, 1.0)), f.x),
        f.y
    );
}

void main() {
    vec2 ndc = screenPos.xy / screenPos.w;
    vec2 screenUV = ndc * 0.5 + 0.5;

    float u = (floor(texCoord.x * 48.0) + 0.5) / 48.0;
    float v = clamp((floor(texCoord.y * 48.0) + 0.5) / 48.0, 0.0, 1.0);
    float time = GameTime * 1200.0;

    float flow = v * 12.0 - time * 9.0;
    float nX = valueNoise2(vec2(u * 10.0, flow)) - 0.5;
    float nY = valueNoise2(vec2(u * 10.0 + 11.7, flow * 1.3 + 4.2)) - 0.5;

    float axialFade = (1.0 - smoothstep(0.04, 0.96, v)) * smoothstep(0.0, 0.05, v);
    float strength = vertexColor.a * axialFade;

    float maxOffset = 0.009;
    vec2 offset = vec2(nX, nY) * maxOffset * strength;

    vec2 uvR = clamp(screenUV + offset * 1.08, 0.001, 0.999);
    vec2 uvG = clamp(screenUV + offset * 1.00, 0.001, 0.999);
    vec2 uvB = clamp(screenUV + offset * 0.92, 0.001, 0.999);

    vec3 sceneSample = vec3(
        texture(Sampler0, uvR).r,
        texture(Sampler0, uvG).g,
        texture(Sampler0, uvB).b
    );

    float alpha = clamp(strength * 1.8, 0.0, 1.0);
    if (alpha < 0.004) {
        discard;
    }

    fragColor = vec4(sceneSample * vec3(1.02, 0.99, 0.95), alpha);
}
