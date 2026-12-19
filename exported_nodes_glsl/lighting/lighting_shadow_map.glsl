/*
 * =====================================================================
 * Ambiantica Node GLSL Export
 * =====================================================================
 * Node Title             : Realtime Sun Shadows
 * Type ID                : lighting_shadow_map
 * Category               : LIGHTING
 * Java Source            : src/main/java/com/ambiantica/nodes/impl/ShadowLightNode.java
 * Requires Isolated Pass : false
 * Compile Status         : OK
 * GLSL Parse Audit       : OK (0 issues)
 * Mode Variants Tested   : 0
 *
 * INPUT PINS (5):
 *   - color | "Scene Color" | COLOR (vec4) | default = baseColor
 *   - shadowColor | "Shadow Tint" | COLOR (vec4) | default = vec4(0.32, 0.38, 0.52, 1.0)
 *   - strength | "Shadow Darkness" | FLOAT (float) | default = 0.70
 *   - softness | "PCF Softness" | FLOAT (float) | default = 1.5
 *   - sunBoost | "Sunlit Brightness" | FLOAT (float) | default = 1.15
 *
 * OUTPUT PINS (2):
 *   - out | "Result" | COLOR (vec4) => res_shad_n
 *   - shadowFactor | "Lit Factor (0..1)" | FLOAT (float) => shad_n
 *
 * DEFAULT PROPERTIES:
 *   (none)
 *
 * REQUIRED SHADER FEATURES: [GBUFFERS_TERRAIN, SHADOW_MAP]
 * Note: Shared passthrough composite.vsh / final.vsh / final.fsh are in _STANDARD_TEMPLATES.glsl
 */

// =====================================================================
// SECTION 1: DIRECT NODE EMISSION (DEFAULT)
// =====================================================================
// --- Node-Requested Uniforms ---
uniform sampler2D shadowtex1;
uniform vec3 shadowLightPosition;
uniform mat4 shadowProjection;
uniform mat4 shadowModelView;

// --- Node Helper Functions ---
float sampleRealtimeShadows(vec2 coord, float depth, float softness) {
    if (depth >= 0.999995) return 1.0;
    vec4 clip = vec4(coord * 2.0 - 1.0, depth * 2.0 - 1.0, 1.0);
    vec4 view = gbufferProjectionInverse * clip;
    vec3 viewPos = abs(view.w) > 0.0001 ? (view.xyz / view.w) : vec3(0.0);
    vec4 feetPos = gbufferModelViewInverse * vec4(viewPos, 1.0);
    float dist = length(feetPos.xyz);
    if (dist >= 120.0) return 1.0;

    vec4 matData = texture2D(colortex1, coord);
    float matId = matData.r * 255.0;
    bool isLeaf = abs(matId - 1.0) < 0.45;
    bool isPlant = abs(matId - 5.0) < 0.45;

    vec3 encNraw = texture2D(colortex2, coord).rgb * 2.0 - 1.0;
    vec3 worldN = (dot(encNraw, encNraw) > 1e-6) ? normalize(encNraw) : vec3(0.0, 1.0, 0.0);
    vec3 lightDirW = (dot(shadowLightPosition, shadowLightPosition) > 0.0001)
            ? normalize(mat3(gbufferModelViewInverse) * shadowLightPosition)
            : vec3(0.0, 1.0, 0.0);
    float NdotL = max(dot(worldN, lightDirW), 0.0);
    vec3 plantBiasDir = normalize(lightDirW * 0.8 + vec3(0.0, 0.4, 0.0));
    vec3 biasDir = isPlant ? plantBiasDir : (isLeaf ? normalize(mix(worldN, lightDirW, 0.65)) : worldN);
    float biasAmt = isPlant ? (0.06 + dist * 0.002) : (0.025 + dist * 0.002);
    vec3 biasedFeet = feetPos.xyz + biasDir * biasAmt;

    vec4 shadowClip = shadowProjection * (shadowModelView * vec4(biasedFeet, 1.0));
    vec3 shadowNDC = abs(shadowClip.w) > 0.0001 ? (shadowClip.xyz / shadowClip.w) : vec3(0.0);
    float sDist = length(shadowNDC.xy);
    float distort = mix(1.0, max(sDist, 0.0001), 0.85);
    shadowNDC.xy /= distort;
    vec3 shadowCoord = shadowNDC * 0.5 + 0.5;
    if (shadowCoord.x < 0.001 || shadowCoord.x > 0.999 || shadowCoord.y < 0.001 || shadowCoord.y > 0.999 || shadowCoord.z >= 1.0) {
        return 1.0;
    }

    float biasScale = clamp(distort, 0.18, 1.25);
    float bias = (isPlant || isLeaf)
            ? (0.0005 * biasScale)
            : ((0.0003 + 0.0016 * (1.0 - NdotL)) * biasScale);
    float lit = 0.0;
    float texel = max(softness, 0.25) / 2048.0;
    for (int x = -1; x <= 1; x++) {
        for (int y = -1; y <= 1; y++) {
            vec2 suv = clamp(shadowCoord.xy + vec2(float(x), float(y)) * texel, vec2(0.0005), vec2(0.9995));
            float sd = texture2D(shadowtex1, suv).r;
            lit += step(shadowCoord.z - bias, sd);
        }
    }
    // Keep grass/vines double-sided (no X-quad half-black NdotL cutoff) and soften leaves
    float normalLit = isPlant ? 1.0
            : (isLeaf ? mix(smoothstep(0.0, 0.15, NdotL), 0.72 + 0.28 * NdotL, 0.75) : smoothstep(0.0, 0.15, NdotL));
    lit = min(lit / 9.0, normalLit);
    float fade = smoothstep(95.0, 120.0, dist);
    return mix(lit, 1.0, fade);
}

// --- Node Statements (inside main()) ---
float shad_n_raw = sampleRealtimeShadows(uv, rawDepth, 1.5);
float shad_n = mix(shad_n_raw, 0.7, rainStrength * 0.7);
float shad_n_isSurf = step(rawDepth, 0.999995);
vec3 shad_n_shaded = mix((baseColor).rgb * (vec4(0.32, 0.38, 0.52, 1.0)).rgb, (baseColor).rgb * (1.15), shad_n);
vec3 shad_n_blended = mix((baseColor).rgb, shad_n_shaded, clamp(0.70, 0.0, 1.0) * shad_n_isSurf);
vec4 res_shad_n = vec4(shad_n_blended, (baseColor).a);

// --- Output Pin Expressions ---
// out out (vec4) = res_shad_n
// out shadowFactor (float) = shad_n

// =====================================================================
// GENERATED FILE (DEFAULT): shaders/composite.fsh
// =====================================================================
/*
 * Generated by Ambiantica Shader Studio for Iris / Minecraft
 * Shader: Node_lighting_shadow_map (Pass 1/1)
 */

#version 330 compatibility

/* DRAWBUFFERS:0 */

const bool colortex1Clear = true;
const vec4 colortex1ClearColor = vec4(0.0, 0.0, 0.0, 0.0);
const bool colortex2Clear = true;
const vec4 colortex2ClearColor = vec4(0.5, 1.0, 0.5, 1.0);
const int shadowMapResolution = 2048;
const float shadowDistance = 128.0;

// --- Iris / Minecraft Standard Uniforms ---
uniform sampler2D colortex0;
uniform sampler2D colortex1;
uniform sampler2D colortex2;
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
uniform sampler2D shadowtex1;
uniform vec3 shadowLightPosition;
uniform mat4 shadowProjection;
uniform mat4 shadowModelView;

varying vec4 texcoord;

// --- Helper Functions ---
float sampleRealtimeShadows(vec2 coord, float depth, float softness) {
    if (depth >= 0.999995) return 1.0;
    vec4 clip = vec4(coord * 2.0 - 1.0, depth * 2.0 - 1.0, 1.0);
    vec4 view = gbufferProjectionInverse * clip;
    vec3 viewPos = abs(view.w) > 0.0001 ? (view.xyz / view.w) : vec3(0.0);
    vec4 feetPos = gbufferModelViewInverse * vec4(viewPos, 1.0);
    float dist = length(feetPos.xyz);
    if (dist >= 120.0) return 1.0;

    vec4 matData = texture2D(colortex1, coord);
    float matId = matData.r * 255.0;
    bool isLeaf = abs(matId - 1.0) < 0.45;
    bool isPlant = abs(matId - 5.0) < 0.45;

    vec3 encNraw = texture2D(colortex2, coord).rgb * 2.0 - 1.0;
    vec3 worldN = (dot(encNraw, encNraw) > 1e-6) ? normalize(encNraw) : vec3(0.0, 1.0, 0.0);
    vec3 lightDirW = (dot(shadowLightPosition, shadowLightPosition) > 0.0001)
            ? normalize(mat3(gbufferModelViewInverse) * shadowLightPosition)
            : vec3(0.0, 1.0, 0.0);
    float NdotL = max(dot(worldN, lightDirW), 0.0);
    vec3 plantBiasDir = normalize(lightDirW * 0.8 + vec3(0.0, 0.4, 0.0));
    vec3 biasDir = isPlant ? plantBiasDir : (isLeaf ? normalize(mix(worldN, lightDirW, 0.65)) : worldN);
    float biasAmt = isPlant ? (0.06 + dist * 0.002) : (0.025 + dist * 0.002);
    vec3 biasedFeet = feetPos.xyz + biasDir * biasAmt;

    vec4 shadowClip = shadowProjection * (shadowModelView * vec4(biasedFeet, 1.0));
    vec3 shadowNDC = abs(shadowClip.w) > 0.0001 ? (shadowClip.xyz / shadowClip.w) : vec3(0.0);
    float sDist = length(shadowNDC.xy);
    float distort = mix(1.0, max(sDist, 0.0001), 0.85);
    shadowNDC.xy /= distort;
    vec3 shadowCoord = shadowNDC * 0.5 + 0.5;
    if (shadowCoord.x < 0.001 || shadowCoord.x > 0.999 || shadowCoord.y < 0.001 || shadowCoord.y > 0.999 || shadowCoord.z >= 1.0) {
        return 1.0;
    }

    float biasScale = clamp(distort, 0.18, 1.25);
    float bias = (isPlant || isLeaf)
            ? (0.0005 * biasScale)
            : ((0.0003 + 0.0016 * (1.0 - NdotL)) * biasScale);
    float lit = 0.0;
    float texel = max(softness, 0.25) / 2048.0;
    for (int x = -1; x <= 1; x++) {
        for (int y = -1; y <= 1; y++) {
            vec2 suv = clamp(shadowCoord.xy + vec2(float(x), float(y)) * texel, vec2(0.0005), vec2(0.9995));
            float sd = texture2D(shadowtex1, suv).r;
            lit += step(shadowCoord.z - bias, sd);
        }
    }
    // Keep grass/vines double-sided (no X-quad half-black NdotL cutoff) and soften leaves
    float normalLit = isPlant ? 1.0
            : (isLeaf ? mix(smoothstep(0.0, 0.15, NdotL), 0.72 + 0.28 * NdotL, 0.75) : smoothstep(0.0, 0.15, NdotL));
    lit = min(lit / 9.0, normalLit);
    float fade = smoothstep(95.0, 120.0, dist);
    return mix(lit, 1.0, fade);
}


void main() {
    vec2 uv = texcoord.st;
    vec4 baseColor = texture2D(colortex0, uv);
    float rawDepth = texture2D(depthtex0, uv).r;

    // --- Node Evaluations ---
    vec4 tex_tex = texture2D(colortex0, uv);
    float shad_n_raw = sampleRealtimeShadows(uv, rawDepth, 1.5);
    float shad_n = mix(shad_n_raw, 0.7, rainStrength * 0.7);
    float shad_n_isSurf = step(rawDepth, 0.999995);
    vec3 shad_n_shaded = mix((tex_tex).rgb * (vec4(0.32, 0.38, 0.52, 1.0)).rgb, (tex_tex).rgb * (1.15), shad_n);
    vec3 shad_n_blended = mix((tex_tex).rgb, shad_n_shaded, clamp(0.70, 0.0, 1.0) * shad_n_isSurf);
    vec4 res_shad_n = vec4(shad_n_blended, (tex_tex).a);

    // --- Pass Output ---
    gl_FragData[0] = res_shad_n;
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

// =====================================================================
// GENERATED FILE (DEFAULT): shaders/gbuffers_terrain.fsh
// =====================================================================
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

// =====================================================================
// GENERATED FILE (DEFAULT): shaders/gbuffers_entities.vsh
// =====================================================================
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

// =====================================================================
// GENERATED FILE (DEFAULT): shaders/gbuffers_entities.fsh
// =====================================================================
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

// =====================================================================
// GENERATED FILE (DEFAULT): shaders/gbuffers_hand.vsh
// =====================================================================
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

// =====================================================================
// GENERATED FILE (DEFAULT): shaders/gbuffers_hand.fsh
// =====================================================================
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

// =====================================================================
// GENERATED FILE (DEFAULT): shaders/gbuffers_hand_water.vsh
// =====================================================================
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

// =====================================================================
// GENERATED FILE (DEFAULT): shaders/gbuffers_hand_water.fsh
// =====================================================================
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

// =====================================================================
// GENERATED FILE (DEFAULT): shaders/shadow.vsh
// =====================================================================
/* Generated by Ambiantica Shader Studio */
#version 330 compatibility

attribute vec4 mc_Entity;
attribute vec2 mc_midTexCoord;

uniform float frameTimeCounter;
uniform vec3 cameraPosition;
uniform mat4 shadowModelView;
uniform mat4 shadowModelViewInverse;

varying vec4 texcoord;
varying vec4 glcolor;
varying float isCutoutFoliage;

void main() {
    texcoord = gl_TextureMatrix[0] * gl_MultiTexCoord0;
    glcolor = gl_Color;
    isCutoutFoliage = (abs(mc_Entity.x - 10001.0) < 0.5 || abs(mc_Entity.x - 10002.0) < 0.5) ? 1.0 : 0.0;

    vec4 viewPos = gl_ModelViewMatrix * gl_Vertex;
    vec4 sClip = gl_ProjectionMatrix * viewPos;
    float sDist = length(sClip.xy);
    sClip.xy /= mix(1.0, max(sDist, 0.0001), 0.85);
    gl_Position = sClip;
}

// =====================================================================
// GENERATED FILE (DEFAULT): shaders/shadow.fsh
// =====================================================================
/* Generated by Ambiantica Shader Studio */
#version 330 compatibility

uniform sampler2D gtexture;
uniform float alphaTestRef;

varying vec4 texcoord;
varying vec4 glcolor;
varying float isCutoutFoliage;

void main() {
    // Sample mip-0 explicitly so 16x16 cutout holes inside tree leaves are never blurred shut,
    // while allowing translucent stained glass (non-foliage alpha < 0.45) to write into shadowcolor0.
    vec4 albedo = textureGrad(gtexture, texcoord.st, vec2(0.0), vec2(0.0)) * glcolor;
    float cutThresh = (isCutoutFoliage > 0.5) ? max(alphaTestRef, 0.45) : max(alphaTestRef, 0.02);
    if (albedo.a < cutThresh) discard;
    gl_FragData[0] = albedo;
}

// =====================================================================
// GENERATED FILE (DEFAULT): shaders/shaders.properties
// =====================================================================
# Ambiantica Shaderpack Configuration
# Built for Iris Shaders & OptiFine
colortex1.clear=true
colortex2.clear=true

