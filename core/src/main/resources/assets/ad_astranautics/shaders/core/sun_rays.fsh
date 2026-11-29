#version 150

in vec3 viewRay;

uniform vec3 SunDir;
uniform float SunGaze;
uniform float Time;
uniform float RayIntensity;
uniform vec3 InnerColor;
uniform vec3 OuterColor;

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
    if (RayIntensity <= 0.001 || SunGaze <= 0.005) {
        discard;
    }
    vec3 V = normalize(viewRay);
    vec3 S = normalize(SunDir);

    float sunDot = max(dot(V, S), 0.0);
    if (sunDot <= 0.905) {
        discard;
    }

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
    float falloffPower = mix(205.0, 108.0, clamp(SunGaze, 0.0, 1.0)) / rayLengthMod;
    float rayReach = pow(sunDot, falloffPower) * smoothstep(0.905, 0.990, sunDot);

    float gazeStrength = pow(clamp(SunGaze, 0.0, 1.0), 1.15);
    float halo = pow(sunDot, 72.0) * 0.032 * gazeStrength;
    float intensity = (rayShafts * rayReach * 0.18 * gazeStrength + halo) * RayIntensity;

    if (intensity <= 0.001) {
        discard;
    }

    vec3 rayTint = mix(InnerColor, OuterColor, clamp(radDist * 0.38, 0.0, 1.0));
    fragColor = vec4(rayTint, clamp(intensity, 0.0, 0.85));
}

