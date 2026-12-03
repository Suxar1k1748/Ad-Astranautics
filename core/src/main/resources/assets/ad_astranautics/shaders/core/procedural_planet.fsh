#version 150

in vec3 localPos;
in vec3 viewPos;
in vec3 camLocal;
in vec3 rayDirLocal;

uniform float Seed;
uniform int PlanetType;
uniform int LayerType;
uniform float Time;
uniform vec3 LightDir;
uniform int Octaves;
uniform int CloudOctaves;
uniform float PlanetAlpha;
uniform float AtmosSoftness;
uniform vec3 AtmosFogColor;
uniform vec3 SkyBackdropColor;
uniform float SkyVeil;
uniform float LayerScale;
uniform int UseAtlas;
uniform int BakeMode;
uniform float AtlasTileSize;

uniform sampler2D Sampler0;
uniform sampler2D Sampler1;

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
    vec3 p = floor(x);
    vec3 f = fract(x);
    f = f * f * (3.0 - 2.0 * f);
    return mix(
        mix(mix(hash13(p + vec3(0.0, 0.0, 0.0)), hash13(p + vec3(1.0, 0.0, 0.0)), f.x),
            mix(hash13(p + vec3(0.0, 1.0, 0.0)), hash13(p + vec3(1.0, 1.0, 0.0)), f.x), f.y),
        mix(mix(hash13(p + vec3(0.0, 0.0, 1.0)), hash13(p + vec3(1.0, 0.0, 1.0)), f.x),
            mix(hash13(p + vec3(0.0, 1.0, 1.0)), hash13(p + vec3(1.0, 1.0, 1.0)), f.x), f.y),
        f.z
    );
}

float fbm(vec3 p, int octs) {
    if (octs <= 0) return 0.5;
    float sum = 0.0;
    float amp = 0.5;
    float norm = 0.0;
    for (int i = 0; i < octs; i++) {
        sum += amp * valueNoise3(p);
        norm += amp;
        p = p * 2.04 + vec3(13.1, 7.7, 19.3);
        amp *= 0.5;
    }
    return sum / max(norm, 1e-4);
}

// 8 соседних ячеек в 3D без швов, возвращает перепад высоты и подсветку вала
vec2 fastCraters(vec3 pos, float scale, float densityCutoff) {
    vec3 p = pos * scale;
    vec3 base = floor(p - 0.5);
    float pitSum = 0.0;
    float rimSum = 0.0;
    for (int z = 0; z <= 1; z++) {
        for (int y = 0; y <= 1; y++) {
            for (int x = 0; x <= 1; x++) {
                vec3 off = vec3(float(x), float(y), float(z));
                vec3 cell = base + off;
                vec3 h = hash33(cell);
                if (h.z > densityCutoff) continue;
                vec3 center = cell + vec3(0.5) + (h - 0.5) * 0.42;
                float r = 0.22 + 0.21 * fract(h.x * 7.13 + h.y * 3.7);
                float d = length(p - center);
                if (d < r) {
                    float nx = d / r;
                    float bowl = (nx * nx - 1.0) * (1.0 - smoothstep(0.58, 1.0, nx));
                    float rim = smoothstep(0.54, 0.78, nx) * (1.0 - smoothstep(0.78, 1.0, nx));
                    pitSum += bowl * 0.42 + rim * 0.22;
                    rimSum = max(rimSum, rim);
                }
            }
        }
    }
    return vec2(clamp(pitSum, -0.55, 0.35), rimSum);
}

// базис грани куба должен точно совпадать с SpaceSkyCache.java
void cubeFaceFrame(vec3 pos, out vec3 pNorm, out vec3 nFace, out vec3 uAxis, out vec3 vAxis, out vec2 uv, out int faceIdx) {
    vec3 ap = abs(pos);
    float m = max(max(ap.x, ap.y), max(ap.z, 1e-5));
    pNorm = pos / m;
    if (ap.x >= ap.y && ap.x >= ap.z) {
        float s = pos.x >= 0.0 ? 1.0 : -1.0;
        faceIdx = s > 0.0 ? 0 : 1;
        nFace = vec3(s, 0.0, 0.0);
        uAxis = vec3(0.0, 0.0, -s);
        vAxis = vec3(0.0, 1.0, 0.0);
        uv = vec2(-pos.z * s / m, pos.y / m);
    } else if (ap.y >= ap.x && ap.y >= ap.z) {
        float s = pos.y >= 0.0 ? 1.0 : -1.0;
        faceIdx = s > 0.0 ? 2 : 3;
        nFace = vec3(0.0, s, 0.0);
        uAxis = vec3(1.0, 0.0, 0.0);
        vAxis = vec3(0.0, 0.0, s);
        uv = vec2(pos.x / m, pos.z * s / m);
    } else {
        float s = pos.z >= 0.0 ? 1.0 : -1.0;
        faceIdx = s > 0.0 ? 4 : 5;
        nFace = vec3(0.0, 0.0, s);
        uAxis = vec3(s, 0.0, 0.0);
        vAxis = vec3(0.0, 1.0, 0.0);
        uv = vec2(pos.x * s / m, pos.y / m);
    }
}

vec2 cubeAtlasUV(int faceIdx, vec2 uv, float tileSz) {
    int col = faceIdx % 3;
    int row = faceIdx / 3;
    float pad = 0.5 / max(tileSz, 8.0);
    vec2 tileUV = clamp(uv * 0.5 + 0.5, vec2(pad), vec2(1.0 - pad));
    return vec2((float(col) + tileUV.x) / 3.0, (float(row) + tileUV.y) / 2.0);
}

vec3 quantizeCubePos(vec3 nFace, vec3 uAxis, vec3 vAxis, vec2 uv, float halfRes, out vec2 qUV) {
    qUV = (floor(clamp(uv, -0.9999, 0.9999) * halfRes) + 0.5) / halfRes;
    return nFace + uAxis * qUV.x + vAxis * qUV.y;
}

// auxA и auxB переиспользуются под маски биомов, морей или лавы под конкретную планету
float evalPlanetHeight(vec3 p, int pType, int octs, vec3 seedVec, out float auxA, out float auxB, out float cratersRim) {
    auxA = 0.0;
    auxB = 0.0;
    cratersRim = 0.0;
    vec3 sp = p + seedVec;

    if (pType == 0) {
        vec3 warp = vec3(fbm(sp * 1.45, min(octs, 3)), fbm(sp * 1.45 + vec3(5.2, 1.3, 8.7), min(octs, 3)), fbm(sp * 1.45 + vec3(9.1, 4.4, 2.9), min(octs, 3)));
        float cont = fbm(sp * 1.55 + (warp - 0.5) * 0.85, octs);
        float ridge = 1.0 - abs(valueNoise3(sp * 5.2 + warp * 1.4) * 2.0 - 1.0);
        float h = cont + max(0.0, cont - 0.54) * ridge * 0.42;
        auxA = fbm(sp * 2.1 + vec3(19.4, 6.2, 11.8), min(octs, 3));
        auxB = ridge;
        return clamp(h, 0.0, 1.0);
    }
    if (pType == 1) {
        vec3 spR = vec3(sp.x * 0.8 + sp.z * 0.6, sp.y, sp.z * 0.8 - sp.x * 0.6);
        float maria = fbm(sp * 1.48, min(octs, 4));
        float highlandMask = smoothstep(0.35, 0.64, maria);
        float ridgeField = 1.0 - abs(fbm(spR * 3.1 + vec3(5.2, 1.7, 8.4), min(octs, 4)) * 2.0 - 1.0);
        float ridges = pow(clamp(ridgeField, 0.0, 1.0), 1.65) * (0.35 + 0.65 * highlandMask);
        float hills = fbm(spR * 5.0 + vec3(9.1, 4.3, 2.6), min(octs, 4));
        float grit = fbm(sp * 11.5, min(octs, 4));
        vec2 cMega = fastCraters(p + seedVec * 0.19, 2.3, 0.36);
        vec2 cBig = fastCraters(p + seedVec * 0.37, 4.3, 0.34);
        vec2 cMed = fastCraters(p + seedVec * 0.71 + vec3(4.1), 8.2, 0.24);
        auxA = maria;
        auxB = clamp(ridges * 0.70 + hills * 0.30, 0.0, 1.0);
        cratersRim = max(cMega.y * 0.85, max(cBig.y * 0.80, cMed.y * 0.50));
        return clamp(maria * 0.44 + hills * 0.22 + ridges * 0.28 + grit * 0.09 + cMega.x * 0.30 + cBig.x * 0.36 + cMed.x * 0.20, 0.0, 1.0);
    }
    if (pType == 2) {
        vec3 warp = vec3(fbm(sp * 1.4, min(octs, 3)), fbm(sp * 1.4 + vec3(6.3, 2.9, 4.1), min(octs, 3)), fbm(sp * 1.4 + vec3(1.8, 7.7, 9.2), min(octs, 3)));
        float baseH = fbm(sp * 1.75 + (warp - 0.5) * 0.45, octs);
        float windStrata = fbm(vec3(sp.x * 1.35, sp.y * 4.4, sp.z * 1.35) + seedVec * 0.27, min(octs, 4));
        vec2 cMars = fastCraters(p + seedVec * 0.53, 4.6, 0.22);
        float mesaH = mix(baseH, floor(baseH * 10.0 + 0.5) / 10.0, 0.20);
        auxA = windStrata;
        auxB = fbm(sp * 3.6 + vec3(14.2, 8.8, 3.1), min(octs, 3));
        cratersRim = cMars.y * 0.65;
        return clamp(mesaH * 0.90 + 0.05 + cMars.x * 0.26, 0.0, 1.0);
    }
    if (pType == 3) {
        float crust = fbm(sp * 2.2, octs);
        float riftNoise = 1.0 - abs(valueNoise3(sp * 5.8 + vec3(3.4, 9.1, 1.7)) * 2.0 - 1.0);
        float ridge = fbm(sp * 4.5, min(octs, 3));
        auxA = smoothstep(0.84, 0.97, riftNoise) * (1.0 - smoothstep(0.32, 0.58, crust));
        auxB = ridge;
        return clamp(crust * 0.85 + ridge * 0.15, 0.0, 1.0);
    }
    if (pType == 4) {
        vec3 spR = vec3(sp.x * 0.8 + sp.z * 0.6, sp.y * 0.92 - sp.x * 0.38, sp.z * 0.8 - sp.x * 0.6 + sp.y * 0.38);
        vec3 warp = vec3(
            fbm(spR * 1.7, min(octs, 3)),
            fbm(spR * 1.7 + vec3(4.8, 1.9, 7.2), min(octs, 3)),
            fbm(spR * 1.7 + vec3(8.5, 6.1, 3.3), min(octs, 3))
        );
        float crust = fbm(spR * 2.15 + (warp - 0.5) * 0.65, octs);
        float ridges = 1.0 - abs(fbm(spR * 3.8 + vec3(2.1, 6.4, 3.7), min(octs, 4)) * 2.0 - 1.0);

        float fissureA = 1.0 - abs(fbm(spR * 2.4 + warp * 1.15, min(octs, 4)) * 2.0 - 1.0);
        float fissureB = 1.0 - abs(fbm(spR * 4.9 + vec3(7.3, 2.9, 5.1) - warp * 0.75, min(octs, 4)) * 2.0 - 1.0);
        float crackChannel = max(smoothstep(0.84, 0.96, fissureA), smoothstep(0.88, 0.97, fissureB) * 0.72);
        float lowBasin = (1.0 - smoothstep(0.25, 0.41, crust)) * smoothstep(0.45, 0.72, fbm(spR * 4.2 + vec3(11.0), min(octs, 3)));
        float lavaRaw = clamp(max(lowBasin * 0.88, crackChannel * (1.0 - smoothstep(0.34, 0.74, crust))), 0.0, 1.0);
        float lavaQuant = mix(lavaRaw, floor(lavaRaw * 6.0 + 0.5) / 6.0, 0.55);

        vec2 cBig = fastCraters(p + seedVec * 0.29, 4.0, 0.34);
        vec2 cSmall = fastCraters(p + seedVec * 0.63 + vec3(8.3), 8.2, 0.24);
        auxA = lavaQuant;
        auxB = clamp(ridges * 0.55 + fbm(spR * 7.5 + vec3(2.9, 6.4, 1.8), min(octs, 3)) * 0.45, 0.0, 1.0);
        cratersRim = max(cBig.y * 0.80, cSmall.y * 0.50) * (1.0 - smoothstep(0.18, 0.50, lavaQuant));
        return clamp(crust * 0.72 + ridges * 0.16 + cBig.x * 0.34 + cSmall.x * 0.16 - lavaQuant * 0.24, 0.0, 1.0);
    }
    vec3 wIce = vec3(valueNoise3(sp * 1.7), valueNoise3(sp * 1.7 + vec3(3.7)), valueNoise3(sp * 1.7 + vec3(8.2)));
    float iceH = fbm(sp * 1.65 + (wIce - 0.5) * 0.65, octs);
    float glacierField = fbm(sp * 2.0 + vec3(14.3, 5.1, 9.7) + (wIce - 0.5) * 0.4, min(octs, 4));
    float outcropNoise = fbm(sp * 2.75 + vec3(4.2, 11.8, 2.3), min(octs, 4));
    vec2 cGlacio = fastCraters(p + seedVec * 0.61, 4.4, 0.22);
    auxA = glacierField;
    auxB = outcropNoise;
    cratersRim = cGlacio.y * 0.45;
    return clamp(iceH * 0.84 + cGlacio.x * 0.22 + smoothstep(0.58, 0.82, outcropNoise) * 0.14, 0.0, 1.0);
}

vec3 colorEarth(float h, float moist, float ridge, float lat, float cellHash) {
    if (h < 0.43) {
        return mix(vec3(0.04, 0.14, 0.40), vec3(0.08, 0.27, 0.60), clamp(h / 0.43, 0.0, 1.0));
    }
    if (h < 0.495) {
        return mix(vec3(0.11, 0.36, 0.70), vec3(0.18, 0.56, 0.74), (h - 0.43) / 0.065);
    }
    if (h < 0.532) {
        if (moist < 0.46) return vec3(0.87, 0.78, 0.53);
        return vec3(0.28, 0.59, 0.29);
    }
    if (h < 0.70) {
        if (moist < 0.33 && lat < 0.62) {
            return mix(vec3(0.77, 0.61, 0.34), vec3(0.85, 0.71, 0.45), cellHash);
        }
        if (moist < 0.54) {
            vec3 meadow = mix(vec3(0.31, 0.65, 0.29), vec3(0.42, 0.69, 0.31), cellHash);
            vec3 boreal = mix(vec3(0.22, 0.50, 0.32), vec3(0.28, 0.56, 0.35), cellHash);
            return mix(meadow, boreal, smoothstep(0.45, 0.85, lat) * 0.45);
        }
        return mix(vec3(0.11, 0.37, 0.19), vec3(0.18, 0.47, 0.24), ridge);
    }
    if (h < 0.82) {
        return mix(vec3(0.39, 0.43, 0.47), vec3(0.56, 0.58, 0.60), ridge);
    }
    return mix(vec3(0.80, 0.84, 0.89), vec3(0.96, 0.98, 1.0), smoothstep(0.82, 0.93, h));
}

vec3 colorMoon(float h, float maria, float reliefVar, float rim, float cellHash) {
    vec3 basalt = mix(vec3(0.14, 0.15, 0.175), vec3(0.22, 0.23, 0.265), cellHash);
    vec3 regolith = mix(vec3(0.29, 0.30, 0.33), vec3(0.45, 0.46, 0.50), clamp(h * 0.72 + reliefVar * 0.28, 0.0, 1.0));
    regolith *= 0.89 + 0.18 * cellHash;
    float mariaMask = 1.0 - smoothstep(0.33, 0.52, maria);
    vec3 col = mix(regolith, basalt, mariaMask * 0.84);
    col = mix(col, vec3(0.51, 0.52, 0.56), rim * 0.24);
    col = mix(col, vec3(0.53, 0.54, 0.58), smoothstep(0.55, 0.88, reliefVar) * (1.0 - mariaMask) * 0.25);
    return col;
}

vec3 colorMars(float h, float windStrata, float dustVar, float rim, float lat, float cellHash) {
    vec3 deepRust = vec3(0.46, 0.20, 0.13);
    vec3 terracotta = vec3(0.68, 0.32, 0.18);
    vec3 apricot = vec3(0.84, 0.49, 0.27);
    vec3 paleSand = vec3(0.92, 0.64, 0.39);

    vec3 col = mix(deepRust, terracotta, smoothstep(0.18, 0.44, h));
    col = mix(col, apricot, smoothstep(0.42, 0.70, h));
    col = mix(col, paleSand, smoothstep(0.66, 0.92, h) * (0.65 + 0.35 * dustVar));
    float strata = sin(h * 26.0 + windStrata * 4.5) * 0.5 + 0.5;
    col = mix(col, col * vec3(1.09, 0.96, 0.88), strata * 0.18);
    col = mix(col, paleSand * 1.04, rim * 0.30);
    col *= 0.95 + 0.10 * cellHash;
    return col;
}

vec3 colorVenus(float h, float crackMask, float ridge, float cellHash) {
    vec3 basalt = vec3(0.28, 0.19, 0.11);
    vec3 amber = vec3(0.62, 0.42, 0.17);
    vec3 sulfur = vec3(0.84, 0.65, 0.27);
    vec3 pale = vec3(0.93, 0.81, 0.46);
    vec3 col = mix(basalt, amber, smoothstep(0.22, 0.46, h));
    col = mix(col, sulfur, smoothstep(0.44, 0.74, h));
    col = mix(col, pale, smoothstep(0.72, 0.94, h) * ridge);
    col *= 0.94 + 0.12 * cellHash;
    return mix(col, vec3(0.95, 0.42, 0.10), crackMask * 0.45);
}

vec3 colorMercury(float h, float lavaMask, float detailVar, float rim, float cellHash) {
    vec3 obsidian = vec3(0.13, 0.065, 0.09);
    vec3 plumBasalt = vec3(0.22, 0.11, 0.145);
    vec3 burgundy = vec3(0.36, 0.19, 0.22);
    vec3 mauveRidge = vec3(0.50, 0.29, 0.31);

    float rockTone = clamp(h * 0.78 + detailVar * 0.22, 0.0, 1.0);
    vec3 col = mix(plumBasalt, burgundy, smoothstep(0.18, 0.50, rockTone));
    col = mix(col, mauveRidge, smoothstep(0.50, 0.84, rockTone));
    col = mix(col, vec3(0.58, 0.35, 0.36), rim * 0.32);
    col *= 0.86 + 0.22 * cellHash;

    float bankMask = smoothstep(0.06, 0.24, lavaMask);
    col = mix(col, obsidian * (0.85 + 0.3 * cellHash), bankMask);

    float coreLevel = lavaMask - (cellHash < 0.24 ? 0.16 : 0.0);
    if (coreLevel > 0.28) {
        vec3 deepCrimson = vec3(0.56, 0.12, 0.04);
        vec3 magmaOrange = vec3(0.88, 0.32, 0.06);
        vec3 hotAmber = vec3(0.98, 0.56, 0.11);
        vec3 molten = coreLevel < 0.50 ? deepCrimson : (coreLevel < 0.74 ? magmaOrange : hotAmber);
        molten *= 0.90 + 0.18 * cellHash;
        col = mix(col, molten, smoothstep(0.28, 0.42, coreLevel));
    }
    return col;
}

vec3 colorGlacio(float h, float glacierField, float outcropVar, float cellHash) {
    vec3 snowShadow = vec3(0.78, 0.86, 0.93);
    vec3 snowBright = vec3(0.90, 0.95, 0.99);
    vec3 pureFrost = vec3(0.96, 0.99, 1.00);

    vec3 glacierDeep = vec3(0.24, 0.47, 0.73);
    vec3 glacierMid = vec3(0.41, 0.69, 0.89);
    vec3 glacierRim = vec3(0.70, 0.88, 0.98);

    float icePool = clamp(max(1.0 - smoothstep(0.33, 0.45, h), 1.0 - smoothstep(0.28, 0.41, glacierField)), 0.0, 1.0);
    vec3 snowCol = mix(snowShadow, snowBright, smoothstep(0.38, 0.66, h));
    snowCol = mix(snowCol, pureFrost, smoothstep(0.66, 0.90, h));
    vec3 iceCol = mix(glacierDeep, glacierMid, smoothstep(0.20, 0.42, glacierField));
    iceCol = mix(iceCol, glacierRim, smoothstep(0.60, 0.95, 1.0 - icePool));
    vec3 col = mix(snowCol, iceCol, icePool);

    float stoneMask = smoothstep(0.57, 0.68, outcropVar) * smoothstep(0.55, 0.70, h);
    if (stoneMask > 0.02) {
        vec3 slateShadow = vec3(0.35, 0.33, 0.46);
        vec3 lavenderRock = mix(vec3(0.45, 0.42, 0.56), vec3(0.56, 0.53, 0.67), cellHash);
        vec3 rockCol = mix(slateShadow, lavenderRock, smoothstep(0.62, 0.82, h));
        col = mix(col, rockCol, stoneMask);
    }
    return col;
}

vec3 seedOffset() {
    return vec3(Seed * 17.31 + 3.17, Seed * 11.47 + 7.91, Seed * 23.83 + 5.43);
}

vec2 intersectBox(vec3 ro, vec3 invRd, float halfExtent) {
    vec3 t0 = (-vec3(halfExtent) - ro) * invRd;
    vec3 t1 = ( vec3(halfExtent) - ro) * invRd;
    vec3 tMin = min(t0, t1);
    vec3 tMax = max(t0, t1);
    return vec2(max(max(tMin.x, tMin.y), tMin.z), min(min(tMax.x, tMax.y), tMax.z));
}

void main() {
    float fadeAlpha = (PlanetAlpha <= 0.0) ? 1.0 : PlanetAlpha;
    vec3 sOff = seedOffset();
    vec3 ld = normalize(LightDir);

    // слой 2 это реймаршинг атмосферы между внешней и внутренней коробкой без сферы
    if (LayerType == 2) {
        vec3 rd = normalize(rayDirLocal);
        vec3 safeRd = vec3(
            abs(rd.x) < 1e-6 ? 1e-6 : rd.x,
            abs(rd.y) < 1e-6 ? 1e-6 : rd.y,
            abs(rd.z) < 1e-6 ? 1e-6 : rd.z
        );
        vec3 invRd = 1.0 / safeRd;

        float bOut = LayerScale > 1.01 ? LayerScale : 1.24;
        vec2 outHit = intersectBox(camLocal, invRd, bOut);
        if (outHit.y <= 0.0 || outHit.x >= outHit.y) discard;

        vec2 inHit = intersectBox(camLocal, invRd, 1.0);
        bool hitsInner = (inHit.y > max(0.0, inHit.x)) && (inHit.x < inHit.y);

        float tStart = max(0.0, outHit.x);
        float tEnd = hitsInner ? max(tStart, inHit.x) : outHit.y;
        if (tEnd <= tStart + 1e-5) discard;

        float shellReach = 1.0;
        float strength = 1.12;
        vec3 baseAtmos = vec3(0.20, 0.56, 1.00);
        vec3 highAtmos = vec3(0.55, 0.90, 1.00);
        vec3 termAtmos = vec3(1.00, 0.48, 0.16);

        if (PlanetType == 5) {
            shellReach = 0.98;
            strength = 1.06;
            baseAtmos = vec3(0.18, 0.52, 0.98);
            highAtmos = vec3(0.58, 0.93, 1.00);
            termAtmos = vec3(0.68, 0.78, 1.00);
        } else if (PlanetType == 3) {
            shellReach = 0.86;
            strength = 0.74;
            baseAtmos = vec3(0.76, 0.54, 0.18);
            highAtmos = vec3(0.98, 0.86, 0.48);
            termAtmos = vec3(0.94, 0.46, 0.18);
        } else if (PlanetType == 2) {
            shellReach = 0.76;
            strength = 0.58;
            baseAtmos = vec3(0.76, 0.38, 0.20);
            highAtmos = vec3(0.94, 0.62, 0.40);
            termAtmos = vec3(0.48, 0.60, 0.82);
        } else if (PlanetType == 4) {
            shellReach = 0.50;
            strength = 0.20;
            baseAtmos = vec3(0.42, 0.18, 0.14);
            highAtmos = vec3(0.68, 0.32, 0.18);
            termAtmos = vec3(0.76, 0.30, 0.12);
        } else if (PlanetType == 1) {
            shellReach = 0.45;
            strength = 0.16;
            baseAtmos = vec3(0.30, 0.34, 0.42);
            highAtmos = vec3(0.56, 0.60, 0.68);
            termAtmos = vec3(0.40, 0.44, 0.54);
        }

        float shellThick = max(0.02, bOut - 1.0);
        float effReach = shellThick * shellReach;
        float dt = (tEnd - tStart) / 6.0;

        float optical = 0.0;
        float litWeight = 0.0;
        float termWeight = 0.0;
        float avgU = 0.0;

        for (int i = 0; i < 6; i++) {
            float t = tStart + (float(i) + 0.5) * dt;
            vec3 p = camLocal + rd * t;
            vec3 dBox = max(abs(p) - vec3(1.0), vec3(0.0));
            float cheb = max(dBox.x, max(dBox.y, dBox.z));
            float eucl = length(dBox);
            float u = clamp(mix(cheb, eucl, 0.36) / effReach, 0.0, 1.0);

            float rho = exp(-u * 2.25) * (1.0 - smoothstep(0.40, 1.0, u));
            vec3 airNorm = normalize(dBox + clamp(p, -1.0, 1.0) * 0.46);
            float nl = dot(airNorm, ld);
            float dayScatter = smoothstep(-0.46, 0.42, nl);
            float nightAmbient = 0.085;
            float lit = mix(nightAmbient, 1.0, dayScatter);
            float twilight = exp(-nl * nl * 8.5) * smoothstep(0.05, 0.65, 1.0 - u);

            optical += rho * dt;
            litWeight += rho * dt * lit;
            termWeight += rho * dt * twilight;
            avgU += u * rho * dt;
        }

        float safeOpt = max(optical, 1e-5);
        float avgLit = litWeight / safeOpt;
        float avgTerm = clamp((termWeight / safeOpt) * 1.15, 0.0, 1.0);
        float normAlt = clamp(avgU / safeOpt, 0.0, 1.0);

        float rawDensity = clamp(optical / max(effReach * 1.75, 0.05), 0.0, 1.0);

        // прибиваем альфу в центре диска и тянем свечение на касательных краях
        if (hitsInner) {
            vec3 pHit = camLocal + rd * inHit.x;
            vec3 ap = abs(pHit);
            vec3 hitNormal = ap.x >= ap.y && ap.x >= ap.z ? vec3(sign(pHit.x), 0.0, 0.0)
                           : (ap.y >= ap.x && ap.y >= ap.z ? vec3(0.0, sign(pHit.y), 0.0)
                                                          : vec3(0.0, 0.0, sign(pHit.z)));
            float facing = clamp(abs(dot(hitNormal, rd)), 0.0, 1.0);
            float pathGate = smoothstep(0.015, 0.22, (tEnd - tStart) / shellThick);
            rawDensity *= mix(0.98, 0.14, pow(facing, 0.68)) * pathGate;
        }

        float quantizedBand = floor(rawDensity * 20.0 + 0.5) / 20.0;
        float styledDensity = mix(rawDensity, quantizedBand, 0.14);
        float forwardMie = pow(max(0.0, dot(rd, ld)), 5.0) * 0.25 * (1.0 - smoothstep(0.3, 0.9, normAlt));

        vec3 atmosRgb = mix(highAtmos, baseAtmos, smoothstep(0.05, 0.75, normAlt));
        atmosRgb = mix(atmosRgb, termAtmos, avgTerm * 0.72);
        atmosRgb = atmosRgb * avgLit + highAtmos * forwardMie * avgLit;

        float alpha = clamp(styledDensity * strength, 0.0, 0.94) * fadeAlpha;
        if (AtmosSoftness > 0.001) {
            alpha *= 1.0 - AtmosSoftness * 0.55;
        }
        if (SkyVeil > 0.001) {
            alpha *= 1.0 - SkyVeil * 0.90;
        }
        if (alpha < 0.002) discard;

        fragColor = vec4(atmosRgb, alpha);
    } else {

    int safeOct = clamp(Octaves, 1, 6);
    float halfRes = (Octaves <= 1) ? 40.0 : clamp(46.0 + float(Octaves) * 3.0, 48.0, 92.0);

    vec3 pNorm, nFace, uAxis, vAxis;
    vec2 uv;
    int faceIdx;
    cubeFaceFrame(localPos, pNorm, nFace, uAxis, vAxis, uv, faceIdx);

    vec2 qUV;
    vec3 qPos = quantizeCubePos(nFace, uAxis, vAxis, uv, halfRes, qUV);

    if (LayerType == 1) {
        if (CloudOctaves <= 0) {
            if (BakeMode == 3) {
                fragColor = vec4(0.0);
                return;
            }
            discard;
        }
        int cloudOct = CloudOctaves <= 2 ? 1 : (CloudOctaves <= 5 ? 2 : (CloudOctaves <= 8 ? 3 : 4));

        float cloudHalfRes = clamp(halfRes * (0.75 + 0.14 * float(CloudOctaves)), 36.0, 180.0);
        vec2 cUV;
        vec3 qCloud = quantizeCubePos(nFace, uAxis, vAxis, uv, cloudHalfRes, cUV);

        float cloudDensity = 0.0;
        vec3 cloudRgb = vec3(0.95);
        float maxOpacity = 0.85;
        float bakedAlpha = 0.0;

        if (UseAtlas == 1 && BakeMode == 0) {
            vec2 cAtlasUV = cubeAtlasUV(faceIdx, uv, AtlasTileSize);
            vec4 cTex = textureLod(Sampler0, cAtlasUV, 0.0);
            cloudRgb = cTex.rgb;
            bakedAlpha = cTex.a;
            if (bakedAlpha < 0.008) discard;
        } else {
            vec3 cloudPos = normalize(mix(pNorm, normalize(qCloud), 0.70));

            float spinSpeed = (PlanetType == 3 ? 0.046
                             : (PlanetType == 0 ? 0.044
                             : (PlanetType == 5 ? 0.032
                             : (PlanetType == 2 ? 0.030
                             : (PlanetType == 4 ? 0.024 : 0.015)))));
            float ang = Time * spinSpeed;
            float ca = cos(ang), sa = sin(ang);
            vec3 rotQ = vec3(cloudPos.x * ca - cloudPos.z * sa, cloudPos.y, cloudPos.x * sa + cloudPos.z * ca);
            vec3 cSeed = sOff * 1.37 + vec3(21.7, 9.3, 14.1);

            if (PlanetType == 0) {
                vec3 drift = vec3(Time * 0.022, sin(Time * 0.018) * 0.06, -Time * 0.019);
                vec3 sp = rotQ * vec3(1.0, 1.32, 1.0) + cSeed;
                float warp = CloudOctaves <= 3 ? 0.5 : fbm(sp * 1.9 + drift, min(cloudOct, 2));
                float n = fbm(sp * 2.35 + vec3(warp * 0.95) - drift * 0.55, cloudOct);
                cloudDensity = smoothstep(0.46, 0.74, n);
                cloudRgb = mix(vec3(0.84, 0.91, 0.98), vec3(0.99, 0.995, 1.0), smoothstep(0.54, 0.80, n));
                maxOpacity = 0.84;
            } else if (PlanetType == 5) {
                vec3 sp = vec3(rotQ.x * 0.7, rotQ.y * 2.5, rotQ.z * 0.7) + cSeed;
                float n = fbm(sp * 2.2 + vec3(Time * 0.014, 0.0, -Time * 0.012), cloudOct);
                cloudDensity = smoothstep(0.49, 0.76, n) * 0.72;
                cloudRgb = mix(vec3(0.70, 0.87, 0.98), vec3(0.94, 0.98, 1.0), smoothstep(0.54, 0.80, n));
                maxOpacity = 0.72;
            } else if (PlanetType == 2) {
                vec3 sp = vec3(rotQ.x * 0.85, rotQ.y * 2.3, rotQ.z * 0.85) + cSeed;
                float n = fbm(sp * 2.4 + vec3(Time * 0.015, 0.0, 0.0), cloudOct);
                float cirrusMask = smoothstep(0.60, 0.94, abs(cloudPos.y));
                float dustPlume = smoothstep(0.55, 0.80, n) * 0.52;
                float iceWisp = smoothstep(0.64, 0.84, n) * cirrusMask * 0.40;
                cloudDensity = max(dustPlume, iceWisp);
                cloudRgb = mix(vec3(0.84, 0.52, 0.32), vec3(0.86, 0.89, 0.93), clamp(iceWisp / max(cloudDensity, 1e-4), 0.0, 1.0));
                maxOpacity = 0.52;
            } else if (PlanetType == 3) {
                float yWave = abs(cloudPos.y) * 0.45;
                float venusLon = (abs(rotQ.x) + abs(rotQ.z) > 1e-6) ? atan(rotQ.z, rotQ.x) : 0.0;
                float chevr = sin(venusLon * 2.0 + yWave * 5.0) * 0.12;
                vec3 sp = vec3(rotQ.x * 0.9, rotQ.y * 2.2, rotQ.z * 0.9) + cSeed + vec3(chevr);
                float n = fbm(sp * 2.35, cloudOct);
                cloudDensity = mix(0.45, 0.92, smoothstep(0.28, 0.74, n));
                cloudRgb = mix(vec3(0.80, 0.62, 0.25), vec3(0.97, 0.90, 0.62), smoothstep(0.36, 0.78, n));
                maxOpacity = 0.78;
            } else if (PlanetType == 1) {
                vec3 sp = cloudPos * 3.0 + cSeed;
                float n = fbm(sp, min(cloudOct, 2));
                cloudDensity = smoothstep(0.68, 0.88, n) * 0.14;
                cloudRgb = vec3(0.76, 0.79, 0.85);
                maxOpacity = 0.14;
            } else {
                vec3 sp = vec3(rotQ.x * 0.9, rotQ.y * 1.9, rotQ.z * 0.9) + cSeed;
                float n = fbm(sp * 2.6, min(cloudOct, 2));
                cloudDensity = smoothstep(0.62, 0.86, n) * 0.22;
                cloudRgb = vec3(0.82, 0.62, 0.48);
                maxOpacity = 0.22;
            }

            bakedAlpha = cloudDensity < 0.015 ? 0.0 : cloudDensity * maxOpacity;
            if (BakeMode == 3) {
                fragColor = vec4(cloudRgb, bakedAlpha);
                return;
            }
            if (bakedAlpha < 0.008) discard;
        }

        vec3 litN = normalize(mix(nFace, normalize(qCloud), 0.52));
        float nl = dot(litN, ld);
        float diffuse = smoothstep(-0.42, 0.56, nl);
        float shadow = mix(0.14, 1.0, diffuse);
        float termScatter = exp(-nl * nl * 10.0);
        if (PlanetType == 0) cloudRgb = mix(cloudRgb, vec3(1.0, 0.70, 0.45), termScatter * 0.34);
        else if (PlanetType == 2) cloudRgb = mix(cloudRgb, vec3(0.88, 0.66, 0.54), termScatter * 0.24);

        float alpha = bakedAlpha * fadeAlpha;
        vec3 col = cloudRgb * shadow;

        if (SkyVeil > 0.001) {
            vec3 skySafe = mix(col, max(col, SkyBackdropColor * 0.96), SkyVeil);
            col = mix(skySafe, SkyBackdropColor, SkyVeil * 0.80);
            alpha *= mix(1.0, 0.20, SkyVeil);
        }
        if (AtmosSoftness > 0.001) {
            float edgeAxis = max(min(abs(pNorm.x), abs(pNorm.y)), max(min(abs(pNorm.y), abs(pNorm.z)), min(abs(pNorm.z), abs(pNorm.x))));
            float cubeEdge = smoothstep(0.62, 1.0, edgeAxis);
            float distRatio = length(localPos - camLocal) / max(0.0001, length(localPos));
            float atmosVeil = clamp(max(smoothstep(0.08, 0.95, distRatio) * 0.82, cubeEdge), 0.0, 1.0);
            col = mix(col, AtmosFogColor, atmosVeil * AtmosSoftness * 0.50);
            alpha *= 1.0 - smoothstep(0.45, 0.99, atmosVeil) * AtmosSoftness;
        }
        if (alpha < 0.002) discard;

        fragColor = vec4(col, alpha);
    } else {

    vec3 surfRgb;
    float bevelScale = 2.6;
    float nightEmit = 0.0;
    vec3 emitColor = vec3(0.0);
    float slopeU = 0.0;
    float slopeV = 0.0;
    bool isSpecSurface = false;

    if (UseAtlas == 1 && BakeMode == 0) {
        vec2 sAtlasUV = cubeAtlasUV(faceIdx, uv, AtlasTileSize);
        vec4 t0 = textureLod(Sampler0, sAtlasUV, 0.0);
        vec4 t1 = textureLod(Sampler1, sAtlasUV, 0.0);
        surfRgb = t0.rgb;
        isSpecSurface = (t0.a > 0.95);
        nightEmit = isSpecSurface ? 0.0 : t0.a;
        slopeU = (t1.r * 2.0 - 1.0) * 0.26;
        slopeV = (t1.g * 2.0 - 1.0) * 0.26;
        bevelScale = t1.b * 8.0;
        if (PlanetType == 0) emitColor = vec3(1.00, 0.78, 0.36);
        else if (PlanetType == 3) emitColor = vec3(1.00, 0.44, 0.08);
        else if (PlanetType == 4) emitColor = mix(vec3(0.76, 0.18, 0.04), vec3(0.98, 0.46, 0.09), t1.a);
    } else {
        float auxA, auxB, rimMask;
        float h = evalPlanetHeight(qPos, PlanetType, safeOct, sOff, auxA, auxB, rimMask);
        float cellHash = hash13(qPos * halfRes + vec3(Seed * 3.1));
        float lat = abs(normalize(qPos).y);

        // у края грани берем шаг назад, чтобы не вылезти за границу
        float stepUV = 1.0 / halfRes;
        if (Octaves >= 4) {
            int bevelOct = min(safeOct, (PlanetType == 1 || PlanetType == 4) ? 4 : 3);
            float a0, b0, r0;
            float du = qUV.x > 1.0 - 1.5 * stepUV ? -stepUV : stepUV;
            float dv = qUV.y > 1.0 - 1.5 * stepUV ? -stepUV : stepUV;
            float sU = du > 0.0 ? 1.0 : -1.0;
            float sV = dv > 0.0 ? 1.0 : -1.0;
            float hU = evalPlanetHeight(qPos + uAxis * du, PlanetType, bevelOct, sOff, a0, b0, r0);
            float hV = evalPlanetHeight(qPos + vAxis * dv, PlanetType, bevelOct, sOff, a0, b0, r0);
            float slopeLimit = (PlanetType == 1 || PlanetType == 4) ? 0.24 : 0.14;
            slopeU = clamp((hU - h) * sU, -slopeLimit, slopeLimit);
            slopeV = clamp((hV - h) * sV, -slopeLimit, slopeLimit);
        }

        bool isGlacierIce = false;
        float lavaBlend = 0.0;

        if (PlanetType == 0) {
            surfRgb = colorEarth(h, auxA, auxB, lat, cellHash);
            bevelScale = h < 0.495 ? 0.3 : 3.1;
            if (h >= 0.495 && h < 0.62 && lat < 0.72 && auxA > 0.42 && cellHash > 0.935 && auxB > 0.52) {
                nightEmit = 0.65;
                emitColor = vec3(1.00, 0.78, 0.36);
            }
        } else if (PlanetType == 1) {
            surfRgb = colorMoon(h, auxA, auxB, rimMask, cellHash);
            bevelScale = 6.2;
        } else if (PlanetType == 2) {
            surfRgb = colorMars(h, auxA, auxB, rimMask, lat, cellHash);
            bevelScale = 3.0;
        } else if (PlanetType == 3) {
            surfRgb = colorVenus(h, auxA, auxB, cellHash);
            bevelScale = 2.8;
            if (auxA > 0.08) {
                nightEmit = auxA * 0.75;
                emitColor = vec3(1.00, 0.44, 0.08);
            }
        } else if (PlanetType == 4) {
            surfRgb = colorMercury(h, auxA, auxB, rimMask, cellHash);
            bevelScale = auxA > 0.28 ? 0.7 : 5.4;
            if (auxA > 0.30) {
                nightEmit = smoothstep(0.30, 0.90, auxA) * (cellHash < 0.24 ? 0.22 : 0.56);
                lavaBlend = smoothstep(0.46, 0.92, auxA);
                emitColor = mix(vec3(0.76, 0.18, 0.04), vec3(0.98, 0.46, 0.09), lavaBlend);
            }
        } else {
            surfRgb = colorGlacio(h, auxA, auxB, cellHash);
            isGlacierIce = (h < 0.43 || auxA < 0.39) && auxB < 0.62;
            bevelScale = isGlacierIce ? 0.5 : 2.8;
        }

        isSpecSurface = (PlanetType == 0 && h < 0.495) || isGlacierIce;

        if (BakeMode == 1) {
            float packedMask = isSpecSurface ? 1.0 : clamp(nightEmit, 0.0, 0.90);
            fragColor = vec4(surfRgb, packedMask);
            return;
        }
        if (BakeMode == 2) {
            fragColor = vec4(
                clamp(slopeU / 0.26 * 0.5 + 0.5, 0.0, 1.0),
                clamp(slopeV / 0.26 * 0.5 + 0.5, 0.0, 1.0),
                clamp(bevelScale / 8.0, 0.0, 1.0),
                lavaBlend
            );
            return;
        }
    }

    // на теневой стороне глушим бамп-нормаль, иначе лезут артефакты рельефа
    vec3 baseN = normalize(mix(nFace, normalize(qPos), 0.52));
    float baseNL = dot(baseN, ld);
    float bevelSunGate = smoothstep(-0.08, 0.36, baseNL);
    float effBevel = bevelScale * mix(0.22, 1.0, bevelSunGate);
    vec3 geomN = normalize(baseN - (uAxis * slopeU + vAxis * slopeV) * effBevel);

    float faceNdotL = dot(nFace, ld);
    float nl = dot(geomN, ld);

    float litStep = smoothstep(-0.42, 0.56, nl);
    float directBoost = 0.74 + 0.34 * max(0.0, faceNdotL * 0.55 + nl * 0.45);
    float darkGrad = smoothstep(-0.96, 0.08, baseNL);

    vec3 nightAmbient = (PlanetType == 1 || PlanetType == 4)
            ? mix(vec3(0.11, 0.12, 0.145), vec3(0.20, 0.21, 0.24), darkGrad)
            : (PlanetType == 0 || PlanetType == 5
                ? mix(vec3(0.11, 0.14, 0.21), vec3(0.19, 0.23, 0.31), darkGrad)
                : mix(vec3(0.12, 0.10, 0.11), vec3(0.21, 0.17, 0.17), darkGrad));

    vec3 shaded = surfRgb * mix(nightAmbient, vec3(directBoost), litStep);

    if (isSpecSurface) {
        vec3 camDirLocal = normalize(camLocal - qPos);
        vec3 halfV = normalize(ld + camDirLocal);
        float spec = pow(max(0.0, dot(geomN, halfV)), 26.0) * litStep;
        shaded += vec3(0.26, 0.34, 0.40) * spec;
    }

    if (PlanetType == 0 || PlanetType == 2 || PlanetType == 3 || PlanetType == 5) {
        float term = exp(-nl * nl * 10.5);
        vec3 termTint = PlanetType == 0 ? vec3(0.95, 0.45, 0.16)
                      : (PlanetType == 5 ? vec3(0.45, 0.75, 1.00)
                      : (PlanetType == 2 ? vec3(0.55, 0.62, 0.80) : vec3(0.92, 0.48, 0.14)));
        shaded += termTint * term * 0.10 * (1.0 - litStep * 0.6);
    }

    if (nightEmit > 0.001) {
        float darkMask = 1.0 - smoothstep(-0.22, 0.18, nl);
        float dayLavaKeep = PlanetType == 4 ? 0.16 : (PlanetType == 3 ? 0.36 : 0.0);
        shaded += emitColor * nightEmit * max(darkMask, dayLavaKeep) * (1.0 - SkyVeil);
    }

    float outAlpha = fadeAlpha;

    if (SkyVeil > 0.001) {
        vec3 skySafe = mix(shaded, max(shaded, SkyBackdropColor * 0.96), SkyVeil);
        shaded = mix(skySafe, SkyBackdropColor, SkyVeil * 0.80);
        outAlpha *= mix(1.0, 0.22, SkyVeil);
    }

    if (AtmosSoftness > 0.001) {
        vec3 viewToFrag = normalize(localPos - camLocal);
        float limbFactor = 1.0 - clamp(abs(dot(nFace, viewToFrag)), 0.0, 1.0);
        float edgeAxis = max(min(abs(pNorm.x), abs(pNorm.y)), max(min(abs(pNorm.y), abs(pNorm.z)), min(abs(pNorm.z), abs(pNorm.x))));
        float cubeEdge = smoothstep(0.65, 1.0, edgeAxis);
        float surfaceDistRatio = length(localPos - camLocal) / max(0.0001, length(localPos));
        float horizonDist = smoothstep(0.08, 0.95, surfaceDistRatio);
        float atmosVeil = clamp(max(max(pow(limbFactor, 1.5) * 0.85, horizonDist * 0.82), cubeEdge), 0.0, 1.0);

        shaded = mix(shaded, AtmosFogColor, atmosVeil * AtmosSoftness * 0.85);
        outAlpha *= 1.0 - smoothstep(0.45, 0.99, atmosVeil) * AtmosSoftness;
    }

    if (outAlpha < 0.002) discard;

    fragColor = vec4(shaded, outAlpha);
    }
    }
}
