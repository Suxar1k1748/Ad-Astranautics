#version 150

in vec3 dirRay;

uniform vec3 SectorCell;
uniform vec3 SectorFrac;
uniform float NebulaSeed;
uniform float NebulaIntensity;
uniform int QualityOctaves;

out vec4 fragColor;

float hash13(vec3 p3) {
    p3 = fract(p3 * 0.1031);
    p3 += dot(p3, p3.zyx + 31.32);
    return fract((p3.x + p3.y) * p3.z);
}

vec3 hash33(vec3 p3) {
    p3 = fract(p3 * vec3(0.1031, 0.1030, 0.0973));
    p3 += dot(p3, p3.yxz + 33.33);
    return fract((p3.xxy + p3.yxx) * p3.zyx);
}

float valueNoise3(vec3 x) {
    vec3 i = floor(x);
    vec3 f = fract(x);
    f = f * f * (3.0 - 2.0 * f);
    return mix(
        mix(mix(hash13(i + vec3(0.0, 0.0, 0.0)), hash13(i + vec3(1.0, 0.0, 0.0)), f.x),
            mix(hash13(i + vec3(0.0, 1.0, 0.0)), hash13(i + vec3(1.0, 1.0, 0.0)), f.x), f.y),
        mix(mix(hash13(i + vec3(0.0, 0.0, 1.0)), hash13(i + vec3(1.0, 0.0, 1.0)), f.x),
            mix(hash13(i + vec3(0.0, 1.0, 1.0)), hash13(i + vec3(1.0, 1.0, 1.0)), f.x), f.y),
        f.z
    );
}

// поворот между октавами сбивает сеточные артефакты
const mat3 OCT_ROT = mat3(
     0.80,  0.60,  0.00,
    -0.48,  0.64,  0.60,
     0.36, -0.48,  0.80
);

float fbmRot(vec3 p, int octs) {
    float sum = 0.0;
    float amp = 0.5;
    float norm = 0.0;
    for (int i = 0; i < octs; i++) {
        sum += amp * valueNoise3(p);
        norm += amp;
        p = OCT_ROT * (p * 2.07) + vec3(11.3, 7.1, 17.7);
        amp *= 0.5;
    }
    return sum / max(norm, 1e-4);
}

void main() {
    if (NebulaIntensity <= 0.002) discard;

    vec3 V = normalize(dirRay);
    int oct = clamp(QualityOctaves, 2, 5);

    vec3 totalRgb = vec3(0.0);

    // базис J2000 должен совпадать с RealStarCatalog.java
    vec3 galPole = normalize(vec3(-0.8675, 0.4560, -0.1980));
    vec3 galCenter = normalize(vec3(-0.0550, -0.4850, -0.8730));
    float galLat = dot(V, galPole);
    float galMask = exp(-galLat * galLat * 11.0);

    if (galMask > 0.015) {
        float coreDot = max(0.0, dot(V, galCenter));
        float coreProx = pow(coreDot, 1.85);

        float warpA = fbmRot(V * 2.4 + vec3(3.1, 7.4, 1.9), min(oct, 3));
        float milkyStructure = fbmRot(V * 3.8 + vec3(warpA * 1.10), oct);
        float dustField = fbmRot(V * 4.8 + vec3(warpA * 1.35 + 4.2), max(2, oct - 1));
        float dustRidge = 1.0 - abs(dustField * 2.0 - 1.0);
        float greatRift = exp(-galLat * galLat * 62.0) * smoothstep(0.42, 0.88, dustRidge);

        float bandThickness = mix(26.0, 11.0, coreProx);
        float bandEnv = exp(-galLat * galLat * bandThickness);
        float bandGlow = bandEnv * (0.30 + 0.70 * milkyStructure);
        bandGlow += coreProx * exp(-galLat * galLat * 14.0) * milkyStructure * 0.35;
        bandGlow *= 1.0 - greatRift * 0.75;

        vec3 edgeBlueGal  = vec3(0.032, 0.056, 0.125);
        vec3 midSilverGal = vec3(0.088, 0.096, 0.168);
        vec3 coreGoldGal  = vec3(0.215, 0.135, 0.075);

        vec3 milkyRgb = mix(edgeBlueGal, midSilverGal, smoothstep(0.24, 0.78, milkyStructure));
        milkyRgb = mix(milkyRgb, coreGoldGal, clamp(coreProx * 0.80, 0.0, 1.0));
        totalRgb += milkyRgb * bandGlow * 0.34;
    }

    vec3 P = SectorCell + SectorFrac;
    vec3 base = floor(P - vec3(0.5));
    vec3 nebulaRgb = vec3(0.0);

    for (int ix = 0; ix < 2; ix++) {
        for (int iy = 0; iy < 2; iy++) {
            for (int iz = 0; iz < 2; iz++) {
                vec3 G = base + vec3(float(ix), float(iy), float(iz));
                vec3 seedVec = G * vec3(1.03, 1.07, 1.13) + vec3(NebulaSeed, NebulaSeed * 1.37, NebulaSeed * 0.61);
                vec3 h0 = hash33(seedVec);

                if (h0.x < 0.24) continue;

                vec3 h1 = hash33(seedVec * 1.73 + vec3(13.7, 29.1, 7.3));
                // сдвиг не больще 0.17 держит rDist >= 0.83 на границе окна 2x2x2, так туманность не моргает при переходе сектора
                vec3 center = G + vec3(0.5) + (h1 - 0.5) * 0.34;
                vec3 rel = center - P;
                float rDist = length(rel);
                if (rDist >= 0.81) continue;

                vec3 nebDir = rDist > 1e-4 ? (rel / rDist) : vec3(0.0, 1.0, 0.0);
                float baseCosOuter = mix(0.22, 0.72, smoothstep(0.14, 0.74, rDist));
                float cosOuter = clamp(baseCosOuter + (h0.y - 0.5) * 0.14, 0.08, 0.82);
                float cosInner = clamp(cosOuter + mix(0.32, 0.18, smoothstep(0.14, 0.74, rDist)), cosOuter + 0.08, 0.996);

                float dotVN = dot(V, nebDir);
                if (dotVN < cosOuter - 0.15 && rDist > 0.18) continue;

                float distFade = 1.0 - smoothstep(0.44, 0.81, rDist);
                vec3 cloudCoord = (V + (P - center) * 0.24) * mix(2.4, 3.6, h0.z) + h1 * 19.7;

                float wCoarse = fbmRot(cloudCoord * 0.65 + vec3(3.1, 7.4, 2.2), 2);
                float warpedDot = dotVN + (wCoarse - 0.5) * 0.26;
                float cone = smoothstep(cosOuter, cosInner, warpedDot);
                float insideT = 1.0 - smoothstep(0.02, 0.18, rDist);
                float envelope = mix(cone, 0.54, insideT) * distFade;
                if (envelope <= 0.006) continue;

                float shapeA = fbmRot(cloudCoord + vec3(wCoarse * 1.15), oct);
                float shapeB = fbmRot(cloudCoord * 1.95 - vec3(wCoarse * 0.85) + h0 * 9.3, max(2, oct - 1));
                float wisps = smoothstep(0.24, 0.78, shapeA * 0.58 + shapeB * 0.42) * smoothstep(0.16, 0.78, shapeB);
                float darkLane = smoothstep(0.46, 0.86, 1.0 - abs(shapeB * 2.0 - 1.0));
                float density = envelope * wisps * (1.0 - darkLane * 0.45);
                if (density <= 0.004) continue;

                vec3 colBlue = mix(vec3(0.055, 0.150, 0.360), vec3(0.150, 0.390, 0.650), smoothstep(0.28, 0.80, shapeB));
                vec3 colWine = mix(vec3(0.215, 0.045, 0.165), vec3(0.420, 0.115, 0.270), smoothstep(0.28, 0.80, shapeB));
                vec3 colGold = mix(vec3(0.275, 0.150, 0.048), vec3(0.500, 0.295, 0.105), smoothstep(0.28, 0.80, shapeA));

                vec3 cloudRgb;
                float pPick = h1.x;
                if (pPick < 0.32) {
                    cloudRgb = colBlue;
                } else if (pPick < 0.64) {
                    cloudRgb = colWine;
                } else if (pPick < 0.86) {
                    cloudRgb = colGold;
                } else {
                    cloudRgb = mix(colWine, colBlue, smoothstep(0.32, 0.74, shapeB));
                }

                nebulaRgb += cloudRgb * density * (0.66 + 0.34 * shapeB);
            }
        }
    }

    // компрессия яркости чтобы наложение туманностей не выжигалось в белый
    float nebLuma = dot(nebulaRgb, vec3(0.299, 0.587, 0.114));
    nebulaRgb = nebulaRgb / (1.0 + nebLuma * 0.52);
    totalRgb += nebulaRgb * 0.78;

    totalRgb *= NebulaIntensity;
    float luma = dot(totalRgb, vec3(0.299, 0.587, 0.114));
    if (luma < 0.0002) discard;

    fragColor = vec4(totalRgb, 1.0);
}
