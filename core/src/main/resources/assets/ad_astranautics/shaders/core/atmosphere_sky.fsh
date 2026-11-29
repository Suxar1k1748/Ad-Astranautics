#version 150

in vec3 viewRay;

uniform vec3 SunDir;
uniform vec3 HorizonUp;
uniform float AltitudeFactor;
uniform float RainFactor;
uniform float Time;
uniform float SunGaze;

out vec4 fragColor;

float hash(vec3 p) {
    p = fract(p * 0.3183099 + 0.1);
    p *= 17.0;
    return fract(p.x * p.y * p.z * (p.x + p.y + p.z));
}

float noise(vec3 x) {
    vec3 i = floor(x);
    vec3 f = fract(x);
    f = f * f * (3.0 - 2.0 * f);
    return mix(mix(mix(hash(i + vec3(0,0,0)), hash(i + vec3(1,0,0)), f.x),
                   mix(hash(i + vec3(0,1,0)), hash(i + vec3(1,1,0)), f.x), f.y),
               mix(mix(hash(i + vec3(0,0,1)), hash(i + vec3(1,0,1)), f.x),
                   mix(hash(i + vec3(0,1,1)), hash(i + vec3(1,1,1)), f.x), f.y), f.z);
}

void main() {
    vec3 V = normalize(viewRay);
    vec3 S = normalize(SunDir);
    vec3 H = normalize(HorizonUp);

    float h = dot(V, H);
    float alt = clamp(AltitudeFactor, 0.0, 1.0);

    float dayFactor = smoothstep(-0.25, 0.15, S.y);
    float sunsetFactor = (1.0 - smoothstep(-0.05, 0.35, S.y)) * smoothstep(-0.30, 0.05, S.y);
    float nightFactor = 1.0 - dayFactor;

    // exp от h^2 дает плавную дымку у горизонта без излома на нуле
    vec3 zenithDay = vec3(0.10, 0.44, 0.76);
    vec3 horizonDay = vec3(0.50, 0.82, 0.96);
    vec3 groundDay = vec3(0.22, 0.42, 0.58);

    float verticalT = smoothstep(-0.65, 0.72, h);
    float horizonWidth = mix(7.0, 2.8, alt);
    float horizonHaze = exp(-h * h * horizonWidth) * mix(0.95, 0.25, alt);

    vec3 dayBase = mix(groundDay, zenithDay, verticalT);
    vec3 daySky = mix(dayBase, horizonDay, horizonHaze);

    float sunDot = max(dot(V, S), 0.0);
    daySky += vec3(0.98, 0.92, 0.75) * pow(sunDot, 4.0) * 0.18 * (1.0 - AltitudeFactor * 0.7);

    if (sunDot > 0.84 && dayFactor > 0.05 && SunGaze > 0.02) {
        vec3 sunUp = abs(S.y) > 0.9 ? vec3(1.0, 0.0, 0.0) : vec3(0.0, 1.0, 0.0);
        vec3 sunRight = normalize(cross(sunUp, S));
        vec3 sunTrueUp = cross(S, sunRight);
        float rayX = dot(V, sunRight);
        float rayY = dot(V, sunTrueUp);
        float sunAngle = (abs(rayX) + abs(rayY) > 1e-6) ? atan(rayY, rayX) : 0.0;

        vec2 pVec = vec2(cos(sunAngle), sin(sunAngle));

        float radDist = max(0.0, 1.0 - sunDot) * 30.0;

        float nBase = noise(vec3(pVec * 2.5, radDist * 0.40 - Time * 0.012));
        float nMed  = noise(vec3(pVec * 6.5, radDist * 0.80 + Time * 0.010 + 3.1));
        float nFine = noise(vec3(pVec * 15.0, radDist * 1.30 - Time * 0.007 + 7.4));

        float rayPattern = nBase * 0.52 + nMed * 0.33 + nFine * 0.15;
        float rayShafts = smoothstep(0.36, 0.70, rayPattern);
        rayShafts = pow(rayShafts, 1.35);

        float rayLengthMod = 0.75 + 0.50 * nBase;
        float falloffPower = mix(95.0, 48.0, SunGaze) / rayLengthMod;
        float rayReach = pow(sunDot, falloffPower) * smoothstep(0.84, 0.985, sunDot);

        vec3 rayTint = mix(vec3(1.0, 0.96, 0.88), vec3(1.0, 0.88, 0.72), clamp(radDist * 0.35, 0.0, 1.0));
        float gazeRayBoost = pow(SunGaze, 1.4);
        vec3 sunRaysColor = rayTint * (rayShafts * rayReach * 0.085 * gazeRayBoost * dayFactor * (1.0 - AltitudeFactor * 0.6));
        daySky += sunRaysColor;
    }

    if (SunGaze > 0.01 && dayFactor > 0.05) {
        float gazeHalo = pow(sunDot, 5.0) * SunGaze * 0.12;
        float ambientVeil = SunGaze * 0.04;
        vec3 gazeHaze = vec3(1.0, 0.96, 0.88) * (gazeHalo + ambientVeil) * dayFactor * (1.0 - RainFactor * 0.85);
        daySky += gazeHaze;
    }

    // проецируем луч и солнце на плоскость наклоненного горизонта
    vec3 tanV = V - H * h;
    float tanVLen = length(tanV);
    vec3 fallbackTangent = abs(H.x) > 0.9 ? vec3(0.0, 1.0, 0.0) : vec3(1.0, 0.0, 0.0);
    vec3 horizV = tanVLen > 0.0005 ? tanV / tanVLen : normalize(cross(H, fallbackTangent));
    vec3 tanS = S - H * dot(S, H);
    float tanSLen = length(tanS);
    vec3 horizS = tanSLen > 0.0005 ? tanS / tanSLen : horizV;
    float sunsetAzimuth = max(dot(horizV, horizS), 0.0);

    vec3 sunsetColor = mix(vec3(1.0, 0.38, 0.12), vec3(1.0, 0.82, 0.35), pow(sunsetAzimuth, 2.0));
    vec3 twilightAntiSun = vec3(0.28, 0.18, 0.42);

    float sunsetFade = exp(-h * h * mix(9.0, 4.5, alt));
    vec3 sunsetGlow = mix(twilightAntiSun, sunsetColor, pow(sunsetAzimuth, 1.5)) * sunsetFade * sunsetFactor;
    vec3 litSky = mix(daySky, daySky * 0.4 + sunsetGlow * 1.5, sunsetFactor);

    vec3 zenithNight = vec3(0.003, 0.006, 0.015);
    vec3 horizonNight = vec3(0.008, 0.016, 0.035);
    vec3 groundNight = vec3(0.002, 0.004, 0.010);

    float nightVerticalT = smoothstep(-0.55, 0.70, h);
    float nightHorizon = exp(-h * h * 6.0) * mix(0.90, 0.25, alt);
    vec3 nightBase = mix(groundNight, zenithNight, nightVerticalT);
    vec3 nightEarthSky = mix(nightBase, horizonNight, nightHorizon);

    vec3 earthSky = mix(nightEarthSky, litSky, dayFactor);

    if (RainFactor > 0.0) {
        vec3 rainSky = vec3(0.22, 0.25, 0.30) * (0.2 + 0.8 * dayFactor);
        earthSky = mix(earthSky, rainSky, RainFactor * 0.85);
    }

    vec3 spaceVoid = vec3(0.0005, 0.001, 0.002);
    float spaceBlend = smoothstep(0.0, 0.92, alt);
    vec3 finalSky = mix(earthSky, spaceVoid, spaceBlend);

    fragColor = vec4(finalSky, 1.0);
}
