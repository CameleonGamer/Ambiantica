/*
 * =====================================================================
 * Ambiantica Node GLSL Export
 * =====================================================================
 * Node Title             : Raytraced GI (SSGI)
 * Type ID                : rt_global_illumination
 * Category               : LIGHTING
 * Java Source            : src/main/java/com/ambiantica/nodes/impl/RaytracedGINode.java
 * Requires Isolated Pass : true
 * Compile Status         : OK
 * GLSL Parse Audit       : OK (0 issues)
 * Mode Variants Tested   : 3
 *
 * INPUT PINS (5):
 *   - color | "Scene Color" | COLOR (vec4) | default = baseColor
 *   - intensity | "Bounce Strength" | FLOAT (float) | default = 0.75
 *   - radius | "Ray Distance (m)" | FLOAT (float) | default = 12.0
 *   - skyBounce | "Sky Indirect Mix" | FLOAT (float) | default = 0.30
 *   - lightBoost | "Emissive Bounce" | FLOAT (float) | default = 1.25
 *
 * OUTPUT PINS (2):
 *   - out | "GI Result" | COLOR (vec4) => res_ssgi_n
 *   - indirectLight | "Indirect Bounce" | COLOR (vec4) => vec4(ssgi_n, 1.0)
 *
 * DEFAULT PROPERTIES:
 *   - quality = BALANCED
 *
 * REQUIRED SHADER FEATURES: [GBUFFERS_TERRAIN]
 * Note: Shared passthrough composite.vsh / final.vsh / final.fsh are in _STANDARD_TEMPLATES.glsl
 */

// =====================================================================
// SECTION 1: DIRECT NODE EMISSION (DEFAULT)
// =====================================================================
// --- Node-Requested Uniforms ---
uniform bool hasSkylight;

// --- Node Helper Functions ---
vec3 ssgiViewPos(vec2 coord, float depth) {
    vec4 clip = vec4(coord * 2.0 - 1.0, depth * 2.0 - 1.0, 1.0);
    vec4 view = gbufferProjectionInverse * clip;
    return abs(view.w) > 0.0001 ? (view.xyz / view.w) : vec3(0.0, 0.0, -1.0);
}

vec3 evalRaytracedSSGI(vec2 coord, float depth, int rayCount, float radiusM, float skyMix, float emBoost) {
    if (depth >= 0.999995) return vec3(0.0);
    vec3 centerPos = ssgiViewPos(coord, depth);
    vec3 encNraw = texture2D(colortex2, coord).rgb * 2.0 - 1.0;
    vec3 worldN = (dot(encNraw, encNraw) > 1e-6) ? normalize(encNraw) : vec3(0.0, 1.0, 0.0);
    vec3 viewNraw = mat3(gbufferModelView) * worldN;
    vec3 viewN = (dot(viewNraw, viewNraw) > 1e-6) ? normalize(viewNraw) : vec3(0.0, 0.0, 1.0);

    float seed = fract(sin(dot(gl_FragCoord.xy, vec2(12.9898, 78.233))) * 43758.5453);
    vec3 tRaw = abs(viewN.y) < 0.9 ? cross(viewN, vec3(0.0, 1.0, 0.0)) : cross(viewN, vec3(1.0, 0.0, 0.0));
    vec3 tangent = (dot(tRaw, tRaw) > 1e-6) ? normalize(tRaw) : vec3(1.0, 0.0, 0.0);
    vec3 bitangent = cross(viewN, tangent);

    float sunElev = (dot(sunPosition, sunPosition) > 0.0001)
            ? (mat3(gbufferModelViewInverse) * normalize(sunPosition)).y : 0.4;
    float daySky = mix(0.14, 1.0, clamp(sunElev * 3.0 + 0.25, 0.0, 1.0));

    vec3 bounceSum = vec3(0.0);
    float distScale = clamp(length(centerPos) * 0.05, 0.35, 2.0);
    float marchMax = radiusM * distScale;

    for (int r = 0; r < rayCount; r++) {
        float fi = (float(r) + seed) / float(rayCount);
        float ang = (float(r) + seed) * 2.3999632;
        float elev = 0.25 + 0.72 * fi;
        float radXZ = sqrt(max(1.0 - elev * elev, 0.0));
        vec3 hemi = normalize(tangent * (cos(ang) * radXZ)
                + bitangent * (sin(ang) * radXZ)
                + viewN * elev);

        bool hit = false;
        for (int s = 1; s <= 4; s++) {
            float stepDist = marchMax * (float(s) * float(s)) / 16.0;
            vec3 samplePos = centerPos + hemi * stepDist;
            vec4 proj = gbufferProjection * vec4(samplePos, 1.0);
            if (abs(proj.w) < 0.0001) break;
            vec2 sUV = (proj.xy / proj.w) * 0.5 + 0.5;
            if (sUV.x <= 0.004 || sUV.x >= 0.996 || sUV.y <= 0.004 || sUV.y >= 0.996) break;

            float sDepth = texture2D(depthtex0, sUV).r;
            if (sDepth < 0.999995) {
                vec3 hitPos = ssgiViewPos(sUV, sDepth);
                float diffZ = hitPos.z - samplePos.z;
                if (diffZ > 0.02 && diffZ < max(1.2, stepDist * 0.65)) {
                    vec3 hitCol = texture2D(colortex0, sUV).rgb;
                    float lum = dot(hitCol, vec3(0.2126, 0.7152, 0.0722));
                    float matId = texture2D(colortex1, sUV).r * 255.0;
                    float isEm = max(step(abs(matId - 3.0), 0.45), step(abs(matId - 6.0), 0.45));
                    float emBonus = mix(1.0, emBoost, isEm);
                    float atten = 1.0 - clamp(stepDist / max(marchMax, 0.5), 0.0, 1.0);
                    bounceSum += hitCol * (0.45 + lum * 0.85) * emBonus * atten;
                    hit = true;
                    break;
                }
            }
        }
        if (!hit && hasSkylight && skyMix > 0.001) {
            float skyVis = texture2D(colortex1, coord).b;
            vec3 skyCol = mix(vec3(0.06, 0.09, 0.16), vec3(0.32, 0.52, 0.86), clamp(worldN.y * 0.5 + 0.5, 0.0, 1.0));
            bounceSum += skyCol * (skyMix * skyVis * daySky);
        }
    }
    return bounceSum / max(float(rayCount), 1.0);
}

// --- Node Statements (inside main()) ---
vec3 ssgi_n = evalRaytracedSSGI(uv, rawDepth, 6, 12.0, 0.30, 1.25) * max(0.75, 0.0);
vec4 res_ssgi_n = vec4((baseColor).rgb + ssgi_n * (0.35 + (baseColor).rgb * 0.65), (baseColor).a);

// --- Output Pin Expressions ---
// out out (vec4) = res_ssgi_n
// out indirectLight (vec4) = vec4(ssgi_n, 1.0)

// =====================================================================
// GENERATED FILE (DEFAULT): shaders/composite.fsh
// =====================================================================
/*
 * Generated by Ambiantica Shader Studio for Iris / Minecraft
 * Shader: Node_rt_global_illumination (Pass 1/1)
 */

#version 330 compatibility

/* DRAWBUFFERS:0 */

const bool colortex1Clear = true;
const vec4 colortex1ClearColor = vec4(0.0, 0.0, 0.0, 0.0);
const bool colortex2Clear = true;
const vec4 colortex2ClearColor = vec4(0.5, 1.0, 0.5, 1.0);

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
uniform bool hasSkylight;

varying vec4 texcoord;

// --- Helper Functions ---
vec3 ssgiViewPos(vec2 coord, float depth) {
    vec4 clip = vec4(coord * 2.0 - 1.0, depth * 2.0 - 1.0, 1.0);
    vec4 view = gbufferProjectionInverse * clip;
    return abs(view.w) > 0.0001 ? (view.xyz / view.w) : vec3(0.0, 0.0, -1.0);
}


vec3 evalRaytracedSSGI(vec2 coord, float depth, int rayCount, float radiusM, float skyMix, float emBoost) {
    if (depth >= 0.999995) return vec3(0.0);
    vec3 centerPos = ssgiViewPos(coord, depth);
    vec3 encNraw = texture2D(colortex2, coord).rgb * 2.0 - 1.0;
    vec3 worldN = (dot(encNraw, encNraw) > 1e-6) ? normalize(encNraw) : vec3(0.0, 1.0, 0.0);
    vec3 viewNraw = mat3(gbufferModelView) * worldN;
    vec3 viewN = (dot(viewNraw, viewNraw) > 1e-6) ? normalize(viewNraw) : vec3(0.0, 0.0, 1.0);

    float seed = fract(sin(dot(gl_FragCoord.xy, vec2(12.9898, 78.233))) * 43758.5453);
    vec3 tRaw = abs(viewN.y) < 0.9 ? cross(viewN, vec3(0.0, 1.0, 0.0)) : cross(viewN, vec3(1.0, 0.0, 0.0));
    vec3 tangent = (dot(tRaw, tRaw) > 1e-6) ? normalize(tRaw) : vec3(1.0, 0.0, 0.0);
    vec3 bitangent = cross(viewN, tangent);

    float sunElev = (dot(sunPosition, sunPosition) > 0.0001)
            ? (mat3(gbufferModelViewInverse) * normalize(sunPosition)).y : 0.4;
    float daySky = mix(0.14, 1.0, clamp(sunElev * 3.0 + 0.25, 0.0, 1.0));

    vec3 bounceSum = vec3(0.0);
    float distScale = clamp(length(centerPos) * 0.05, 0.35, 2.0);
    float marchMax = radiusM * distScale;

    for (int r = 0; r < rayCount; r++) {
        float fi = (float(r) + seed) / float(rayCount);
        float ang = (float(r) + seed) * 2.3999632;
        float elev = 0.25 + 0.72 * fi;
        float radXZ = sqrt(max(1.0 - elev * elev, 0.0));
        vec3 hemi = normalize(tangent * (cos(ang) * radXZ)
                + bitangent * (sin(ang) * radXZ)
                + viewN * elev);

        bool hit = false;
        for (int s = 1; s <= 4; s++) {
            float stepDist = marchMax * (float(s) * float(s)) / 16.0;
            vec3 samplePos = centerPos + hemi * stepDist;
            vec4 proj = gbufferProjection * vec4(samplePos, 1.0);
            if (abs(proj.w) < 0.0001) break;
            vec2 sUV = (proj.xy / proj.w) * 0.5 + 0.5;
            if (sUV.x <= 0.004 || sUV.x >= 0.996 || sUV.y <= 0.004 || sUV.y >= 0.996) break;

            float sDepth = texture2D(depthtex0, sUV).r;
            if (sDepth < 0.999995) {
                vec3 hitPos = ssgiViewPos(sUV, sDepth);
                float diffZ = hitPos.z - samplePos.z;
                if (diffZ > 0.02 && diffZ < max(1.2, stepDist * 0.65)) {
                    vec3 hitCol = texture2D(colortex0, sUV).rgb;
                    float lum = dot(hitCol, vec3(0.2126, 0.7152, 0.0722));
                    float matId = texture2D(colortex1, sUV).r * 255.0;
                    float isEm = max(step(abs(matId - 3.0), 0.45), step(abs(matId - 6.0), 0.45));
                    float emBonus = mix(1.0, emBoost, isEm);
                    float atten = 1.0 - clamp(stepDist / max(marchMax, 0.5), 0.0, 1.0);
                    bounceSum += hitCol * (0.45 + lum * 0.85) * emBonus * atten;
                    hit = true;
                    break;
                }
            }
        }
        if (!hit && hasSkylight && skyMix > 0.001) {
            float skyVis = texture2D(colortex1, coord).b;
            vec3 skyCol = mix(vec3(0.06, 0.09, 0.16), vec3(0.32, 0.52, 0.86), clamp(worldN.y * 0.5 + 0.5, 0.0, 1.0));
            bounceSum += skyCol * (skyMix * skyVis * daySky);
        }
    }
    return bounceSum / max(float(rayCount), 1.0);
}


void main() {
    vec2 uv = texcoord.st;
    vec4 baseColor = texture2D(colortex0, uv);
    float rawDepth = texture2D(depthtex0, uv).r;

    // --- Node Evaluations ---
    vec4 tex_tex = texture2D(colortex0, uv);
    vec3 ssgi_n = evalRaytracedSSGI(uv, rawDepth, 6, 12.0, 0.30, 1.25) * max(0.75, 0.0);
    vec4 res_ssgi_n = vec4((tex_tex).rgb + ssgi_n * (0.35 + (tex_tex).rgb * 0.65), (tex_tex).a);

    // --- Pass Output ---
    gl_FragData[0] = res_ssgi_n;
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
// GENERATED FILE (DEFAULT): shaders/shaders.properties
// =====================================================================
# Ambiantica Shaderpack Configuration
# Built for Iris Shaders & OptiFine
colortex1.clear=true
colortex2.clear=true

// =====================================================================
// SECTION 3: SELECTOR / MODE VARIANTS (2)
// =====================================================================

// ---------------------------------------------------------------------
// VARIANT: quality = FAST
// ---------------------------------------------------------------------
uniform bool hasSkylight;
vec3 ssgi_n = evalRaytracedSSGI(uv, rawDepth, 4, 12.0, 0.30, 1.25) * max(0.75, 0.0);
vec4 res_ssgi_n = vec4((baseColor).rgb + ssgi_n * (0.35 + (baseColor).rgb * 0.65), (baseColor).a);
// out out = res_ssgi_n
// out indirectLight = vec4(ssgi_n, 1.0)

// ---------------------------------------------------------------------
// VARIANT: quality = HIGH
// ---------------------------------------------------------------------
uniform bool hasSkylight;
vec3 ssgi_n = evalRaytracedSSGI(uv, rawDepth, 10, 12.0, 0.30, 1.25) * max(0.75, 0.0);
vec4 res_ssgi_n = vec4((baseColor).rgb + ssgi_n * (0.35 + (baseColor).rgb * 0.65), (baseColor).a);
// out out = res_ssgi_n
// out indirectLight = vec4(ssgi_n, 1.0)

