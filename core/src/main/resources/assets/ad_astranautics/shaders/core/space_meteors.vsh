#version 150

in vec3 Position;
in vec2 UV0;
in vec4 Color;

uniform mat4 CustomModelViewMat;
uniform mat4 CustomProjMat;
uniform float Time;
uniform float MeteorAlpha;

out vec2 texCoord;
out vec4 meteorColor;

float hash1(float n) {
    return fract(sin(n) * 43758.5453123);
}

void main() {
    texCoord = UV0;
    gl_Position = vec4(2.0, 2.0, 2.0, 1.0);
    meteorColor = vec4(0.0);

    if (MeteorAlpha > 0.002) {
        float rawPhase = Time / max(Position.z, 1.0) + Color.r;
        float cycleId = floor(rawPhase);
        float fPhase = fract(rawPhase);

        // дропаем 30 процентов циклов рандомом чтобы не летели строго по таймеру
        float showGate = hash1(cycleId * 41.73 + Position.x * 7.31 + Color.g * 19.1);
        float activeWindow = mix(0.006, 0.010, Color.a);
        if (showGate >= 0.30 && fPhase < activeWindow) {
            float t = fPhase / activeWindow;
            float lifeAlpha = smoothstep(0.0, 0.14, t) * (1.0 - smoothstep(0.45, 1.0, t));
            if (lifeAlpha > 0.002) {
                float hA = hash1(cycleId * 17.31 + Position.x * 11.7 + Color.r * 29.1);
                float hB = hash1(cycleId * 23.17 + Position.y * 19.3 + Color.g * 37.7);
                float hC = hash1(cycleId * 31.43 + Color.b * 41.9 + Position.z * 3.1);

                float phi = Position.x + hA * 6.2831853;
                float cosTheta = clamp(mix(Position.y, hB * 1.8 - 0.9, 0.65), -0.92, 0.92);
                float sinTheta = sqrt(max(0.0, 1.0 - cosTheta * cosTheta));
                vec3 anchor = vec3(sinTheta * cos(phi), cosTheta, sinTheta * sin(phi));

                vec3 upRef = abs(anchor.y) > 0.9 ? vec3(1.0, 0.0, 0.0) : vec3(0.0, 1.0, 0.0);
                vec3 tangU = normalize(cross(upRef, anchor));
                vec3 tangV = cross(anchor, tangU);

                float azim = (Color.g + hC) * 6.2831853;
                vec3 travelDir = normalize(tangU * cos(azim) + tangV * sin(azim));

                // радиус 97.5 держит метеоры строго позади планет
                float arcSpan = mix(0.20, 0.36, Color.a);
                float angle = (t - 0.5) * arcSpan;
                vec3 headDir = normalize(anchor * cos(angle) + travelDir * sin(angle));
                vec3 headPos = headDir * 97.5;

                vec3 localFwd = normalize(travelDir * cos(angle) - anchor * sin(angle));
                vec3 sideAxis = normalize(cross(headDir, localFwd));

                float tailLen = mix(5.5, 11.5, Color.a) * (0.45 + 0.55 * sin(t * 3.14159265));
                float halfW = 0.085;

                vec3 worldPos = headPos - localFwd * ((1.0 - UV0.x) * tailLen) + sideAxis * ((UV0.y * 2.0 - 1.0) * halfW);
                gl_Position = CustomProjMat * CustomModelViewMat * vec4(worldPos, 1.0);

                vec3 icyBlue   = vec3(0.56, 0.84, 1.00);
                vec3 pureWhite = vec3(0.95, 0.97, 1.00);
                vec3 goldMag   = vec3(1.00, 0.78, 0.44);
                vec3 rgb = Color.b < 0.5 ? mix(icyBlue, pureWhite, Color.b * 2.0) : mix(pureWhite, goldMag, (Color.b - 0.5) * 2.0);

                meteorColor = vec4(rgb, lifeAlpha * MeteorAlpha);
            }
        }
    }
}
