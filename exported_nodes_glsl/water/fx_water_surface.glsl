/*
 * =====================================================================
 * Ambiantica Node GLSL Export
 * =====================================================================
 * Node Title             : Water 3D Reflections & Waves
 * Type ID                : fx_water_surface
 * Category               : WATER
 * Java Source            : src/main/java/com/ambiantica/nodes/impl/WaterSurfaceNode.java
 * Requires Isolated Pass : true
 * Compile Status         : OK
 * GLSL Parse Audit       : OK (0 issues)
 * Mode Variants Tested   : 0
 *
 * INPUT PINS (7):
 *   - color | "Scene Color" | COLOR (vec4) | default = baseColor
 *   - waterTint | "Deep Water Tint" | COLOR (vec4) | default = vec4(0.08, 0.42, 0.62, 1.0)
 *   - waveHeight | "Vertex Wave Height" | FLOAT (float) | default = 0.05
 *   - waveSpeed | "Wave Speed" | FLOAT (float) | default = 1.2
 *   - reflectivity | "Reflection Strength" | FLOAT (float) | default = 0.75
 *   - worldReflect | "World SSR Mix" | FLOAT (float) | default = 0.90
 *   - sunGlint | "Sun Glint" | FLOAT (float) | default = 1.25
 *
 * OUTPUT PINS (2):
 *   - out | "Result" | COLOR (vec4) => res_water_n
 *   - isWater | "Is Water (0/1)" | FLOAT (float) => wmask_n
 *
 * DEFAULT PROPERTIES:
 *   (none)
 *
 * REQUIRED SHADER FEATURES: [GBUFFERS_TERRAIN, GBUFFERS_WATER]
 * WORLD SETTINGS: {waterWaveHeight=0.05, waterWaveSpeed=1.2}
 * Note: Shared passthrough composite.vsh / final.vsh / final.fsh are in _STANDARD_TEMPLATES.glsl
 */

// =====================================================================
// SECTION 1: DIRECT NODE EMISSION (DEFAULT)
// =====================================================================
// --- Node Helper Functions ---
vec3 evalWaterSSR(vec2 coord, vec3 viewPos, vec3 viewWaveN, vec3 geomViewN, vec3 skyFallback) {
    vec3 viewDir = (dot(viewPos, viewPos) > 1e-6) ? normalize(viewPos) : vec3(0.0, 0.0, -1.0);
    vec3 reflView = reflect(viewDir, viewWaveN);
    if (dot(reflView, geomViewN) < 0.02) {
        reflView = reflect(viewDir, geomViewN);
    }
    reflView = normalize(reflView);

    float viewDist = length(viewPos);
    vec3 marchPos = viewPos + geomViewN * (0.06 + viewDist * 0.004);
    float stepSize = clamp(viewDist * 0.024, 0.24, 2.0);
    bool hit = false;
    vec2 hitUV = vec2(0.0);
    vec3 prevPos = marchPos;

    for (int i = 0; i < 30; i++) {
        prevPos = marchPos;
        marchPos += reflView * stepSize;
        if (marchPos.z > -max(near, 0.05) * 1.1) break;

        vec4 proj = gbufferProjection * vec4(marchPos, 1.0);
        if (abs(proj.w) < 0.0001) break;
        vec3 ndc = proj.xyz / proj.w;
        vec2 testUV = ndc.xy * 0.5 + 0.5;
        if (testUV.x <= 0.002 || testUV.x >= 0.998 || testUV.y <= 0.002 || testUV.y >= 0.998) break;

        float sceneDepth = texture2D(depthtex0, testUV).r;
        if (sceneDepth < 0.999995) {
            vec4 sceneViewP = gbufferProjectionInverse * vec4(testUV * 2.0 - 1.0, sceneDepth * 2.0 - 1.0, 1.0);
            float sceneViewZ = abs(sceneViewP.w) > 0.0001 ? (sceneViewP.z / sceneViewP.w) : -far;
            float depthDiff = sceneViewZ - marchPos.z;
            float thickness = max(stepSize * 1.85, 0.75 + abs(marchPos.z) * 0.045);

            bool isHand = (sceneViewZ > -0.85 && sceneViewZ > viewPos.z + 0.25);
            if (!isHand && depthDiff > 0.0 && depthDiff < thickness) {
                float hitMat = texture2D(colortex1, testUV).r * 255.0;
                if (!(i < 2 && abs(hitMat - 2.0) < 0.45)) {
                    vec3 lo = prevPos;
                    vec3 hi = marchPos;
                    for (int b = 0; b < 5; b++) {
                        vec3 mid = 0.5 * (lo + hi);
                        vec4 mp = gbufferProjection * vec4(mid, 1.0);
                        vec3 mNdc = mp.xyz / max(abs(mp.w), 0.0001);
                        vec2 mUV = mNdc.xy * 0.5 + 0.5;
                        float md = texture2D(depthtex0, mUV).r;
                        vec4 msv = gbufferProjectionInverse * vec4(mUV * 2.0 - 1.0, md * 2.0 - 1.0, 1.0);
                        float msz = abs(msv.w) > 0.0001 ? (msv.z / msv.w) : -far;
                        if (msz > mid.z) hi = mid;
                        else lo = mid;
                    }
                    vec4 fp = gbufferProjection * vec4(hi, 1.0);
                    hitUV = (fp.xyz / max(abs(fp.w), 0.0001)).xy * 0.5 + 0.5;
                    hit = true;
                    break;
                }
            }
        }
        stepSize *= 1.15;
    }

    if (hit) {
        vec2 edge = min(hitUV, 1.0 - hitUV);
        float edgeFade = clamp(min(edge.x, edge.y) / 0.09, 0.0, 1.0);
        vec3 ssrCol = texture2D(colortex0, clamp(hitUV, 0.001, 0.999)).rgb;
        return mix(skyFallback, ssrCol, edgeFade);
    }

    vec4 skyClip = gbufferProjection * vec4(viewPos + reflView * max(far * 0.45, 96.0), 1.0);
    if (skyClip.w > 0.001) {
        vec2 skyUV = (skyClip.xy / skyClip.w) * 0.5 + 0.5;
        if (skyUV.x > 0.002 && skyUV.x < 0.998 && skyUV.y > 0.002 && skyUV.y < 0.998) {
            float skyD = texture2D(depthtex0, skyUV).r;
            if (skyD >= 0.998) {
                vec2 edge = min(skyUV, 1.0 - skyUV);
                float skyFade = clamp(min(edge.x, edge.y) / 0.10, 0.0, 1.0);
                return mix(skyFallback, texture2D(colortex0, skyUV).rgb, skyFade);
            }
        }
    }
    return skyFallback;
}

vec4 evalRealisticWater(vec2 coord, float depth, vec4 sceneCol, vec4 deepTint, float waveSpeed, float reflStrength, float worldSsrMix, float sunGlint) {
    if (depth >= 0.999995) return sceneCol;
    float mat = texture2D(colortex1, coord).r * 255.0;
    if (abs(mat - 2.0) >= 0.45) return sceneCol;

    vec4 clip = vec4(coord * 2.0 - 1.0, depth * 2.0 - 1.0, 1.0);
    vec4 view = gbufferProjectionInverse * clip;
    vec3 viewPos = abs(view.w) > 0.0001 ? (view.xyz / view.w) : vec3(0.0);
    vec3 feetPos = (gbufferModelViewInverse * vec4(viewPos, 1.0)).xyz;
    vec2 worldXZ = feetPos.xz + cameraPosition.xz;

    vec3 baseWorldN = texture2D(colortex2, coord).xyz * 2.0 - 1.0;
    if (dot(baseWorldN, baseWorldN) < 0.01) baseWorldN = vec3(0.0, 1.0, 0.0);
    baseWorldN = normalize(baseWorldN);

    float t = frameTimeCounter * waveSpeed;
    float wx = sin(worldXZ.x * 2.2 + t * 1.9) * cos(worldXZ.y * 1.8 - t * 1.3) * 0.055
             + cos(worldXZ.x * 5.0 - t * 2.4 + worldXZ.y * 2.1) * 0.024;
    float wz = cos(worldXZ.y * 2.3 + t * 1.7) * sin(worldXZ.x * 1.9 + t * 1.4) * 0.055
             + sin(worldXZ.y * 5.2 + t * 2.1 - worldXZ.x * 2.0) * 0.024;
    vec3 waveRaw = baseWorldN + vec3(wx, 0.0, wz);
    vec3 waveN = (dot(waveRaw, waveRaw) > 1e-6) ? normalize(waveRaw) : baseWorldN;

    vec3 viewDirW = (dot(feetPos, feetPos) > 1e-6) ? normalize(-feetPos) : vec3(0.0, 1.0, 0.0);
    float aboveSurface = smoothstep(-0.05, 0.15, dot(viewDirW, baseWorldN));
    float fresnel = pow(clamp(1.0 - abs(dot(viewDirW, waveN)), 0.0001, 1.0), 4.0);

    vec3 sunDirW = (dot(sunPosition, sunPosition) > 0.0001) ? normalize(mat3(gbufferModelViewInverse) * sunPosition) : vec3(0.0, 1.0, 0.0);
    vec3 upV = (dot(upPosition, upPosition) > 0.0001) ? normalize(upPosition) : vec3(0.0, 1.0, 0.0);
    float sunElev = (dot(sunPosition, sunPosition) > 0.0001) ? dot(normalize(sunPosition), upV) : 0.5;
    float dayMix = clamp(sunElev * 3.0 + 0.15, 0.0, 1.0);
    vec3 skyFallback = mix(vec3(0.05, 0.09, 0.20), vec3(0.42, 0.72, 0.98), dayMix);

    vec3 geomViewNraw = mat3(gbufferModelView) * baseWorldN;
    vec3 geomViewN = (dot(geomViewNraw, geomViewNraw) > 1e-6) ? normalize(geomViewNraw) : vec3(0.0, 0.0, 1.0);
    vec3 viewWaveNraw = mat3(gbufferModelView) * waveN;
    vec3 viewWaveN = (dot(viewWaveNraw, viewWaveNraw) > 1e-6) ? normalize(viewWaveNraw) : geomViewN;
    vec3 reflTarget = skyFallback;
    if (worldSsrMix > 0.005 && reflStrength > 0.005 && aboveSurface > 0.01) {
        vec3 worldRefl = evalWaterSSR(coord, viewPos, viewWaveN, geomViewN, skyFallback);
        reflTarget = mix(skyFallback, worldRefl, clamp(worldSsrMix, 0.0, 1.0) * aboveSurface);
    }

    vec3 halfSum = sunDirW + viewDirW;
    vec3 halfV = (dot(halfSum, halfSum) > 1e-6) ? normalize(halfSum) : waveN;
    float spec = pow(max(dot(waveN, halfV), 0.0001), 96.0) * sunGlint * max(sunElev, 0.0) * (1.0 - rainStrength * 0.8);

    vec3 tinted = mix(sceneCol.rgb, sceneCol.rgb * deepTint.rgb * 1.35 + deepTint.rgb * 0.16, 0.50);
    float reflFactor = clamp(fresnel * reflStrength + 0.12 * reflStrength, 0.0, 0.94);
    vec3 finalRgb = mix(tinted, reflTarget, reflFactor) + vec3(1.0, 0.95, 0.85) * spec;
    return vec4(finalRgb, sceneCol.a);
}

// --- Node Statements (inside main()) ---
float wmask_n = step(abs(texture2D(colortex1, uv).r * 255.0 - 2.0), 0.45) * step(rawDepth, 0.999995);
vec4 res_water_n = evalRealisticWater(uv, rawDepth, baseColor, vec4(0.08, 0.42, 0.62, 1.0), 1.2, 0.75, 0.90, 1.25);

// --- Output Pin Expressions ---
// out out (vec4) = res_water_n
// out isWater (float) = wmask_n

// =====================================================================
// GENERATED FILE (DEFAULT): shaders/composite.fsh
// =====================================================================
/*
 * Generated by Ambiantica Shader Studio for Iris / Minecraft
 * Shader: Node_fx_water_surface (Pass 1/1)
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

varying vec4 texcoord;

// --- Helper Functions ---
vec3 evalWaterSSR(vec2 coord, vec3 viewPos, vec3 viewWaveN, vec3 geomViewN, vec3 skyFallback) {
    vec3 viewDir = (dot(viewPos, viewPos) > 1e-6) ? normalize(viewPos) : vec3(0.0, 0.0, -1.0);
    vec3 reflView = reflect(viewDir, viewWaveN);
    if (dot(reflView, geomViewN) < 0.02) {
        reflView = reflect(viewDir, geomViewN);
    }
    reflView = normalize(reflView);

    float viewDist = length(viewPos);
    vec3 marchPos = viewPos + geomViewN * (0.06 + viewDist * 0.004);
    float stepSize = clamp(viewDist * 0.024, 0.24, 2.0);
    bool hit = false;
    vec2 hitUV = vec2(0.0);
    vec3 prevPos = marchPos;

    for (int i = 0; i < 30; i++) {
        prevPos = marchPos;
        marchPos += reflView * stepSize;
        if (marchPos.z > -max(near, 0.05) * 1.1) break;

        vec4 proj = gbufferProjection * vec4(marchPos, 1.0);
        if (abs(proj.w) < 0.0001) break;
        vec3 ndc = proj.xyz / proj.w;
        vec2 testUV = ndc.xy * 0.5 + 0.5;
        if (testUV.x <= 0.002 || testUV.x >= 0.998 || testUV.y <= 0.002 || testUV.y >= 0.998) break;

        float sceneDepth = texture2D(depthtex0, testUV).r;
        if (sceneDepth < 0.999995) {
            vec4 sceneViewP = gbufferProjectionInverse * vec4(testUV * 2.0 - 1.0, sceneDepth * 2.0 - 1.0, 1.0);
            float sceneViewZ = abs(sceneViewP.w) > 0.0001 ? (sceneViewP.z / sceneViewP.w) : -far;
            float depthDiff = sceneViewZ - marchPos.z;
            float thickness = max(stepSize * 1.85, 0.75 + abs(marchPos.z) * 0.045);

            bool isHand = (sceneViewZ > -0.85 && sceneViewZ > viewPos.z + 0.25);
            if (!isHand && depthDiff > 0.0 && depthDiff < thickness) {
                float hitMat = texture2D(colortex1, testUV).r * 255.0;
                if (!(i < 2 && abs(hitMat - 2.0) < 0.45)) {
                    vec3 lo = prevPos;
                    vec3 hi = marchPos;
                    for (int b = 0; b < 5; b++) {
                        vec3 mid = 0.5 * (lo + hi);
                        vec4 mp = gbufferProjection * vec4(mid, 1.0);
                        vec3 mNdc = mp.xyz / max(abs(mp.w), 0.0001);
                        vec2 mUV = mNdc.xy * 0.5 + 0.5;
                        float md = texture2D(depthtex0, mUV).r;
                        vec4 msv = gbufferProjectionInverse * vec4(mUV * 2.0 - 1.0, md * 2.0 - 1.0, 1.0);
                        float msz = abs(msv.w) > 0.0001 ? (msv.z / msv.w) : -far;
                        if (msz > mid.z) hi = mid;
                        else lo = mid;
                    }
                    vec4 fp = gbufferProjection * vec4(hi, 1.0);
                    hitUV = (fp.xyz / max(abs(fp.w), 0.0001)).xy * 0.5 + 0.5;
                    hit = true;
                    break;
                }
            }
        }
        stepSize *= 1.15;
    }

    if (hit) {
        vec2 edge = min(hitUV, 1.0 - hitUV);
        float edgeFade = clamp(min(edge.x, edge.y) / 0.09, 0.0, 1.0);
        vec3 ssrCol = texture2D(colortex0, clamp(hitUV, 0.001, 0.999)).rgb;
        return mix(skyFallback, ssrCol, edgeFade);
    }

    vec4 skyClip = gbufferProjection * vec4(viewPos + reflView * max(far * 0.45, 96.0), 1.0);
    if (skyClip.w > 0.001) {
        vec2 skyUV = (skyClip.xy / skyClip.w) * 0.5 + 0.5;
        if (skyUV.x > 0.002 && skyUV.x < 0.998 && skyUV.y > 0.002 && skyUV.y < 0.998) {
            float skyD = texture2D(depthtex0, skyUV).r;
            if (skyD >= 0.998) {
                vec2 edge = min(skyUV, 1.0 - skyUV);
                float skyFade = clamp(min(edge.x, edge.y) / 0.10, 0.0, 1.0);
                return mix(skyFallback, texture2D(colortex0, skyUV).rgb, skyFade);
            }
        }
    }
    return skyFallback;
}

vec4 evalRealisticWater(vec2 coord, float depth, vec4 sceneCol, vec4 deepTint, float waveSpeed, float reflStrength, float worldSsrMix, float sunGlint) {
    if (depth >= 0.999995) return sceneCol;
    float mat = texture2D(colortex1, coord).r * 255.0;
    if (abs(mat - 2.0) >= 0.45) return sceneCol;

    vec4 clip = vec4(coord * 2.0 - 1.0, depth * 2.0 - 1.0, 1.0);
    vec4 view = gbufferProjectionInverse * clip;
    vec3 viewPos = abs(view.w) > 0.0001 ? (view.xyz / view.w) : vec3(0.0);
    vec3 feetPos = (gbufferModelViewInverse * vec4(viewPos, 1.0)).xyz;
    vec2 worldXZ = feetPos.xz + cameraPosition.xz;

    vec3 baseWorldN = texture2D(colortex2, coord).xyz * 2.0 - 1.0;
    if (dot(baseWorldN, baseWorldN) < 0.01) baseWorldN = vec3(0.0, 1.0, 0.0);
    baseWorldN = normalize(baseWorldN);

    float t = frameTimeCounter * waveSpeed;
    float wx = sin(worldXZ.x * 2.2 + t * 1.9) * cos(worldXZ.y * 1.8 - t * 1.3) * 0.055
             + cos(worldXZ.x * 5.0 - t * 2.4 + worldXZ.y * 2.1) * 0.024;
    float wz = cos(worldXZ.y * 2.3 + t * 1.7) * sin(worldXZ.x * 1.9 + t * 1.4) * 0.055
             + sin(worldXZ.y * 5.2 + t * 2.1 - worldXZ.x * 2.0) * 0.024;
    vec3 waveRaw = baseWorldN + vec3(wx, 0.0, wz);
    vec3 waveN = (dot(waveRaw, waveRaw) > 1e-6) ? normalize(waveRaw) : baseWorldN;

    vec3 viewDirW = (dot(feetPos, feetPos) > 1e-6) ? normalize(-feetPos) : vec3(0.0, 1.0, 0.0);
    float aboveSurface = smoothstep(-0.05, 0.15, dot(viewDirW, baseWorldN));
    float fresnel = pow(clamp(1.0 - abs(dot(viewDirW, waveN)), 0.0001, 1.0), 4.0);

    vec3 sunDirW = (dot(sunPosition, sunPosition) > 0.0001) ? normalize(mat3(gbufferModelViewInverse) * sunPosition) : vec3(0.0, 1.0, 0.0);
    vec3 upV = (dot(upPosition, upPosition) > 0.0001) ? normalize(upPosition) : vec3(0.0, 1.0, 0.0);
    float sunElev = (dot(sunPosition, sunPosition) > 0.0001) ? dot(normalize(sunPosition), upV) : 0.5;
    float dayMix = clamp(sunElev * 3.0 + 0.15, 0.0, 1.0);
    vec3 skyFallback = mix(vec3(0.05, 0.09, 0.20), vec3(0.42, 0.72, 0.98), dayMix);

    vec3 geomViewNraw = mat3(gbufferModelView) * baseWorldN;
    vec3 geomViewN = (dot(geomViewNraw, geomViewNraw) > 1e-6) ? normalize(geomViewNraw) : vec3(0.0, 0.0, 1.0);
    vec3 viewWaveNraw = mat3(gbufferModelView) * waveN;
    vec3 viewWaveN = (dot(viewWaveNraw, viewWaveNraw) > 1e-6) ? normalize(viewWaveNraw) : geomViewN;
    vec3 reflTarget = skyFallback;
    if (worldSsrMix > 0.005 && reflStrength > 0.005 && aboveSurface > 0.01) {
        vec3 worldRefl = evalWaterSSR(coord, viewPos, viewWaveN, geomViewN, skyFallback);
        reflTarget = mix(skyFallback, worldRefl, clamp(worldSsrMix, 0.0, 1.0) * aboveSurface);
    }

    vec3 halfSum = sunDirW + viewDirW;
    vec3 halfV = (dot(halfSum, halfSum) > 1e-6) ? normalize(halfSum) : waveN;
    float spec = pow(max(dot(waveN, halfV), 0.0001), 96.0) * sunGlint * max(sunElev, 0.0) * (1.0 - rainStrength * 0.8);

    vec3 tinted = mix(sceneCol.rgb, sceneCol.rgb * deepTint.rgb * 1.35 + deepTint.rgb * 0.16, 0.50);
    float reflFactor = clamp(fresnel * reflStrength + 0.12 * reflStrength, 0.0, 0.94);
    vec3 finalRgb = mix(tinted, reflTarget, reflFactor) + vec3(1.0, 0.95, 0.85) * spec;
    return vec4(finalRgb, sceneCol.a);
}


void main() {
    vec2 uv = texcoord.st;
    vec4 baseColor = texture2D(colortex0, uv);
    float rawDepth = texture2D(depthtex0, uv).r;

    // --- Node Evaluations ---
    vec4 tex_tex = texture2D(colortex0, uv);
    float wmask_n = step(abs(texture2D(colortex1, uv).r * 255.0 - 2.0), 0.45) * step(rawDepth, 0.999995);
    vec4 res_water_n = evalRealisticWater(uv, rawDepth, tex_tex, vec4(0.08, 0.42, 0.62, 1.0), 1.2, 0.75, 0.90, 1.25);

    // --- Pass Output ---
    gl_FragData[0] = res_water_n;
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

