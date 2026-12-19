/*
 * =====================================================================
 * Ambiantica Node GLSL Export
 * =====================================================================
 * Node Title             : PBR Surface Lighting
 * Type ID                : pbr_surface_lighting
 * Category               : LIGHTING
 * Java Source            : src/main/java/com/ambiantica/nodes/impl/PbrSurfaceLightingNode.java
 * Requires Isolated Pass : false
 * Compile Status         : OK
 * GLSL Parse Audit       : OK (0 issues)
 * Mode Variants Tested   : 0
 *
 * INPUT PINS (5):
 *   - color | "Scene Color" | COLOR (vec4) | default = baseColor
 *   - roughnessMult | "Roughness Scale" | FLOAT (float) | default = 1.0
 *   - sunIntensity | "Direct Specular" | FLOAT (float) | default = 1.15
 *   - ambientGlow | "Sky Specular" | FLOAT (float) | default = 0.45
 *   - emissiveBoost | "PBR Emissive" | FLOAT (float) | default = 1.35
 *
 * OUTPUT PINS (3):
 *   - out | "Lit Result" | COLOR (vec4) => vec4(pbr_rgb_n, (baseColor).a)
 *   - specular | "Specular Layer" | COLOR (vec4) => vec4(pbr_spc_n, 1.0)
 *   - emissiveGlow | "Emissive Mask" | FLOAT (float) => pbr_em_n
 *
 * DEFAULT PROPERTIES:
 *   (none)
 *
 * REQUIRED SHADER FEATURES: [GBUFFERS_TERRAIN, PBR_TEXTURES]
 * Note: Shared passthrough composite.vsh / final.vsh / final.fsh are in _STANDARD_TEMPLATES.glsl
 */

// =====================================================================
// SECTION 1: DIRECT NODE EMISSION (DEFAULT)
// =====================================================================
// --- Node-Requested Uniforms ---
uniform bool hasSkylight;

// --- Node Helper Functions ---
vec3 pbrReconstructViewPos(vec2 coord, float depth) {
    vec4 clip = vec4(coord * 2.0 - 1.0, depth * 2.0 - 1.0, 1.0);
    vec4 view = gbufferProjectionInverse * clip;
    return abs(view.w) > 0.0001 ? (view.xyz / view.w) : vec3(0.0, 0.0, -1.0);
}

void evalCookTorrancePBR(vec2 coord, float depth, vec3 baseRgb, float rScale, float sunInt, float skyInt, float emBoost,
                         out vec3 outRgb, out vec3 outSpec, out float outEmissive) {
    if (depth >= 0.999995) {
        outRgb = baseRgb;
        outSpec = vec3(0.0);
        outEmissive = 0.0;
        return;
    }
    vec4 pbr = texture2D(colortex7, coord);
    vec4 matData = texture2D(colortex1, coord);
    vec3 encNraw = texture2D(colortex2, coord).rgb * 2.0 - 1.0;
    vec3 N = (dot(encNraw, encNraw) > 1e-6) ? normalize(encNraw) : vec3(0.0, 1.0, 0.0);
    vec3 viewPos = pbrReconstructViewPos(coord, depth);
    vec3 worldFrag = (gbufferModelViewInverse * vec4(viewPos, 1.0)).xyz;
    vec3 V = (dot(worldFrag, worldFrag) > 1e-6) ? normalize(-worldFrag) : vec3(0.0, 1.0, 0.0);

    float smoothness = pbr.r;
    float rough = clamp(pow(clamp(1.0 - smoothness, 0.04, 0.98), 2.0) * max(rScale, 0.05), 0.045, 0.98);
    float metal = step(229.5 / 255.0, pbr.g);
    float hasGloss = max(smoothstep(0.015, 0.14, smoothness), metal);
    vec3 F0 = mix(vec3(clamp(pbr.g, 0.04, 0.25)), max(baseRgb, vec3(0.04)), metal);

    vec3 sunDirW = (dot(sunPosition, sunPosition) > 0.0001)
            ? normalize(mat3(gbufferModelViewInverse) * sunPosition) : vec3(0.0, 1.0, 0.0);
    float sunElev = sunDirW.y;
    vec3 L = (sunElev >= -0.05) ? sunDirW
            : ((dot(moonPosition, moonPosition) > 0.0001) ? normalize(mat3(gbufferModelViewInverse) * moonPosition) : -sunDirW);
    vec3 Hsum = L + V;
    vec3 H = (dot(Hsum, Hsum) > 1e-6) ? normalize(Hsum) : N;

    float NdotL = clamp(dot(N, L), 0.0, 1.0);
    float NdotV = clamp(dot(N, V), 0.001, 1.0);
    float NdotH = clamp(dot(N, H), 0.0, 1.0);
    float VdotH = clamp(dot(V, H), 0.0, 1.0);

    float a = rough * rough;
    float a2 = a * a;
    float denom = NdotH * NdotH * (a2 - 1.0) + 1.0;
    float D = a2 / max(3.14159265 * denom * denom, 0.0001);
    float k = ((rough + 1.0) * (rough + 1.0)) * 0.125;
    float G = (NdotL / max(NdotL * (1.0 - k) + k, 0.0001)) * (NdotV / max(NdotV * (1.0 - k) + k, 0.0001));
    vec3 F = F0 + (1.0 - F0) * pow(max(1.0 - VdotH, 0.0001), 5.0);

    float skyAccess = hasSkylight ? smoothstep(0.18, 0.88, matData.b) : 0.25;
    float dayMix = clamp(sunElev * 3.0 + 0.25, 0.0, 1.0);
    vec3 sunLight = mix(vec3(0.32, 0.42, 0.68), mix(vec3(1.0, 0.62, 0.30), vec3(1.0, 0.98, 0.92), clamp(sunElev * 3.0, 0.0, 1.0)), step(-0.05, sunElev));
    sunLight *= (1.0 - rainStrength * 0.72) * skyAccess * max(sunInt, 0.0);

    vec3 directSpec = ((D * G) * F) / max(4.0 * NdotV * max(NdotL, 0.01), 0.05) * NdotL * sunLight * hasGloss;
    vec3 Fview = F0 + (max(vec3(1.0 - rough), F0) - F0) * pow(max(1.0 - NdotV, 0.0001), 5.0);
    vec3 envSpec = Fview * mix(vec3(0.16, 0.22, 0.32), vec3(0.40, 0.56, 0.80), clamp(N.y * 0.5 + 0.5, 0.0, 1.0)) * skyAccess * dayMix * max(skyInt, 0.0) * hasGloss * mix(0.25, 1.0, smoothness);

    vec3 diffuse = baseRgb * mix(1.0, 0.38, metal);
    float isEmissiveMat = max(step(abs(matData.r * 255.0 - 3.0), 0.45), step(abs(matData.r * 255.0 - 6.0), 0.45));
    float emissive = max(pbr.a, isEmissiveMat * 0.35);
    outSpec = min(directSpec + envSpec, vec3(3.0));
    outEmissive = emissive;
    outRgb = diffuse + outSpec + baseRgb * (emissive * max(emBoost, 0.0));
}

// --- Node Statements (inside main()) ---
vec3 pbr_rgb_n; vec3 pbr_spc_n; float pbr_em_n;
evalCookTorrancePBR(uv, rawDepth, (baseColor).rgb, 1.0, 1.15, 0.45, 1.35, pbr_rgb_n, pbr_spc_n, pbr_em_n);

// --- Output Pin Expressions ---
// out out (vec4) = vec4(pbr_rgb_n, (baseColor).a)
// out specular (vec4) = vec4(pbr_spc_n, 1.0)
// out emissiveGlow (float) = pbr_em_n

// =====================================================================
// GENERATED FILE (DEFAULT): shaders/composite.fsh
// =====================================================================
/*
 * Generated by Ambiantica Shader Studio for Iris / Minecraft
 * Shader: Node_pbr_surface_lighting (Pass 1/1)
 */

#version 330 compatibility

/* DRAWBUFFERS:0 */

const bool colortex1Clear = true;
const vec4 colortex1ClearColor = vec4(0.0, 0.0, 0.0, 0.0);
const bool colortex2Clear = true;
const vec4 colortex2ClearColor = vec4(0.5, 1.0, 0.5, 1.0);
const bool colortex7Clear = true;
const vec4 colortex7ClearColor = vec4(0.0, 0.0, 0.0, 0.0);

// --- Iris / Minecraft Standard Uniforms ---
uniform sampler2D colortex0;
uniform sampler2D colortex1;
uniform sampler2D colortex2;
uniform sampler2D colortex7;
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
vec3 pbrReconstructViewPos(vec2 coord, float depth) {
    vec4 clip = vec4(coord * 2.0 - 1.0, depth * 2.0 - 1.0, 1.0);
    vec4 view = gbufferProjectionInverse * clip;
    return abs(view.w) > 0.0001 ? (view.xyz / view.w) : vec3(0.0, 0.0, -1.0);
}


void evalCookTorrancePBR(vec2 coord, float depth, vec3 baseRgb, float rScale, float sunInt, float skyInt, float emBoost,
                         out vec3 outRgb, out vec3 outSpec, out float outEmissive) {
    if (depth >= 0.999995) {
        outRgb = baseRgb;
        outSpec = vec3(0.0);
        outEmissive = 0.0;
        return;
    }
    vec4 pbr = texture2D(colortex7, coord);
    vec4 matData = texture2D(colortex1, coord);
    vec3 encNraw = texture2D(colortex2, coord).rgb * 2.0 - 1.0;
    vec3 N = (dot(encNraw, encNraw) > 1e-6) ? normalize(encNraw) : vec3(0.0, 1.0, 0.0);
    vec3 viewPos = pbrReconstructViewPos(coord, depth);
    vec3 worldFrag = (gbufferModelViewInverse * vec4(viewPos, 1.0)).xyz;
    vec3 V = (dot(worldFrag, worldFrag) > 1e-6) ? normalize(-worldFrag) : vec3(0.0, 1.0, 0.0);

    float smoothness = pbr.r;
    float rough = clamp(pow(clamp(1.0 - smoothness, 0.04, 0.98), 2.0) * max(rScale, 0.05), 0.045, 0.98);
    float metal = step(229.5 / 255.0, pbr.g);
    float hasGloss = max(smoothstep(0.015, 0.14, smoothness), metal);
    vec3 F0 = mix(vec3(clamp(pbr.g, 0.04, 0.25)), max(baseRgb, vec3(0.04)), metal);

    vec3 sunDirW = (dot(sunPosition, sunPosition) > 0.0001)
            ? normalize(mat3(gbufferModelViewInverse) * sunPosition) : vec3(0.0, 1.0, 0.0);
    float sunElev = sunDirW.y;
    vec3 L = (sunElev >= -0.05) ? sunDirW
            : ((dot(moonPosition, moonPosition) > 0.0001) ? normalize(mat3(gbufferModelViewInverse) * moonPosition) : -sunDirW);
    vec3 Hsum = L + V;
    vec3 H = (dot(Hsum, Hsum) > 1e-6) ? normalize(Hsum) : N;

    float NdotL = clamp(dot(N, L), 0.0, 1.0);
    float NdotV = clamp(dot(N, V), 0.001, 1.0);
    float NdotH = clamp(dot(N, H), 0.0, 1.0);
    float VdotH = clamp(dot(V, H), 0.0, 1.0);

    float a = rough * rough;
    float a2 = a * a;
    float denom = NdotH * NdotH * (a2 - 1.0) + 1.0;
    float D = a2 / max(3.14159265 * denom * denom, 0.0001);
    float k = ((rough + 1.0) * (rough + 1.0)) * 0.125;
    float G = (NdotL / max(NdotL * (1.0 - k) + k, 0.0001)) * (NdotV / max(NdotV * (1.0 - k) + k, 0.0001));
    vec3 F = F0 + (1.0 - F0) * pow(max(1.0 - VdotH, 0.0001), 5.0);

    float skyAccess = hasSkylight ? smoothstep(0.18, 0.88, matData.b) : 0.25;
    float dayMix = clamp(sunElev * 3.0 + 0.25, 0.0, 1.0);
    vec3 sunLight = mix(vec3(0.32, 0.42, 0.68), mix(vec3(1.0, 0.62, 0.30), vec3(1.0, 0.98, 0.92), clamp(sunElev * 3.0, 0.0, 1.0)), step(-0.05, sunElev));
    sunLight *= (1.0 - rainStrength * 0.72) * skyAccess * max(sunInt, 0.0);

    vec3 directSpec = ((D * G) * F) / max(4.0 * NdotV * max(NdotL, 0.01), 0.05) * NdotL * sunLight * hasGloss;
    vec3 Fview = F0 + (max(vec3(1.0 - rough), F0) - F0) * pow(max(1.0 - NdotV, 0.0001), 5.0);
    vec3 envSpec = Fview * mix(vec3(0.16, 0.22, 0.32), vec3(0.40, 0.56, 0.80), clamp(N.y * 0.5 + 0.5, 0.0, 1.0)) * skyAccess * dayMix * max(skyInt, 0.0) * hasGloss * mix(0.25, 1.0, smoothness);

    vec3 diffuse = baseRgb * mix(1.0, 0.38, metal);
    float isEmissiveMat = max(step(abs(matData.r * 255.0 - 3.0), 0.45), step(abs(matData.r * 255.0 - 6.0), 0.45));
    float emissive = max(pbr.a, isEmissiveMat * 0.35);
    outSpec = min(directSpec + envSpec, vec3(3.0));
    outEmissive = emissive;
    outRgb = diffuse + outSpec + baseRgb * (emissive * max(emBoost, 0.0));
}


void main() {
    vec2 uv = texcoord.st;
    vec4 baseColor = texture2D(colortex0, uv);
    float rawDepth = texture2D(depthtex0, uv).r;

    // --- Node Evaluations ---
    vec4 tex_tex = texture2D(colortex0, uv);
    vec3 pbr_rgb_n; vec3 pbr_spc_n; float pbr_em_n;
    evalCookTorrancePBR(uv, rawDepth, (tex_tex).rgb, 1.0, 1.15, 0.45, 1.35, pbr_rgb_n, pbr_spc_n, pbr_em_n);

    // --- Pass Output ---
    gl_FragData[0] = vec4(pbr_rgb_n, (tex_tex).a);
}

// =====================================================================
// GENERATED FILE (DEFAULT): shaders/block.properties
// =====================================================================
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

// =====================================================================
// GENERATED FILE (DEFAULT): shaders/gbuffers_terrain.vsh
// =====================================================================
/* Generated by Ambiantica Shader Studio */
#version 330 compatibility

attribute vec4 mc_Entity;
attribute vec2 mc_midTexCoord;
attribute vec4 at_tangent;

uniform float frameTimeCounter;
uniform vec3 cameraPosition;
uniform mat4 gbufferModelView;
uniform mat4 gbufferModelViewInverse;

varying vec4 lmcoord;
varying vec4 texcoord;
varying vec4 glcolor;
varying vec3 worldNormal;
varying float materialId;
varying vec3 worldTangent;
varying float tangentSign;
varying vec3 viewPosFrag;

void main() {
    texcoord = gl_TextureMatrix[0] * gl_MultiTexCoord0;
    lmcoord = gl_TextureMatrix[1] * gl_MultiTexCoord1;
    glcolor = gl_Color;

    vec4 viewPos = gl_ModelViewMatrix * gl_Vertex;
    gl_Position = gl_ProjectionMatrix * viewPos;

    vec3 rawN = gl_NormalMatrix * gl_Normal;
    vec3 worldRaw = (dot(rawN, rawN) > 1e-8) ? mat3(gbufferModelViewInverse) * normalize(rawN) : vec3(0.0, 1.0, 0.0);
    worldNormal = (dot(worldRaw, worldRaw) > 1e-8) ? normalize(worldRaw) : vec3(0.0, 1.0, 0.0);
    vec3 rawT = gl_NormalMatrix * at_tangent.xyz;
    vec3 wT = (dot(rawT, rawT) > 1e-8) ? mat3(gbufferModelViewInverse) * normalize(rawT) : vec3(1.0, 0.0, 0.0);
    worldTangent = (dot(wT, wT) > 1e-8) ? normalize(wT) : vec3(1.0, 0.0, 0.0);
    tangentSign = (at_tangent.w < 0.0) ? -1.0 : 1.0;
    viewPosFrag = viewPos.xyz;

    float mat = 0.0;
    if (abs(mc_Entity.x - 10002.0) < 0.5) mat = 1.0 / 255.0;
    else if (abs(mc_Entity.x - 10001.0) < 0.5) mat = 5.0 / 255.0;
    else if (abs(mc_Entity.x - 10003.0) < 0.5) mat = 2.0 / 255.0;
    else if (abs(mc_Entity.x - 10004.0) < 0.5) mat = 3.0 / 255.0;
    else if (abs(mc_Entity.x - 10005.0) < 0.5) mat = 4.0 / 255.0;
    else if (abs(mc_Entity.x - 10006.0) < 0.5) mat = 6.0 / 255.0;
    materialId = mat;
}

// =====================================================================
// GENERATED FILE (DEFAULT): shaders/gbuffers_terrain.fsh
// =====================================================================
/* Generated by Ambiantica Shader Studio */
#version 330 compatibility

/* DRAWBUFFERS:0127 */

uniform sampler2D gtexture;
uniform sampler2D lightmap;
uniform sampler2D normals;
uniform sampler2D specular;
uniform mat4 gbufferModelViewInverse;
uniform float alphaTestRef;

varying vec4 lmcoord;
varying vec4 texcoord;
varying vec4 glcolor;
varying vec3 worldNormal;
varying float materialId;
varying vec3 worldTangent;
varying float tangentSign;
varying vec3 viewPosFrag;



void main() {
    vec2 dUvDx = dFdx(texcoord.st);
    vec2 dUvDy = dFdy(texcoord.st);
    vec3 baseN = (dot(worldNormal, worldNormal) > 1e-6) ? normalize(worldNormal) : vec3(0.0, 1.0, 0.0);
    vec3 rawT = worldTangent - baseN * dot(worldTangent, baseN);
    vec3 tW = (dot(rawT, rawT) > 1e-6) ? normalize(rawT)
            : normalize(cross(abs(baseN.y) < 0.9 ? vec3(0.0, 1.0, 0.0) : vec3(1.0, 0.0, 0.0), baseN));
    vec3 bRaw = cross(tW, baseN) * tangentSign;
    vec3 bW = (dot(bRaw, bRaw) > 1e-6) ? normalize(bRaw) : normalize(cross(baseN, tW));
    mat3 tbnW = mat3(tW, bW, baseN);

    float fragDist = length(viewPosFrag);
    vec2 sampleUv = texcoord.st;
    float pomShadow = 1.0;
    

    vec4 albedo = textureGrad(gtexture, sampleUv, dUvDx, dUvDy) * glcolor;
    if (albedo.a < alphaTestRef) discard;

    vec4 normTex = textureGrad(normals, sampleUv, dUvDx, dUvDy);
    vec4 specTex = textureGrad(specular, sampleUv, dUvDx, dUvDy);

    bool isFoliageOrPlant = abs(materialId - 1.0 / 255.0) < 0.002 || abs(materialId - 5.0 / 255.0) < 0.002;
    vec2 nXY = normTex.xy * 2.0 - 1.0;
    bool isDummyFlat = (abs(normTex.x - 0.5) < 0.015 && abs(normTex.y - 0.5) < 0.015
            && normTex.z > 0.992 && normTex.a > 0.992 && dot(specTex.rgb, vec3(1.0)) < 0.01);
    bool hasPackNormal = (dot(nXY, nXY) > 0.0008) && (0 != 2);
    vec3 finalWorldN = baseN;
    if (hasPackNormal) {
        float nz = sqrt(max(1.0 - dot(nXY, nXY), 0.0));
        vec3 tsN = normalize(vec3(nXY * 1.0000, max(nz, 0.12)));
        finalWorldN = normalize(tbnW * tsN);
    } else if (!isFoliageOrPlant && albedo.a > 0.90 && (0 == 2 || (0 == 0 && isDummyFlat)) && 0.3500 > 0.001) {
        float distFade = 1.0 - smoothstep(14.0, 38.0, fragDist);
        if (distFade > 0.01) {
            vec2 texStep = clamp(max(abs(dUvDx), abs(dUvDy)) * 0.65, vec2(1.0 / 4096.0), vec2(1.0 / 1024.0));
            vec4 sR = textureGrad(gtexture, sampleUv + vec2(texStep.x, 0.0), dUvDx, dUvDy) * glcolor;
            vec4 sD = textureGrad(gtexture, sampleUv + vec2(0.0, texStep.y), dUvDx, dUvDy) * glcolor;
            float lumC = dot(albedo.rgb, vec3(0.299, 0.587, 0.114));
            float lumR = dot(sR.rgb, vec3(0.299, 0.587, 0.114));
            float lumD = dot(sD.rgb, vec3(0.299, 0.587, 0.114));
            float gx = (sR.a > 0.85 && abs(sR.a - albedo.a) < 0.10) ? clamp((lumC - lumR) * (0.3500 * 2.2), -0.32, 0.32) : 0.0;
            float gy = (sD.a > 0.85 && abs(sD.a - albedo.a) < 0.10) ? clamp((lumC - lumD) * (0.3500 * 2.2), -0.32, 0.32) : 0.0;
            vec3 tsAuto = normalize(vec3(gx * distFade, gy * distFade, 1.0));
            finalWorldN = normalize(tbnW * tsAuto);
        }
    }

    bool hasPackAo = (0 != 2) && !isDummyFlat && (normTex.z < 0.996);
    float microAo = hasPackAo ? mix(1.0, clamp(normTex.z, 0.32, 1.0), 0.5000) : 1.0;
    float emissive = (specTex.a < 0.996 && specTex.a > 0.002) ? specTex.a : 0.0;
    float smoothOut = specTex.r;
    float f0Out = specTex.g;
    if (0 != 1 && specTex.r < 0.005 && specTex.g < 0.005 && abs(materialId - 4.0 / 255.0) < 0.002) {
        smoothOut = 0.85;
        f0Out = 0.04;
    }

    vec4 lm = texture2D(lightmap, lmcoord.st);
    vec4 finalCol = albedo * lm * microAo * pomShadow * (vec4(1.0, 1.0, 1.0, 1.0));

    gl_FragData[0] = finalCol;
    gl_FragData[1] = vec4(materialId, clamp(lmcoord.s, 0.0, 1.0), clamp(lmcoord.t, 0.0, 1.0), 1.0);
    gl_FragData[2] = vec4(finalWorldN * 0.5 + 0.5, 1.0);
    gl_FragData[7] = vec4(smoothOut, f0Out, specTex.b, emissive);
}

// =====================================================================
// GENERATED FILE (DEFAULT): shaders/gbuffers_water.vsh
// =====================================================================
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
    gl_Position = gl_ProjectionMatrix * viewPos;

    vec3 rawN = gl_NormalMatrix * gl_Normal;
    vec3 worldRaw = (dot(rawN, rawN) > 1e-8) ? mat3(gbufferModelViewInverse) * normalize(rawN) : vec3(0.0, 1.0, 0.0);
    worldNormal = (dot(worldRaw, worldRaw) > 1e-8) ? normalize(worldRaw) : vec3(0.0, 1.0, 0.0);
    isWaterBlock = (abs(mc_Entity.x - 10003.0) < 0.5) ? 1.0 : 0.0;
}

// =====================================================================
// GENERATED FILE (DEFAULT): shaders/gbuffers_water.fsh
// =====================================================================
/* Generated by Ambiantica Shader Studio */
#version 330 compatibility

/* DRAWBUFFERS:0127 */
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
    float smoothWater = (isWaterBlock > 0.5) ? 0.94 : 0.85;
    float f0Water = (isWaterBlock > 0.5) ? 0.02 : 0.04;
    gl_FragData[7] = vec4(smoothWater, f0Water, 0.0, 0.0);
}

// =====================================================================
// GENERATED FILE (DEFAULT): shaders/gbuffers_entities.vsh
// =====================================================================
/* Generated by Ambiantica Shader Studio */
#version 330 compatibility

attribute vec4 at_tangent;
uniform mat4 gbufferModelViewInverse;

varying vec4 lmcoord;
varying vec4 texcoord;
varying vec4 glcolor;
varying vec3 worldNormal;
varying vec3 worldTangent;
varying float tangentSign;

void main() {
    texcoord = gl_TextureMatrix[0] * gl_MultiTexCoord0;
    lmcoord = gl_TextureMatrix[1] * gl_MultiTexCoord1;
    glcolor = gl_Color;
    gl_Position = ftransform();

    vec3 rawN = gl_NormalMatrix * gl_Normal;
    vec3 worldRaw = (dot(rawN, rawN) > 1e-8) ? mat3(gbufferModelViewInverse) * normalize(rawN) : vec3(0.0, 1.0, 0.0);
    worldNormal = (dot(worldRaw, worldRaw) > 1e-8) ? normalize(worldRaw) : vec3(0.0, 1.0, 0.0);
    vec3 rawT = gl_NormalMatrix * at_tangent.xyz;
    vec3 wT = (dot(rawT, rawT) > 1e-8) ? mat3(gbufferModelViewInverse) * normalize(rawT) : vec3(1.0, 0.0, 0.0);
    worldTangent = (dot(wT, wT) > 1e-8) ? normalize(wT) : vec3(1.0, 0.0, 0.0);
    tangentSign = (at_tangent.w < 0.0) ? -1.0 : 1.0;
}

// =====================================================================
// GENERATED FILE (DEFAULT): shaders/gbuffers_entities.fsh
// =====================================================================
/* Generated by Ambiantica Shader Studio */
#version 330 compatibility

/* DRAWBUFFERS:0127 */

uniform sampler2D gtexture;
uniform sampler2D lightmap;
uniform sampler2D normals;
uniform sampler2D specular;
uniform mat4 gbufferModelViewInverse;
uniform vec4 entityColor;
uniform float alphaTestRef;

varying vec4 lmcoord;
varying vec4 texcoord;
varying vec4 glcolor;
varying vec3 worldNormal;
varying vec3 worldTangent;
varying float tangentSign;


void main() {
    vec2 dUvDx = dFdx(texcoord.st);
    vec2 dUvDy = dFdy(texcoord.st);
    vec4 albedo = texture2D(gtexture, texcoord.st) * glcolor;
    if (albedo.a < alphaTestRef) discard;
    albedo.rgb = mix(albedo.rgb, entityColor.rgb, entityColor.a);

    vec4 normTex = texture2D(normals, texcoord.st);
    vec4 specTex = texture2D(specular, texcoord.st);
    vec3 baseN = (dot(worldNormal, worldNormal) > 1e-6) ? normalize(worldNormal) : vec3(0.0, 1.0, 0.0);
    vec3 rawT = worldTangent - baseN * dot(worldTangent, baseN);
    vec3 tW = (dot(rawT, rawT) > 1e-6) ? normalize(rawT)
            : normalize(cross(abs(baseN.y) < 0.9 ? vec3(0.0, 1.0, 0.0) : vec3(1.0, 0.0, 0.0), baseN));
    vec3 bRaw = cross(tW, baseN) * tangentSign;
    vec3 bW = (dot(bRaw, bRaw) > 1e-6) ? normalize(bRaw) : normalize(cross(baseN, tW));
    mat3 tbnW = mat3(tW, bW, baseN);

    vec2 nXY = normTex.xy * 2.0 - 1.0;
    bool isDummyFlat = (abs(normTex.x - 0.5) < 0.015 && abs(normTex.y - 0.5) < 0.015
            && normTex.z > 0.992 && normTex.a > 0.992 && dot(specTex.rgb, vec3(1.0)) < 0.01);
    vec3 finalWorldN = baseN;
    if (dot(nXY, nXY) > 0.0008 && 0 != 2) {
        vec3 tsN = normalize(vec3(nXY * 1.0000, max(sqrt(max(1.0 - dot(nXY, nXY), 0.0)), 0.12)));
        finalWorldN = normalize(tbnW * tsN);
    } else if ((0 == 2 || (0 == 0 && isDummyFlat)) && 0.3500 > 0.001) {
        vec2 texStep = clamp(max(abs(dUvDx), abs(dUvDy)) * 0.65, vec2(1.0 / 4096.0), vec2(1.0 / 1024.0));
        vec4 sR = textureGrad(gtexture, texcoord.st + vec2(texStep.x, 0.0), dUvDx, dUvDy) * glcolor;
        vec4 sD = textureGrad(gtexture, texcoord.st + vec2(0.0, texStep.y), dUvDx, dUvDy) * glcolor;
        float lumC = dot(albedo.rgb, vec3(0.299, 0.587, 0.114));
        float lumR = dot(mix(sR.rgb, entityColor.rgb, entityColor.a), vec3(0.299, 0.587, 0.114));
        float lumD = dot(mix(sD.rgb, entityColor.rgb, entityColor.a), vec3(0.299, 0.587, 0.114));
        float gx = (abs(sR.a - albedo.a) < 0.15) ? clamp((lumC - lumR) * (0.3500 * 2.0), -0.30, 0.30) : 0.0;
        float gy = (abs(sD.a - albedo.a) < 0.15) ? clamp((lumC - lumD) * (0.3500 * 2.0), -0.30, 0.30) : 0.0;
        vec3 tsAuto = normalize(vec3(gx, gy, 1.0));
        finalWorldN = normalize(tbnW * tsAuto);
    }
    float emissive = (specTex.a < 0.996 && specTex.a > 0.002) ? specTex.a : 0.0;

    vec4 lm = texture2D(lightmap, lmcoord.st);
    gl_FragData[0] = albedo * lm;
    gl_FragData[1] = vec4(0.000000, clamp(lmcoord.s, 0.0, 1.0), clamp(lmcoord.t, 0.0, 1.0), 1.0);
    gl_FragData[2] = vec4(finalWorldN * 0.5 + 0.5, 1.0);
    gl_FragData[7] = vec4(specTex.r, specTex.g, specTex.b, emissive);
}

// =====================================================================
// GENERATED FILE (DEFAULT): shaders/gbuffers_hand.vsh
// =====================================================================
/* Generated by Ambiantica Shader Studio */
#version 330 compatibility

attribute vec4 at_tangent;
uniform mat4 gbufferModelViewInverse;

varying vec4 lmcoord;
varying vec4 texcoord;
varying vec4 glcolor;
varying vec3 worldNormal;
varying vec3 worldTangent;
varying float tangentSign;

void main() {
    texcoord = gl_TextureMatrix[0] * gl_MultiTexCoord0;
    lmcoord = gl_TextureMatrix[1] * gl_MultiTexCoord1;
    glcolor = gl_Color;
    gl_Position = ftransform();

    vec3 rawN = gl_NormalMatrix * gl_Normal;
    vec3 worldRaw = (dot(rawN, rawN) > 1e-8) ? mat3(gbufferModelViewInverse) * normalize(rawN) : vec3(0.0, 1.0, 0.0);
    worldNormal = (dot(worldRaw, worldRaw) > 1e-8) ? normalize(worldRaw) : vec3(0.0, 1.0, 0.0);
    vec3 rawT = gl_NormalMatrix * at_tangent.xyz;
    vec3 wT = (dot(rawT, rawT) > 1e-8) ? mat3(gbufferModelViewInverse) * normalize(rawT) : vec3(1.0, 0.0, 0.0);
    worldTangent = (dot(wT, wT) > 1e-8) ? normalize(wT) : vec3(1.0, 0.0, 0.0);
    tangentSign = (at_tangent.w < 0.0) ? -1.0 : 1.0;
}

// =====================================================================
// GENERATED FILE (DEFAULT): shaders/gbuffers_hand.fsh
// =====================================================================
/* Generated by Ambiantica Shader Studio */
#version 330 compatibility

/* DRAWBUFFERS:0127 */

uniform sampler2D gtexture;
uniform sampler2D lightmap;
uniform sampler2D normals;
uniform sampler2D specular;
uniform mat4 gbufferModelViewInverse;
uniform vec4 entityColor;
uniform float alphaTestRef;

varying vec4 lmcoord;
varying vec4 texcoord;
varying vec4 glcolor;
varying vec3 worldNormal;
varying vec3 worldTangent;
varying float tangentSign;


void main() {
    vec2 dUvDx = dFdx(texcoord.st);
    vec2 dUvDy = dFdy(texcoord.st);
    vec4 albedo = texture2D(gtexture, texcoord.st) * glcolor;
    if (albedo.a < alphaTestRef) discard;
    albedo.rgb = mix(albedo.rgb, entityColor.rgb, entityColor.a);

    vec4 normTex = texture2D(normals, texcoord.st);
    vec4 specTex = texture2D(specular, texcoord.st);
    vec3 baseN = (dot(worldNormal, worldNormal) > 1e-6) ? normalize(worldNormal) : vec3(0.0, 1.0, 0.0);
    vec3 rawT = worldTangent - baseN * dot(worldTangent, baseN);
    vec3 tW = (dot(rawT, rawT) > 1e-6) ? normalize(rawT)
            : normalize(cross(abs(baseN.y) < 0.9 ? vec3(0.0, 1.0, 0.0) : vec3(1.0, 0.0, 0.0), baseN));
    vec3 bRaw = cross(tW, baseN) * tangentSign;
    vec3 bW = (dot(bRaw, bRaw) > 1e-6) ? normalize(bRaw) : normalize(cross(baseN, tW));
    mat3 tbnW = mat3(tW, bW, baseN);

    vec2 nXY = normTex.xy * 2.0 - 1.0;
    bool isDummyFlat = (abs(normTex.x - 0.5) < 0.015 && abs(normTex.y - 0.5) < 0.015
            && normTex.z > 0.992 && normTex.a > 0.992 && dot(specTex.rgb, vec3(1.0)) < 0.01);
    vec3 finalWorldN = baseN;
    if (dot(nXY, nXY) > 0.0008 && 0 != 2) {
        vec3 tsN = normalize(vec3(nXY * 1.0000, max(sqrt(max(1.0 - dot(nXY, nXY), 0.0)), 0.12)));
        finalWorldN = normalize(tbnW * tsN);
    } else if ((0 == 2 || (0 == 0 && isDummyFlat)) && 0.3500 > 0.001) {
        vec2 texStep = clamp(max(abs(dUvDx), abs(dUvDy)) * 0.65, vec2(1.0 / 4096.0), vec2(1.0 / 1024.0));
        vec4 sR = textureGrad(gtexture, texcoord.st + vec2(texStep.x, 0.0), dUvDx, dUvDy) * glcolor;
        vec4 sD = textureGrad(gtexture, texcoord.st + vec2(0.0, texStep.y), dUvDx, dUvDy) * glcolor;
        float lumC = dot(albedo.rgb, vec3(0.299, 0.587, 0.114));
        float lumR = dot(mix(sR.rgb, entityColor.rgb, entityColor.a), vec3(0.299, 0.587, 0.114));
        float lumD = dot(mix(sD.rgb, entityColor.rgb, entityColor.a), vec3(0.299, 0.587, 0.114));
        float gx = (abs(sR.a - albedo.a) < 0.15) ? clamp((lumC - lumR) * (0.3500 * 2.0), -0.30, 0.30) : 0.0;
        float gy = (abs(sD.a - albedo.a) < 0.15) ? clamp((lumC - lumD) * (0.3500 * 2.0), -0.30, 0.30) : 0.0;
        vec3 tsAuto = normalize(vec3(gx, gy, 1.0));
        finalWorldN = normalize(tbnW * tsAuto);
    }
    float emissive = (specTex.a < 0.996 && specTex.a > 0.002) ? specTex.a : 0.0;

    vec4 lm = texture2D(lightmap, lmcoord.st);
    gl_FragData[0] = albedo * lm;
    gl_FragData[1] = vec4(0.027451, clamp(lmcoord.s, 0.0, 1.0), clamp(lmcoord.t, 0.0, 1.0), 1.0);
    gl_FragData[2] = vec4(finalWorldN * 0.5 + 0.5, 1.0);
    gl_FragData[7] = vec4(specTex.r, specTex.g, specTex.b, emissive);
}

// =====================================================================
// GENERATED FILE (DEFAULT): shaders/gbuffers_hand_water.vsh
// =====================================================================
/* Generated by Ambiantica Shader Studio */
#version 330 compatibility

attribute vec4 at_tangent;
uniform mat4 gbufferModelViewInverse;

varying vec4 lmcoord;
varying vec4 texcoord;
varying vec4 glcolor;
varying vec3 worldNormal;
varying vec3 worldTangent;
varying float tangentSign;

void main() {
    texcoord = gl_TextureMatrix[0] * gl_MultiTexCoord0;
    lmcoord = gl_TextureMatrix[1] * gl_MultiTexCoord1;
    glcolor = gl_Color;
    gl_Position = ftransform();

    vec3 rawN = gl_NormalMatrix * gl_Normal;
    vec3 worldRaw = (dot(rawN, rawN) > 1e-8) ? mat3(gbufferModelViewInverse) * normalize(rawN) : vec3(0.0, 1.0, 0.0);
    worldNormal = (dot(worldRaw, worldRaw) > 1e-8) ? normalize(worldRaw) : vec3(0.0, 1.0, 0.0);
    vec3 rawT = gl_NormalMatrix * at_tangent.xyz;
    vec3 wT = (dot(rawT, rawT) > 1e-8) ? mat3(gbufferModelViewInverse) * normalize(rawT) : vec3(1.0, 0.0, 0.0);
    worldTangent = (dot(wT, wT) > 1e-8) ? normalize(wT) : vec3(1.0, 0.0, 0.0);
    tangentSign = (at_tangent.w < 0.0) ? -1.0 : 1.0;
}

// =====================================================================
// GENERATED FILE (DEFAULT): shaders/gbuffers_hand_water.fsh
// =====================================================================
/* Generated by Ambiantica Shader Studio */
#version 330 compatibility

/* DRAWBUFFERS:0127 */

uniform sampler2D gtexture;
uniform sampler2D lightmap;
uniform sampler2D normals;
uniform sampler2D specular;
uniform mat4 gbufferModelViewInverse;
uniform vec4 entityColor;
uniform float alphaTestRef;

varying vec4 lmcoord;
varying vec4 texcoord;
varying vec4 glcolor;
varying vec3 worldNormal;
varying vec3 worldTangent;
varying float tangentSign;


void main() {
    vec2 dUvDx = dFdx(texcoord.st);
    vec2 dUvDy = dFdy(texcoord.st);
    vec4 albedo = texture2D(gtexture, texcoord.st) * glcolor;
    if (albedo.a < alphaTestRef) discard;
    albedo.rgb = mix(albedo.rgb, entityColor.rgb, entityColor.a);

    vec4 normTex = texture2D(normals, texcoord.st);
    vec4 specTex = texture2D(specular, texcoord.st);
    vec3 baseN = (dot(worldNormal, worldNormal) > 1e-6) ? normalize(worldNormal) : vec3(0.0, 1.0, 0.0);
    vec3 rawT = worldTangent - baseN * dot(worldTangent, baseN);
    vec3 tW = (dot(rawT, rawT) > 1e-6) ? normalize(rawT)
            : normalize(cross(abs(baseN.y) < 0.9 ? vec3(0.0, 1.0, 0.0) : vec3(1.0, 0.0, 0.0), baseN));
    vec3 bRaw = cross(tW, baseN) * tangentSign;
    vec3 bW = (dot(bRaw, bRaw) > 1e-6) ? normalize(bRaw) : normalize(cross(baseN, tW));
    mat3 tbnW = mat3(tW, bW, baseN);

    vec2 nXY = normTex.xy * 2.0 - 1.0;
    bool isDummyFlat = (abs(normTex.x - 0.5) < 0.015 && abs(normTex.y - 0.5) < 0.015
            && normTex.z > 0.992 && normTex.a > 0.992 && dot(specTex.rgb, vec3(1.0)) < 0.01);
    vec3 finalWorldN = baseN;
    if (dot(nXY, nXY) > 0.0008 && 0 != 2) {
        vec3 tsN = normalize(vec3(nXY * 1.0000, max(sqrt(max(1.0 - dot(nXY, nXY), 0.0)), 0.12)));
        finalWorldN = normalize(tbnW * tsN);
    } else if ((0 == 2 || (0 == 0 && isDummyFlat)) && 0.3500 > 0.001) {
        vec2 texStep = clamp(max(abs(dUvDx), abs(dUvDy)) * 0.65, vec2(1.0 / 4096.0), vec2(1.0 / 1024.0));
        vec4 sR = textureGrad(gtexture, texcoord.st + vec2(texStep.x, 0.0), dUvDx, dUvDy) * glcolor;
        vec4 sD = textureGrad(gtexture, texcoord.st + vec2(0.0, texStep.y), dUvDx, dUvDy) * glcolor;
        float lumC = dot(albedo.rgb, vec3(0.299, 0.587, 0.114));
        float lumR = dot(mix(sR.rgb, entityColor.rgb, entityColor.a), vec3(0.299, 0.587, 0.114));
        float lumD = dot(mix(sD.rgb, entityColor.rgb, entityColor.a), vec3(0.299, 0.587, 0.114));
        float gx = (abs(sR.a - albedo.a) < 0.15) ? clamp((lumC - lumR) * (0.3500 * 2.0), -0.30, 0.30) : 0.0;
        float gy = (abs(sD.a - albedo.a) < 0.15) ? clamp((lumC - lumD) * (0.3500 * 2.0), -0.30, 0.30) : 0.0;
        vec3 tsAuto = normalize(vec3(gx, gy, 1.0));
        finalWorldN = normalize(tbnW * tsAuto);
    }
    float emissive = (specTex.a < 0.996 && specTex.a > 0.002) ? specTex.a : 0.0;

    vec4 lm = texture2D(lightmap, lmcoord.st);
    gl_FragData[0] = albedo * lm;
    gl_FragData[1] = vec4(0.027451, clamp(lmcoord.s, 0.0, 1.0), clamp(lmcoord.t, 0.0, 1.0), 1.0);
    gl_FragData[2] = vec4(finalWorldN * 0.5 + 0.5, 1.0);
    gl_FragData[7] = vec4(specTex.r, specTex.g, specTex.b, emissive);
}

// =====================================================================
// GENERATED FILE (DEFAULT): shaders/shaders.properties
// =====================================================================
# Ambiantica Shaderpack Configuration
# Built for Iris Shaders & OptiFine
colortex1.clear=true
colortex2.clear=true
colortex7.clear=true

