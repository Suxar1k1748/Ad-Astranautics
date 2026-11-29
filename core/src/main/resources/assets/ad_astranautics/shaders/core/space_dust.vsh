#version 150

in vec3 Position;
in vec2 UV0;
in vec4 Color;

uniform mat4 CustomModelViewMat;
uniform mat4 CustomProjMat;
uniform vec3 DustOrigin;
uniform vec3 FlowDir;
uniform float Speed;
uniform float DustAlpha;
uniform float Time;

out vec2 texCoord;
out vec4 particleColor;
out float streakFactor;

void main() {
    texCoord = UV0;
    gl_Position = vec4(2.0, 2.0, 2.0, 1.0);
    particleColor = vec4(0.0);
    streakFactor = 0.0;

    float activeAlpha = smoothstep(600.0, 1600.0, Speed) * DustAlpha;
    if (activeAlpha > 0.002) {
        // заворачиваем частицы в тор 64x64x64 вокруг камеры прямо на GPU
        vec3 rel = mod(Position - DustOrigin + vec3(32.0), 64.0) - vec3(32.0);
        float phase = Color.a * 6.28318 + Position.x * 0.37;
        float slowDrift = 1.0 - smoothstep(600.0, 1200.0, Speed);
        rel += vec3(sin(Time * 0.8 + phase), cos(Time * 0.65 + phase * 1.3), sin(Time * 0.72 - phase)) * (0.14 * slowDrift);

        vec3 vPos = (CustomModelViewMat * vec4(rel, 1.0)).xyz;
        float dist = length(vPos);
        if (dist >= 0.8 && vPos.z <= -0.2) {
            vec3 toP = vPos / dist;
            float distFade = (1.0 - smoothstep(19.5, 32.0, dist)) * smoothstep(1.1, 4.2, dist);

            vec3 vFlowRaw = (CustomModelViewMat * vec4(FlowDir, 0.0)).xyz;
            float fLen = length(vFlowRaw);
            vec3 vFlow = fLen > 0.001 ? (vFlowRaw / fLen) : vec3(0.0, 0.0, -1.0);

            float stretchT = smoothstep(750.0, 2600.0, Speed);
            float hyperT = smoothstep(2600.0, 35000.0, Speed);
            streakFactor = stretchT;

            float offCenter = length(toP.xy);
            float centerMask = mix(1.0, smoothstep(0.16, 0.56, offCenter), stretchT * 0.94);

            // если поток сонаправлен с лучом взгляда, берем запасную ось для cross
            vec3 rCross = cross(vFlow, toP);
            float rLen = length(rCross);
            vec3 rAxis = rLen > 1e-4 ? (rCross / rLen) : normalize(cross(abs(toP.y) < 0.9 ? vec3(0.0, 1.0, 0.0) : vec3(1.0, 0.0, 0.0), toP));
            vec3 billUp = normalize(cross(toP, rAxis));
            if (dot(billUp, vFlow) < 0.0) billUp = -billUp;
            vec3 sAxis = normalize(mix(billUp, vFlow, stretchT));

            float sizeSeed = 0.65 + 0.70 * Color.a;
            float halfW = mix(0.028 * sizeSeed, 0.015 * sizeSeed, hyperT);
            float stretchScale = 0.45 + 1.95 * hyperT + 0.55 * Color.a;
            float halfL = mix(halfW, stretchScale, stretchT);

            // прибиваем альфу частиц летящих в лоб камере, иначе схлопываются в точки
            float viewAlign = abs(dot(vFlow, toP));
            float endFade = mix(1.0, 1.0 - smoothstep(0.85, 0.996, viewAlign), stretchT * 0.7);

            vec2 corner = UV0 * 2.0 - 1.0;
            vec3 finalView = vPos + rAxis * (corner.x * halfW) + sAxis * (corner.y * halfL);

            float speedAlpha = mix(0.28, 0.54, stretchT) * activeAlpha * distFade * centerMask * endFade;
            vec3 tint = mix(Color.rgb, vec3(0.76, 0.89, 1.00), hyperT * 0.65);

            gl_Position = CustomProjMat * vec4(finalView, 1.0);
            particleColor = vec4(tint, speedAlpha);
        }
    }
}
