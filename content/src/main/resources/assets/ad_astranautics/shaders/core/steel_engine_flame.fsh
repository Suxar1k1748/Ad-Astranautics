#version 150

in vec2 texCoord;
in vec4 vertexColor;

uniform float GameTime;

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
    float a = hash12(i);
    float b = hash12(i + vec2(1.0, 0.0));
    float c = hash12(i + vec2(0.0, 1.0));
    float d = hash12(i + vec2(1.0, 1.0));
    return mix(mix(a, b, f.x), mix(c, d, f.x), f.y);
}

void main() {

    float resU = 48.0;
    float resV = 48.0;
    float u = (floor(texCoord.x * resU) + 0.5) / resU;
    float v = clamp((floor(texCoord.y * resV) + 0.5) / resV, 0.0, 1.0);

    float time = GameTime * 1200.0;

    float facePhase = fract(u * 4.0);
    float edgeCenter = 1.0 - abs(facePhase - 0.5) * 2.0;

    float tileAngle = u * 4.0;
    float flowCoord = v * 10.0 - time * 11.5;
    float n1 = valueNoise2(vec2(tileAngle * 2.5, flowCoord));
    float n2 = valueNoise2(vec2(tileAngle * 5.0 + 17.3, flowCoord * 1.9 + 5.1));
    float flow = n1 * 0.65 + n2 * 0.35;

    float steppedFlow = mix(flow, floor(flow * 6.0) / 6.0, 0.45);

    float cryoFactor = smoothstep(0.02, 0.14, vertexColor.b - vertexColor.r);

    vec3 colCoreWarm    = vec3(1.00, 0.97, 0.80);
    vec3 colYellowWarm  = vec3(1.00, 0.80, 0.22);
    vec3 colOrangeWarm  = vec3(0.96, 0.44, 0.07);
    vec3 colRedWarm     = vec3(0.82, 0.16, 0.03);
    vec3 colCrimsonWarm = vec3(0.46, 0.05, 0.02);

    vec3 colCoreCryo    = vec3(0.93, 0.99, 1.00);
    vec3 colHighCryo    = vec3(0.58, 0.96, 1.00);
    vec3 colMidCryo     = vec3(0.32, 0.89, 0.98);
    vec3 colLowCryo     = vec3(0.18, 0.75, 0.96);
    vec3 colTipCryo     = vec3(0.11, 0.56, 0.90);

    vec3 colCore    = mix(colCoreWarm,    colCoreCryo, cryoFactor);
    vec3 colYellow  = mix(colYellowWarm,  colHighCryo, cryoFactor);
    vec3 colOrange  = mix(colOrangeWarm,  colMidCryo,  cryoFactor);
    vec3 colRed     = mix(colRedWarm,     colLowCryo,  cryoFactor);
    vec3 colCrimson = mix(colCrimsonWarm, colTipCryo,  cryoFactor);

    float heat = clamp(1.0 - v * 1.06 + (steppedFlow - 0.5) * 0.22 + (edgeCenter - 0.5) * 0.10, 0.0, 1.0);

    vec3 col;
    if (heat > 0.78) {
        col = mix(colYellow, colCore, smoothstep(0.78, 0.94, heat));
    } else if (heat > 0.52) {
        col = mix(colOrange, colYellow, smoothstep(0.52, 0.78, heat));
    } else if (heat > 0.26) {
        col = mix(colRed, colOrange, smoothstep(0.26, 0.52, heat));
    } else {
        col = mix(colCrimson, colRed, smoothstep(0.0, 0.26, heat));
    }

    vec3 tint = mix(vec3(1.0), vertexColor.rgb, 0.45 + 0.55 * (1.0 - heat));
    vec3 finalColor = col * tint * (0.95 + 0.28 * heat);

    float tipFade = 1.0 - smoothstep(0.55, 1.0, v);
    float tipBreak = smoothstep(0.0, 0.25, tipFade + (steppedFlow - 0.5) * 0.12 * v);
    float edgeSoftness = mix(0.84, 1.0, smoothstep(0.0, 0.25, edgeCenter));
    float alpha = vertexColor.a * tipFade * tipBreak * edgeSoftness * (0.90 + steppedFlow * 0.10);

    if (alpha <= 0.004) {
        discard;
    }

    fragColor = vec4(finalColor, clamp(alpha, 0.0, 1.0));
}
