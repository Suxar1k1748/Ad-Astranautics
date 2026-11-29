#version 150

in vec2 texCoord;
in vec4 particleColor;
in float streakFactor;

out vec4 fragColor;

void main() {
    if (particleColor.a <= 0.002) discard;

    vec2 p = texCoord * 2.0 - 1.0;
    float r2 = dot(p, p);

    float moteGlow = exp(-r2 * 4.2);
    float widthFalloff = exp(-p.x * p.x * 5.0);
    float lengthTaper = (1.0 - smoothstep(0.0, 1.0, abs(p.y))) * (0.65 + 0.35 * smoothstep(-0.8, 0.9, p.y));
    float streakGlow = widthFalloff * lengthTaper;

    float shape = mix(moteGlow, streakGlow, streakFactor);
    float alpha = shape * particleColor.a;
    if (alpha < 0.002) discard;

    fragColor = vec4(particleColor.rgb, alpha);
}
