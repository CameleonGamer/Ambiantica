/*
 * =====================================================================
 * Ambiantica Node GLSL Export
 * =====================================================================
 * Node Title             : Raytraced Reflections (SSR)
 * Type ID                : rt_ssr_reflections
 * Category               : LIGHTING
 * Java Source            : src/main/java/com/ambiantica/nodes/impl/RaytracedSSRNode.java
 * Requires Isolated Pass : true
 * Compile Status         : OK
 * GLSL Parse Audit       : OK (0 issues)
 * Mode Variants Tested   : 3
 *
 * INPUT PINS (5):
 *   - color | "Scene Color" | COLOR (vec4) | default = baseColor
 *   - mask | "Reflectivity Mask" | FLOAT (float) | default = 1.0
 *   - roughness | "Base Roughness" | FLOAT (float) | default = 0.18
 *   - strength | "Reflection Mix" | FLOAT (float) | default = 0.75
 *   - skyFallback | "Sky Fallback" | FLOAT (float) | default = 0.55
 *
 * OUTPUT PINS (2):
 *   - out | "Result" | COLOR (vec4) => res_ssr_n
 *   - reflection | "Reflection Layer" | COLOR (vec4) => vec4(ssr_n.rgb * ssr_n.a, 1.0)
 *
 * DEFAULT PROPERTIES:
 *   - mode = AUTO_PBR
 *
 * REQUIRED SHADER FEATURES: [GBUFFERS_TERRAIN, PBR_TEXTURES]
 * Note: Shared passthrough composite.vsh / final.vsh / final.fsh are in _STANDARD_TEMPLATES.glsl
 */

// =====================================================================
// SECTION 1: DIRECT NODE EMISSION (DEFAULT)
// =====================================================================
// --- Node Helper Functions ---
vec3 ssrViewPos(vec2 coord, float depth) {
    vec4 clip = vec4(coord * 2.0 - 1.0, depth * 2.0 - 1.0, 1.0);
    vec4 view = gbufferProjectionInverse * clip;
    return abs(view.w) > 0.0001 ? (view.xyz / view.w) : vec3(0.0, 0.0, -1.0);
}

vec4 evalGenericSSR(vec2 coord, float depth, int mode, float maskIn, float baseRough, float skyMix) {
    if (depth >= 0.999995) return vec4(0.0);
    vec4 matData = texture2D(colortex1, coord);
    float matId = matData.r * 255.0;
    // Skip water blocks (already handled by WaterSurfaceNode)
    if (abs(matId - 2.0) < 0.45) return vec4(0.0);

    vec3 encNraw = texture2D(colortex2, coord).rgb * 2.0 - 1.0;
    vec3 worldN = (dot(encNraw, encNraw) > 1e-6) ? normalize(encNraw) : vec3(0.0, 1.0, 0.0);
    vec3 vnRaw = mat3(gbufferModelView) * worldN;
    vec3 viewN = (dot(vnRaw, vnRaw) > 1e-6) ? normalize(vnRaw) : vec3(0.0, 0.0, 1.0);
    vec4 pbr = texture2D(colortex7, coord);

    float reflWeight = clamp(maskIn, 0.0, 1.0);
    float effRough = clamp(baseRough, 0.02, 0.95);
    if (mode == 0) {
        bool isIceGlass = abs(matId - 4.0) < 0.45;
        float smoothVal = max(pbr.r, isIceGlass ? 0.85 : 0.0);
        reflWeight *= max(smoothVal, step(0.15, pbr.g) * 0.55);
        effRough = mix(effRough, clamp(1.0 - smoothVal, 0.02, 0.85), step(0.05, smoothVal));
    } else if (mode == 1) {
        float upness = smoothstep(0.55, 0.88, worldN.y);
        float skyExp = smoothstep(0.55, 0.90, matData.b);
        reflWeight *= upness * skyExp;
    }
    if (reflWeight <= 0.01) return vec4(0.0);

    vec3 viewPos = ssrViewPos(coord, depth);
    vec3 viewDir = (dot(viewPos, viewPos) > 1e-6) ? normalize(viewPos) : vec3(0.0, 0.0, -1.0);
    vec3 rRaw = reflect(viewDir, viewN);
    vec3 reflDir = (dot(rRaw, rRaw) > 1e-6) ? normalize(rRaw) : viewN;
    if (dot(reflDir, viewN) < 0.02) return vec4(0.0);

    float viewDist = length(viewPos);
    float jitter = fract(sin(dot(gl_FragCoord.xy, vec2(12.9898, 78.233))) * 43758.5453) - 0.5;
    vec3 marchPos = viewPos + viewN * (0.04 + viewDist * 0.003);
    float stepLen = clamp(viewDist * 0.032, 0.20, 1.8);
    bool hit = false;
    vec2 hitUV = vec2(0.0);
    vec3 prevPos = marchPos;

    for (int i = 0; i < 24; i++) {
        prevPos = marchPos;
        marchPos += reflDir * stepLen * (1.0 + float(i) * 0.06 + jitter * effRough * 0.35);
        if (marchPos.z > -max(near, 0.05)) break;

        vec4 proj = gbufferProjection * vec4(marchPos, 1.0);
        if (abs(proj.w) < 0.0001) break;
        vec2 testUV = (proj.xy / proj.w) * 0.5 + 0.5;
        if (testUV.x <= 0.003 || testUV.x >= 0.997 || testUV.y <= 0.003 || testUV.y >= 0.997) break;

        float sDepth = texture2D(depthtex0, testUV).r;
        if (sDepth < 0.999995) {
            vec3 sPos = ssrViewPos(testUV, sDepth);
            float diffZ = sPos.z - marchPos.z;
            float thick = max(stepLen * 2.0, 0.55 + viewDist * 0.04);
            if (diffZ > 0.0 && diffZ < thick) {
                vec3 lo = prevPos;
                vec3 hi = marchPos;
                for (int b = 0; b < 4; b++) {
                    vec3 mid = 0.5 * (lo + hi);
                    vec4 mp = gbufferProjection * vec4(mid, 1.0);
                    vec2 muv = (mp.xy / max(abs(mp.w), 0.0001)) * 0.5 + 0.5;
                    float md = texture2D(depthtex0, muv).r;
                    vec3 ms = ssrViewPos(muv, md);
                    if (md < 0.999995 && (ms.z - mid.z) > 0.0) { hi = mid; hitUV = muv; }
                    else lo = mid;
                }
                hit = (hitUV.x > 0.003 && hitUV.x < 0.997 && hitUV.y > 0.003 && hitUV.y < 0.997);
                break;
            }
        }
    }

    float fresnel = clamp(0.05 + 0.95 * pow(clamp(1.0 - max(dot(viewN, -viewDir), 0.0), 0.0001, 1.0), 4.0), 0.0, 1.0);
    vec3 wReflRaw = mat3(gbufferModelViewInverse) * reflDir;
    vec3 wRefl = (dot(wReflRaw, wReflRaw) > 1e-6) ? normalize(wReflRaw) : vec3(0.0, 1.0, 0.0);
    vec3 skyCol = mix(vec3(0.45, 0.65, 0.92), vec3(0.14, 0.34, 0.72), clamp(wRefl.y, 0.0, 1.0));
    vec3 reflRgb = skyCol * skyMix * matData.b;
    float alpha = fresnel * reflWeight * skyMix * matData.b;
    if (hit) {
        vec2 edgeFadeV = smoothstep(0.0, 0.08, hitUV) * (1.0 - smoothstep(0.92, 1.0, hitUV));
        float edgeFade = edgeFadeV.x * edgeFadeV.y;
        vec3 sceneHit = texture2D(colortex0, hitUV).rgb;
        reflRgb = mix(reflRgb, sceneHit, edgeFade);
        alpha = max(alpha, fresnel * reflWeight * edgeFade);
    }
    return vec4(reflRgb, clamp(alpha * (1.0 - effRough * 0.65), 0.0, 0.95));
}

// --- Node Statements (inside main()) ---
vec4 ssr_n = evalGenericSSR(uv, rawDepth, 0, 1.0, 0.18, 0.55);
vec4 res_ssr_n = vec4(mix((baseColor).rgb, ssr_n.rgb, clamp(ssr_n.a * 0.75, 0.0, 0.95)), (baseColor).a);

// --- Output Pin Expressions ---
// out out (vec4) = res_ssr_n
// out reflection (vec4) = vec4(ssr_n.rgb * ssr_n.a, 1.0)

// =====================================================================
// GENERATED FILE (DEFAULT): shaders/composite.fsh
// =====================================================================
/*
 * Generated by Ambiantica Shader Studio for Iris / Minecraft
 * Shader: Node_rt_ssr_reflections (Pass 1/1)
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

varying vec4 texcoord;

// --- Helper Functions ---
vec3 ssrViewPos(vec2 coord, float depth) {
    vec4 clip = vec4(coord * 2.0 - 1.0, depth * 2.0 - 1.0, 1.0);
    vec4 view = gbufferProjectionInverse * clip;
    return abs(view.w) > 0.0001 ? (view.xyz / view.w) : vec3(0.0, 0.0, -1.0);
}


vec4 evalGenericSSR(vec2 coord, float depth, int mode, float maskIn, float baseRough, float skyMix) {
    if (depth >= 0.999995) return vec4(0.0);
    vec4 matData = texture2D(colortex1, coord);
    float matId = matData.r * 255.0;
    // Skip water blocks (already handled by WaterSurfaceNode)
    if (abs(matId - 2.0) < 0.45) return vec4(0.0);

    vec3 encNraw = texture2D(colortex2, coord).rgb * 2.0 - 1.0;
    vec3 worldN = (dot(encNraw, encNraw) > 1e-6) ? normalize(encNraw) : vec3(0.0, 1.0, 0.0);
    vec3 vnRaw = mat3(gbufferModelView) * worldN;
    vec3 viewN = (dot(vnRaw, vnRaw) > 1e-6) ? normalize(vnRaw) : vec3(0.0, 0.0, 1.0);
    vec4 pbr = texture2D(colortex7, coord);

    float reflWeight = clamp(maskIn, 0.0, 1.0);
    float effRough = clamp(baseRough, 0.02, 0.95);
    if (mode == 0) {
        bool isIceGlass = abs(matId - 4.0) < 0.45;
        float smoothVal = max(pbr.r, isIceGlass ? 0.85 : 0.0);
        reflWeight *= max(smoothVal, step(0.15, pbr.g) * 0.55);
        effRough = mix(effRough, clamp(1.0 - smoothVal, 0.02, 0.85), step(0.05, smoothVal));
    } else if (mode == 1) {
        float upness = smoothstep(0.55, 0.88, worldN.y);
        float skyExp = smoothstep(0.55, 0.90, matData.b);
        reflWeight *= upness * skyExp;
    }
    if (reflWeight <= 0.01) return vec4(0.0);

    vec3 viewPos = ssrViewPos(coord, depth);
    vec3 viewDir = (dot(viewPos, viewPos) > 1e-6) ? normalize(viewPos) : vec3(0.0, 0.0, -1.0);
    vec3 rRaw = reflect(viewDir, viewN);
    vec3 reflDir = (dot(rRaw, rRaw) > 1e-6) ? normalize(rRaw) : viewN;
    if (dot(reflDir, viewN) < 0.02) return vec4(0.0);

    float viewDist = length(viewPos);
    float jitter = fract(sin(dot(gl_FragCoord.xy, vec2(12.9898, 78.233))) * 43758.5453) - 0.5;
    vec3 marchPos = viewPos + viewN * (0.04 + viewDist * 0.003);
    float stepLen = clamp(viewDist * 0.032, 0.20, 1.8);
    bool hit = false;
    vec2 hitUV = vec2(0.0);
    vec3 prevPos = marchPos;

    for (int i = 0; i < 24; i++) {
        prevPos = marchPos;
        marchPos += reflDir * stepLen * (1.0 + float(i) * 0.06 + jitter * effRough * 0.35);
        if (marchPos.z > -max(near, 0.05)) break;

        vec4 proj = gbufferProjection * vec4(marchPos, 1.0);
        if (abs(proj.w) < 0.0001) break;
        vec2 testUV = (proj.xy / proj.w) * 0.5 + 0.5;
        if (testUV.x <= 0.003 || testUV.x >= 0.997 || testUV.y <= 0.003 || testUV.y >= 0.997) break;

        float sDepth = texture2D(depthtex0, testUV).r;
        if (sDepth < 0.999995) {
            vec3 sPos = ssrViewPos(testUV, sDepth);
            float diffZ = sPos.z - marchPos.z;
            float thick = max(stepLen * 2.0, 0.55 + viewDist * 0.04);
            if (diffZ > 0.0 && diffZ < thick) {
                vec3 lo = prevPos;
                vec3 hi = marchPos;
                for (int b = 0; b < 4; b++) {
                    vec3 mid = 0.5 * (lo + hi);
                    vec4 mp = gbufferProjection * vec4(mid, 1.0);
                    vec2 muv = (mp.xy / max(abs(mp.w), 0.0001)) * 0.5 + 0.5;
                    float md = texture2D(depthtex0, muv).r;
                    vec3 ms = ssrViewPos(muv, md);
                    if (md < 0.999995 && (ms.z - mid.z) > 0.0) { hi = mid; hitUV = muv; }
                    else lo = mid;
                }
                hit = (hitUV.x > 0.003 && hitUV.x < 0.997 && hitUV.y > 0.003 && hitUV.y < 0.997);
                break;
            }
        }
    }

    float fresnel = clamp(0.05 + 0.95 * pow(clamp(1.0 - max(dot(viewN, -viewDir), 0.0), 0.0001, 1.0), 4.0), 0.0, 1.0);
    vec3 wReflRaw = mat3(gbufferModelViewInverse) * reflDir;
    vec3 wRefl = (dot(wReflRaw, wReflRaw) > 1e-6) ? normalize(wReflRaw) : vec3(0.0, 1.0, 0.0);
    vec3 skyCol = mix(vec3(0.45, 0.65, 0.92), vec3(0.14, 0.34, 0.72), clamp(wRefl.y, 0.0, 1.0));
    vec3 reflRgb = skyCol * skyMix * matData.b;
    float alpha = fresnel * reflWeight * skyMix * matData.b;
    if (hit) {
        vec2 edgeFadeV = smoothstep(0.0, 0.08, hitUV) * (1.0 - smoothstep(0.92, 1.0, hitUV));
        float edgeFade = edgeFadeV.x * edgeFadeV.y;
        vec3 sceneHit = texture2D(colortex0, hitUV).rgb;
        reflRgb = mix(reflRgb, sceneHit, edgeFade);
        alpha = max(alpha, fresnel * reflWeight * edgeFade);
    }
    return vec4(reflRgb, clamp(alpha * (1.0 - effRough * 0.65), 0.0, 0.95));
}


void main() {
    vec2 uv = texcoord.st;
    vec4 baseColor = texture2D(colortex0, uv);
    float rawDepth = texture2D(depthtex0, uv).r;

    // --- Node Evaluations ---
    vec4 tex_tex = texture2D(colortex0, uv);
    vec4 ssr_n = evalGenericSSR(uv, rawDepth, 0, 1.0, 0.18, 0.55);
    vec4 res_ssr_n = vec4(mix((tex_tex).rgb, ssr_n.rgb, clamp(ssr_n.a * 0.75, 0.0, 0.95)), (tex_tex).a);

    // --- Pass Output ---
    gl_FragData[0] = res_ssr_n;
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

// =====================================================================
// SECTION 3: SELECTOR / MODE VARIANTS (2)
// =====================================================================

// ---------------------------------------------------------------------
// VARIANT: mode = WET_GROUND
// ---------------------------------------------------------------------
vec4 ssr_n = evalGenericSSR(uv, rawDepth, 1, 1.0, 0.18, 0.55);
vec4 res_ssr_n = vec4(mix((baseColor).rgb, ssr_n.rgb, clamp(ssr_n.a * 0.75, 0.0, 0.95)), (baseColor).a);
// out out = res_ssr_n
// out reflection = vec4(ssr_n.rgb * ssr_n.a, 1.0)

// ---------------------------------------------------------------------
// VARIANT: mode = MIRROR_MASK
// ---------------------------------------------------------------------
vec4 ssr_n = evalGenericSSR(uv, rawDepth, 2, 1.0, 0.18, 0.55);
vec4 res_ssr_n = vec4(mix((baseColor).rgb, ssr_n.rgb, clamp(ssr_n.a * 0.75, 0.0, 0.95)), (baseColor).a);
// out out = res_ssr_n
// out reflection = vec4(ssr_n.rgb * ssr_n.a, 1.0)

