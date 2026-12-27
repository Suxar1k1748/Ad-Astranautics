#version 150

in vec3 Position;
in vec2 UV0;
in vec4 Color;

uniform mat4 CustomModelViewMat;
uniform mat4 CustomProjMat;
uniform float AnimationTime;
uniform float StarBrightness;

out vec4 vertexColor;
out vec2 texCoord;

void main() {
    gl_Position = CustomProjMat * CustomModelViewMat * vec4(Position, 1.0);

    texCoord = UV0;

    vec3 starColor = Color.rgb;
    float alphaMult = 1.0;

    vec3 dirNorm = normalize(Position);
    float twinklePhase = dot(dirNorm, vec3(17.3, 23.1, 19.7)) + Color.r * 31.4 + Color.b * 47.2;
    float twinkleSpeed = 1.4 + fract(Color.r * 13.7 + Color.g * 7.3) * 2.2;
    float twinkleAmp = mix(0.22, 0.04, smoothstep(0.42, 0.90, Color.a));
    float twinkle = 1.0 + sin(AnimationTime * twinkleSpeed + twinklePhase) * twinkleAmp;

    vertexColor = vec4(starColor * StarBrightness, Color.a * alphaMult * StarBrightness * twinkle);
}
