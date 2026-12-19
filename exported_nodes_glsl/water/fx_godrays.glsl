/*
 * =====================================================================
 * Ambiantica Node GLSL Export
 * =====================================================================
 * Node Title             : Volumetric Godrays
 * Type ID                : fx_godrays
 * Category               : WATER
 * Java Source            : src/main/java/com/ambiantica/nodes/impl/GodraysNode.java
 * Requires Isolated Pass : false
 * Compile Status         : OK
 * GLSL Parse Audit       : OK (0 issues)
 * Mode Variants Tested   : 2
 *
 * INPUT PINS (5):
 *   - color | "Scene Color" | COLOR (vec4) | default = baseColor
 *   - rayColor | "Ray Tint" | COLOR (vec4) | default = vec4(0.45, 0.88, 1.0, 1.0)
 *   - intensity | "Intensity" | FLOAT (float) | default = 0.85
 *   - maxDistance | "Max Distance (M)" | FLOAT (float) | default = 42.0
 *   - waveStrength | "Streak Shimmer" | FLOAT (float) | default = 0.55
 *
 * OUTPUT PINS (2):
 *   - out | "Result" | COLOR (vec4) => res_gr_n
 *   - rayFactor | "Godray Mask (0..1)" | FLOAT (float) => gr_n
 *
 * DEFAULT PROPERTIES:
 *   - mode = UNDERWATER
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
uniform int isEyeInWater;

// --- Node Helper Functions ---
float evalVolumetricGodrays(vec2 coord, float rawD, float maxDist, float waveStr, float underwaterOnly) {
    if (underwaterOnly > 0.5 && isEyeInWater != 1) return 0.0;

    vec3 sunDirV = (dot(sunPosition, sunPosition) > 0.0001) ? normalize(sunPosition) : vec3(0.0, 1.0, 0.0);
    vec3 upDirV = (dot(upPosition, upPosition) > 0.0001) ? normalize(upPosition) : vec3(0.0, 1.0, 0.0);
    float sunElev = dot(sunDirV, upDirV);
    float dayFactor = smoothstep(-0.08, 0.18, sunElev) * (1.0 - rainStrength * 0.72);
    if (dayFactor <= 0.001) return 0.0;

    float clampedD = min(rawD, 0.99999);
    vec4 clip = vec4(coord * 2.0 - 1.0, clampedD * 2.0 - 1.0, 1.0);
    vec4 viewP = gbufferProjectionInverse * clip;
    vec3 viewPos = abs(viewP.w) > 0.0001 ? (viewP.xyz / viewP.w) : vec3(0.0, 0.0, -maxDist);
    float lenV = length(viewPos);
    vec3 viewDir = (lenV > 0.0001) ? (viewPos / lenV) : vec3(0.0, 0.0, -1.0);
    float effMax = max(maxDist, 4.0);
    float rayLen = (rawD >= 0.999995) ? effMax : min(lenV, effMax);
    if (rayLen <= 0.05) return 0.0;

    vec3 feetStart = (gbufferModelViewInverse * vec4(0.0, 0.0, 0.0, 1.0)).xyz;
    vec3 feetEnd = (gbufferModelViewInverse * vec4(viewDir * rayLen, 1.0)).xyz;

    vec4 sClip0 = shadowProjection * (shadowModelView * vec4(feetStart, 1.0));
    vec4 sClip1 = shadowProjection * (shadowModelView * vec4(feetEnd, 1.0));
    vec3 sNdc0 = abs(sClip0.w) > 0.0001 ? (sClip0.xyz / sClip0.w) : vec3(0.0);
    vec3 sNdc1 = abs(sClip1.w) > 0.0001 ? (sClip1.xyz / sClip1.w) : vec3(0.0);

    vec3 rawSunW = mat3(gbufferModelViewInverse) * sunDirV;
    vec3 sunDirW = (dot(rawSunW, rawSunW) > 0.0001) ? normalize(rawSunW) : vec3(0.0, 1.0, 0.0);
    vec2 sunSlope = sunDirW.xz / max(abs(sunDirW.y), 0.25);

    vec2 px = coord * vec2(max(viewWidth, 1.0), max(viewHeight, 1.0));
    float dither = fract(52.9829189 * fract(dot(px, vec2(0.06711056, 0.00583715))));

    const int GR_STEPS = 14;
    float accum = 0.0;
    float wSum = 0.0;
    float ws = clamp(waveStr, 0.0, 1.5);
    float tTime = frameTimeCounter;

    for (int i = 0; i < GR_STEPS; i++) {
        float t = (float(i) + dither) / float(GR_STEPS);
        vec3 sNdc = mix(sNdc0, sNdc1, t);
        sNdc.xy /= mix(1.0, max(length(sNdc.xy), 0.0001), 0.85);
        vec3 sCoord = sNdc * 0.5 + 0.5;
        float stepDist = t * rayLen;
        float distAtten = exp(-stepDist * 0.022);
        wSum += distAtten;

        if (sCoord.x > 0.001 && sCoord.x < 0.999 && sCoord.y > 0.001 && sCoord.y < 0.999 && sCoord.z < 1.0) {
            float sd = texture2D(shadowtex1, sCoord.xy).r;
            float lit = step(sCoord.z - 0.0025, sd);
            if (lit > 0.5) {
                float streak = 1.0;
                if (ws > 0.005) {
                    vec3 sampleFeet = mix(feetStart, feetEnd, t);
                    vec2 rayXZ = sampleFeet.xz + cameraPosition.xz - sunSlope * sampleFeet.y;
                    float rip = 0.5 + 0.5 * sin(rayXZ.x * 1.15 + tTime * 1.35 + sin(rayXZ.y * 0.90 - tTime * 0.95))
                                          * cos(rayXZ.y * 1.25 - tTime * 1.15);
                    float waveBlend = clamp(ws, 0.0, 1.0) + max(0.0, ws - 1.0) * 0.4;
                    streak = mix(1.0, mix(0.32, 1.72, rip), clamp(waveBlend, 0.0, 1.25));
                }
                accum += lit * distAtten * streak;
            }
        }
    }

    float shaftNorm = (wSum > 0.0001) ? (accum / wSum) : 0.0;
    float depthBuild = smoothstep(0.5, max(effMax * 0.42, 4.0), rayLen);
    float sunAlign = pow(max(dot(viewDir, sunDirV), 0.0001), 4.0);
    float phase = 0.42 + 0.58 * sunAlign;
    return clamp(shaftNorm * depthBuild * dayFactor * phase, 0.0, 1.25);
}

// --- Node Statements (inside main()) ---
float gr_n = evalVolumetricGodrays(uv, rawDepth, 42.0, 0.55, 1.0);
vec4 res_gr_n = vec4((baseColor).rgb + (vec4(0.45, 0.88, 1.0, 1.0)).rgb * (gr_n * max(0.85, 0.0)), (baseColor).a);

// --- Output Pin Expressions ---
// out out (vec4) = res_gr_n
// out rayFactor (float) = gr_n

// =====================================================================
// GENERATED FILE (DEFAULT): shaders/composite.fsh
// =====================================================================
/*
 * Generated by Ambiantica Shader Studio for Iris / Minecraft
 * Shader: Node_fx_godrays (Pass 1/1)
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
uniform int isEyeInWater;

varying vec4 texcoord;

// --- Helper Functions ---
float evalVolumetricGodrays(vec2 coord, float rawD, float maxDist, float waveStr, float underwaterOnly) {
    if (underwaterOnly > 0.5 && isEyeInWater != 1) return 0.0;

    vec3 sunDirV = (dot(sunPosition, sunPosition) > 0.0001) ? normalize(sunPosition) : vec3(0.0, 1.0, 0.0);
    vec3 upDirV = (dot(upPosition, upPosition) > 0.0001) ? normalize(upPosition) : vec3(0.0, 1.0, 0.0);
    float sunElev = dot(sunDirV, upDirV);
    float dayFactor = smoothstep(-0.08, 0.18, sunElev) * (1.0 - rainStrength * 0.72);
    if (dayFactor <= 0.001) return 0.0;

    float clampedD = min(rawD, 0.99999);
    vec4 clip = vec4(coord * 2.0 - 1.0, clampedD * 2.0 - 1.0, 1.0);
    vec4 viewP = gbufferProjectionInverse * clip;
    vec3 viewPos = abs(viewP.w) > 0.0001 ? (viewP.xyz / viewP.w) : vec3(0.0, 0.0, -maxDist);
    float lenV = length(viewPos);
    vec3 viewDir = (lenV > 0.0001) ? (viewPos / lenV) : vec3(0.0, 0.0, -1.0);
    float effMax = max(maxDist, 4.0);
    float rayLen = (rawD >= 0.999995) ? effMax : min(lenV, effMax);
    if (rayLen <= 0.05) return 0.0;

    vec3 feetStart = (gbufferModelViewInverse * vec4(0.0, 0.0, 0.0, 1.0)).xyz;
    vec3 feetEnd = (gbufferModelViewInverse * vec4(viewDir * rayLen, 1.0)).xyz;

    vec4 sClip0 = shadowProjection * (shadowModelView * vec4(feetStart, 1.0));
    vec4 sClip1 = shadowProjection * (shadowModelView * vec4(feetEnd, 1.0));
    vec3 sNdc0 = abs(sClip0.w) > 0.0001 ? (sClip0.xyz / sClip0.w) : vec3(0.0);
    vec3 sNdc1 = abs(sClip1.w) > 0.0001 ? (sClip1.xyz / sClip1.w) : vec3(0.0);

    vec3 rawSunW = mat3(gbufferModelViewInverse) * sunDirV;
    vec3 sunDirW = (dot(rawSunW, rawSunW) > 0.0001) ? normalize(rawSunW) : vec3(0.0, 1.0, 0.0);
    vec2 sunSlope = sunDirW.xz / max(abs(sunDirW.y), 0.25);

    vec2 px = coord * vec2(max(viewWidth, 1.0), max(viewHeight, 1.0));
    float dither = fract(52.9829189 * fract(dot(px, vec2(0.06711056, 0.00583715))));

    const int GR_STEPS = 14;
    float accum = 0.0;
    float wSum = 0.0;
    float ws = clamp(waveStr, 0.0, 1.5);
    float tTime = frameTimeCounter;

    for (int i = 0; i < GR_STEPS; i++) {
        float t = (float(i) + dither) / float(GR_STEPS);
        vec3 sNdc = mix(sNdc0, sNdc1, t);
        sNdc.xy /= mix(1.0, max(length(sNdc.xy), 0.0001), 0.85);
        vec3 sCoord = sNdc * 0.5 + 0.5;
        float stepDist = t * rayLen;
        float distAtten = exp(-stepDist * 0.022);
        wSum += distAtten;

        if (sCoord.x > 0.001 && sCoord.x < 0.999 && sCoord.y > 0.001 && sCoord.y < 0.999 && sCoord.z < 1.0) {
            float sd = texture2D(shadowtex1, sCoord.xy).r;
            float lit = step(sCoord.z - 0.0025, sd);
            if (lit > 0.5) {
                float streak = 1.0;
                if (ws > 0.005) {
                    vec3 sampleFeet = mix(feetStart, feetEnd, t);
                    vec2 rayXZ = sampleFeet.xz + cameraPosition.xz - sunSlope * sampleFeet.y;
                    float rip = 0.5 + 0.5 * sin(rayXZ.x * 1.15 + tTime * 1.35 + sin(rayXZ.y * 0.90 - tTime * 0.95))
                                          * cos(rayXZ.y * 1.25 - tTime * 1.15);
                    float waveBlend = clamp(ws, 0.0, 1.0) + max(0.0, ws - 1.0) * 0.4;
                    streak = mix(1.0, mix(0.32, 1.72, rip), clamp(waveBlend, 0.0, 1.25));
                }
                accum += lit * distAtten * streak;
            }
        }
    }

    float shaftNorm = (wSum > 0.0001) ? (accum / wSum) : 0.0;
    float depthBuild = smoothstep(0.5, max(effMax * 0.42, 4.0), rayLen);
    float sunAlign = pow(max(dot(viewDir, sunDirV), 0.0001), 4.0);
    float phase = 0.42 + 0.58 * sunAlign;
    return clamp(shaftNorm * depthBuild * dayFactor * phase, 0.0, 1.25);
}


void main() {
    vec2 uv = texcoord.st;
    vec4 baseColor = texture2D(colortex0, uv);
    float rawDepth = texture2D(depthtex0, uv).r;

    // --- Node Evaluations ---
    vec4 tex_tex = texture2D(colortex0, uv);
    float gr_n = evalVolumetricGodrays(uv, rawDepth, 42.0, 0.55, 1.0);
    vec4 res_gr_n = vec4((tex_tex).rgb + (vec4(0.45, 0.88, 1.0, 1.0)).rgb * (gr_n * max(0.85, 0.0)), (tex_tex).a);

    // --- Pass Output ---
    gl_FragData[0] = res_gr_n;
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

// =====================================================================
// SECTION 3: SELECTOR / MODE VARIANTS (1)
// =====================================================================

// ---------------------------------------------------------------------
// VARIANT: mode = ALWAYS
// ---------------------------------------------------------------------
uniform sampler2D shadowtex1;
uniform vec3 shadowLightPosition;
uniform mat4 shadowProjection;
uniform mat4 shadowModelView;
uniform int isEyeInWater;
float gr_n = evalVolumetricGodrays(uv, rawDepth, 42.0, 0.55, 0.0);
vec4 res_gr_n = vec4((baseColor).rgb + (vec4(0.45, 0.88, 1.0, 1.0)).rgb * (gr_n * max(0.85, 0.0)), (baseColor).a);
// out out = res_gr_n
// out rayFactor = gr_n

