#version 150

in vec2 texCoord;
in vec4 meteorColor;

out vec4 fragColor;

void main() {
    if (meteorColor.a <= 0.002) discard;

    // along 0 это хвост, 1 это голова метеора
    float along = texCoord.x;
    float side = abs(texCoord.y * 2.0 - 1.0);

    float halfProfile = mix(0.28, 0.85, pow(along, 1.4));
    float acrossGlow = exp(-(side / max(halfProfile, 0.08)) * (side / max(halfProfile, 0.08)) * 3.2);

    float wake = pow(clamp(along / 0.92, 0.0, 1.0), 2.4) * (1.0 - smoothstep(0.90, 1.0, along));
    float headSpot = exp(-((along - 0.91) * 14.0) * ((along - 0.91) * 14.0)) * exp(-side * side * 8.0);

    float intensity = (wake * 0.72 + headSpot * 1.15) * acrossGlow;
    float alpha = clamp(intensity, 0.0, 1.0) * meteorColor.a;
    if (alpha < 0.002) discard;

    vec3 rgb = mix(meteorColor.rgb, vec3(1.0), clamp(headSpot * 0.75, 0.0, 1.0));
    fragColor = vec4(rgb, alpha);
}
