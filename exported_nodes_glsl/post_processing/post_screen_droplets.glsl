/*
 * =====================================================================
 * Ambiantica Node GLSL Export
 * =====================================================================
 * Node Title             : Screen Rain Droplets
 * Type ID                : post_screen_droplets
 * Category               : POST_PROCESSING
 * Java Source            : src/main/java/com/ambiantica/nodes/impl/ScreenDropletsNode.java
 * Requires Isolated Pass : true
 * Compile Status         : OK
 * GLSL Parse Audit       : OK (0 issues)
 * Mode Variants Tested   : 12
 *
 * INPUT PINS (6):
 *   - color | "Input Color" | COLOR (vec4) | default = baseColor
 *   - dropScale | "Droplet Density" | FLOAT (float) | default = 6.5
 *   - refraction | "Refraction Strength" | FLOAT (float) | default = 0.045
 *   - slideSpeed | "Slide Speed" | FLOAT (float) | default = 1.0
 *   - glint | "Droplet Highlight" | FLOAT (float) | default = 0.35
 *   - amount | "Mask / Mix (0..1)" | FLOAT (float) | default = 1.0
 *
 * OUTPUT PINS (2):
 *   - out | "Result" | COLOR (vec4) => res_drop_n
 *   - dropMask | "Droplet Mask (0..1)" | FLOAT (float) => drop_fld_n.z
 *
 * DEFAULT PROPERTIES:
 *   - mode = OUTDOOR_RAIN
 *   - targetScope = NO_HAND
 *   - coordSpace = SCREEN
 * CUSTOM FLOAT UNIFORMS: {ambDropSkyVis=smooth(if(eyeBrightness.y >= 238, 1.0, 0.0), 3.5, 1.2)}
 * Note: Shared passthrough composite.vsh / final.vsh / final.fsh are in _STANDARD_TEMPLATES.glsl
 */

// =====================================================================
// SECTION 1: DIRECT NODE EMISSION (DEFAULT)
// =====================================================================
// --- Node-Requested Uniforms ---
uniform int isEyeInWater;
uniform ivec2 eyeBrightness;
uniform bool hasSkylight;
uniform float ambDropSkyVis;

// --- Node Helper Functions ---
vec2 dropletHash22(vec2 p) {
    vec3 p3 = fract(vec3(p.xyx) * vec3(123.34, 345.45, 653.21));
    p3 += dot(p3, p3.yzx + 34.34);
    return fract((p3.xx + p3.yz) * p3.zy);
}
vec3 sampleDropletLayer(vec2 aspectUv, float t, float scale) {
    vec2 grid = vec2(max(scale, 1.0) * 1.35, max(scale, 1.0));
    vec2 st = aspectUv * grid;
    st.y += t * 0.35;
    vec2 id = floor(st);
    vec2 f = fract(st) - 0.5;
    vec2 rnd = dropletHash22(id);

    float slidePhase = t * (0.45 + rnd.y * 0.55) + rnd.x * 6.2831;
    float yOff = -0.34 * sin(slidePhase + sin(slidePhase + sin(slidePhase) * 0.5));
    float xOff = (rnd.x - 0.5) * 0.52 + sin(st.y * 1.5 + rnd.y * 6.28) * 0.10 * (1.0 - rnd.x);

    vec2 dropPos = vec2(xOff, yOff);
    vec2 d = f - dropPos;
    d.x *= 1.35;
    float r = length(d);
    float radius = mix(0.10, 0.21, rnd.y);
    float mask = smoothstep(radius, radius * 0.42, r);
    float trailDist = length(vec2(d.x * 1.3, max(0.0, dropPos.y - f.y) * 0.18));
    float trail = smoothstep(radius * 0.52, radius * 0.14, trailDist)
                * smoothstep(dropPos.y, dropPos.y + 0.55, f.y)
                * (1.0 - smoothstep(0.3, 0.9, fract(st.y * 3.0 + rnd.x))) * 0.45;
    float finalMask = clamp(max(mask, trail), 0.0, 1.0);
    vec2 normal = (mask > 0.01) ? (d / max(radius, 0.001)) * mask : vec2(0.0);
    return vec3(normal, finalMask);
}
vec3 evalScreenDropletField(vec2 coord, float dropScale, float slideSpeed, float amount, int mode) {
    float amt = clamp(amount, 0.0, 1.0);
    float notUw = (isEyeInWater == 0) ? 1.0 : 0.0;
    float active = amt;
    if (mode == 0) {
        // Only direct open sky (eyeBrightness.y == 240); roofs/windows attenuate skylight to <= 224.
        float skyVis = hasSkylight ? clamp(ambDropSkyVis, 0.0, 1.0) : 0.0;
        active = smoothstep(0.02, 0.75, rainStrength) * skyVis * notUw * amt;
    } else if (mode == 1) {
        active = smoothstep(0.02, 0.75, rainStrength) * notUw * amt;
    }
    if (active <= 0.002) return vec3(0.0);

    float aspect = viewWidth / max(viewHeight, 1.0);
    vec2 aspectUv = (coord - vec2(0.5)) * vec2(aspect, 1.0);
    float t = frameTimeCounter * max(slideSpeed, 0.0);
    vec3 d1 = sampleDropletLayer(aspectUv, t, dropScale);
    vec3 d2 = sampleDropletLayer(aspectUv + vec2(3.71, 1.93), t * 0.65, dropScale * 1.65) * vec3(0.65, 0.65, 0.75);
    vec2 combN = d1.xy + d2.xy;
    float combMask = clamp(max(d1.z, d2.z) * active, 0.0, 1.0);
    return vec3(combN * active, combMask);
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

vec4 applyScreenDropletsDepth(sampler2D tex, vec2 coord, vec4 baseCol, vec3 field, float refraction, float glint, int targetMode) {
    if (field.z <= 0.002 || !ambTargetMatchDepth(coord, targetMode)) return baseCol;
    vec2 sampleUv = clamp(coord - field.xy * clamp(refraction, 0.0, 0.2), vec2(0.001), vec2(0.999));
    vec3 refracted = ambTargetMatchDepth(sampleUv, targetMode) ? texture2D(tex, sampleUv).rgb : baseCol.rgb;
    float spec = clamp(dot(field.xy, normalize(vec2(-0.6, 0.8))), 0.0, 1.0);
    vec3 lit = refracted + vec3(0.85, 0.92, 1.0) * (pow(max(spec, 0.0001), 3.0) * glint * field.z);
    return vec4(mix(baseCol.rgb, lit, clamp(field.z * 0.92, 0.0, 1.0)), baseCol.a);
}

// --- Node Statements (inside main()) ---
vec3 drop_fld_n = evalScreenDropletField(uv, 6.5, 1.0, (clamp(1.0, 0.0, 1.0) * ambTargetMaskDepth(rawDepth, 1)), 0);
vec4 res_drop_n = applyScreenDropletsDepth(colortex0, uv, baseColor, drop_fld_n, 0.045, 0.35, 1);

// --- Output Pin Expressions ---
// out out (vec4) = res_drop_n
// out dropMask (float) = drop_fld_n.z

// =====================================================================
// GENERATED FILE (DEFAULT): shaders/composite.fsh
// =====================================================================
/*
 * Generated by Ambiantica Shader Studio for Iris / Minecraft
 * Shader: Node_post_screen_droplets (Pass 1/1)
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
uniform int isEyeInWater;
uniform ivec2 eyeBrightness;
uniform bool hasSkylight;
uniform float ambDropSkyVis;

varying vec4 texcoord;

// --- Helper Functions ---
vec2 dropletHash22(vec2 p) {
    vec3 p3 = fract(vec3(p.xyx) * vec3(123.34, 345.45, 653.21));
    p3 += dot(p3, p3.yzx + 34.34);
    return fract((p3.xx + p3.yz) * p3.zy);
}
vec3 sampleDropletLayer(vec2 aspectUv, float t, float scale) {
    vec2 grid = vec2(max(scale, 1.0) * 1.35, max(scale, 1.0));
    vec2 st = aspectUv * grid;
    st.y += t * 0.35;
    vec2 id = floor(st);
    vec2 f = fract(st) - 0.5;
    vec2 rnd = dropletHash22(id);

    float slidePhase = t * (0.45 + rnd.y * 0.55) + rnd.x * 6.2831;
    float yOff = -0.34 * sin(slidePhase + sin(slidePhase + sin(slidePhase) * 0.5));
    float xOff = (rnd.x - 0.5) * 0.52 + sin(st.y * 1.5 + rnd.y * 6.28) * 0.10 * (1.0 - rnd.x);

    vec2 dropPos = vec2(xOff, yOff);
    vec2 d = f - dropPos;
    d.x *= 1.35;
    float r = length(d);
    float radius = mix(0.10, 0.21, rnd.y);
    float mask = smoothstep(radius, radius * 0.42, r);
    float trailDist = length(vec2(d.x * 1.3, max(0.0, dropPos.y - f.y) * 0.18));
    float trail = smoothstep(radius * 0.52, radius * 0.14, trailDist)
                * smoothstep(dropPos.y, dropPos.y + 0.55, f.y)
                * (1.0 - smoothstep(0.3, 0.9, fract(st.y * 3.0 + rnd.x))) * 0.45;
    float finalMask = clamp(max(mask, trail), 0.0, 1.0);
    vec2 normal = (mask > 0.01) ? (d / max(radius, 0.001)) * mask : vec2(0.0);
    return vec3(normal, finalMask);
}
vec3 evalScreenDropletField(vec2 coord, float dropScale, float slideSpeed, float amount, int mode) {
    float amt = clamp(amount, 0.0, 1.0);
    float notUw = (isEyeInWater == 0) ? 1.0 : 0.0;
    float active = amt;
    if (mode == 0) {
        // Only direct open sky (eyeBrightness.y == 240); roofs/windows attenuate skylight to <= 224.
        float skyVis = hasSkylight ? clamp(ambDropSkyVis, 0.0, 1.0) : 0.0;
        active = smoothstep(0.02, 0.75, rainStrength) * skyVis * notUw * amt;
    } else if (mode == 1) {
        active = smoothstep(0.02, 0.75, rainStrength) * notUw * amt;
    }
    if (active <= 0.002) return vec3(0.0);

    float aspect = viewWidth / max(viewHeight, 1.0);
    vec2 aspectUv = (coord - vec2(0.5)) * vec2(aspect, 1.0);
    float t = frameTimeCounter * max(slideSpeed, 0.0);
    vec3 d1 = sampleDropletLayer(aspectUv, t, dropScale);
    vec3 d2 = sampleDropletLayer(aspectUv + vec2(3.71, 1.93), t * 0.65, dropScale * 1.65) * vec3(0.65, 0.65, 0.75);
    vec2 combN = d1.xy + d2.xy;
    float combMask = clamp(max(d1.z, d2.z) * active, 0.0, 1.0);
    return vec3(combN * active, combMask);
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


vec4 applyScreenDropletsDepth(sampler2D tex, vec2 coord, vec4 baseCol, vec3 field, float refraction, float glint, int targetMode) {
    if (field.z <= 0.002 || !ambTargetMatchDepth(coord, targetMode)) return baseCol;
    vec2 sampleUv = clamp(coord - field.xy * clamp(refraction, 0.0, 0.2), vec2(0.001), vec2(0.999));
    vec3 refracted = ambTargetMatchDepth(sampleUv, targetMode) ? texture2D(tex, sampleUv).rgb : baseCol.rgb;
    float spec = clamp(dot(field.xy, normalize(vec2(-0.6, 0.8))), 0.0, 1.0);
    vec3 lit = refracted + vec3(0.85, 0.92, 1.0) * (pow(max(spec, 0.0001), 3.0) * glint * field.z);
    return vec4(mix(baseCol.rgb, lit, clamp(field.z * 0.92, 0.0, 1.0)), baseCol.a);
}


void main() {
    vec2 uv = texcoord.st;
    vec4 baseColor = texture2D(colortex0, uv);
    float rawDepth = texture2D(depthtex0, uv).r;

    // --- Node Evaluations ---
    vec4 tex_tex = texture2D(colortex0, uv);
    vec3 drop_fld_n = evalScreenDropletField(uv, 6.5, 1.0, (clamp(1.0, 0.0, 1.0) * ambTargetMaskDepth(rawDepth, 1)), 0);
    vec4 res_drop_n = applyScreenDropletsDepth(colortex0, uv, tex_tex, drop_fld_n, 0.045, 0.35, 1);

    // --- Pass Output ---
    gl_FragData[0] = res_drop_n;
}

// =====================================================================
// GENERATED FILE (DEFAULT): shaders/shaders.properties
// =====================================================================
# Ambiantica Shaderpack Configuration
# Built for Iris Shaders & OptiFine
uniform.float.ambDropSkyVis=smooth(if(eyeBrightness.y >= 238, 1.0, 0.0), 3.5, 1.2)

// =====================================================================
// SECTION 3: SELECTOR / MODE VARIANTS (9)
// =====================================================================

// ---------------------------------------------------------------------
// VARIANT: mode = RAIN_ALWAYS
// ---------------------------------------------------------------------
uniform int isEyeInWater;
uniform ivec2 eyeBrightness;
uniform bool hasSkylight;
uniform float ambDropSkyVis;
vec3 drop_fld_n = evalScreenDropletField(uv, 6.5, 1.0, (clamp(1.0, 0.0, 1.0) * ambTargetMaskDepth(rawDepth, 1)), 1);
vec4 res_drop_n = applyScreenDropletsDepth(colortex0, uv, baseColor, drop_fld_n, 0.045, 0.35, 1);
// out out = res_drop_n
// out dropMask = drop_fld_n.z

// ---------------------------------------------------------------------
// VARIANT: mode = ALWAYS
// ---------------------------------------------------------------------
uniform int isEyeInWater;
uniform ivec2 eyeBrightness;
uniform bool hasSkylight;
uniform float ambDropSkyVis;
vec3 drop_fld_n = evalScreenDropletField(uv, 6.5, 1.0, (clamp(1.0, 0.0, 1.0) * ambTargetMaskDepth(rawDepth, 1)), 2);
vec4 res_drop_n = applyScreenDropletsDepth(colortex0, uv, baseColor, drop_fld_n, 0.045, 0.35, 1);
// out out = res_drop_n
// out dropMask = drop_fld_n.z

// ---------------------------------------------------------------------
// VARIANT: targetScope = ALL
// ---------------------------------------------------------------------
uniform int isEyeInWater;
uniform ivec2 eyeBrightness;
uniform bool hasSkylight;
uniform float ambDropSkyVis;
vec4 applyScreenDroplets(sampler2D tex, vec2 coord, vec4 baseCol, vec3 field, float refraction, float glint) {
    if (field.z <= 0.002) return baseCol;
    vec2 sampleUv = clamp(coord - field.xy * clamp(refraction, 0.0, 0.2), vec2(0.001), vec2(0.999));
    vec3 refracted = texture2D(tex, sampleUv).rgb;
    float spec = clamp(dot(field.xy, normalize(vec2(-0.6, 0.8))), 0.0, 1.0);
    vec3 lit = refracted + vec3(0.85, 0.92, 1.0) * (pow(max(spec, 0.0001), 3.0) * glint * field.z);
    return vec4(mix(baseCol.rgb, lit, clamp(field.z * 0.92, 0.0, 1.0)), baseCol.a);
}

vec3 drop_fld_n = evalScreenDropletField(uv, 6.5, 1.0, clamp(1.0, 0.0, 1.0), 0);
vec4 res_drop_n = applyScreenDroplets(colortex0, uv, baseColor, drop_fld_n, 0.045, 0.35);
// out out = res_drop_n
// out dropMask = drop_fld_n.z

// ---------------------------------------------------------------------
// VARIANT: targetScope = WORLD_BLOCKS
// ---------------------------------------------------------------------
uniform int isEyeInWater;
uniform ivec2 eyeBrightness;
uniform bool hasSkylight;
uniform float ambDropSkyVis;
vec3 drop_fld_n = evalScreenDropletField(uv, 6.5, 1.0, (clamp(1.0, 0.0, 1.0) * ambTargetMaskDepth(rawDepth, 2)), 0);
vec4 res_drop_n = applyScreenDropletsDepth(colortex0, uv, baseColor, drop_fld_n, 0.045, 0.35, 2);
// out out = res_drop_n
// out dropMask = drop_fld_n.z

// ---------------------------------------------------------------------
// VARIANT: targetScope = SKY_ONLY
// ---------------------------------------------------------------------
uniform int isEyeInWater;
uniform ivec2 eyeBrightness;
uniform bool hasSkylight;
uniform float ambDropSkyVis;
vec3 drop_fld_n = evalScreenDropletField(uv, 6.5, 1.0, (clamp(1.0, 0.0, 1.0) * ambTargetMaskDepth(rawDepth, 3)), 0);
vec4 res_drop_n = applyScreenDropletsDepth(colortex0, uv, baseColor, drop_fld_n, 0.045, 0.35, 3);
// out out = res_drop_n
// out dropMask = drop_fld_n.z

// ---------------------------------------------------------------------
// VARIANT: targetScope = SOLID_BLOCKS
// ---------------------------------------------------------------------
// features: [GBUFFERS_TERRAIN, GBUFFERS_WATER]
uniform int isEyeInWater;
uniform ivec2 eyeBrightness;
uniform bool hasSkylight;
uniform float ambDropSkyVis;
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

vec4 applyScreenDropletsMat(sampler2D tex, vec2 coord, vec4 baseCol, vec3 field, float refraction, float glint, int targetMode) {
    if (field.z <= 0.002 || !ambTargetMatchMat(coord, targetMode)) return baseCol;
    vec2 sampleUv = clamp(coord - field.xy * clamp(refraction, 0.0, 0.2), vec2(0.001), vec2(0.999));
    vec3 refracted = ambTargetMatchMat(sampleUv, targetMode) ? texture2D(tex, sampleUv).rgb : baseCol.rgb;
    float spec = clamp(dot(field.xy, normalize(vec2(-0.6, 0.8))), 0.0, 1.0);
    vec3 lit = refracted + vec3(0.85, 0.92, 1.0) * (pow(max(spec, 0.0001), 3.0) * glint * field.z);
    return vec4(mix(baseCol.rgb, lit, clamp(field.z * 0.92, 0.0, 1.0)), baseCol.a);
}

vec3 drop_fld_n = evalScreenDropletField(uv, 6.5, 1.0, (clamp(1.0, 0.0, 1.0) * ambTargetMaskMatAt(uv, rawDepth, 4)), 0);
vec4 res_drop_n = applyScreenDropletsMat(colortex0, uv, baseColor, drop_fld_n, 0.045, 0.35, 4);
// out out = res_drop_n
// out dropMask = drop_fld_n.z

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
uniform.float.ambDropSkyVis=smooth(if(eyeBrightness.y >= 238, 1.0, 0.0), 3.5, 1.2)

// ---------------------------------------------------------------------
// VARIANT: targetScope = WATER_ONLY
// ---------------------------------------------------------------------
// features: [GBUFFERS_TERRAIN, GBUFFERS_WATER]
uniform int isEyeInWater;
uniform ivec2 eyeBrightness;
uniform bool hasSkylight;
uniform float ambDropSkyVis;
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

vec4 applyScreenDropletsMat(sampler2D tex, vec2 coord, vec4 baseCol, vec3 field, float refraction, float glint, int targetMode) {
    if (field.z <= 0.002 || !ambTargetMatchMat(coord, targetMode)) return baseCol;
    vec2 sampleUv = clamp(coord - field.xy * clamp(refraction, 0.0, 0.2), vec2(0.001), vec2(0.999));
    vec3 refracted = ambTargetMatchMat(sampleUv, targetMode) ? texture2D(tex, sampleUv).rgb : baseCol.rgb;
    float spec = clamp(dot(field.xy, normalize(vec2(-0.6, 0.8))), 0.0, 1.0);
    vec3 lit = refracted + vec3(0.85, 0.92, 1.0) * (pow(max(spec, 0.0001), 3.0) * glint * field.z);
    return vec4(mix(baseCol.rgb, lit, clamp(field.z * 0.92, 0.0, 1.0)), baseCol.a);
}

vec3 drop_fld_n = evalScreenDropletField(uv, 6.5, 1.0, (clamp(1.0, 0.0, 1.0) * ambTargetMaskMatAt(uv, rawDepth, 5)), 0);
vec4 res_drop_n = applyScreenDropletsMat(colortex0, uv, baseColor, drop_fld_n, 0.045, 0.35, 5);
// out out = res_drop_n
// out dropMask = drop_fld_n.z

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
uniform.float.ambDropSkyVis=smooth(if(eyeBrightness.y >= 238, 1.0, 0.0), 3.5, 1.2)

// ---------------------------------------------------------------------
// VARIANT: targetScope = HAND_ONLY
// ---------------------------------------------------------------------
// features: [GBUFFERS_TERRAIN, GBUFFERS_WATER]
uniform int isEyeInWater;
uniform ivec2 eyeBrightness;
uniform bool hasSkylight;
uniform float ambDropSkyVis;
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

vec4 applyScreenDropletsMat(sampler2D tex, vec2 coord, vec4 baseCol, vec3 field, float refraction, float glint, int targetMode) {
    if (field.z <= 0.002 || !ambTargetMatchMat(coord, targetMode)) return baseCol;
    vec2 sampleUv = clamp(coord - field.xy * clamp(refraction, 0.0, 0.2), vec2(0.001), vec2(0.999));
    vec3 refracted = ambTargetMatchMat(sampleUv, targetMode) ? texture2D(tex, sampleUv).rgb : baseCol.rgb;
    float spec = clamp(dot(field.xy, normalize(vec2(-0.6, 0.8))), 0.0, 1.0);
    vec3 lit = refracted + vec3(0.85, 0.92, 1.0) * (pow(max(spec, 0.0001), 3.0) * glint * field.z);
    return vec4(mix(baseCol.rgb, lit, clamp(field.z * 0.92, 0.0, 1.0)), baseCol.a);
}

vec3 drop_fld_n = evalScreenDropletField(uv, 6.5, 1.0, (clamp(1.0, 0.0, 1.0) * ambTargetMaskMatAt(uv, rawDepth, 6)), 0);
vec4 res_drop_n = applyScreenDropletsMat(colortex0, uv, baseColor, drop_fld_n, 0.045, 0.35, 6);
// out out = res_drop_n
// out dropMask = drop_fld_n.z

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
uniform.float.ambDropSkyVis=smooth(if(eyeBrightness.y >= 238, 1.0, 0.0), 3.5, 1.2)

// ---------------------------------------------------------------------
// VARIANT: coordSpace = WORLD
// ---------------------------------------------------------------------
uniform int isEyeInWater;
uniform ivec2 eyeBrightness;
uniform bool hasSkylight;
uniform float ambDropSkyVis;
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

vec3 evalScreenDropletFieldWorld(vec2 coord, float dropScale, float slideSpeed, float amount, int mode) {
    float amt = clamp(amount, 0.0, 1.0);
    float notUw = (isEyeInWater == 0) ? 1.0 : 0.0;
    float active = amt;
    if (mode == 0) {
        float skyVis = hasSkylight ? clamp(ambDropSkyVis, 0.0, 1.0) : 0.0;
        active = smoothstep(0.02, 0.75, rainStrength) * skyVis * notUw * amt;
    } else if (mode == 1) {
        active = smoothstep(0.02, 0.75, rainStrength) * notUw * amt;
    }
    if (active <= 0.002) return vec3(0.0);

    float _d = texture2D(depthtex0, coord).r;
    vec2 worldUv = ambWsTriplanarUv(coord, _d) * 0.28;
    float t = frameTimeCounter * max(slideSpeed, 0.0);
    vec3 d1 = sampleDropletLayer(worldUv, t, dropScale);
    vec3 d2 = sampleDropletLayer(worldUv + vec2(3.71, 1.93), t * 0.65, dropScale * 1.65) * vec3(0.65, 0.65, 0.75);
    vec2 combN = (d1.xy + d2.xy) * ambWsDistScale(_d, 6.0, 0.2, 2.0);
    float combMask = clamp(max(d1.z, d2.z) * active, 0.0, 1.0);
    return vec3(combN * active, combMask);
}

vec3 drop_fld_n = evalScreenDropletFieldWorld(uv, 6.5, 1.0, (clamp(1.0, 0.0, 1.0) * ambTargetMaskDepth(rawDepth, 1)), 0);
vec4 res_drop_n = applyScreenDropletsDepth(colortex0, uv, baseColor, drop_fld_n, 0.045, 0.35, 1);
// out out = res_drop_n
// out dropMask = drop_fld_n.z

