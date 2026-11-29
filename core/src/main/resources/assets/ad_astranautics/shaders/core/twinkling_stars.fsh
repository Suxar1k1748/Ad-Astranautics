#version 150

in vec4 vertexColor;
in vec2 texCoord;

out vec4 fragColor;

void main() {
    vec2 p = texCoord * 2.0 - 1.0;
    float r2 = dot(p, p);
    if (r2 > 1.0) discard;

    float core = exp(-r2 * 5.2);
    float halo = exp(-r2 * 2.0) * 0.28;
    float alpha = clamp(core + halo, 0.0, 1.0) * vertexColor.a;

    fragColor = vec4(vertexColor.rgb, alpha);
}
