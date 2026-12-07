#version 150

uniform sampler2D Sampler0;
uniform float GameTime;
uniform float WaveProgress;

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
    vec2 ndc = screenPos.xy / max(0.0001, screenPos.w);
    vec2 screenUV = ndc * 0.5 + 0.5;

    float u = texCoord.x;
    float v = clamp(texCoord.y, 0.0, 1.0);
    float t = GameTime * 1200.0;

    float leadIn = smoothstep(0.0, 0.12, v);
    float trailOut = 1.0 - smoothstep(0.55, 1.0, v);
    float bodyProfile = leadIn * trailOut;

    float crestBand = exp(-pow((v - 0.18) / 0.11, 2.0));
    float wakeBand = smoothstep(0.14, 0.36, v) * (1.0 - smoothstep(0.65, 1.0, v));

    float nX = valueNoise2(vec2(u * 16.0, v * 8.0 - t * 6.0)) - 0.5;
    float nY = valueNoise2(vec2(u * 16.0 + 13.7, v * 8.0 - t * 6.8 + 5.1)) - 0.5;
    float ripple = sin(v * 20.0 - t * 13.0) * 0.25;

    float strength = vertexColor.a * bodyProfile * (1.0 - 0.25 * WaveProgress);
    vec2 radialDir = normalize(ndc + vec2(0.0001, 0.0002));

    // мягкое искажение воздуха за волной без 3D-раздвоения каналов
    vec2 heatOffset = (vec2(nX, nY) * 0.0055 + radialDir * (ripple * 0.0030)) * (0.35 + 0.65 * wakeBand) * strength;
    vec2 sampleUV = clamp(screenUV + heatOffset, 0.001, 0.999);
    vec3 sceneColor = texture(Sampler0, sampleUV).rgb;

    vec3 waveTint = vec3(0.62, 0.86, 0.96);
    vec3 finalRgb = mix(sceneColor, waveTint, clamp(crestBand * 0.08 * strength, 0.0, 0.14));
    float alpha = clamp(strength * (0.38 + 0.10 * crestBand), 0.0, 0.45);
    if (alpha < 0.004) {
        discard;
    }

    fragColor = vec4(finalRgb, alpha);
}
