/*
 * =====================================================================
 * Ambiantica Node GLSL Export
 * =====================================================================
 * Node Title             : Blur Effect
 * Type ID                : post_blur
 * Category               : POST_PROCESSING
 * Java Source            : src/main/java/com/ambiantica/nodes/impl/BlurNode.java
 * Requires Isolated Pass : true
 * Compile Status         : OK
 * GLSL Parse Audit       : OK (0 issues)
 * Mode Variants Tested   : 15
 *
 * INPUT PINS (5):
 *   - color | "Input Color" | COLOR (vec4) | default = baseColor
 *   - radius | "Blur Radius (px)" | FLOAT (float) | default = 6.0
 *   - amount | "Mask / Mix (0..1)" | FLOAT (float) | default = 1.0
 *   - angle | "Angle (deg, Dir.)" | FLOAT (float) | default = 0.0
 *   - threshold | "Edge Threshold (Surf.)" | FLOAT (float) | default = 0.18
 *
 * OUTPUT PINS (1):
 *   - out | "Result" | COLOR (vec4) => blur_n
 *
 * DEFAULT PROPERTIES:
 *   - mode = GAUSSIAN
 *   - targetScope = NO_HAND
 *   - coordSpace = SCREEN
 * Note: Shared passthrough composite.vsh / final.vsh / final.fsh are in _STANDARD_TEMPLATES.glsl
 */

// =====================================================================
// SECTION 1: DIRECT NODE EMISSION (DEFAULT)
// =====================================================================
// --- Node Helper Functions ---
float ambBlurLinDepth(float depth) {
    if (depth >= 0.999995) return far;
    float ndcZ = depth * 2.0 - 1.0;
    return (2.0 * near * far) / max(far + near - ndcZ * (far - near), 0.0001);
}

bool ambTargetMatchDepth(vec2 coord, int mode) {
    if (mode == 0) return true;
    float d = texture2D(depthtex0, coord).r;
    if (mode == 1) return d >= 0.563;
    if (mode == 2) return d >= 0.563 && d < 0.999995;
    if (mode == 3) return d >= 0.999995;
    return true;
}
float ambTargetMaskDepth(float d, int mode) {
    if (mode == 1) return (d >= 0.563) ? 1.0 : 0.0;
    if (mode == 2) return (d >= 0.563 && d < 0.999995) ? 1.0 : 0.0;
    if (mode == 3) return (d >= 0.999995) ? 1.0 : 0.0;
    return 1.0;
}

vec4 applyPostBlurDepth(sampler2D tex, vec2 coord, vec4 baseCol, float radiusPx, float amount, float angleDeg, float threshold, int targetMode, int mode) {
    if (!ambTargetMatchDepth(coord, targetMode)) return baseCol;
    float amt = clamp(amount, 0.0, 1.0);
    float rad = max(radiusPx, 0.0) * amt;
    if (rad <= 0.01) return baseCol;
    vec2 texel = vec2(1.0 / max(viewWidth, 1.0), 1.0 / max(viewHeight, 1.0));
    if (mode == 1) {
        vec2 toCenter = coord - vec2(0.5);
        float span = clamp(rad * 0.0035, 0.0, 0.35);
        vec3 sum = baseCol.rgb;
        float wSum = 1.0;
        for (int i = 1; i <= 9; i++) {
            float t = float(i) / 9.0;
            float w = 1.0 - t * 0.55;
            vec2 suv = clamp(coord - toCenter * (t * span), vec2(0.001), vec2(0.999));
            if (!ambTargetMatchDepth(suv, targetMode)) continue;
            sum += texture2D(tex, suv).rgb * w;
            wSum += w;
        }
        return vec4(sum / wSum, baseCol.a);
    } else if (mode == 2) {
        float a = angleDeg * 0.017453292;
        vec2 stepVec = vec2(cos(a), sin(a)) * texel * rad;
        vec3 sum = baseCol.rgb;
        float wSum = 1.0;
        for (int i = -5; i <= 5; i++) {
            if (i == 0) continue;
            float t = float(i) / 5.0;
            float w = exp(-1.5 * t * t);
            vec2 suv = clamp(coord + stepVec * t, vec2(0.001), vec2(0.999));
            if (!ambTargetMatchDepth(suv, targetMode)) continue;
            sum += texture2D(tex, suv).rgb * w;
            wSum += w;
        }
        return vec4(sum / wSum, baseCol.a);
    } else if (mode == 4) {
        vec2 scale = texel * min(rad, 22.0);
        float th = clamp(threshold, 0.01, 1.0);
        float centerD = texture2D(depthtex0, coord).r;
        bool centerSky = centerD >= 0.999995;
        float centerLin = ambBlurLinDepth(centerD);
        float depthTol = max(0.5, centerLin * 0.10) * (0.35 + th * 2.0);
        float colorDenom = max(2.0 * th * th * 0.35, 0.0002);
        vec3 sum = baseCol.rgb * 1.25;
        float wSum = 1.25;
        for (int i = 0; i < 20; i++) {
            float rNorm = sqrt((float(i) + 0.5) / 20.0);
            float theta = float(i) * 2.3999632 + 0.35;
            vec2 suv = clamp(coord + vec2(cos(theta), sin(theta)) * (rNorm * scale), vec2(0.001), vec2(0.999));
            if (!ambTargetMatchDepth(suv, targetMode)) continue;
            float nD = texture2D(depthtex0, suv).r;
            bool nSky = nD >= 0.999995;
            if (nSky != centerSky) continue;
            vec3 sc = texture2D(tex, suv).rgb;
            float wSpatial = exp(-2.0 * rNorm * rNorm);
            vec3 dc = sc - baseCol.rgb;
            float wColor = exp(-dot(dc, dc) / colorDenom);
            float dd = abs(ambBlurLinDepth(nD) - centerLin) / depthTol;
            float wDepth = centerSky ? 1.0 : exp(-2.0 * dd * dd);
            float w = wSpatial * wColor * wDepth;
            sum += sc * w;
            wSum += w;
        }
        return vec4(sum / wSum, baseCol.a);
    }
    float diskRad = (mode == 3) ? rad * smoothstep(0.20, 1.05, length(coord - vec2(0.5)) * 1.41421356) : rad;
    if (diskRad <= 0.01) return baseCol;
    vec2 scale = texel * diskRad;
    vec3 sum = baseCol.rgb * 1.2;
    float wSum = 1.2;
    for (int i = 0; i < 12; i++) {
        float rNorm = sqrt((float(i) + 0.5) / 12.0);
        float theta = float(i) * 2.3999632 + 0.35;
        float w = exp(-2.0 * rNorm * rNorm);
        vec2 suv = clamp(coord + vec2(cos(theta), sin(theta)) * (rNorm * scale), vec2(0.001), vec2(0.999));
        if (!ambTargetMatchDepth(suv, targetMode)) continue;
        sum += texture2D(tex, suv).rgb * w;
        wSum += w;
    }
    return vec4(sum / wSum, baseCol.a);
}

// --- Node Statements (inside main()) ---
vec4 blur_n = applyPostBlurDepth(colortex0, uv, baseColor, 6.0, 1.0, 0.0, 0.18, 1, 0);

// --- Output Pin Expressions ---
// out out (vec4) = blur_n

// =====================================================================
// GENERATED FILE (DEFAULT): shaders/composite.fsh
// =====================================================================
/*
 * Generated by Ambiantica Shader Studio for Iris / Minecraft
 * Shader: Node_post_blur (Pass 1/1)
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

varying vec4 texcoord;

// --- Helper Functions ---
float ambBlurLinDepth(float depth) {
    if (depth >= 0.999995) return far;
    float ndcZ = depth * 2.0 - 1.0;
    return (2.0 * near * far) / max(far + near - ndcZ * (far - near), 0.0001);
}


bool ambTargetMatchDepth(vec2 coord, int mode) {
    if (mode == 0) return true;
    float d = texture2D(depthtex0, coord).r;
    if (mode == 1) return d >= 0.563;
    if (mode == 2) return d >= 0.563 && d < 0.999995;
    if (mode == 3) return d >= 0.999995;
    return true;
}
float ambTargetMaskDepth(float d, int mode) {
    if (mode == 1) return (d >= 0.563) ? 1.0 : 0.0;
    if (mode == 2) return (d >= 0.563 && d < 0.999995) ? 1.0 : 0.0;
    if (mode == 3) return (d >= 0.999995) ? 1.0 : 0.0;
    return 1.0;
}


vec4 applyPostBlurDepth(sampler2D tex, vec2 coord, vec4 baseCol, float radiusPx, float amount, float angleDeg, float threshold, int targetMode, int mode) {
    if (!ambTargetMatchDepth(coord, targetMode)) return baseCol;
    float amt = clamp(amount, 0.0, 1.0);
    float rad = max(radiusPx, 0.0) * amt;
    if (rad <= 0.01) return baseCol;
    vec2 texel = vec2(1.0 / max(viewWidth, 1.0), 1.0 / max(viewHeight, 1.0));
    if (mode == 1) {
        vec2 toCenter = coord - vec2(0.5);
        float span = clamp(rad * 0.0035, 0.0, 0.35);
        vec3 sum = baseCol.rgb;
        float wSum = 1.0;
        for (int i = 1; i <= 9; i++) {
            float t = float(i) / 9.0;
            float w = 1.0 - t * 0.55;
            vec2 suv = clamp(coord - toCenter * (t * span), vec2(0.001), vec2(0.999));
            if (!ambTargetMatchDepth(suv, targetMode)) continue;
            sum += texture2D(tex, suv).rgb * w;
            wSum += w;
        }
        return vec4(sum / wSum, baseCol.a);
    } else if (mode == 2) {
        float a = angleDeg * 0.017453292;
        vec2 stepVec = vec2(cos(a), sin(a)) * texel * rad;
        vec3 sum = baseCol.rgb;
        float wSum = 1.0;
        for (int i = -5; i <= 5; i++) {
            if (i == 0) continue;
            float t = float(i) / 5.0;
            float w = exp(-1.5 * t * t);
            vec2 suv = clamp(coord + stepVec * t, vec2(0.001), vec2(0.999));
            if (!ambTargetMatchDepth(suv, targetMode)) continue;
            sum += texture2D(tex, suv).rgb * w;
            wSum += w;
        }
        return vec4(sum / wSum, baseCol.a);
    } else if (mode == 4) {
        vec2 scale = texel * min(rad, 22.0);
        float th = clamp(threshold, 0.01, 1.0);
        float centerD = texture2D(depthtex0, coord).r;
        bool centerSky = centerD >= 0.999995;
        float centerLin = ambBlurLinDepth(centerD);
        float depthTol = max(0.5, centerLin * 0.10) * (0.35 + th * 2.0);
        float colorDenom = max(2.0 * th * th * 0.35, 0.0002);
        vec3 sum = baseCol.rgb * 1.25;
        float wSum = 1.25;
        for (int i = 0; i < 20; i++) {
            float rNorm = sqrt((float(i) + 0.5) / 20.0);
            float theta = float(i) * 2.3999632 + 0.35;
            vec2 suv = clamp(coord + vec2(cos(theta), sin(theta)) * (rNorm * scale), vec2(0.001), vec2(0.999));
            if (!ambTargetMatchDepth(suv, targetMode)) continue;
            float nD = texture2D(depthtex0, suv).r;
            bool nSky = nD >= 0.999995;
            if (nSky != centerSky) continue;
            vec3 sc = texture2D(tex, suv).rgb;
            float wSpatial = exp(-2.0 * rNorm * rNorm);
            vec3 dc = sc - baseCol.rgb;
            float wColor = exp(-dot(dc, dc) / colorDenom);
            float dd = abs(ambBlurLinDepth(nD) - centerLin) / depthTol;
            float wDepth = centerSky ? 1.0 : exp(-2.0 * dd * dd);
            float w = wSpatial * wColor * wDepth;
            sum += sc * w;
            wSum += w;
        }
        return vec4(sum / wSum, baseCol.a);
    }
    float diskRad = (mode == 3) ? rad * smoothstep(0.20, 1.05, length(coord - vec2(0.5)) * 1.41421356) : rad;
    if (diskRad <= 0.01) return baseCol;
    vec2 scale = texel * diskRad;
    vec3 sum = baseCol.rgb * 1.2;
    float wSum = 1.2;
    for (int i = 0; i < 12; i++) {
        float rNorm = sqrt((float(i) + 0.5) / 12.0);
        float theta = float(i) * 2.3999632 + 0.35;
        float w = exp(-2.0 * rNorm * rNorm);
        vec2 suv = clamp(coord + vec2(cos(theta), sin(theta)) * (rNorm * scale), vec2(0.001), vec2(0.999));
        if (!ambTargetMatchDepth(suv, targetMode)) continue;
        sum += texture2D(tex, suv).rgb * w;
        wSum += w;
    }
    return vec4(sum / wSum, baseCol.a);
}


void main() {
    vec2 uv = texcoord.st;
    vec4 baseColor = texture2D(colortex0, uv);
    float rawDepth = texture2D(depthtex0, uv).r;

    // --- Node Evaluations ---
    vec4 tex_tex = texture2D(colortex0, uv);
    vec4 blur_n = applyPostBlurDepth(colortex0, uv, tex_tex, 6.0, 1.0, 0.0, 0.18, 1, 0);

    // --- Pass Output ---
    gl_FragData[0] = blur_n;
}

// =====================================================================
// GENERATED FILE (DEFAULT): shaders/shaders.properties
// =====================================================================
# Ambiantica Shaderpack Configuration
# Built for Iris Shaders & OptiFine

// =====================================================================
// SECTION 3: SELECTOR / MODE VARIANTS (12)
// =====================================================================

// ---------------------------------------------------------------------
// VARIANT: mode = RADIAL
// ---------------------------------------------------------------------
vec4 blur_n = applyPostBlurDepth(colortex0, uv, baseColor, 6.0, 1.0, 0.0, 0.18, 1, 1);
// out out = blur_n

// ---------------------------------------------------------------------
// VARIANT: mode = DIRECTIONAL
// ---------------------------------------------------------------------
vec4 blur_n = applyPostBlurDepth(colortex0, uv, baseColor, 6.0, 1.0, 0.0, 0.18, 1, 2);
// out out = blur_n

// ---------------------------------------------------------------------
// VARIANT: mode = EDGE
// ---------------------------------------------------------------------
vec4 blur_n = applyPostBlurDepth(colortex0, uv, baseColor, 6.0, 1.0, 0.0, 0.18, 1, 3);
// out out = blur_n

// ---------------------------------------------------------------------
// VARIANT: mode = SURFACE
// ---------------------------------------------------------------------
vec4 blur_n = applyPostBlurDepth(colortex0, uv, baseColor, 6.0, 1.0, 0.0, 0.18, 1, 4);
// out out = blur_n

// ---------------------------------------------------------------------
// VARIANT: mode = RETRO_SURFACE
// ---------------------------------------------------------------------
// features: [GBUFFERS_TERRAIN, GBUFFERS_WATER, RETRO_SURFACE_FILTER]
// worldSettings: {retroMask=7, retroSoftness=6.0, retroAmount=1.0, retroMipBias=0.18}
vec4 blur_n = baseColor;
// out out = blur_n

// --- CHANGED FILE IN VARIANT mode=RETRO_SURFACE: shaders/block.properties ---
# Ambiantica Block Material Mapping for Iris (MC 1.21.1+)
# 10001: Ground Grass, Plants, Vines, Flowers, Saplings, Crops & Seagrass (anchored lower vertices)
block.10001 = minecraft:short_grass minecraft:tall_grass minecraft:fern minecraft:large_fern minecraft:dead_bush minecraft:sugar_cane minecraft:vine minecraft:cave_vines minecraft:cave_vines_plant minecraft:weeping_vines minecraft:weeping_vines_plant minecraft:twisting_vines minecraft:twisting_vines_plant minecraft:hanging_roots minecraft:big_dripleaf minecraft:big_dripleaf_stem minecraft:small_dripleaf minecraft:spore_blossom minecraft:pink_petals minecraft:bamboo minecraft:azalea minecraft:flowering_azalea minecraft:seagrass minecraft:tall_seagrass minecraft:kelp minecraft:kelp_plant minecraft:glow_lichen minecraft:wheat minecraft:carrots minecraft:potatoes minecraft:beetroots minecraft:sweet_berry_bush #minecraft:flowers #minecraft:saplings #minecraft:crops
# 10002: Tree Leaves
block.10002 = #minecraft:leaves
# 10003: Water
block.10003 = minecraft:water
# 10004: Emissive, Torches, Froglights & Glowing Ores
block.10004 = minecraft:glowstone minecraft:sea_lantern minecraft:shroomlight minecraft:torch minecraft:wall_torch minecraft:soul_torch minecraft:soul_wall_torch minecraft:lantern minecraft:soul_lantern minecraft:redstone_lamp minecraft:jack_o_lantern minecraft:end_rod minecraft:beacon minecraft:campfire minecraft:soul_campfire minecraft:crying_obsidian minecraft:respawn_anchor minecraft:ochre_froglight minecraft:verdant_froglight minecraft:pearlescent_froglight minecraft:amethyst_cluster #minecraft:candles #minecraft:ores
# 10005: Glass & Ice
block.10005 = minecraft:glass #minecraft:glass_panes #minecraft:stained_glass minecraft:ice minecraft:packed_ice minecraft:blue_ice
# 10006: Lava & Magma
block.10006 = minecraft:lava minecraft:magma_block

// --- CHANGED FILE IN VARIANT mode=RETRO_SURFACE: shaders/gbuffers_terrain.vsh ---
/* Generated by Ambiantica Shader Studio */
#version 330 compatibility

attribute vec4 mc_Entity;
attribute vec2 mc_midTexCoord;

uniform float frameTimeCounter;
uniform vec3 cameraPosition;
uniform mat4 gbufferModelView;
uniform mat4 gbufferModelViewInverse;

varying vec4 lmcoord;
varying vec4 texcoord;
varying vec4 glcolor;
varying vec3 worldNormal;
varying float materialId;
varying vec2 retroTileMin;
varying vec2 retroTileSpan;

void main() {
    texcoord = gl_TextureMatrix[0] * gl_MultiTexCoord0;
    lmcoord = gl_TextureMatrix[1] * gl_MultiTexCoord1;
    glcolor = gl_Color;

    vec4 viewPos = gl_ModelViewMatrix * gl_Vertex;
    gl_Position = gl_ProjectionMatrix * viewPos;

    vec3 rawN = gl_NormalMatrix * gl_Normal;
    vec3 worldRaw = (dot(rawN, rawN) > 1e-8) ? mat3(gbufferModelViewInverse) * normalize(rawN) : vec3(0.0, 1.0, 0.0);
    worldNormal = (dot(worldRaw, worldRaw) > 1e-8) ? normalize(worldRaw) : vec3(0.0, 1.0, 0.0);
    vec2 retroHalfTile = abs(texcoord.st - mc_midTexCoord);
    retroTileMin = mc_midTexCoord - retroHalfTile;
    retroTileSpan = max(retroHalfTile * 2.0, vec2(1e-6));

    float mat = 0.0;
    if (abs(mc_Entity.x - 10002.0) < 0.5) mat = 1.0 / 255.0;
    else if (abs(mc_Entity.x - 10001.0) < 0.5) mat = 5.0 / 255.0;
    else if (abs(mc_Entity.x - 10003.0) < 0.5) mat = 2.0 / 255.0;
    else if (abs(mc_Entity.x - 10004.0) < 0.5) mat = 3.0 / 255.0;
    else if (abs(mc_Entity.x - 10005.0) < 0.5) mat = 4.0 / 255.0;
    else if (abs(mc_Entity.x - 10006.0) < 0.5) mat = 6.0 / 255.0;
    materialId = mat;
}

// --- CHANGED FILE IN VARIANT mode=RETRO_SURFACE: shaders/gbuffers_terrain.fsh ---
/* Generated by Ambiantica Shader Studio */
#version 330 compatibility

/* DRAWBUFFERS:012 */

uniform sampler2D gtexture;
uniform sampler2D lightmap;
uniform float alphaTestRef;

varying vec4 lmcoord;
varying vec4 texcoord;
varying vec4 glcolor;
varying vec3 worldNormal;
varying float materialId;
varying vec2 retroTileMin;
varying vec2 retroTileSpan;

vec4 ambSampleRetroTexture(sampler2D tex, vec2 uv, vec2 dUvDx, vec2 dUvDy, vec2 tileMin, vec2 tileSpan, bool hasTileBounds) {
    vec4 rawC = textureGrad(tex, uv, dUvDx, dUvDy);
    if (rawC.a < 0.005) return rawC;
    vec2 texSz = max(vec2(textureSize(tex, 0)), vec2(1.0));
    vec2 texel = 1.0 / texSz;
    vec2 lo = max(vec2(0.0), uv - texel * 1.15);
    vec2 hi = min(vec2(1.0), uv + texel * 1.15);
    if (hasTileBounds && tileSpan.x > texel.x * 1.5 && tileSpan.y > texel.y * 1.5) {
        vec2 pad = min(tileSpan * 0.12, texel * 0.51);
        lo = min(tileMin + pad, uv);
        hi = max(tileMin + tileSpan - pad, uv);
    }
    float nRad = smoothstep(0.0, 32.0, 6.0000) * 0.65 + clamp(6.0000 / 10.0, 0.0, 1.0) * 0.35;
    float sigma = mix(0.22, 1.20, nRad);
    float sigma2 = max(2.0 * sigma * sigma, 0.04);
    float mipBoost = (rawC.a > 0.98) ? (1.0 + 0.1800 * (1.2 + nRad * 1.4)) : 1.0;
    vec2 dxM = dUvDx * mipBoost;
    vec2 dyM = dUvDy * mipBoost;

    vec2 exactTex = uv * texSz;
    vec2 centerIdx = floor(exactTex);
    vec2 sub = fract(exactTex) - 0.5;
    vec3 sumRgb = vec3(0.0);
    float wSum = 0.0;
    for (int oy = -1; oy <= 1; oy++) {
        for (int ox = -1; ox <= 1; ox++) {
            vec2 off = vec2(float(ox), float(oy));
            vec2 d = off - sub;
            float wx = smoothstep(1.5, 0.5, abs(d.x));
            float wy = smoothstep(1.5, 0.5, abs(d.y));
            float wGauss = exp(-dot(d, d) / sigma2);
            vec2 sUv = clamp((centerIdx + off + 0.5) * texel, lo, hi);
            vec4 sCol = textureGrad(tex, sUv, dxM, dyM);
            float w = wGauss * wx * wy * sCol.a;
            sumRgb += sCol.rgb * w;
            wSum += w;
        }
    }
    vec3 blurRgb = (wSum > 0.0001) ? (sumRgb / wSum) : rawC.rgb;
    float effMix = clamp(1.0000 * mix(0.65, 1.0, clamp(nRad * 2.5, 0.0, 1.0)), 0.0, 1.0);
    return vec4(mix(rawC.rgb, blurRgb, effMix), rawC.a);
}

void main() {
    vec2 dUvDx = dFdx(texcoord.st);
    vec2 dUvDy = dFdy(texcoord.st);
    vec4 albedo = ambSampleRetroTexture(gtexture, texcoord.st, dUvDx, dUvDy, retroTileMin, retroTileSpan, true) * glcolor;if (albedo.a < alphaTestRef) discard;

vec4 lm = texture2D(lightmap, lmcoord.st);
vec4 finalCol = albedo * lm * (vec4(1.0, 1.0, 1.0, 1.0));

    gl_FragData[0] = finalCol;
    gl_FragData[1] = vec4(materialId, clamp(lmcoord.s, 0.0, 1.0), clamp(lmcoord.t, 0.0, 1.0), 1.0);
    gl_FragData[2] = vec4(normalize(worldNormal) * 0.5 + 0.5, 1.0);
}

// --- CHANGED FILE IN VARIANT mode=RETRO_SURFACE: shaders/gbuffers_water.vsh ---
/* Generated by Ambiantica Shader Studio */
#version 330 compatibility

attribute vec4 mc_Entity;
attribute vec2 mc_midTexCoord;

uniform float frameTimeCounter;
uniform vec3 cameraPosition;
uniform mat4 gbufferModelView;
uniform mat4 gbufferModelViewInverse;

varying vec4 lmcoord;
varying vec4 texcoord;
varying vec4 glcolor;
varying vec3 worldNormal;
varying float isWaterBlock;
varying vec2 retroTileMin;
varying vec2 retroTileSpan;
varying float retroHasTile;

void main() {
    texcoord = gl_TextureMatrix[0] * gl_MultiTexCoord0;
    lmcoord = gl_TextureMatrix[1] * gl_MultiTexCoord1;
    glcolor = gl_Color;

    vec4 viewPos = gl_ModelViewMatrix * gl_Vertex;
    vec3 playerPos = (gbufferModelViewInverse * viewPos).xyz;
    vec3 absWorld = playerPos + cameraPosition;
    if (abs(mc_Entity.x - 10003.0) < 0.5) {
        float t = frameTimeCounter * 1.2000;
        float wave = sin(absWorld.x * 1.9 + t * 2.1) * cos(absWorld.z * 1.7 + t * 1.6) * 0.0500;
        playerPos.y += wave;
    }
    viewPos = gbufferModelView * vec4(playerPos, 1.0);
    gl_Position = gl_ProjectionMatrix * viewPos;

    vec3 rawN = gl_NormalMatrix * gl_Normal;
    vec3 worldRaw = (dot(rawN, rawN) > 1e-8) ? mat3(gbufferModelViewInverse) * normalize(rawN) : vec3(0.0, 1.0, 0.0);
    worldNormal = (dot(worldRaw, worldRaw) > 1e-8) ? normalize(worldRaw) : vec3(0.0, 1.0, 0.0);
    isWaterBlock = (abs(mc_Entity.x - 10003.0) < 0.5) ? 1.0 : 0.0;
    if (dot(mc_midTexCoord, mc_midTexCoord) > 1e-8) {
        vec2 retroHalfTile = abs(texcoord.st - mc_midTexCoord);
        retroTileMin = mc_midTexCoord - retroHalfTile;
        retroTileSpan = max(retroHalfTile * 2.0, vec2(1e-6));
        retroHasTile = 1.0;
    } else {
        retroTileMin = vec2(0.0);
        retroTileSpan = vec2(0.0);
        retroHasTile = 0.0;
    }
}

// --- CHANGED FILE IN VARIANT mode=RETRO_SURFACE: shaders/gbuffers_water.fsh ---
/* Generated by Ambiantica Shader Studio */
#version 330 compatibility

/* DRAWBUFFERS:012 */
uniform sampler2D gtexture;
uniform sampler2D lightmap;

varying vec4 lmcoord;
varying vec4 texcoord;
varying vec4 glcolor;
varying vec3 worldNormal;
varying float isWaterBlock;
varying vec2 retroTileMin;
varying vec2 retroTileSpan;
varying float retroHasTile;

vec4 ambSampleRetroTexture(sampler2D tex, vec2 uv, vec2 dUvDx, vec2 dUvDy, vec2 tileMin, vec2 tileSpan, bool hasTileBounds) {
    vec4 rawC = textureGrad(tex, uv, dUvDx, dUvDy);
    if (rawC.a < 0.005) return rawC;
    vec2 texSz = max(vec2(textureSize(tex, 0)), vec2(1.0));
    vec2 texel = 1.0 / texSz;
    vec2 lo = max(vec2(0.0), uv - texel * 1.15);
    vec2 hi = min(vec2(1.0), uv + texel * 1.15);
    if (hasTileBounds && tileSpan.x > texel.x * 1.5 && tileSpan.y > texel.y * 1.5) {
        vec2 pad = min(tileSpan * 0.12, texel * 0.51);
        lo = min(tileMin + pad, uv);
        hi = max(tileMin + tileSpan - pad, uv);
    }
    float nRad = smoothstep(0.0, 32.0, 6.0000) * 0.65 + clamp(6.0000 / 10.0, 0.0, 1.0) * 0.35;
    float sigma = mix(0.22, 1.20, nRad);
    float sigma2 = max(2.0 * sigma * sigma, 0.04);
    float mipBoost = (rawC.a > 0.98) ? (1.0 + 0.1800 * (1.2 + nRad * 1.4)) : 1.0;
    vec2 dxM = dUvDx * mipBoost;
    vec2 dyM = dUvDy * mipBoost;

    vec2 exactTex = uv * texSz;
    vec2 centerIdx = floor(exactTex);
    vec2 sub = fract(exactTex) - 0.5;
    vec3 sumRgb = vec3(0.0);
    float wSum = 0.0;
    for (int oy = -1; oy <= 1; oy++) {
        for (int ox = -1; ox <= 1; ox++) {
            vec2 off = vec2(float(ox), float(oy));
            vec2 d = off - sub;
            float wx = smoothstep(1.5, 0.5, abs(d.x));
            float wy = smoothstep(1.5, 0.5, abs(d.y));
            float wGauss = exp(-dot(d, d) / sigma2);
            vec2 sUv = clamp((centerIdx + off + 0.5) * texel, lo, hi);
            vec4 sCol = textureGrad(tex, sUv, dxM, dyM);
            float w = wGauss * wx * wy * sCol.a;
            sumRgb += sCol.rgb * w;
            wSum += w;
        }
    }
    vec3 blurRgb = (wSum > 0.0001) ? (sumRgb / wSum) : rawC.rgb;
    float effMix = clamp(1.0000 * mix(0.65, 1.0, clamp(nRad * 2.5, 0.0, 1.0)), 0.0, 1.0);
    return vec4(mix(rawC.rgb, blurRgb, effMix), rawC.a);
}

void main() {
    vec2 dUvDx = dFdx(texcoord.st);
    vec2 dUvDy = dFdy(texcoord.st);
    bool useRetroTex = (isWaterBlock > 0.5) ? true : true;
    vec4 albedo = (useRetroTex ? ambSampleRetroTexture(gtexture, texcoord.st, dUvDx, dUvDy, retroTileMin, retroTileSpan, retroHasTile > 0.5) : texture2D(gtexture, texcoord.st)) * glcolor;    if (albedo.a < 0.01) discard;

    vec4 lm = texture2D(lightmap, lmcoord.st);
    float mat = (isWaterBlock > 0.5) ? (2.0 / 255.0) : (4.0 / 255.0);

    gl_FragData[0] = albedo * lm;
    gl_FragData[1] = vec4(mat, clamp(lmcoord.s, 0.0, 1.0), clamp(lmcoord.t, 0.0, 1.0), 1.0);
    gl_FragData[2] = vec4(normalize(worldNormal) * 0.5 + 0.5, 1.0);
}

// --- CHANGED FILE IN VARIANT mode=RETRO_SURFACE: shaders/gbuffers_entities.vsh ---
/* Generated by Ambiantica Shader Studio */
#version 330 compatibility

uniform mat4 gbufferModelViewInverse;

varying vec4 lmcoord;
varying vec4 texcoord;
varying vec4 glcolor;
varying vec3 worldNormal;

void main() {
    texcoord = gl_TextureMatrix[0] * gl_MultiTexCoord0;
    lmcoord = gl_TextureMatrix[1] * gl_MultiTexCoord1;
    glcolor = gl_Color;
    gl_Position = ftransform();

    vec3 rawN = gl_NormalMatrix * gl_Normal;
    vec3 worldRaw = (dot(rawN, rawN) > 1e-8) ? mat3(gbufferModelViewInverse) * normalize(rawN) : vec3(0.0, 1.0, 0.0);
    worldNormal = (dot(worldRaw, worldRaw) > 1e-8) ? normalize(worldRaw) : vec3(0.0, 1.0, 0.0);
}

// --- CHANGED FILE IN VARIANT mode=RETRO_SURFACE: shaders/gbuffers_entities.fsh ---
/* Generated by Ambiantica Shader Studio */
#version 330 compatibility

/* DRAWBUFFERS:012 */

uniform sampler2D gtexture;
uniform sampler2D lightmap;
uniform vec4 entityColor;
uniform float alphaTestRef;

varying vec4 lmcoord;
varying vec4 texcoord;
varying vec4 glcolor;
varying vec3 worldNormal;
vec4 ambSampleRetroTexture(sampler2D tex, vec2 uv, vec2 dUvDx, vec2 dUvDy, vec2 tileMin, vec2 tileSpan, bool hasTileBounds) {
    vec4 rawC = textureGrad(tex, uv, dUvDx, dUvDy);
    if (rawC.a < 0.005) return rawC;
    vec2 texSz = max(vec2(textureSize(tex, 0)), vec2(1.0));
    vec2 texel = 1.0 / texSz;
    vec2 lo = max(vec2(0.0), uv - texel * 1.15);
    vec2 hi = min(vec2(1.0), uv + texel * 1.15);
    if (hasTileBounds && tileSpan.x > texel.x * 1.5 && tileSpan.y > texel.y * 1.5) {
        vec2 pad = min(tileSpan * 0.12, texel * 0.51);
        lo = min(tileMin + pad, uv);
        hi = max(tileMin + tileSpan - pad, uv);
    }
    float nRad = smoothstep(0.0, 32.0, 6.0000) * 0.65 + clamp(6.0000 / 10.0, 0.0, 1.0) * 0.35;
    float sigma = mix(0.22, 1.20, nRad);
    float sigma2 = max(2.0 * sigma * sigma, 0.04);
    float mipBoost = (rawC.a > 0.98) ? (1.0 + 0.1800 * (1.2 + nRad * 1.4)) : 1.0;
    vec2 dxM = dUvDx * mipBoost;
    vec2 dyM = dUvDy * mipBoost;

    vec2 exactTex = uv * texSz;
    vec2 centerIdx = floor(exactTex);
    vec2 sub = fract(exactTex) - 0.5;
    vec3 sumRgb = vec3(0.0);
    float wSum = 0.0;
    for (int oy = -1; oy <= 1; oy++) {
        for (int ox = -1; ox <= 1; ox++) {
            vec2 off = vec2(float(ox), float(oy));
            vec2 d = off - sub;
            float wx = smoothstep(1.5, 0.5, abs(d.x));
            float wy = smoothstep(1.5, 0.5, abs(d.y));
            float wGauss = exp(-dot(d, d) / sigma2);
            vec2 sUv = clamp((centerIdx + off + 0.5) * texel, lo, hi);
            vec4 sCol = textureGrad(tex, sUv, dxM, dyM);
            float w = wGauss * wx * wy * sCol.a;
            sumRgb += sCol.rgb * w;
            wSum += w;
        }
    }
    vec3 blurRgb = (wSum > 0.0001) ? (sumRgb / wSum) : rawC.rgb;
    float effMix = clamp(1.0000 * mix(0.65, 1.0, clamp(nRad * 2.5, 0.0, 1.0)), 0.0, 1.0);
    return vec4(mix(rawC.rgb, blurRgb, effMix), rawC.a);
}


void main() {
    vec2 dUvDx = dFdx(texcoord.st);
    vec2 dUvDy = dFdy(texcoord.st);
    vec4 albedo = ambSampleRetroTexture(gtexture, texcoord.st, dUvDx, dUvDy, vec2(0.0), vec2(0.0), false) * glcolor;
    if (albedo.a < alphaTestRef) discard;
    albedo.rgb = mix(albedo.rgb, entityColor.rgb, entityColor.a);

    vec4 lm = texture2D(lightmap, lmcoord.st);
    gl_FragData[0] = albedo * lm;
    gl_FragData[1] = vec4(0.000000, clamp(lmcoord.s, 0.0, 1.0), clamp(lmcoord.t, 0.0, 1.0), 1.0);
    gl_FragData[2] = vec4(normalize(worldNormal) * 0.5 + 0.5, 1.0);
}

// --- CHANGED FILE IN VARIANT mode=RETRO_SURFACE: shaders/gbuffers_hand.vsh ---
/* Generated by Ambiantica Shader Studio */
#version 330 compatibility

uniform mat4 gbufferModelViewInverse;

varying vec4 lmcoord;
varying vec4 texcoord;
varying vec4 glcolor;
varying vec3 worldNormal;

void main() {
    texcoord = gl_TextureMatrix[0] * gl_MultiTexCoord0;
    lmcoord = gl_TextureMatrix[1] * gl_MultiTexCoord1;
    glcolor = gl_Color;
    gl_Position = ftransform();

    vec3 rawN = gl_NormalMatrix * gl_Normal;
    vec3 worldRaw = (dot(rawN, rawN) > 1e-8) ? mat3(gbufferModelViewInverse) * normalize(rawN) : vec3(0.0, 1.0, 0.0);
    worldNormal = (dot(worldRaw, worldRaw) > 1e-8) ? normalize(worldRaw) : vec3(0.0, 1.0, 0.0);
}

// --- CHANGED FILE IN VARIANT mode=RETRO_SURFACE: shaders/gbuffers_hand.fsh ---
/* Generated by Ambiantica Shader Studio */
#version 330 compatibility

/* DRAWBUFFERS:012 */

uniform sampler2D gtexture;
uniform sampler2D lightmap;
uniform vec4 entityColor;
uniform float alphaTestRef;

varying vec4 lmcoord;
varying vec4 texcoord;
varying vec4 glcolor;
varying vec3 worldNormal;


void main() {
    vec4 albedo = texture2D(gtexture, texcoord.st) * glcolor;
    if (albedo.a < alphaTestRef) discard;
    albedo.rgb = mix(albedo.rgb, entityColor.rgb, entityColor.a);

    vec4 lm = texture2D(lightmap, lmcoord.st);
    gl_FragData[0] = albedo * lm;
    gl_FragData[1] = vec4(0.027451, clamp(lmcoord.s, 0.0, 1.0), clamp(lmcoord.t, 0.0, 1.0), 1.0);
    gl_FragData[2] = vec4(normalize(worldNormal) * 0.5 + 0.5, 1.0);
}

// --- CHANGED FILE IN VARIANT mode=RETRO_SURFACE: shaders/gbuffers_hand_water.vsh ---
/* Generated by Ambiantica Shader Studio */
#version 330 compatibility

uniform mat4 gbufferModelViewInverse;

varying vec4 lmcoord;
varying vec4 texcoord;
varying vec4 glcolor;
varying vec3 worldNormal;

void main() {
    texcoord = gl_TextureMatrix[0] * gl_MultiTexCoord0;
    lmcoord = gl_TextureMatrix[1] * gl_MultiTexCoord1;
    glcolor = gl_Color;
    gl_Position = ftransform();

    vec3 rawN = gl_NormalMatrix * gl_Normal;
    vec3 worldRaw = (dot(rawN, rawN) > 1e-8) ? mat3(gbufferModelViewInverse) * normalize(rawN) : vec3(0.0, 1.0, 0.0);
    worldNormal = (dot(worldRaw, worldRaw) > 1e-8) ? normalize(worldRaw) : vec3(0.0, 1.0, 0.0);
}

// --- CHANGED FILE IN VARIANT mode=RETRO_SURFACE: shaders/gbuffers_hand_water.fsh ---
/* Generated by Ambiantica Shader Studio */
#version 330 compatibility

/* DRAWBUFFERS:012 */

uniform sampler2D gtexture;
uniform sampler2D lightmap;
uniform vec4 entityColor;
uniform float alphaTestRef;

varying vec4 lmcoord;
varying vec4 texcoord;
varying vec4 glcolor;
varying vec3 worldNormal;


void main() {
    vec4 albedo = texture2D(gtexture, texcoord.st) * glcolor;
    if (albedo.a < alphaTestRef) discard;
    albedo.rgb = mix(albedo.rgb, entityColor.rgb, entityColor.a);

    vec4 lm = texture2D(lightmap, lmcoord.st);
    gl_FragData[0] = albedo * lm;
    gl_FragData[1] = vec4(0.027451, clamp(lmcoord.s, 0.0, 1.0), clamp(lmcoord.t, 0.0, 1.0), 1.0);
    gl_FragData[2] = vec4(normalize(worldNormal) * 0.5 + 0.5, 1.0);
}

// --- CHANGED FILE IN VARIANT mode=RETRO_SURFACE: shaders/shaders.properties ---
# Ambiantica Shaderpack Configuration
# Built for Iris Shaders & OptiFine
colortex1.clear=true
colortex2.clear=true

// ---------------------------------------------------------------------
// VARIANT: targetScope = ALL
// ---------------------------------------------------------------------
vec4 applyPostBlur(sampler2D tex, vec2 coord, vec4 baseCol, float radiusPx, float amount, float angleDeg, float threshold, int mode) {
    
    float amt = clamp(amount, 0.0, 1.0);
    float rad = max(radiusPx, 0.0) * amt;
    if (rad <= 0.01) return baseCol;
    vec2 texel = vec2(1.0 / max(viewWidth, 1.0), 1.0 / max(viewHeight, 1.0));
    if (mode == 1) {
        vec2 toCenter = coord - vec2(0.5);
        float span = clamp(rad * 0.0035, 0.0, 0.35);
        vec3 sum = baseCol.rgb;
        float wSum = 1.0;
        for (int i = 1; i <= 9; i++) {
            float t = float(i) / 9.0;
            float w = 1.0 - t * 0.55;
            vec2 suv = clamp(coord - toCenter * (t * span), vec2(0.001), vec2(0.999));
            
            sum += texture2D(tex, suv).rgb * w;
            wSum += w;
        }
        return vec4(sum / wSum, baseCol.a);
    } else if (mode == 2) {
        float a = angleDeg * 0.017453292;
        vec2 stepVec = vec2(cos(a), sin(a)) * texel * rad;
        vec3 sum = baseCol.rgb;
        float wSum = 1.0;
        for (int i = -5; i <= 5; i++) {
            if (i == 0) continue;
            float t = float(i) / 5.0;
            float w = exp(-1.5 * t * t);
            vec2 suv = clamp(coord + stepVec * t, vec2(0.001), vec2(0.999));
            
            sum += texture2D(tex, suv).rgb * w;
            wSum += w;
        }
        return vec4(sum / wSum, baseCol.a);
    } else if (mode == 4) {
        vec2 scale = texel * min(rad, 22.0);
        float th = clamp(threshold, 0.01, 1.0);
        float centerD = texture2D(depthtex0, coord).r;
        bool centerSky = centerD >= 0.999995;
        float centerLin = ambBlurLinDepth(centerD);
        float depthTol = max(0.5, centerLin * 0.10) * (0.35 + th * 2.0);
        float colorDenom = max(2.0 * th * th * 0.35, 0.0002);
        vec3 sum = baseCol.rgb * 1.25;
        float wSum = 1.25;
        for (int i = 0; i < 20; i++) {
            float rNorm = sqrt((float(i) + 0.5) / 20.0);
            float theta = float(i) * 2.3999632 + 0.35;
            vec2 suv = clamp(coord + vec2(cos(theta), sin(theta)) * (rNorm * scale), vec2(0.001), vec2(0.999));
            
            float nD = texture2D(depthtex0, suv).r;
            bool nSky = nD >= 0.999995;
            if (nSky != centerSky) continue;
            vec3 sc = texture2D(tex, suv).rgb;
            float wSpatial = exp(-2.0 * rNorm * rNorm);
            vec3 dc = sc - baseCol.rgb;
            float wColor = exp(-dot(dc, dc) / colorDenom);
            float dd = abs(ambBlurLinDepth(nD) - centerLin) / depthTol;
            float wDepth = centerSky ? 1.0 : exp(-2.0 * dd * dd);
            float w = wSpatial * wColor * wDepth;
            sum += sc * w;
            wSum += w;
        }
        return vec4(sum / wSum, baseCol.a);
    }
    float diskRad = (mode == 3) ? rad * smoothstep(0.20, 1.05, length(coord - vec2(0.5)) * 1.41421356) : rad;
    if (diskRad <= 0.01) return baseCol;
    vec2 scale = texel * diskRad;
    vec3 sum = baseCol.rgb * 1.2;
    float wSum = 1.2;
    for (int i = 0; i < 12; i++) {
        float rNorm = sqrt((float(i) + 0.5) / 12.0);
        float theta = float(i) * 2.3999632 + 0.35;
        float w = exp(-2.0 * rNorm * rNorm);
        vec2 suv = clamp(coord + vec2(cos(theta), sin(theta)) * (rNorm * scale), vec2(0.001), vec2(0.999));
        
        sum += texture2D(tex, suv).rgb * w;
        wSum += w;
    }
    return vec4(sum / wSum, baseCol.a);
}

vec4 blur_n = applyPostBlur(colortex0, uv, baseColor, 6.0, 1.0, 0.0, 0.18, 0);
// out out = blur_n

// ---------------------------------------------------------------------
// VARIANT: targetScope = WORLD_BLOCKS
// ---------------------------------------------------------------------
vec4 blur_n = applyPostBlurDepth(colortex0, uv, baseColor, 6.0, 1.0, 0.0, 0.18, 2, 0);
// out out = blur_n

// ---------------------------------------------------------------------
// VARIANT: targetScope = SKY_ONLY
// ---------------------------------------------------------------------
vec4 blur_n = applyPostBlurDepth(colortex0, uv, baseColor, 6.0, 1.0, 0.0, 0.18, 3, 0);
// out out = blur_n

// ---------------------------------------------------------------------
// VARIANT: targetScope = SOLID_BLOCKS
// ---------------------------------------------------------------------
// features: [GBUFFERS_TERRAIN, GBUFFERS_WATER]
uniform sampler2D colortex1;
bool ambTargetMatchMat(vec2 coord, int mode) {
    if (mode == 0) return true;
    float d = texture2D(depthtex0, coord).r;
    if (mode == 3) return d >= 0.999995;
    float mat = texture2D(colortex1, coord).r * 255.0;
    bool isHand = (d < 0.999995) && (abs(mat - 7.0) < 0.45);
    if (mode == 1) return !isHand;
    if (mode == 6) return isHand;
    if (d >= 0.999995 || isHand) return false;
    if (mode == 2) return true;
    bool isWater = abs(mat - 2.0) < 0.45;
    return (mode == 4) ? !isWater : isWater;
}
float ambTargetMaskMatAt(vec2 coord, float d, int mode) {
    if (mode == 0) return 1.0;
    if (mode == 3) return (d >= 0.999995) ? 1.0 : 0.0;
    float mat = texture2D(colortex1, coord).r * 255.0;
    bool isHand = (d < 0.999995) && (abs(mat - 7.0) < 0.45);
    if (mode == 1) return isHand ? 0.0 : 1.0;
    if (mode == 6) return isHand ? 1.0 : 0.0;
    if (d >= 0.999995 || isHand) return 0.0;
    if (mode == 2) return 1.0;
    bool isWater = abs(mat - 2.0) < 0.45;
    if (mode == 4) return isWater ? 0.0 : 1.0;
    return isWater ? 1.0 : 0.0;
}

vec4 applyPostBlurMat(sampler2D tex, vec2 coord, vec4 baseCol, float radiusPx, float amount, float angleDeg, float threshold, int targetMode, int mode) {
    if (!ambTargetMatchMat(coord, targetMode)) return baseCol;
    float amt = clamp(amount, 0.0, 1.0);
    float rad = max(radiusPx, 0.0) * amt;
    if (rad <= 0.01) return baseCol;
    vec2 texel = vec2(1.0 / max(viewWidth, 1.0), 1.0 / max(viewHeight, 1.0));
    if (mode == 1) {
        vec2 toCenter = coord - vec2(0.5);
        float span = clamp(rad * 0.0035, 0.0, 0.35);
        vec3 sum = baseCol.rgb;
        float wSum = 1.0;
        for (int i = 1; i <= 9; i++) {
            float t = float(i) / 9.0;
            float w = 1.0 - t * 0.55;
            vec2 suv = clamp(coord - toCenter * (t * span), vec2(0.001), vec2(0.999));
            if (!ambTargetMatchMat(suv, targetMode)) continue;
            sum += texture2D(tex, suv).rgb * w;
            wSum += w;
        }
        return vec4(sum / wSum, baseCol.a);
    } else if (mode == 2) {
        float a = angleDeg * 0.017453292;
        vec2 stepVec = vec2(cos(a), sin(a)) * texel * rad;
        vec3 sum = baseCol.rgb;
        float wSum = 1.0;
        for (int i = -5; i <= 5; i++) {
            if (i == 0) continue;
            float t = float(i) / 5.0;
            float w = exp(-1.5 * t * t);
            vec2 suv = clamp(coord + stepVec * t, vec2(0.001), vec2(0.999));
            if (!ambTargetMatchMat(suv, targetMode)) continue;
            sum += texture2D(tex, suv).rgb * w;
            wSum += w;
        }
        return vec4(sum / wSum, baseCol.a);
    } else if (mode == 4) {
        vec2 scale = texel * min(rad, 22.0);
        float th = clamp(threshold, 0.01, 1.0);
        float centerD = texture2D(depthtex0, coord).r;
        bool centerSky = centerD >= 0.999995;
        float centerLin = ambBlurLinDepth(centerD);
        float depthTol = max(0.5, centerLin * 0.10) * (0.35 + th * 2.0);
        float colorDenom = max(2.0 * th * th * 0.35, 0.0002);
        vec3 sum = baseCol.rgb * 1.25;
        float wSum = 1.25;
        for (int i = 0; i < 20; i++) {
            float rNorm = sqrt((float(i) + 0.5) / 20.0);
            float theta = float(i) * 2.3999632 + 0.35;
            vec2 suv = clamp(coord + vec2(cos(theta), sin(theta)) * (rNorm * scale), vec2(0.001), vec2(0.999));
            if (!ambTargetMatchMat(suv, targetMode)) continue;
            float nD = texture2D(depthtex0, suv).r;
            bool nSky = nD >= 0.999995;
            if (nSky != centerSky) continue;
            vec3 sc = texture2D(tex, suv).rgb;
            float wSpatial = exp(-2.0 * rNorm * rNorm);
            vec3 dc = sc - baseCol.rgb;
            float wColor = exp(-dot(dc, dc) / colorDenom);
            float dd = abs(ambBlurLinDepth(nD) - centerLin) / depthTol;
            float wDepth = centerSky ? 1.0 : exp(-2.0 * dd * dd);
            float w = wSpatial * wColor * wDepth;
            sum += sc * w;
            wSum += w;
        }
        return vec4(sum / wSum, baseCol.a);
    }
    float diskRad = (mode == 3) ? rad * smoothstep(0.20, 1.05, length(coord - vec2(0.5)) * 1.41421356) : rad;
    if (diskRad <= 0.01) return baseCol;
    vec2 scale = texel * diskRad;
    vec3 sum = baseCol.rgb * 1.2;
    float wSum = 1.2;
    for (int i = 0; i < 12; i++) {
        float rNorm = sqrt((float(i) + 0.5) / 12.0);
        float theta = float(i) * 2.3999632 + 0.35;
        float w = exp(-2.0 * rNorm * rNorm);
        vec2 suv = clamp(coord + vec2(cos(theta), sin(theta)) * (rNorm * scale), vec2(0.001), vec2(0.999));
        if (!ambTargetMatchMat(suv, targetMode)) continue;
        sum += texture2D(tex, suv).rgb * w;
        wSum += w;
    }
    return vec4(sum / wSum, baseCol.a);
}

vec4 blur_n = applyPostBlurMat(colortex0, uv, baseColor, 6.0, 1.0, 0.0, 0.18, 4, 0);
// out out = blur_n

// --- CHANGED FILE IN VARIANT targetScope=SOLID_BLOCKS: shaders/block.properties ---
# Ambiantica Block Material Mapping for Iris (MC 1.21.1+)
# 10001: Ground Grass, Plants, Vines, Flowers, Saplings, Crops & Seagrass (anchored lower vertices)
block.10001 = minecraft:short_grass minecraft:tall_grass minecraft:fern minecraft:large_fern minecraft:dead_bush minecraft:sugar_cane minecraft:vine minecraft:cave_vines minecraft:cave_vines_plant minecraft:weeping_vines minecraft:weeping_vines_plant minecraft:twisting_vines minecraft:twisting_vines_plant minecraft:hanging_roots minecraft:big_dripleaf minecraft:big_dripleaf_stem minecraft:small_dripleaf minecraft:spore_blossom minecraft:pink_petals minecraft:bamboo minecraft:azalea minecraft:flowering_azalea minecraft:seagrass minecraft:tall_seagrass minecraft:kelp minecraft:kelp_plant minecraft:glow_lichen minecraft:wheat minecraft:carrots minecraft:potatoes minecraft:beetroots minecraft:sweet_berry_bush #minecraft:flowers #minecraft:saplings #minecraft:crops
# 10002: Tree Leaves
block.10002 = #minecraft:leaves
# 10003: Water
block.10003 = minecraft:water
# 10004: Emissive, Torches, Froglights & Glowing Ores
block.10004 = minecraft:glowstone minecraft:sea_lantern minecraft:shroomlight minecraft:torch minecraft:wall_torch minecraft:soul_torch minecraft:soul_wall_torch minecraft:lantern minecraft:soul_lantern minecraft:redstone_lamp minecraft:jack_o_lantern minecraft:end_rod minecraft:beacon minecraft:campfire minecraft:soul_campfire minecraft:crying_obsidian minecraft:respawn_anchor minecraft:ochre_froglight minecraft:verdant_froglight minecraft:pearlescent_froglight minecraft:amethyst_cluster #minecraft:candles #minecraft:ores
# 10005: Glass & Ice
block.10005 = minecraft:glass #minecraft:glass_panes #minecraft:stained_glass minecraft:ice minecraft:packed_ice minecraft:blue_ice
# 10006: Lava & Magma
block.10006 = minecraft:lava minecraft:magma_block

// --- CHANGED FILE IN VARIANT targetScope=SOLID_BLOCKS: shaders/gbuffers_terrain.vsh ---
/* Generated by Ambiantica Shader Studio */
#version 330 compatibility

attribute vec4 mc_Entity;
attribute vec2 mc_midTexCoord;

uniform float frameTimeCounter;
uniform vec3 cameraPosition;
uniform mat4 gbufferModelView;
uniform mat4 gbufferModelViewInverse;

varying vec4 lmcoord;
varying vec4 texcoord;
varying vec4 glcolor;
varying vec3 worldNormal;
varying float materialId;

void main() {
    texcoord = gl_TextureMatrix[0] * gl_MultiTexCoord0;
    lmcoord = gl_TextureMatrix[1] * gl_MultiTexCoord1;
    glcolor = gl_Color;

    vec4 viewPos = gl_ModelViewMatrix * gl_Vertex;
    gl_Position = gl_ProjectionMatrix * viewPos;

    vec3 rawN = gl_NormalMatrix * gl_Normal;
    vec3 worldRaw = (dot(rawN, rawN) > 1e-8) ? mat3(gbufferModelViewInverse) * normalize(rawN) : vec3(0.0, 1.0, 0.0);
    worldNormal = (dot(worldRaw, worldRaw) > 1e-8) ? normalize(worldRaw) : vec3(0.0, 1.0, 0.0);

    float mat = 0.0;
    if (abs(mc_Entity.x - 10002.0) < 0.5) mat = 1.0 / 255.0;
    else if (abs(mc_Entity.x - 10001.0) < 0.5) mat = 5.0 / 255.0;
    else if (abs(mc_Entity.x - 10003.0) < 0.5) mat = 2.0 / 255.0;
    else if (abs(mc_Entity.x - 10004.0) < 0.5) mat = 3.0 / 255.0;
    else if (abs(mc_Entity.x - 10005.0) < 0.5) mat = 4.0 / 255.0;
    else if (abs(mc_Entity.x - 10006.0) < 0.5) mat = 6.0 / 255.0;
    materialId = mat;
}

// --- CHANGED FILE IN VARIANT targetScope=SOLID_BLOCKS: shaders/gbuffers_terrain.fsh ---
/* Generated by Ambiantica Shader Studio */
#version 330 compatibility

/* DRAWBUFFERS:012 */

uniform sampler2D gtexture;
uniform sampler2D lightmap;
uniform float alphaTestRef;

varying vec4 lmcoord;
varying vec4 texcoord;
varying vec4 glcolor;
varying vec3 worldNormal;
varying float materialId;


void main() {
    vec4 albedo = texture2D(gtexture, texcoord.st) * glcolor;if (albedo.a < alphaTestRef) discard;

vec4 lm = texture2D(lightmap, lmcoord.st);
vec4 finalCol = albedo * lm * (vec4(1.0, 1.0, 1.0, 1.0));

    gl_FragData[0] = finalCol;
    gl_FragData[1] = vec4(materialId, clamp(lmcoord.s, 0.0, 1.0), clamp(lmcoord.t, 0.0, 1.0), 1.0);
    gl_FragData[2] = vec4(normalize(worldNormal) * 0.5 + 0.5, 1.0);
}

// --- CHANGED FILE IN VARIANT targetScope=SOLID_BLOCKS: shaders/gbuffers_water.vsh ---
/* Generated by Ambiantica Shader Studio */
#version 330 compatibility

attribute vec4 mc_Entity;

uniform float frameTimeCounter;
uniform vec3 cameraPosition;
uniform mat4 gbufferModelView;
uniform mat4 gbufferModelViewInverse;

varying vec4 lmcoord;
varying vec4 texcoord;
varying vec4 glcolor;
varying vec3 worldNormal;
varying float isWaterBlock;

void main() {
    texcoord = gl_TextureMatrix[0] * gl_MultiTexCoord0;
    lmcoord = gl_TextureMatrix[1] * gl_MultiTexCoord1;
    glcolor = gl_Color;

    vec4 viewPos = gl_ModelViewMatrix * gl_Vertex;
    vec3 playerPos = (gbufferModelViewInverse * viewPos).xyz;
    vec3 absWorld = playerPos + cameraPosition;
    if (abs(mc_Entity.x - 10003.0) < 0.5) {
        float t = frameTimeCounter * 1.2000;
        float wave = sin(absWorld.x * 1.9 + t * 2.1) * cos(absWorld.z * 1.7 + t * 1.6) * 0.0500;
        playerPos.y += wave;
    }
    viewPos = gbufferModelView * vec4(playerPos, 1.0);
    gl_Position = gl_ProjectionMatrix * viewPos;

    vec3 rawN = gl_NormalMatrix * gl_Normal;
    vec3 worldRaw = (dot(rawN, rawN) > 1e-8) ? mat3(gbufferModelViewInverse) * normalize(rawN) : vec3(0.0, 1.0, 0.0);
    worldNormal = (dot(worldRaw, worldRaw) > 1e-8) ? normalize(worldRaw) : vec3(0.0, 1.0, 0.0);
    isWaterBlock = (abs(mc_Entity.x - 10003.0) < 0.5) ? 1.0 : 0.0;
}

// --- CHANGED FILE IN VARIANT targetScope=SOLID_BLOCKS: shaders/gbuffers_water.fsh ---
/* Generated by Ambiantica Shader Studio */
#version 330 compatibility

/* DRAWBUFFERS:012 */
uniform sampler2D gtexture;
uniform sampler2D lightmap;

varying vec4 lmcoord;
varying vec4 texcoord;
varying vec4 glcolor;
varying vec3 worldNormal;
varying float isWaterBlock;


void main() {
    vec4 albedo = texture2D(gtexture, texcoord.st) * glcolor;    if (albedo.a < 0.01) discard;

    vec4 lm = texture2D(lightmap, lmcoord.st);
    float mat = (isWaterBlock > 0.5) ? (2.0 / 255.0) : (4.0 / 255.0);

    gl_FragData[0] = albedo * lm;
    gl_FragData[1] = vec4(mat, clamp(lmcoord.s, 0.0, 1.0), clamp(lmcoord.t, 0.0, 1.0), 1.0);
    gl_FragData[2] = vec4(normalize(worldNormal) * 0.5 + 0.5, 1.0);
}

// --- CHANGED FILE IN VARIANT targetScope=SOLID_BLOCKS: shaders/gbuffers_entities.vsh ---
/* Generated by Ambiantica Shader Studio */
#version 330 compatibility

uniform mat4 gbufferModelViewInverse;

varying vec4 lmcoord;
varying vec4 texcoord;
varying vec4 glcolor;
varying vec3 worldNormal;

void main() {
    texcoord = gl_TextureMatrix[0] * gl_MultiTexCoord0;
    lmcoord = gl_TextureMatrix[1] * gl_MultiTexCoord1;
    glcolor = gl_Color;
    gl_Position = ftransform();

    vec3 rawN = gl_NormalMatrix * gl_Normal;
    vec3 worldRaw = (dot(rawN, rawN) > 1e-8) ? mat3(gbufferModelViewInverse) * normalize(rawN) : vec3(0.0, 1.0, 0.0);
    worldNormal = (dot(worldRaw, worldRaw) > 1e-8) ? normalize(worldRaw) : vec3(0.0, 1.0, 0.0);
}

// --- CHANGED FILE IN VARIANT targetScope=SOLID_BLOCKS: shaders/gbuffers_entities.fsh ---
/* Generated by Ambiantica Shader Studio */
#version 330 compatibility

/* DRAWBUFFERS:012 */

uniform sampler2D gtexture;
uniform sampler2D lightmap;
uniform vec4 entityColor;
uniform float alphaTestRef;

varying vec4 lmcoord;
varying vec4 texcoord;
varying vec4 glcolor;
varying vec3 worldNormal;


void main() {
    vec4 albedo = texture2D(gtexture, texcoord.st) * glcolor;
    if (albedo.a < alphaTestRef) discard;
    albedo.rgb = mix(albedo.rgb, entityColor.rgb, entityColor.a);

    vec4 lm = texture2D(lightmap, lmcoord.st);
    gl_FragData[0] = albedo * lm;
    gl_FragData[1] = vec4(0.000000, clamp(lmcoord.s, 0.0, 1.0), clamp(lmcoord.t, 0.0, 1.0), 1.0);
    gl_FragData[2] = vec4(normalize(worldNormal) * 0.5 + 0.5, 1.0);
}

// --- CHANGED FILE IN VARIANT targetScope=SOLID_BLOCKS: shaders/gbuffers_hand.vsh ---
/* Generated by Ambiantica Shader Studio */
#version 330 compatibility

uniform mat4 gbufferModelViewInverse;

varying vec4 lmcoord;
varying vec4 texcoord;
varying vec4 glcolor;
varying vec3 worldNormal;

void main() {
    texcoord = gl_TextureMatrix[0] * gl_MultiTexCoord0;
    lmcoord = gl_TextureMatrix[1] * gl_MultiTexCoord1;
    glcolor = gl_Color;
    gl_Position = ftransform();

    vec3 rawN = gl_NormalMatrix * gl_Normal;
    vec3 worldRaw = (dot(rawN, rawN) > 1e-8) ? mat3(gbufferModelViewInverse) * normalize(rawN) : vec3(0.0, 1.0, 0.0);
    worldNormal = (dot(worldRaw, worldRaw) > 1e-8) ? normalize(worldRaw) : vec3(0.0, 1.0, 0.0);
}

// --- CHANGED FILE IN VARIANT targetScope=SOLID_BLOCKS: shaders/gbuffers_hand.fsh ---
/* Generated by Ambiantica Shader Studio */
#version 330 compatibility

/* DRAWBUFFERS:012 */

uniform sampler2D gtexture;
uniform sampler2D lightmap;
uniform vec4 entityColor;
uniform float alphaTestRef;

varying vec4 lmcoord;
varying vec4 texcoord;
varying vec4 glcolor;
varying vec3 worldNormal;


void main() {
    vec4 albedo = texture2D(gtexture, texcoord.st) * glcolor;
    if (albedo.a < alphaTestRef) discard;
    albedo.rgb = mix(albedo.rgb, entityColor.rgb, entityColor.a);

    vec4 lm = texture2D(lightmap, lmcoord.st);
    gl_FragData[0] = albedo * lm;
    gl_FragData[1] = vec4(0.027451, clamp(lmcoord.s, 0.0, 1.0), clamp(lmcoord.t, 0.0, 1.0), 1.0);
    gl_FragData[2] = vec4(normalize(worldNormal) * 0.5 + 0.5, 1.0);
}

// --- CHANGED FILE IN VARIANT targetScope=SOLID_BLOCKS: shaders/gbuffers_hand_water.vsh ---
/* Generated by Ambiantica Shader Studio */
#version 330 compatibility

uniform mat4 gbufferModelViewInverse;

varying vec4 lmcoord;
varying vec4 texcoord;
varying vec4 glcolor;
varying vec3 worldNormal;

void main() {
    texcoord = gl_TextureMatrix[0] * gl_MultiTexCoord0;
    lmcoord = gl_TextureMatrix[1] * gl_MultiTexCoord1;
    glcolor = gl_Color;
    gl_Position = ftransform();

    vec3 rawN = gl_NormalMatrix * gl_Normal;
    vec3 worldRaw = (dot(rawN, rawN) > 1e-8) ? mat3(gbufferModelViewInverse) * normalize(rawN) : vec3(0.0, 1.0, 0.0);
    worldNormal = (dot(worldRaw, worldRaw) > 1e-8) ? normalize(worldRaw) : vec3(0.0, 1.0, 0.0);
}

// --- CHANGED FILE IN VARIANT targetScope=SOLID_BLOCKS: shaders/gbuffers_hand_water.fsh ---
/* Generated by Ambiantica Shader Studio */
#version 330 compatibility

/* DRAWBUFFERS:012 */

uniform sampler2D gtexture;
uniform sampler2D lightmap;
uniform vec4 entityColor;
uniform float alphaTestRef;

varying vec4 lmcoord;
varying vec4 texcoord;
varying vec4 glcolor;
varying vec3 worldNormal;


void main() {
    vec4 albedo = texture2D(gtexture, texcoord.st) * glcolor;
    if (albedo.a < alphaTestRef) discard;
    albedo.rgb = mix(albedo.rgb, entityColor.rgb, entityColor.a);

    vec4 lm = texture2D(lightmap, lmcoord.st);
    gl_FragData[0] = albedo * lm;
    gl_FragData[1] = vec4(0.027451, clamp(lmcoord.s, 0.0, 1.0), clamp(lmcoord.t, 0.0, 1.0), 1.0);
    gl_FragData[2] = vec4(normalize(worldNormal) * 0.5 + 0.5, 1.0);
}

// --- CHANGED FILE IN VARIANT targetScope=SOLID_BLOCKS: shaders/shaders.properties ---
# Ambiantica Shaderpack Configuration
# Built for Iris Shaders & OptiFine
colortex1.clear=true
colortex2.clear=true

// ---------------------------------------------------------------------
// VARIANT: targetScope = WATER_ONLY
// ---------------------------------------------------------------------
// features: [GBUFFERS_TERRAIN, GBUFFERS_WATER]
uniform sampler2D colortex1;
bool ambTargetMatchMat(vec2 coord, int mode) {
    if (mode == 0) return true;
    float d = texture2D(depthtex0, coord).r;
    if (mode == 3) return d >= 0.999995;
    float mat = texture2D(colortex1, coord).r * 255.0;
    bool isHand = (d < 0.999995) && (abs(mat - 7.0) < 0.45);
    if (mode == 1) return !isHand;
    if (mode == 6) return isHand;
    if (d >= 0.999995 || isHand) return false;
    if (mode == 2) return true;
    bool isWater = abs(mat - 2.0) < 0.45;
    return (mode == 4) ? !isWater : isWater;
}
float ambTargetMaskMatAt(vec2 coord, float d, int mode) {
    if (mode == 0) return 1.0;
    if (mode == 3) return (d >= 0.999995) ? 1.0 : 0.0;
    float mat = texture2D(colortex1, coord).r * 255.0;
    bool isHand = (d < 0.999995) && (abs(mat - 7.0) < 0.45);
    if (mode == 1) return isHand ? 0.0 : 1.0;
    if (mode == 6) return isHand ? 1.0 : 0.0;
    if (d >= 0.999995 || isHand) return 0.0;
    if (mode == 2) return 1.0;
    bool isWater = abs(mat - 2.0) < 0.45;
    if (mode == 4) return isWater ? 0.0 : 1.0;
    return isWater ? 1.0 : 0.0;
}

vec4 applyPostBlurMat(sampler2D tex, vec2 coord, vec4 baseCol, float radiusPx, float amount, float angleDeg, float threshold, int targetMode, int mode) {
    if (!ambTargetMatchMat(coord, targetMode)) return baseCol;
    float amt = clamp(amount, 0.0, 1.0);
    float rad = max(radiusPx, 0.0) * amt;
    if (rad <= 0.01) return baseCol;
    vec2 texel = vec2(1.0 / max(viewWidth, 1.0), 1.0 / max(viewHeight, 1.0));
    if (mode == 1) {
        vec2 toCenter = coord - vec2(0.5);
        float span = clamp(rad * 0.0035, 0.0, 0.35);
        vec3 sum = baseCol.rgb;
        float wSum = 1.0;
        for (int i = 1; i <= 9; i++) {
            float t = float(i) / 9.0;
            float w = 1.0 - t * 0.55;
            vec2 suv = clamp(coord - toCenter * (t * span), vec2(0.001), vec2(0.999));
            if (!ambTargetMatchMat(suv, targetMode)) continue;
            sum += texture2D(tex, suv).rgb * w;
            wSum += w;
        }
        return vec4(sum / wSum, baseCol.a);
    } else if (mode == 2) {
        float a = angleDeg * 0.017453292;
        vec2 stepVec = vec2(cos(a), sin(a)) * texel * rad;
        vec3 sum = baseCol.rgb;
        float wSum = 1.0;
        for (int i = -5; i <= 5; i++) {
            if (i == 0) continue;
            float t = float(i) / 5.0;
            float w = exp(-1.5 * t * t);
            vec2 suv = clamp(coord + stepVec * t, vec2(0.001), vec2(0.999));
            if (!ambTargetMatchMat(suv, targetMode)) continue;
            sum += texture2D(tex, suv).rgb * w;
            wSum += w;
        }
        return vec4(sum / wSum, baseCol.a);
    } else if (mode == 4) {
        vec2 scale = texel * min(rad, 22.0);
        float th = clamp(threshold, 0.01, 1.0);
        float centerD = texture2D(depthtex0, coord).r;
        bool centerSky = centerD >= 0.999995;
        float centerLin = ambBlurLinDepth(centerD);
        float depthTol = max(0.5, centerLin * 0.10) * (0.35 + th * 2.0);
        float colorDenom = max(2.0 * th * th * 0.35, 0.0002);
        vec3 sum = baseCol.rgb * 1.25;
        float wSum = 1.25;
        for (int i = 0; i < 20; i++) {
            float rNorm = sqrt((float(i) + 0.5) / 20.0);
            float theta = float(i) * 2.3999632 + 0.35;
            vec2 suv = clamp(coord + vec2(cos(theta), sin(theta)) * (rNorm * scale), vec2(0.001), vec2(0.999));
            if (!ambTargetMatchMat(suv, targetMode)) continue;
            float nD = texture2D(depthtex0, suv).r;
            bool nSky = nD >= 0.999995;
            if (nSky != centerSky) continue;
            vec3 sc = texture2D(tex, suv).rgb;
            float wSpatial = exp(-2.0 * rNorm * rNorm);
            vec3 dc = sc - baseCol.rgb;
            float wColor = exp(-dot(dc, dc) / colorDenom);
            float dd = abs(ambBlurLinDepth(nD) - centerLin) / depthTol;
            float wDepth = centerSky ? 1.0 : exp(-2.0 * dd * dd);
            float w = wSpatial * wColor * wDepth;
            sum += sc * w;
            wSum += w;
        }
        return vec4(sum / wSum, baseCol.a);
    }
    float diskRad = (mode == 3) ? rad * smoothstep(0.20, 1.05, length(coord - vec2(0.5)) * 1.41421356) : rad;
    if (diskRad <= 0.01) return baseCol;
    vec2 scale = texel * diskRad;
    vec3 sum = baseCol.rgb * 1.2;
    float wSum = 1.2;
    for (int i = 0; i < 12; i++) {
        float rNorm = sqrt((float(i) + 0.5) / 12.0);
        float theta = float(i) * 2.3999632 + 0.35;
        float w = exp(-2.0 * rNorm * rNorm);
        vec2 suv = clamp(coord + vec2(cos(theta), sin(theta)) * (rNorm * scale), vec2(0.001), vec2(0.999));
        if (!ambTargetMatchMat(suv, targetMode)) continue;
        sum += texture2D(tex, suv).rgb * w;
        wSum += w;
    }
    return vec4(sum / wSum, baseCol.a);
}

vec4 blur_n = applyPostBlurMat(colortex0, uv, baseColor, 6.0, 1.0, 0.0, 0.18, 5, 0);
// out out = blur_n

// --- CHANGED FILE IN VARIANT targetScope=WATER_ONLY: shaders/block.properties ---
# Ambiantica Block Material Mapping for Iris (MC 1.21.1+)
# 10001: Ground Grass, Plants, Vines, Flowers, Saplings, Crops & Seagrass (anchored lower vertices)
block.10001 = minecraft:short_grass minecraft:tall_grass minecraft:fern minecraft:large_fern minecraft:dead_bush minecraft:sugar_cane minecraft:vine minecraft:cave_vines minecraft:cave_vines_plant minecraft:weeping_vines minecraft:weeping_vines_plant minecraft:twisting_vines minecraft:twisting_vines_plant minecraft:hanging_roots minecraft:big_dripleaf minecraft:big_dripleaf_stem minecraft:small_dripleaf minecraft:spore_blossom minecraft:pink_petals minecraft:bamboo minecraft:azalea minecraft:flowering_azalea minecraft:seagrass minecraft:tall_seagrass minecraft:kelp minecraft:kelp_plant minecraft:glow_lichen minecraft:wheat minecraft:carrots minecraft:potatoes minecraft:beetroots minecraft:sweet_berry_bush #minecraft:flowers #minecraft:saplings #minecraft:crops
# 10002: Tree Leaves
block.10002 = #minecraft:leaves
# 10003: Water
block.10003 = minecraft:water
# 10004: Emissive, Torches, Froglights & Glowing Ores
block.10004 = minecraft:glowstone minecraft:sea_lantern minecraft:shroomlight minecraft:torch minecraft:wall_torch minecraft:soul_torch minecraft:soul_wall_torch minecraft:lantern minecraft:soul_lantern minecraft:redstone_lamp minecraft:jack_o_lantern minecraft:end_rod minecraft:beacon minecraft:campfire minecraft:soul_campfire minecraft:crying_obsidian minecraft:respawn_anchor minecraft:ochre_froglight minecraft:verdant_froglight minecraft:pearlescent_froglight minecraft:amethyst_cluster #minecraft:candles #minecraft:ores
# 10005: Glass & Ice
block.10005 = minecraft:glass #minecraft:glass_panes #minecraft:stained_glass minecraft:ice minecraft:packed_ice minecraft:blue_ice
# 10006: Lava & Magma
block.10006 = minecraft:lava minecraft:magma_block

// --- CHANGED FILE IN VARIANT targetScope=WATER_ONLY: shaders/gbuffers_terrain.vsh ---
/* Generated by Ambiantica Shader Studio */
#version 330 compatibility

attribute vec4 mc_Entity;
attribute vec2 mc_midTexCoord;

uniform float frameTimeCounter;
uniform vec3 cameraPosition;
uniform mat4 gbufferModelView;
uniform mat4 gbufferModelViewInverse;

varying vec4 lmcoord;
varying vec4 texcoord;
varying vec4 glcolor;
varying vec3 worldNormal;
varying float materialId;

void main() {
    texcoord = gl_TextureMatrix[0] * gl_MultiTexCoord0;
    lmcoord = gl_TextureMatrix[1] * gl_MultiTexCoord1;
    glcolor = gl_Color;

    vec4 viewPos = gl_ModelViewMatrix * gl_Vertex;
    gl_Position = gl_ProjectionMatrix * viewPos;

    vec3 rawN = gl_NormalMatrix * gl_Normal;
    vec3 worldRaw = (dot(rawN, rawN) > 1e-8) ? mat3(gbufferModelViewInverse) * normalize(rawN) : vec3(0.0, 1.0, 0.0);
    worldNormal = (dot(worldRaw, worldRaw) > 1e-8) ? normalize(worldRaw) : vec3(0.0, 1.0, 0.0);

    float mat = 0.0;
    if (abs(mc_Entity.x - 10002.0) < 0.5) mat = 1.0 / 255.0;
    else if (abs(mc_Entity.x - 10001.0) < 0.5) mat = 5.0 / 255.0;
    else if (abs(mc_Entity.x - 10003.0) < 0.5) mat = 2.0 / 255.0;
    else if (abs(mc_Entity.x - 10004.0) < 0.5) mat = 3.0 / 255.0;
    else if (abs(mc_Entity.x - 10005.0) < 0.5) mat = 4.0 / 255.0;
    else if (abs(mc_Entity.x - 10006.0) < 0.5) mat = 6.0 / 255.0;
    materialId = mat;
}

// --- CHANGED FILE IN VARIANT targetScope=WATER_ONLY: shaders/gbuffers_terrain.fsh ---
/* Generated by Ambiantica Shader Studio */
#version 330 compatibility

/* DRAWBUFFERS:012 */

uniform sampler2D gtexture;
uniform sampler2D lightmap;
uniform float alphaTestRef;

varying vec4 lmcoord;
varying vec4 texcoord;
varying vec4 glcolor;
varying vec3 worldNormal;
varying float materialId;


void main() {
    vec4 albedo = texture2D(gtexture, texcoord.st) * glcolor;if (albedo.a < alphaTestRef) discard;

vec4 lm = texture2D(lightmap, lmcoord.st);
vec4 finalCol = albedo * lm * (vec4(1.0, 1.0, 1.0, 1.0));

    gl_FragData[0] = finalCol;
    gl_FragData[1] = vec4(materialId, clamp(lmcoord.s, 0.0, 1.0), clamp(lmcoord.t, 0.0, 1.0), 1.0);
    gl_FragData[2] = vec4(normalize(worldNormal) * 0.5 + 0.5, 1.0);
}

// --- CHANGED FILE IN VARIANT targetScope=WATER_ONLY: shaders/gbuffers_water.vsh ---
/* Generated by Ambiantica Shader Studio */
#version 330 compatibility

attribute vec4 mc_Entity;

uniform float frameTimeCounter;
uniform vec3 cameraPosition;
uniform mat4 gbufferModelView;
uniform mat4 gbufferModelViewInverse;

varying vec4 lmcoord;
varying vec4 texcoord;
varying vec4 glcolor;
varying vec3 worldNormal;
varying float isWaterBlock;

void main() {
    texcoord = gl_TextureMatrix[0] * gl_MultiTexCoord0;
    lmcoord = gl_TextureMatrix[1] * gl_MultiTexCoord1;
    glcolor = gl_Color;

    vec4 viewPos = gl_ModelViewMatrix * gl_Vertex;
    vec3 playerPos = (gbufferModelViewInverse * viewPos).xyz;
    vec3 absWorld = playerPos + cameraPosition;
    if (abs(mc_Entity.x - 10003.0) < 0.5) {
        float t = frameTimeCounter * 1.2000;
        float wave = sin(absWorld.x * 1.9 + t * 2.1) * cos(absWorld.z * 1.7 + t * 1.6) * 0.0500;
        playerPos.y += wave;
    }
    viewPos = gbufferModelView * vec4(playerPos, 1.0);
    gl_Position = gl_ProjectionMatrix * viewPos;

    vec3 rawN = gl_NormalMatrix * gl_Normal;
    vec3 worldRaw = (dot(rawN, rawN) > 1e-8) ? mat3(gbufferModelViewInverse) * normalize(rawN) : vec3(0.0, 1.0, 0.0);
    worldNormal = (dot(worldRaw, worldRaw) > 1e-8) ? normalize(worldRaw) : vec3(0.0, 1.0, 0.0);
    isWaterBlock = (abs(mc_Entity.x - 10003.0) < 0.5) ? 1.0 : 0.0;
}

// --- CHANGED FILE IN VARIANT targetScope=WATER_ONLY: shaders/gbuffers_water.fsh ---
/* Generated by Ambiantica Shader Studio */
#version 330 compatibility

/* DRAWBUFFERS:012 */
uniform sampler2D gtexture;
uniform sampler2D lightmap;

varying vec4 lmcoord;
varying vec4 texcoord;
varying vec4 glcolor;
varying vec3 worldNormal;
varying float isWaterBlock;


void main() {
    vec4 albedo = texture2D(gtexture, texcoord.st) * glcolor;    if (albedo.a < 0.01) discard;

    vec4 lm = texture2D(lightmap, lmcoord.st);
    float mat = (isWaterBlock > 0.5) ? (2.0 / 255.0) : (4.0 / 255.0);

    gl_FragData[0] = albedo * lm;
    gl_FragData[1] = vec4(mat, clamp(lmcoord.s, 0.0, 1.0), clamp(lmcoord.t, 0.0, 1.0), 1.0);
    gl_FragData[2] = vec4(normalize(worldNormal) * 0.5 + 0.5, 1.0);
}

// --- CHANGED FILE IN VARIANT targetScope=WATER_ONLY: shaders/gbuffers_entities.vsh ---
/* Generated by Ambiantica Shader Studio */
#version 330 compatibility

uniform mat4 gbufferModelViewInverse;

varying vec4 lmcoord;
varying vec4 texcoord;
varying vec4 glcolor;
varying vec3 worldNormal;

void main() {
    texcoord = gl_TextureMatrix[0] * gl_MultiTexCoord0;
    lmcoord = gl_TextureMatrix[1] * gl_MultiTexCoord1;
    glcolor = gl_Color;
    gl_Position = ftransform();

    vec3 rawN = gl_NormalMatrix * gl_Normal;
    vec3 worldRaw = (dot(rawN, rawN) > 1e-8) ? mat3(gbufferModelViewInverse) * normalize(rawN) : vec3(0.0, 1.0, 0.0);
    worldNormal = (dot(worldRaw, worldRaw) > 1e-8) ? normalize(worldRaw) : vec3(0.0, 1.0, 0.0);
}

// --- CHANGED FILE IN VARIANT targetScope=WATER_ONLY: shaders/gbuffers_entities.fsh ---
/* Generated by Ambiantica Shader Studio */
#version 330 compatibility

/* DRAWBUFFERS:012 */

uniform sampler2D gtexture;
uniform sampler2D lightmap;
uniform vec4 entityColor;
uniform float alphaTestRef;

varying vec4 lmcoord;
varying vec4 texcoord;
varying vec4 glcolor;
varying vec3 worldNormal;


void main() {
    vec4 albedo = texture2D(gtexture, texcoord.st) * glcolor;
    if (albedo.a < alphaTestRef) discard;
    albedo.rgb = mix(albedo.rgb, entityColor.rgb, entityColor.a);

    vec4 lm = texture2D(lightmap, lmcoord.st);
    gl_FragData[0] = albedo * lm;
    gl_FragData[1] = vec4(0.000000, clamp(lmcoord.s, 0.0, 1.0), clamp(lmcoord.t, 0.0, 1.0), 1.0);
    gl_FragData[2] = vec4(normalize(worldNormal) * 0.5 + 0.5, 1.0);
}

// --- CHANGED FILE IN VARIANT targetScope=WATER_ONLY: shaders/gbuffers_hand.vsh ---
/* Generated by Ambiantica Shader Studio */
#version 330 compatibility

uniform mat4 gbufferModelViewInverse;

varying vec4 lmcoord;
varying vec4 texcoord;
varying vec4 glcolor;
varying vec3 worldNormal;

void main() {
    texcoord = gl_TextureMatrix[0] * gl_MultiTexCoord0;
    lmcoord = gl_TextureMatrix[1] * gl_MultiTexCoord1;
    glcolor = gl_Color;
    gl_Position = ftransform();

    vec3 rawN = gl_NormalMatrix * gl_Normal;
    vec3 worldRaw = (dot(rawN, rawN) > 1e-8) ? mat3(gbufferModelViewInverse) * normalize(rawN) : vec3(0.0, 1.0, 0.0);
    worldNormal = (dot(worldRaw, worldRaw) > 1e-8) ? normalize(worldRaw) : vec3(0.0, 1.0, 0.0);
}

// --- CHANGED FILE IN VARIANT targetScope=WATER_ONLY: shaders/gbuffers_hand.fsh ---
/* Generated by Ambiantica Shader Studio */
#version 330 compatibility

/* DRAWBUFFERS:012 */

uniform sampler2D gtexture;
uniform sampler2D lightmap;
uniform vec4 entityColor;
uniform float alphaTestRef;

varying vec4 lmcoord;
varying vec4 texcoord;
varying vec4 glcolor;
varying vec3 worldNormal;


void main() {
    vec4 albedo = texture2D(gtexture, texcoord.st) * glcolor;
    if (albedo.a < alphaTestRef) discard;
    albedo.rgb = mix(albedo.rgb, entityColor.rgb, entityColor.a);

    vec4 lm = texture2D(lightmap, lmcoord.st);
    gl_FragData[0] = albedo * lm;
    gl_FragData[1] = vec4(0.027451, clamp(lmcoord.s, 0.0, 1.0), clamp(lmcoord.t, 0.0, 1.0), 1.0);
    gl_FragData[2] = vec4(normalize(worldNormal) * 0.5 + 0.5, 1.0);
}

// --- CHANGED FILE IN VARIANT targetScope=WATER_ONLY: shaders/gbuffers_hand_water.vsh ---
/* Generated by Ambiantica Shader Studio */
#version 330 compatibility

uniform mat4 gbufferModelViewInverse;

varying vec4 lmcoord;
varying vec4 texcoord;
varying vec4 glcolor;
varying vec3 worldNormal;

void main() {
    texcoord = gl_TextureMatrix[0] * gl_MultiTexCoord0;
    lmcoord = gl_TextureMatrix[1] * gl_MultiTexCoord1;
    glcolor = gl_Color;
    gl_Position = ftransform();

    vec3 rawN = gl_NormalMatrix * gl_Normal;
    vec3 worldRaw = (dot(rawN, rawN) > 1e-8) ? mat3(gbufferModelViewInverse) * normalize(rawN) : vec3(0.0, 1.0, 0.0);
    worldNormal = (dot(worldRaw, worldRaw) > 1e-8) ? normalize(worldRaw) : vec3(0.0, 1.0, 0.0);
}

// --- CHANGED FILE IN VARIANT targetScope=WATER_ONLY: shaders/gbuffers_hand_water.fsh ---
/* Generated by Ambiantica Shader Studio */
#version 330 compatibility

/* DRAWBUFFERS:012 */

uniform sampler2D gtexture;
uniform sampler2D lightmap;
uniform vec4 entityColor;
uniform float alphaTestRef;

varying vec4 lmcoord;
varying vec4 texcoord;
varying vec4 glcolor;
varying vec3 worldNormal;


void main() {
    vec4 albedo = texture2D(gtexture, texcoord.st) * glcolor;
    if (albedo.a < alphaTestRef) discard;
    albedo.rgb = mix(albedo.rgb, entityColor.rgb, entityColor.a);

    vec4 lm = texture2D(lightmap, lmcoord.st);
    gl_FragData[0] = albedo * lm;
    gl_FragData[1] = vec4(0.027451, clamp(lmcoord.s, 0.0, 1.0), clamp(lmcoord.t, 0.0, 1.0), 1.0);
    gl_FragData[2] = vec4(normalize(worldNormal) * 0.5 + 0.5, 1.0);
}

// --- CHANGED FILE IN VARIANT targetScope=WATER_ONLY: shaders/shaders.properties ---
# Ambiantica Shaderpack Configuration
# Built for Iris Shaders & OptiFine
colortex1.clear=true
colortex2.clear=true

// ---------------------------------------------------------------------
// VARIANT: targetScope = HAND_ONLY
// ---------------------------------------------------------------------
// features: [GBUFFERS_TERRAIN, GBUFFERS_WATER]
uniform sampler2D colortex1;
bool ambTargetMatchMat(vec2 coord, int mode) {
    if (mode == 0) return true;
    float d = texture2D(depthtex0, coord).r;
    if (mode == 3) return d >= 0.999995;
    float mat = texture2D(colortex1, coord).r * 255.0;
    bool isHand = (d < 0.999995) && (abs(mat - 7.0) < 0.45);
    if (mode == 1) return !isHand;
    if (mode == 6) return isHand;
    if (d >= 0.999995 || isHand) return false;
    if (mode == 2) return true;
    bool isWater = abs(mat - 2.0) < 0.45;
    return (mode == 4) ? !isWater : isWater;
}
float ambTargetMaskMatAt(vec2 coord, float d, int mode) {
    if (mode == 0) return 1.0;
    if (mode == 3) return (d >= 0.999995) ? 1.0 : 0.0;
    float mat = texture2D(colortex1, coord).r * 255.0;
    bool isHand = (d < 0.999995) && (abs(mat - 7.0) < 0.45);
    if (mode == 1) return isHand ? 0.0 : 1.0;
    if (mode == 6) return isHand ? 1.0 : 0.0;
    if (d >= 0.999995 || isHand) return 0.0;
    if (mode == 2) return 1.0;
    bool isWater = abs(mat - 2.0) < 0.45;
    if (mode == 4) return isWater ? 0.0 : 1.0;
    return isWater ? 1.0 : 0.0;
}

vec4 applyPostBlurMat(sampler2D tex, vec2 coord, vec4 baseCol, float radiusPx, float amount, float angleDeg, float threshold, int targetMode, int mode) {
    if (!ambTargetMatchMat(coord, targetMode)) return baseCol;
    float amt = clamp(amount, 0.0, 1.0);
    float rad = max(radiusPx, 0.0) * amt;
    if (rad <= 0.01) return baseCol;
    vec2 texel = vec2(1.0 / max(viewWidth, 1.0), 1.0 / max(viewHeight, 1.0));
    if (mode == 1) {
        vec2 toCenter = coord - vec2(0.5);
        float span = clamp(rad * 0.0035, 0.0, 0.35);
        vec3 sum = baseCol.rgb;
        float wSum = 1.0;
        for (int i = 1; i <= 9; i++) {
            float t = float(i) / 9.0;
            float w = 1.0 - t * 0.55;
            vec2 suv = clamp(coord - toCenter * (t * span), vec2(0.001), vec2(0.999));
            if (!ambTargetMatchMat(suv, targetMode)) continue;
            sum += texture2D(tex, suv).rgb * w;
            wSum += w;
        }
        return vec4(sum / wSum, baseCol.a);
    } else if (mode == 2) {
        float a = angleDeg * 0.017453292;
        vec2 stepVec = vec2(cos(a), sin(a)) * texel * rad;
        vec3 sum = baseCol.rgb;
        float wSum = 1.0;
        for (int i = -5; i <= 5; i++) {
            if (i == 0) continue;
            float t = float(i) / 5.0;
            float w = exp(-1.5 * t * t);
            vec2 suv = clamp(coord + stepVec * t, vec2(0.001), vec2(0.999));
            if (!ambTargetMatchMat(suv, targetMode)) continue;
            sum += texture2D(tex, suv).rgb * w;
            wSum += w;
        }
        return vec4(sum / wSum, baseCol.a);
    } else if (mode == 4) {
        vec2 scale = texel * min(rad, 22.0);
        float th = clamp(threshold, 0.01, 1.0);
        float centerD = texture2D(depthtex0, coord).r;
        bool centerSky = centerD >= 0.999995;
        float centerLin = ambBlurLinDepth(centerD);
        float depthTol = max(0.5, centerLin * 0.10) * (0.35 + th * 2.0);
        float colorDenom = max(2.0 * th * th * 0.35, 0.0002);
        vec3 sum = baseCol.rgb * 1.25;
        float wSum = 1.25;
        for (int i = 0; i < 20; i++) {
            float rNorm = sqrt((float(i) + 0.5) / 20.0);
            float theta = float(i) * 2.3999632 + 0.35;
            vec2 suv = clamp(coord + vec2(cos(theta), sin(theta)) * (rNorm * scale), vec2(0.001), vec2(0.999));
            if (!ambTargetMatchMat(suv, targetMode)) continue;
            float nD = texture2D(depthtex0, suv).r;
            bool nSky = nD >= 0.999995;
            if (nSky != centerSky) continue;
            vec3 sc = texture2D(tex, suv).rgb;
            float wSpatial = exp(-2.0 * rNorm * rNorm);
            vec3 dc = sc - baseCol.rgb;
            float wColor = exp(-dot(dc, dc) / colorDenom);
            float dd = abs(ambBlurLinDepth(nD) - centerLin) / depthTol;
            float wDepth = centerSky ? 1.0 : exp(-2.0 * dd * dd);
            float w = wSpatial * wColor * wDepth;
            sum += sc * w;
            wSum += w;
        }
        return vec4(sum / wSum, baseCol.a);
    }
    float diskRad = (mode == 3) ? rad * smoothstep(0.20, 1.05, length(coord - vec2(0.5)) * 1.41421356) : rad;
    if (diskRad <= 0.01) return baseCol;
    vec2 scale = texel * diskRad;
    vec3 sum = baseCol.rgb * 1.2;
    float wSum = 1.2;
    for (int i = 0; i < 12; i++) {
        float rNorm = sqrt((float(i) + 0.5) / 12.0);
        float theta = float(i) * 2.3999632 + 0.35;
        float w = exp(-2.0 * rNorm * rNorm);
        vec2 suv = clamp(coord + vec2(cos(theta), sin(theta)) * (rNorm * scale), vec2(0.001), vec2(0.999));
        if (!ambTargetMatchMat(suv, targetMode)) continue;
        sum += texture2D(tex, suv).rgb * w;
        wSum += w;
    }
    return vec4(sum / wSum, baseCol.a);
}

vec4 blur_n = applyPostBlurMat(colortex0, uv, baseColor, 6.0, 1.0, 0.0, 0.18, 6, 0);
// out out = blur_n

// --- CHANGED FILE IN VARIANT targetScope=HAND_ONLY: shaders/block.properties ---
# Ambiantica Block Material Mapping for Iris (MC 1.21.1+)
# 10001: Ground Grass, Plants, Vines, Flowers, Saplings, Crops & Seagrass (anchored lower vertices)
block.10001 = minecraft:short_grass minecraft:tall_grass minecraft:fern minecraft:large_fern minecraft:dead_bush minecraft:sugar_cane minecraft:vine minecraft:cave_vines minecraft:cave_vines_plant minecraft:weeping_vines minecraft:weeping_vines_plant minecraft:twisting_vines minecraft:twisting_vines_plant minecraft:hanging_roots minecraft:big_dripleaf minecraft:big_dripleaf_stem minecraft:small_dripleaf minecraft:spore_blossom minecraft:pink_petals minecraft:bamboo minecraft:azalea minecraft:flowering_azalea minecraft:seagrass minecraft:tall_seagrass minecraft:kelp minecraft:kelp_plant minecraft:glow_lichen minecraft:wheat minecraft:carrots minecraft:potatoes minecraft:beetroots minecraft:sweet_berry_bush #minecraft:flowers #minecraft:saplings #minecraft:crops
# 10002: Tree Leaves
block.10002 = #minecraft:leaves
# 10003: Water
block.10003 = minecraft:water
# 10004: Emissive, Torches, Froglights & Glowing Ores
block.10004 = minecraft:glowstone minecraft:sea_lantern minecraft:shroomlight minecraft:torch minecraft:wall_torch minecraft:soul_torch minecraft:soul_wall_torch minecraft:lantern minecraft:soul_lantern minecraft:redstone_lamp minecraft:jack_o_lantern minecraft:end_rod minecraft:beacon minecraft:campfire minecraft:soul_campfire minecraft:crying_obsidian minecraft:respawn_anchor minecraft:ochre_froglight minecraft:verdant_froglight minecraft:pearlescent_froglight minecraft:amethyst_cluster #minecraft:candles #minecraft:ores
# 10005: Glass & Ice
block.10005 = minecraft:glass #minecraft:glass_panes #minecraft:stained_glass minecraft:ice minecraft:packed_ice minecraft:blue_ice
# 10006: Lava & Magma
block.10006 = minecraft:lava minecraft:magma_block

// --- CHANGED FILE IN VARIANT targetScope=HAND_ONLY: shaders/gbuffers_terrain.vsh ---
/* Generated by Ambiantica Shader Studio */
#version 330 compatibility

attribute vec4 mc_Entity;
attribute vec2 mc_midTexCoord;

uniform float frameTimeCounter;
uniform vec3 cameraPosition;
uniform mat4 gbufferModelView;
uniform mat4 gbufferModelViewInverse;

varying vec4 lmcoord;
varying vec4 texcoord;
varying vec4 glcolor;
varying vec3 worldNormal;
varying float materialId;

void main() {
    texcoord = gl_TextureMatrix[0] * gl_MultiTexCoord0;
    lmcoord = gl_TextureMatrix[1] * gl_MultiTexCoord1;
    glcolor = gl_Color;

    vec4 viewPos = gl_ModelViewMatrix * gl_Vertex;
    gl_Position = gl_ProjectionMatrix * viewPos;

    vec3 rawN = gl_NormalMatrix * gl_Normal;
    vec3 worldRaw = (dot(rawN, rawN) > 1e-8) ? mat3(gbufferModelViewInverse) * normalize(rawN) : vec3(0.0, 1.0, 0.0);
    worldNormal = (dot(worldRaw, worldRaw) > 1e-8) ? normalize(worldRaw) : vec3(0.0, 1.0, 0.0);

    float mat = 0.0;
    if (abs(mc_Entity.x - 10002.0) < 0.5) mat = 1.0 / 255.0;
    else if (abs(mc_Entity.x - 10001.0) < 0.5) mat = 5.0 / 255.0;
    else if (abs(mc_Entity.x - 10003.0) < 0.5) mat = 2.0 / 255.0;
    else if (abs(mc_Entity.x - 10004.0) < 0.5) mat = 3.0 / 255.0;
    else if (abs(mc_Entity.x - 10005.0) < 0.5) mat = 4.0 / 255.0;
    else if (abs(mc_Entity.x - 10006.0) < 0.5) mat = 6.0 / 255.0;
    materialId = mat;
}

// --- CHANGED FILE IN VARIANT targetScope=HAND_ONLY: shaders/gbuffers_terrain.fsh ---
/* Generated by Ambiantica Shader Studio */
#version 330 compatibility

/* DRAWBUFFERS:012 */

uniform sampler2D gtexture;
uniform sampler2D lightmap;
uniform float alphaTestRef;

varying vec4 lmcoord;
varying vec4 texcoord;
varying vec4 glcolor;
varying vec3 worldNormal;
varying float materialId;


void main() {
    vec4 albedo = texture2D(gtexture, texcoord.st) * glcolor;if (albedo.a < alphaTestRef) discard;

vec4 lm = texture2D(lightmap, lmcoord.st);
vec4 finalCol = albedo * lm * (vec4(1.0, 1.0, 1.0, 1.0));

    gl_FragData[0] = finalCol;
    gl_FragData[1] = vec4(materialId, clamp(lmcoord.s, 0.0, 1.0), clamp(lmcoord.t, 0.0, 1.0), 1.0);
    gl_FragData[2] = vec4(normalize(worldNormal) * 0.5 + 0.5, 1.0);
}

// --- CHANGED FILE IN VARIANT targetScope=HAND_ONLY: shaders/gbuffers_water.vsh ---
/* Generated by Ambiantica Shader Studio */
#version 330 compatibility

attribute vec4 mc_Entity;

uniform float frameTimeCounter;
uniform vec3 cameraPosition;
uniform mat4 gbufferModelView;
uniform mat4 gbufferModelViewInverse;

varying vec4 lmcoord;
varying vec4 texcoord;
varying vec4 glcolor;
varying vec3 worldNormal;
varying float isWaterBlock;

void main() {
    texcoord = gl_TextureMatrix[0] * gl_MultiTexCoord0;
    lmcoord = gl_TextureMatrix[1] * gl_MultiTexCoord1;
    glcolor = gl_Color;

    vec4 viewPos = gl_ModelViewMatrix * gl_Vertex;
    vec3 playerPos = (gbufferModelViewInverse * viewPos).xyz;
    vec3 absWorld = playerPos + cameraPosition;
    if (abs(mc_Entity.x - 10003.0) < 0.5) {
        float t = frameTimeCounter * 1.2000;
        float wave = sin(absWorld.x * 1.9 + t * 2.1) * cos(absWorld.z * 1.7 + t * 1.6) * 0.0500;
        playerPos.y += wave;
    }
    viewPos = gbufferModelView * vec4(playerPos, 1.0);
    gl_Position = gl_ProjectionMatrix * viewPos;

    vec3 rawN = gl_NormalMatrix * gl_Normal;
    vec3 worldRaw = (dot(rawN, rawN) > 1e-8) ? mat3(gbufferModelViewInverse) * normalize(rawN) : vec3(0.0, 1.0, 0.0);
    worldNormal = (dot(worldRaw, worldRaw) > 1e-8) ? normalize(worldRaw) : vec3(0.0, 1.0, 0.0);
    isWaterBlock = (abs(mc_Entity.x - 10003.0) < 0.5) ? 1.0 : 0.0;
}

// --- CHANGED FILE IN VARIANT targetScope=HAND_ONLY: shaders/gbuffers_water.fsh ---
/* Generated by Ambiantica Shader Studio */
#version 330 compatibility

/* DRAWBUFFERS:012 */
uniform sampler2D gtexture;
uniform sampler2D lightmap;

varying vec4 lmcoord;
varying vec4 texcoord;
varying vec4 glcolor;
varying vec3 worldNormal;
varying float isWaterBlock;


void main() {
    vec4 albedo = texture2D(gtexture, texcoord.st) * glcolor;    if (albedo.a < 0.01) discard;

    vec4 lm = texture2D(lightmap, lmcoord.st);
    float mat = (isWaterBlock > 0.5) ? (2.0 / 255.0) : (4.0 / 255.0);

    gl_FragData[0] = albedo * lm;
    gl_FragData[1] = vec4(mat, clamp(lmcoord.s, 0.0, 1.0), clamp(lmcoord.t, 0.0, 1.0), 1.0);
    gl_FragData[2] = vec4(normalize(worldNormal) * 0.5 + 0.5, 1.0);
}

// --- CHANGED FILE IN VARIANT targetScope=HAND_ONLY: shaders/gbuffers_entities.vsh ---
/* Generated by Ambiantica Shader Studio */
#version 330 compatibility

uniform mat4 gbufferModelViewInverse;

varying vec4 lmcoord;
varying vec4 texcoord;
varying vec4 glcolor;
varying vec3 worldNormal;

void main() {
    texcoord = gl_TextureMatrix[0] * gl_MultiTexCoord0;
    lmcoord = gl_TextureMatrix[1] * gl_MultiTexCoord1;
    glcolor = gl_Color;
    gl_Position = ftransform();

    vec3 rawN = gl_NormalMatrix * gl_Normal;
    vec3 worldRaw = (dot(rawN, rawN) > 1e-8) ? mat3(gbufferModelViewInverse) * normalize(rawN) : vec3(0.0, 1.0, 0.0);
    worldNormal = (dot(worldRaw, worldRaw) > 1e-8) ? normalize(worldRaw) : vec3(0.0, 1.0, 0.0);
}

// --- CHANGED FILE IN VARIANT targetScope=HAND_ONLY: shaders/gbuffers_entities.fsh ---
/* Generated by Ambiantica Shader Studio */
#version 330 compatibility

/* DRAWBUFFERS:012 */

uniform sampler2D gtexture;
uniform sampler2D lightmap;
uniform vec4 entityColor;
uniform float alphaTestRef;

varying vec4 lmcoord;
varying vec4 texcoord;
varying vec4 glcolor;
varying vec3 worldNormal;


void main() {
    vec4 albedo = texture2D(gtexture, texcoord.st) * glcolor;
    if (albedo.a < alphaTestRef) discard;
    albedo.rgb = mix(albedo.rgb, entityColor.rgb, entityColor.a);

    vec4 lm = texture2D(lightmap, lmcoord.st);
    gl_FragData[0] = albedo * lm;
    gl_FragData[1] = vec4(0.000000, clamp(lmcoord.s, 0.0, 1.0), clamp(lmcoord.t, 0.0, 1.0), 1.0);
    gl_FragData[2] = vec4(normalize(worldNormal) * 0.5 + 0.5, 1.0);
}

// --- CHANGED FILE IN VARIANT targetScope=HAND_ONLY: shaders/gbuffers_hand.vsh ---
/* Generated by Ambiantica Shader Studio */
#version 330 compatibility

uniform mat4 gbufferModelViewInverse;

varying vec4 lmcoord;
varying vec4 texcoord;
varying vec4 glcolor;
varying vec3 worldNormal;

void main() {
    texcoord = gl_TextureMatrix[0] * gl_MultiTexCoord0;
    lmcoord = gl_TextureMatrix[1] * gl_MultiTexCoord1;
    glcolor = gl_Color;
    gl_Position = ftransform();

    vec3 rawN = gl_NormalMatrix * gl_Normal;
    vec3 worldRaw = (dot(rawN, rawN) > 1e-8) ? mat3(gbufferModelViewInverse) * normalize(rawN) : vec3(0.0, 1.0, 0.0);
    worldNormal = (dot(worldRaw, worldRaw) > 1e-8) ? normalize(worldRaw) : vec3(0.0, 1.0, 0.0);
}

// --- CHANGED FILE IN VARIANT targetScope=HAND_ONLY: shaders/gbuffers_hand.fsh ---
/* Generated by Ambiantica Shader Studio */
#version 330 compatibility

/* DRAWBUFFERS:012 */

uniform sampler2D gtexture;
uniform sampler2D lightmap;
uniform vec4 entityColor;
uniform float alphaTestRef;

varying vec4 lmcoord;
varying vec4 texcoord;
varying vec4 glcolor;
varying vec3 worldNormal;


void main() {
    vec4 albedo = texture2D(gtexture, texcoord.st) * glcolor;
    if (albedo.a < alphaTestRef) discard;
    albedo.rgb = mix(albedo.rgb, entityColor.rgb, entityColor.a);

    vec4 lm = texture2D(lightmap, lmcoord.st);
    gl_FragData[0] = albedo * lm;
    gl_FragData[1] = vec4(0.027451, clamp(lmcoord.s, 0.0, 1.0), clamp(lmcoord.t, 0.0, 1.0), 1.0);
    gl_FragData[2] = vec4(normalize(worldNormal) * 0.5 + 0.5, 1.0);
}

// --- CHANGED FILE IN VARIANT targetScope=HAND_ONLY: shaders/gbuffers_hand_water.vsh ---
/* Generated by Ambiantica Shader Studio */
#version 330 compatibility

uniform mat4 gbufferModelViewInverse;

varying vec4 lmcoord;
varying vec4 texcoord;
varying vec4 glcolor;
varying vec3 worldNormal;

void main() {
    texcoord = gl_TextureMatrix[0] * gl_MultiTexCoord0;
    lmcoord = gl_TextureMatrix[1] * gl_MultiTexCoord1;
    glcolor = gl_Color;
    gl_Position = ftransform();

    vec3 rawN = gl_NormalMatrix * gl_Normal;
    vec3 worldRaw = (dot(rawN, rawN) > 1e-8) ? mat3(gbufferModelViewInverse) * normalize(rawN) : vec3(0.0, 1.0, 0.0);
    worldNormal = (dot(worldRaw, worldRaw) > 1e-8) ? normalize(worldRaw) : vec3(0.0, 1.0, 0.0);
}

// --- CHANGED FILE IN VARIANT targetScope=HAND_ONLY: shaders/gbuffers_hand_water.fsh ---
/* Generated by Ambiantica Shader Studio */
#version 330 compatibility

/* DRAWBUFFERS:012 */

uniform sampler2D gtexture;
uniform sampler2D lightmap;
uniform vec4 entityColor;
uniform float alphaTestRef;

varying vec4 lmcoord;
varying vec4 texcoord;
varying vec4 glcolor;
varying vec3 worldNormal;


void main() {
    vec4 albedo = texture2D(gtexture, texcoord.st) * glcolor;
    if (albedo.a < alphaTestRef) discard;
    albedo.rgb = mix(albedo.rgb, entityColor.rgb, entityColor.a);

    vec4 lm = texture2D(lightmap, lmcoord.st);
    gl_FragData[0] = albedo * lm;
    gl_FragData[1] = vec4(0.027451, clamp(lmcoord.s, 0.0, 1.0), clamp(lmcoord.t, 0.0, 1.0), 1.0);
    gl_FragData[2] = vec4(normalize(worldNormal) * 0.5 + 0.5, 1.0);
}

// --- CHANGED FILE IN VARIANT targetScope=HAND_ONLY: shaders/shaders.properties ---
# Ambiantica Shaderpack Configuration
# Built for Iris Shaders & OptiFine
colortex1.clear=true
colortex2.clear=true

// ---------------------------------------------------------------------
// VARIANT: coordSpace = WORLD
// ---------------------------------------------------------------------
vec3 ambWsViewPos(vec2 coord, float depth) {
    vec4 clip = vec4(coord * 2.0 - 1.0, depth * 2.0 - 1.0, 1.0);
    vec4 view = gbufferProjectionInverse * clip;
    return abs(view.w) > 0.0001 ? (view.xyz / view.w) : vec3(0.0, 0.0, -1.0);
}

vec3 ambWsFeetPos(vec2 coord, float depth) {
    vec4 clip = vec4(coord * 2.0 - 1.0, depth * 2.0 - 1.0, 1.0);
    vec4 view = gbufferProjectionInverse * clip;
    vec3 viewPos = abs(view.w) > 0.0001 ? (view.xyz / view.w) : vec3(0.0);
    return (gbufferModelViewInverse * vec4(viewPos, 1.0)).xyz;
}

vec3 ambWsViewNormal(vec2 coord, float depth) {
    if (depth >= 0.999995) return vec3(0.0, 0.0, 1.0);
    vec2 texel = vec2(1.0 / max(viewWidth, 1.0), 1.0 / max(viewHeight, 1.0));
    vec4 pC = gbufferProjectionInverse * vec4(coord * 2.0 - 1.0, depth * 2.0 - 1.0, 1.0);
    vec3 posC = abs(pC.w) > 0.0001 ? (pC.xyz / pC.w) : vec3(0.0, 0.0, -1.0);

    float dR = texture2D(depthtex0, coord + vec2(texel.x, 0.0)).r;
    float dL = texture2D(depthtex0, coord - vec2(texel.x, 0.0)).r;
    vec3 dx;
    if (abs(dR - depth) <= abs(depth - dL) && dR < 0.999995) {
        vec4 pR = gbufferProjectionInverse * vec4((coord + vec2(texel.x, 0.0)) * 2.0 - 1.0, dR * 2.0 - 1.0, 1.0);
        vec3 posR = abs(pR.w) > 0.0001 ? (pR.xyz / pR.w) : posC;
        dx = posR - posC;
    } else if (dL < 0.999995) {
        vec4 pL = gbufferProjectionInverse * vec4((coord - vec2(texel.x, 0.0)) * 2.0 - 1.0, dL * 2.0 - 1.0, 1.0);
        vec3 posL = abs(pL.w) > 0.0001 ? (pL.xyz / pL.w) : posC;
        dx = posC - posL;
    } else {
        dx = vec3(0.001, 0.0, 0.0);
    }

    float dU = texture2D(depthtex0, coord + vec2(0.0, texel.y)).r;
    float dD = texture2D(depthtex0, coord - vec2(0.0, texel.y)).r;
    vec3 dy;
    if (abs(dU - depth) <= abs(depth - dD) && dU < 0.999995) {
        vec4 pU = gbufferProjectionInverse * vec4((coord + vec2(0.0, texel.y)) * 2.0 - 1.0, dU * 2.0 - 1.0, 1.0);
        vec3 posU = abs(pU.w) > 0.0001 ? (pU.xyz / pU.w) : posC;
        dy = posU - posC;
    } else if (dD < 0.999995) {
        vec4 pD = gbufferProjectionInverse * vec4((coord - vec2(0.0, texel.y)) * 2.0 - 1.0, dD * 2.0 - 1.0, 1.0);
        vec3 posD = abs(pD.w) > 0.0001 ? (pD.xyz / pD.w) : posC;
        dy = posC - posD;
    } else {
        dy = vec3(0.0, 0.001, 0.0);
    }

    vec3 n = cross(dx, dy);
    return (dot(n, n) > 1e-10) ? normalize(n) : vec3(0.0, 0.0, 1.0);
}

float ambWsLinDepth(float depth) {
    if (depth >= 0.999995) return far;
    float ndcZ = depth * 2.0 - 1.0;
    return (2.0 * near * far) / max(far + near - ndcZ * (far - near), 0.0001);
}

vec2 ambWsFeetToUv(vec3 feetPos) {
    vec4 clipP = gbufferProjection * (gbufferModelView * vec4(feetPos, 1.0));
    if (clipP.w <= 0.0001) return vec2(-1.0);
    return (clipP.xy / clipP.w) * 0.5 + 0.5;
}
vec2 ambWsDirToUv(vec3 worldDir) {
    vec3 viewDir = mat3(gbufferModelView) * worldDir;
    vec4 clipP = gbufferProjection * vec4(viewDir * 100.0, 1.0);
    if (clipP.w <= 0.0001) return vec2(-1.0);
    return (clipP.xy / clipP.w) * 0.5 + 0.5;
}

vec2 ambWsTriplanarUv(vec2 coord, float depth) {
    if (depth >= 0.999995) {
        vec3 vRay = normalize(ambWsViewPos(coord, 0.9999));
        vec3 wRay = normalize(mat3(gbufferModelViewInverse) * vRay);
        vec3 ar = abs(wRay);
        if (ar.y >= ar.x && ar.y >= ar.z) return (wRay.xz / max(ar.y, 0.001)) * 12.0;
        if (ar.x >= ar.z) return (wRay.zy / max(ar.x, 0.001)) * 12.0;
        return (wRay.xy / max(ar.z, 0.001)) * 12.0;
    }
    vec3 feet = ambWsFeetPos(coord, depth);
    vec3 wPos = feet + mod(cameraPosition, 256.0);
    vec3 wN = abs(mat3(gbufferModelViewInverse) * ambWsViewNormal(coord, depth));
    if (wN.y >= wN.x && wN.y >= wN.z) return wPos.xz;
    if (wN.x >= wN.z) return wPos.zy;
    return wPos.xy;
}
float ambWsDistScale(float depth, float refDist, float minS, float maxS) {
    if (depth >= 0.999995) return minS;
    float linD = ambWsLinDepth(depth);
    return clamp(refDist / max(linD, 0.6), minS, maxS);
}
vec2 ambWsPixelateUv(vec2 coord, float depth, float pixSize) {
    float stepSize = max(pixSize, 1.0) / 16.0;
    if (depth >= 0.999995) {
        vec3 vRay = normalize(ambWsViewPos(coord, 0.9999));
        vec3 wRay = normalize(mat3(gbufferModelViewInverse) * vRay);
        vec3 ar = abs(wRay);
        float angStep = max(pixSize, 1.0) * 0.003;
        vec3 snapRay = wRay;
        if (ar.y >= ar.x && ar.y >= ar.z) {
            float ay = max(ar.y, 0.001);
            vec2 proj = (floor((wRay.xz / ay) / angStep) + 0.5) * angStep;
            snapRay = normalize(vec3(proj.x * ay, wRay.y, proj.y * ay));
        } else if (ar.x >= ar.z) {
            float ax = max(ar.x, 0.001);
            vec2 proj = (floor((wRay.zy / ax) / angStep) + 0.5) * angStep;
            snapRay = normalize(vec3(wRay.x, proj.y * ax, proj.x * ax));
        } else {
            float az = max(ar.z, 0.001);
            vec2 proj = (floor((wRay.xy / az) / angStep) + 0.5) * angStep;
            snapRay = normalize(vec3(proj.x * az, proj.y * az, wRay.z));
        }
        vec2 sUv = ambWsDirToUv(snapRay);
        if (sUv.x < 0.001 || sUv.x > 0.999 || sUv.y < 0.001 || sUv.y > 0.999) return coord;
        if (texture2D(depthtex0, sUv).r < 0.999995) return coord;
        return sUv;
    }
    vec3 feet = ambWsFeetPos(coord, depth);
    float centerLin = ambWsLinDepth(depth);
    vec3 nW = mat3(gbufferModelViewInverse) * ambWsViewNormal(coord, depth);
    vec3 an = abs(nW);
    float period = stepSize * 64.0;
    vec3 camOff = mod(cameraPosition, period);
    vec3 wRel = feet + camOff;
    vec3 wSnap = wRel;
    if (an.y >= an.x && an.y >= an.z) {
        wSnap.x = (floor(wRel.x / stepSize) + 0.5) * stepSize;
        wSnap.z = (floor(wRel.z / stepSize) + 0.5) * stepSize;
        float nY = (abs(nW.y) > 0.05) ? nW.y : ((nW.y >= 0.0) ? 0.05 : -0.05);
        wSnap.y = wRel.y - ((wSnap.x - wRel.x) * nW.x + (wSnap.z - wRel.z) * nW.z) / nY;
    } else if (an.x >= an.z) {
        wSnap.y = (floor(wRel.y / stepSize) + 0.5) * stepSize;
        wSnap.z = (floor(wRel.z / stepSize) + 0.5) * stepSize;
        float nX = (abs(nW.x) > 0.05) ? nW.x : ((nW.x >= 0.0) ? 0.05 : -0.05);
        wSnap.x = wRel.x - ((wSnap.y - wRel.y) * nW.y + (wSnap.z - wRel.z) * nW.z) / nX;
    } else {
        wSnap.x = (floor(wRel.x / stepSize) + 0.5) * stepSize;
        wSnap.y = (floor(wRel.y / stepSize) + 0.5) * stepSize;
        float nZ = (abs(nW.z) > 0.05) ? nW.z : ((nW.z >= 0.0) ? 0.05 : -0.05);
        wSnap.z = wRel.z - ((wSnap.x - wRel.x) * nW.x + (wSnap.y - wRel.y) * nW.y) / nZ;
    }
    vec3 feetSnap = wSnap - camOff;
    vec2 sUv = ambWsFeetToUv(feetSnap);
    if (sUv.x < 0.001 || sUv.x > 0.999 || sUv.y < 0.001 || sUv.y > 0.999) return coord;
    float nD = texture2D(depthtex0, sUv).r;
    if (nD >= 0.999995) return coord;
    float nLin = ambWsLinDepth(nD);
    if (abs(nLin - centerLin) > max(stepSize * 2.5, centerLin * 0.14)) return coord;
    return sUv;
}

vec4 applyPostBlurDepthWorld(sampler2D tex, vec2 coord, vec4 baseCol, float radiusPx, float amount, float angleDeg, float threshold, int targetMode, int mode) {
    if (!ambTargetMatchDepth(coord, targetMode)) return baseCol;
    float amt = clamp(amount, 0.0, 1.0);
    float _dBlur = texture2D(depthtex0, coord).r;
    float rad = max(radiusPx, 0.0) * amt * ambWsDistScale(_dBlur, 6.0, 0.15, 2.5);
    if (rad <= 0.01) return baseCol;
    vec2 texel = vec2(1.0 / max(viewWidth, 1.0), 1.0 / max(viewHeight, 1.0));
    if (mode == 1) {
        vec2 toCenter = coord - vec2(0.5);
        float span = clamp(rad * 0.0035, 0.0, 0.35);
        vec3 sum = baseCol.rgb;
        float wSum = 1.0;
        for (int i = 1; i <= 9; i++) {
            float t = float(i) / 9.0;
            float w = 1.0 - t * 0.55;
            vec2 suv = clamp(coord - toCenter * (t * span), vec2(0.001), vec2(0.999));
            if (!ambTargetMatchDepth(suv, targetMode)) continue;
            sum += texture2D(tex, suv).rgb * w;
            wSum += w;
        }
        return vec4(sum / wSum, baseCol.a);
    } else if (mode == 2) {
        float a = angleDeg * 0.017453292;
        vec3 _wDir = vec3(cos(a), 0.0, sin(a));
        vec2 _vDir = (mat3(gbufferModelView) * _wDir).xy;
        vec2 stepVec = (dot(_vDir, _vDir) > 1e-5 ? normalize(_vDir) : vec2(cos(a), sin(a))) * texel * rad;
        vec3 sum = baseCol.rgb;
        float wSum = 1.0;
        for (int i = -5; i <= 5; i++) {
            if (i == 0) continue;
            float t = float(i) / 5.0;
            float w = exp(-1.5 * t * t);
            vec2 suv = clamp(coord + stepVec * t, vec2(0.001), vec2(0.999));
            if (!ambTargetMatchDepth(suv, targetMode)) continue;
            sum += texture2D(tex, suv).rgb * w;
            wSum += w;
        }
        return vec4(sum / wSum, baseCol.a);
    } else if (mode == 4) {
        vec2 scale = texel * min(rad, 22.0);
        float th = clamp(threshold, 0.01, 1.0);
        float centerD = texture2D(depthtex0, coord).r;
        bool centerSky = centerD >= 0.999995;
        float centerLin = ambBlurLinDepth(centerD);
        float depthTol = max(0.5, centerLin * 0.10) * (0.35 + th * 2.0);
        float colorDenom = max(2.0 * th * th * 0.35, 0.0002);
        vec3 sum = baseCol.rgb * 1.25;
        float wSum = 1.25;
        for (int i = 0; i < 20; i++) {
            float rNorm = sqrt((float(i) + 0.5) / 20.0);
            float theta = float(i) * 2.3999632 + 0.35;
            vec2 suv = clamp(coord + vec2(cos(theta), sin(theta)) * (rNorm * scale), vec2(0.001), vec2(0.999));
            if (!ambTargetMatchDepth(suv, targetMode)) continue;
            float nD = texture2D(depthtex0, suv).r;
            bool nSky = nD >= 0.999995;
            if (nSky != centerSky) continue;
            vec3 sc = texture2D(tex, suv).rgb;
            float wSpatial = exp(-2.0 * rNorm * rNorm);
            vec3 dc = sc - baseCol.rgb;
            float wColor = exp(-dot(dc, dc) / colorDenom);
            float dd = abs(ambBlurLinDepth(nD) - centerLin) / depthTol;
            float wDepth = centerSky ? 1.0 : exp(-2.0 * dd * dd);
            float w = wSpatial * wColor * wDepth;
            sum += sc * w;
            wSum += w;
        }
        return vec4(sum / wSum, baseCol.a);
    }
    float diskRad = (mode == 3) ? rad * smoothstep(0.20, 1.05, length(coord - vec2(0.5)) * 1.41421356) : rad;
    if (diskRad <= 0.01) return baseCol;
    vec2 scale = texel * diskRad;
    vec3 sum = baseCol.rgb * 1.2;
    float wSum = 1.2;
    for (int i = 0; i < 12; i++) {
        float rNorm = sqrt((float(i) + 0.5) / 12.0);
        float theta = float(i) * 2.3999632 + 0.35;
        float w = exp(-2.0 * rNorm * rNorm);
        vec2 suv = clamp(coord + vec2(cos(theta), sin(theta)) * (rNorm * scale), vec2(0.001), vec2(0.999));
        if (!ambTargetMatchDepth(suv, targetMode)) continue;
        sum += texture2D(tex, suv).rgb * w;
        wSum += w;
    }
    return vec4(sum / wSum, baseCol.a);
}

vec4 blur_n = applyPostBlurDepthWorld(colortex0, uv, baseColor, 6.0, 1.0, 0.0, 0.18, 1, 0);
// out out = blur_n

