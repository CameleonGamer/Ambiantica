/*
 * =====================================================================
 * Ambiantica Node GLSL Export
 * =====================================================================
 * Node Title             : Procedural Clouds
 * Type ID                : atmosphere_clouds
 * Category               : ATMOSPHERE
 * Java Source            : src/main/java/com/ambiantica/nodes/impl/ProceduralCloudsNode.java
 * Requires Isolated Pass : false
 * Compile Status         : OK
 * GLSL Parse Audit       : OK (0 issues)
 * Mode Variants Tested   : 3
 *
 * INPUT PINS (6):
 *   - color | "Scene Color" | COLOR (vec4) | default = baseColor
 *   - coverage | "Cloud Coverage" | FLOAT (float) | default = 0.52
 *   - density | "Cloud Density" | FLOAT (float) | default = 0.85
 *   - altitude | "Cloud Height" | FLOAT (float) | default = 180.0
 *   - windSpeed | "Wind Speed" | FLOAT (float) | default = 1.0
 *   - cloudColor | "Sunlit Tint" | COLOR (vec4) | default = vec4(1.0, 0.98, 0.95, 1.0)
 *
 * OUTPUT PINS (2):
 *   - out | "Result" | COLOR (vec4) => res_cld_n
 *   - cloudAlpha | "Cloud Mask (0..1)" | FLOAT (float) => cld_n.a
 *
 * DEFAULT PROPERTIES:
 *   - style = VOLUMETRIC_LAYERED
 *
 * REQUIRED SHADER FEATURES: [NO_VANILLA_CLOUDS]
 * Note: Shared passthrough composite.vsh / final.vsh / final.fsh are in _STANDARD_TEMPLATES.glsl
 */

// =====================================================================
// SECTION 1: DIRECT NODE EMISSION (DEFAULT)
// =====================================================================
// --- Node-Requested Uniforms ---
uniform bool hasSkylight;

// --- Node Helper Functions ---
float cloudHash21(vec2 p) {
    vec3 p3 = fract(p.xyx * 0.1031);
    p3 += dot(p3, p3.yzx + 33.33);
    return fract((p3.x + p3.y) * p3.z);
}
float cloudNoise2D(vec2 p) {
    vec2 i = floor(p);
    vec2 f = fract(p);
    vec2 u = f * f * (3.0 - 2.0 * f);
    return mix(mix(cloudHash21(i), cloudHash21(i + vec2(1.0, 0.0)), u.x),
               mix(cloudHash21(i + vec2(0.0, 1.0)), cloudHash21(i + vec2(1.0, 1.0)), u.x), u.y);
}
float cloudFbm(vec2 p, int octaves) {
    float sum = 0.0, amp = 0.5;
    mat2 rot = mat2(0.8, 0.6, -0.6, 0.8);
    for (int i = 0; i < 5; i++) {
        if (i >= octaves) break;
        sum += cloudNoise2D(p) * amp;
        p = rot * p * 2.04 + vec2(17.3, 9.7);
        amp *= 0.5;
    }
    return sum;
}
vec4 renderProceduralClouds(vec2 coord, float depth, int style, float coverage, float density, float alt, float wind, vec3 tint) {
    if (depth < 0.999995 || !hasSkylight) return vec4(0.0);
    vec4 clip = vec4(coord * 2.0 - 1.0, 1.0, 1.0);
    vec4 view = gbufferProjectionInverse * clip;
    vec3 vPos = abs(view.w) > 0.0001 ? (view.xyz / view.w) : vec3(0.0, 0.0, -1.0);
    vec3 worldRaw = mat3(gbufferModelViewInverse) * vPos;
    vec3 worldDir = (dot(worldRaw, worldRaw) > 1e-6) ? normalize(worldRaw) : vec3(0.0, 1.0, 0.0);
    if (worldDir.y <= 0.005) return vec4(0.0);

    vec3 sunDirW = (dot(sunPosition, sunPosition) > 0.0001)
            ? normalize(mat3(gbufferModelViewInverse) * sunPosition) : vec3(0.0, 1.0, 0.0);
    float sunElev = sunDirW.y;
    float day = clamp(sunElev * 3.0 + 0.2, 0.0, 1.0);
    float sunset = clamp(1.0 - abs(sunElev) * 4.2, 0.0, 1.0);

    // Curved sky-dome projection eliminates 1/y singularity and horizon stretching
    float domeInv = 1.0 / sqrt(worldDir.y * worldDir.y + 0.065);
    vec2 projXZ = worldDir.xz * domeInv;
    vec2 windOff = vec2(frameTimeCounter * wind * 0.032, frameTimeCounter * wind * 0.014);
    float rainCov = clamp(coverage + rainStrength * 0.28, 0.05, 0.96);
    float horizonFade = smoothstep(0.005, 0.18, worldDir.y);
    float covThreshold = 1.0 - rainCov;

    vec3 nightCloudCol = vec3(0.025, 0.036, 0.068);
    vec3 litCol = mix(nightCloudCol, tint, day);
    litCol = mix(litCol, vec3(1.0, 0.62, 0.34), sunset * 0.62);
    litCol = mix(litCol, mix(vec3(0.10, 0.12, 0.16), vec3(0.32, 0.36, 0.42), day), rainStrength * 0.8);
    vec3 shadowCol = litCol * vec3(0.52, 0.60, 0.72);

    if (style == 2) {
        vec2 uvC = projXZ * (alt * 0.0036) * vec2(1.0, 1.6) + cameraPosition.xz * 0.0009 + windOff;
        vec2 warp = vec2(cloudFbm(uvC * 0.75, 2), cloudFbm(uvC * 0.75 + vec2(4.2, -3.1), 2)) - 0.5;
        float n = cloudFbm(uvC + warp * 0.45, 5);
        float streak = cloudFbm(uvC * 2.4 - windOff * 1.2, 3);
        float d = smoothstep(covThreshold, covThreshold + 0.28, n * 0.72 + streak * 0.28);
        float sunGlow = pow(max(dot(worldDir, sunDirW), 0.0001), 6.0) * 0.42 * day;
        return vec4(litCol + tint * sunGlow, clamp(d * density * 0.65 * horizonFade, 0.0, 0.92));
    }

    vec2 sunXZ = (dot(sunDirW.xz, sunDirW.xz) > 0.0001) ? normalize(sunDirW.xz) : vec2(0.707, 0.707);
    int layers = (style == 0) ? 5 : 2;
    float accAlpha = 0.0;
    vec3 accRgb = vec3(0.0);
    for (int i = 0; i < 5; i++) {
        if (i >= layers) break;
        float layerAlt = alt + float(i) * (style == 0 ? 15.0 : 12.0);
        vec2 uvC = projXZ * (layerAlt * 0.0048) + cameraPosition.xz * 0.0014 + windOff * (1.0 + float(i) * 0.06);
        vec2 warp = (style == 0) ? (vec2(cloudFbm(uvC * 0.6 + float(i) * 0.3, 2), cloudFbm(uvC * 0.6 + vec2(5.1, 2.7), 2)) - 0.5) * 0.35 : vec2(0.0);
        float n = cloudFbm(uvC + warp, 5);
        float layerAlpha = smoothstep(covThreshold, covThreshold + (style == 1 ? 0.16 : 0.24), n);
        float selfShade = smoothstep(0.0, 0.90, float(i) / max(float(layers - 1), 1.0));
        float sunSample = cloudFbm(uvC + warp + sunXZ * 0.11, 3);
        float directLit = clamp(0.42 + (n - sunSample) * 1.7 + selfShade * 0.35, 0.14, 1.0);
        vec3 layerCol = mix(shadowCol, litCol, directLit);
        float weight = (1.0 - accAlpha) * layerAlpha * (0.85 / float(layers));
        accRgb += layerCol * weight;
        accAlpha += weight;
    }
    if (accAlpha <= 1e-5) return vec4(0.0);
    vec3 finalRgb = accRgb / accAlpha;
    float silverLining = pow(max(dot(worldDir, sunDirW), 0.0001), 8.0) * (1.0 - accAlpha * 0.65) * day * (1.0 - rainStrength * 0.85);
    finalRgb += tint * (silverLining * 0.42);
    return vec4(finalRgb, clamp(accAlpha * density * horizonFade, 0.0, 0.95));
}

// --- Node Statements (inside main()) ---
vec4 cld_n = renderProceduralClouds(uv, rawDepth, 0, 0.52, 0.85, 180.0, 1.0, (vec4(1.0, 0.98, 0.95, 1.0)).rgb);
vec4 res_cld_n = vec4(mix((baseColor).rgb, cld_n.rgb, cld_n.a), (baseColor).a);

// --- Output Pin Expressions ---
// out out (vec4) = res_cld_n
// out cloudAlpha (float) = cld_n.a

// =====================================================================
// GENERATED FILE (DEFAULT): shaders/composite.fsh
// =====================================================================
/*
 * Generated by Ambiantica Shader Studio for Iris / Minecraft
 * Shader: Node_atmosphere_clouds (Pass 1/1)
 */

#version 330 compatibility

/* DRAWBUFFERS:0 */

// --- Iris / Minecraft Standard Uniforms ---
uniform sampler2D colortex0;
uniform sampler2D depthtex0;
uniform float viewWidth;
uniform float viewHeight;
uniform float aspectRatio;
uniform float near;
uniform float far;
uniform float frameTimeCounter;
uniform int worldTime;
uniform vec3 sunPosition;
uniform vec3 moonPosition;
uniform vec3 upPosition;
uniform vec3 cameraPosition;
uniform float rainStrength;
uniform mat4 gbufferProjection;
uniform mat4 gbufferProjectionInverse;
uniform mat4 gbufferModelView;
uniform mat4 gbufferModelViewInverse;
uniform bool hasSkylight;

varying vec4 texcoord;

// --- Helper Functions ---
float cloudHash21(vec2 p) {
    vec3 p3 = fract(p.xyx * 0.1031);
    p3 += dot(p3, p3.yzx + 33.33);
    return fract((p3.x + p3.y) * p3.z);
}
float cloudNoise2D(vec2 p) {
    vec2 i = floor(p);
    vec2 f = fract(p);
    vec2 u = f * f * (3.0 - 2.0 * f);
    return mix(mix(cloudHash21(i), cloudHash21(i + vec2(1.0, 0.0)), u.x),
               mix(cloudHash21(i + vec2(0.0, 1.0)), cloudHash21(i + vec2(1.0, 1.0)), u.x), u.y);
}
float cloudFbm(vec2 p, int octaves) {
    float sum = 0.0, amp = 0.5;
    mat2 rot = mat2(0.8, 0.6, -0.6, 0.8);
    for (int i = 0; i < 5; i++) {
        if (i >= octaves) break;
        sum += cloudNoise2D(p) * amp;
        p = rot * p * 2.04 + vec2(17.3, 9.7);
        amp *= 0.5;
    }
    return sum;
}
vec4 renderProceduralClouds(vec2 coord, float depth, int style, float coverage, float density, float alt, float wind, vec3 tint) {
    if (depth < 0.999995 || !hasSkylight) return vec4(0.0);
    vec4 clip = vec4(coord * 2.0 - 1.0, 1.0, 1.0);
    vec4 view = gbufferProjectionInverse * clip;
    vec3 vPos = abs(view.w) > 0.0001 ? (view.xyz / view.w) : vec3(0.0, 0.0, -1.0);
    vec3 worldRaw = mat3(gbufferModelViewInverse) * vPos;
    vec3 worldDir = (dot(worldRaw, worldRaw) > 1e-6) ? normalize(worldRaw) : vec3(0.0, 1.0, 0.0);
    if (worldDir.y <= 0.005) return vec4(0.0);

    vec3 sunDirW = (dot(sunPosition, sunPosition) > 0.0001)
            ? normalize(mat3(gbufferModelViewInverse) * sunPosition) : vec3(0.0, 1.0, 0.0);
    float sunElev = sunDirW.y;
    float day = clamp(sunElev * 3.0 + 0.2, 0.0, 1.0);
    float sunset = clamp(1.0 - abs(sunElev) * 4.2, 0.0, 1.0);

    // Curved sky-dome projection eliminates 1/y singularity and horizon stretching
    float domeInv = 1.0 / sqrt(worldDir.y * worldDir.y + 0.065);
    vec2 projXZ = worldDir.xz * domeInv;
    vec2 windOff = vec2(frameTimeCounter * wind * 0.032, frameTimeCounter * wind * 0.014);
    float rainCov = clamp(coverage + rainStrength * 0.28, 0.05, 0.96);
    float horizonFade = smoothstep(0.005, 0.18, worldDir.y);
    float covThreshold = 1.0 - rainCov;

    vec3 nightCloudCol = vec3(0.025, 0.036, 0.068);
    vec3 litCol = mix(nightCloudCol, tint, day);
    litCol = mix(litCol, vec3(1.0, 0.62, 0.34), sunset * 0.62);
    litCol = mix(litCol, mix(vec3(0.10, 0.12, 0.16), vec3(0.32, 0.36, 0.42), day), rainStrength * 0.8);
    vec3 shadowCol = litCol * vec3(0.52, 0.60, 0.72);

    if (style == 2) {
        vec2 uvC = projXZ * (alt * 0.0036) * vec2(1.0, 1.6) + cameraPosition.xz * 0.0009 + windOff;
        vec2 warp = vec2(cloudFbm(uvC * 0.75, 2), cloudFbm(uvC * 0.75 + vec2(4.2, -3.1), 2)) - 0.5;
        float n = cloudFbm(uvC + warp * 0.45, 5);
        float streak = cloudFbm(uvC * 2.4 - windOff * 1.2, 3);
        float d = smoothstep(covThreshold, covThreshold + 0.28, n * 0.72 + streak * 0.28);
        float sunGlow = pow(max(dot(worldDir, sunDirW), 0.0001), 6.0) * 0.42 * day;
        return vec4(litCol + tint * sunGlow, clamp(d * density * 0.65 * horizonFade, 0.0, 0.92));
    }

    vec2 sunXZ = (dot(sunDirW.xz, sunDirW.xz) > 0.0001) ? normalize(sunDirW.xz) : vec2(0.707, 0.707);
    int layers = (style == 0) ? 5 : 2;
    float accAlpha = 0.0;
    vec3 accRgb = vec3(0.0);
    for (int i = 0; i < 5; i++) {
        if (i >= layers) break;
        float layerAlt = alt + float(i) * (style == 0 ? 15.0 : 12.0);
        vec2 uvC = projXZ * (layerAlt * 0.0048) + cameraPosition.xz * 0.0014 + windOff * (1.0 + float(i) * 0.06);
        vec2 warp = (style == 0) ? (vec2(cloudFbm(uvC * 0.6 + float(i) * 0.3, 2), cloudFbm(uvC * 0.6 + vec2(5.1, 2.7), 2)) - 0.5) * 0.35 : vec2(0.0);
        float n = cloudFbm(uvC + warp, 5);
        float layerAlpha = smoothstep(covThreshold, covThreshold + (style == 1 ? 0.16 : 0.24), n);
        float selfShade = smoothstep(0.0, 0.90, float(i) / max(float(layers - 1), 1.0));
        float sunSample = cloudFbm(uvC + warp + sunXZ * 0.11, 3);
        float directLit = clamp(0.42 + (n - sunSample) * 1.7 + selfShade * 0.35, 0.14, 1.0);
        vec3 layerCol = mix(shadowCol, litCol, directLit);
        float weight = (1.0 - accAlpha) * layerAlpha * (0.85 / float(layers));
        accRgb += layerCol * weight;
        accAlpha += weight;
    }
    if (accAlpha <= 1e-5) return vec4(0.0);
    vec3 finalRgb = accRgb / accAlpha;
    float silverLining = pow(max(dot(worldDir, sunDirW), 0.0001), 8.0) * (1.0 - accAlpha * 0.65) * day * (1.0 - rainStrength * 0.85);
    finalRgb += tint * (silverLining * 0.42);
    return vec4(finalRgb, clamp(accAlpha * density * horizonFade, 0.0, 0.95));
}


void main() {
    vec2 uv = texcoord.st;
    vec4 baseColor = texture2D(colortex0, uv);
    float rawDepth = texture2D(depthtex0, uv).r;

    // --- Node Evaluations ---
    vec4 tex_tex = texture2D(colortex0, uv);
    vec4 cld_n = renderProceduralClouds(uv, rawDepth, 0, 0.52, 0.85, 180.0, 1.0, (vec4(1.0, 0.98, 0.95, 1.0)).rgb);
    vec4 res_cld_n = vec4(mix((tex_tex).rgb, cld_n.rgb, cld_n.a), (tex_tex).a);

    // --- Pass Output ---
    gl_FragData[0] = res_cld_n;
}

// =====================================================================
// GENERATED FILE (DEFAULT): shaders/shaders.properties
// =====================================================================
# Ambiantica Shaderpack Configuration
# Built for Iris Shaders & OptiFine
clouds=off

// =====================================================================
// SECTION 3: SELECTOR / MODE VARIANTS (2)
// =====================================================================

// ---------------------------------------------------------------------
// VARIANT: style = PUFFY_FBM
// ---------------------------------------------------------------------
uniform bool hasSkylight;
vec4 cld_n = renderProceduralClouds(uv, rawDepth, 1, 0.52, 0.85, 180.0, 1.0, (vec4(1.0, 0.98, 0.95, 1.0)).rgb);
vec4 res_cld_n = vec4(mix((baseColor).rgb, cld_n.rgb, cld_n.a), (baseColor).a);
// out out = res_cld_n
// out cloudAlpha = cld_n.a

// ---------------------------------------------------------------------
// VARIANT: style = WISPY_CIRRUS
// ---------------------------------------------------------------------
uniform bool hasSkylight;
vec4 cld_n = renderProceduralClouds(uv, rawDepth, 2, 0.52, 0.85, 180.0, 1.0, (vec4(1.0, 0.98, 0.95, 1.0)).rgb);
vec4 res_cld_n = vec4(mix((baseColor).rgb, cld_n.rgb, cld_n.a), (baseColor).a);
// out out = res_cld_n
// out cloudAlpha = cld_n.a

