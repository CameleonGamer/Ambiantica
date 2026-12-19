/*
 * =====================================================================
 * Ambiantica Node GLSL Export
 * =====================================================================
 * Node Title             : Rain Puddles & Wetness
 * Type ID                : fx_rain_puddles
 * Category               : WATER
 * Java Source            : src/main/java/com/ambiantica/nodes/impl/RainPuddlesNode.java
 * Requires Isolated Pass : true
 * Compile Status         : OK
 * GLSL Parse Audit       : OK (0 issues)
 * Mode Variants Tested   : 2
 *
 * INPUT PINS (6):
 *   - color | "Input Color" | COLOR (vec4) | default = baseColor
 *   - coverage | "Puddle Coverage" | FLOAT (float) | default = 0.55
 *   - reflection | "Reflectivity" | FLOAT (float) | default = 0.78
 *   - rippleSpeed | "Raindrop Ripples" | FLOAT (float) | default = 1.0
 *   - wetDarken | "Wet Darkening" | FLOAT (float) | default = 0.35
 *   - amount | "Mask / Mix (0..1)" | FLOAT (float) | default = 1.0
 *
 * OUTPUT PINS (2):
 *   - out | "Result" | COLOR (vec4) => res_pud_n
 *   - puddleMask | "Puddle Mask (0..1)" | FLOAT (float) => pud_mask_n_v.x
 *
 * DEFAULT PROPERTIES:
 *   - mode = RAIN_AUTO
 *
 * REQUIRED SHADER FEATURES: [GBUFFERS_TERRAIN]
 * Note: Shared passthrough composite.vsh / final.vsh / final.fsh are in _STANDARD_TEMPLATES.glsl
 */

// =====================================================================
// SECTION 1: DIRECT NODE EMISSION (DEFAULT)
// =====================================================================
// --- Node Helper Functions ---
vec3 reconstructPuddleFeetPos(vec2 coord, float depth) {
    vec4 clip = vec4(coord * 2.0 - 1.0, depth * 2.0 - 1.0, 1.0);
    vec4 view = gbufferProjectionInverse * clip;
    vec3 viewPos = abs(view.w) > 0.0001 ? (view.xyz / view.w) : vec3(0.0);
    return (gbufferModelViewInverse * vec4(viewPos, 1.0)).xyz;
}

vec2 puddleHash22(vec2 p) {
    vec3 p3 = fract(vec3(p.xyx) * vec3(0.1031, 0.1030, 0.0973));
    p3 += dot(p3, p3.yzx + 33.33);
    return fract((p3.xx + p3.yz) * p3.zy);
}
float puddleNoise(vec2 p) {
    vec2 i = floor(p);
    vec2 f = fract(p);
    vec2 u = f * f * (3.0 - 2.0 * f);
    return mix(mix(puddleHash22(i).x, puddleHash22(i + vec2(1.0, 0.0)).x, u.x),
               mix(puddleHash22(i + vec2(0.0, 1.0)).x, puddleHash22(i + vec2(1.0, 1.0)).x, u.x), u.y);
}
float puddleFbm(vec2 p) {
    float v = 0.0;
    float a = 0.5;
    for (int i = 0; i < 3; i++) {
        v += a * puddleNoise(p);
        p = p * 2.05 + vec2(17.3, 9.2);
        a *= 0.5;
    }
    return v;
}
vec2 evalPuddleRipples(vec2 worldXZ, float t) {
    vec2 totalN = vec2(0.0);
    for (int layer = 0; layer < 2; layer++) {
        vec2 sc = worldXZ * (layer == 0 ? 2.4 : 3.7) + float(layer) * vec2(11.3, 7.1);
        vec2 cell = floor(sc);
        vec2 f = fract(sc) - 0.5;
        vec2 rnd = puddleHash22(cell + float(layer) * 53.0);
        float phase = fract(t * 0.85 + rnd.x);
        vec2 center = (rnd - 0.5) * 0.45;
        vec2 delta = f - center;
        float dist = length(delta);
        float ringR = phase * 0.45;
        float ring = exp(-abs(dist - ringR) * 28.0) * sin((dist - ringR) * 42.0)
                   * (1.0 - phase) * smoothstep(0.0, 0.12, phase);
        vec2 dir = dist > 0.001 ? (delta / dist) : vec2(0.0);
        totalN += dir * ring;
    }
    return totalN;
}
vec3 evalPuddleSSR(vec2 coord, vec3 viewPos, vec3 reflView, vec3 geomViewN, vec3 skyFallback) {
    float viewDist = length(viewPos);
    vec3 marchPos = viewPos + geomViewN * (0.04 + viewDist * 0.003);
    float stepSize = clamp(viewDist * 0.032, 0.20, 1.6);
    for (int i = 0; i < 16; i++) {
        marchPos += reflView * stepSize;
        if (marchPos.z > -max(near, 0.05) * 1.1) break;
        vec4 proj = gbufferProjection * vec4(marchPos, 1.0);
        if (abs(proj.w) < 0.0001) break;
        vec2 testUV = (proj.xy / proj.w) * 0.5 + 0.5;
        if (testUV.x <= 0.003 || testUV.x >= 0.997 || testUV.y <= 0.003 || testUV.y >= 0.997) break;
        float sd = texture2D(depthtex0, testUV).r;
        if (sd < 0.999995) {
            vec4 sv = gbufferProjectionInverse * vec4(testUV * 2.0 - 1.0, sd * 2.0 - 1.0, 1.0);
            float sz = abs(sv.w) > 0.0001 ? (sv.z / sv.w) : -far;
            float diff = sz - marchPos.z;
            float thick = max(stepSize * 2.0, 0.65 + abs(marchPos.z) * 0.05);
            bool isHand = (sz > -0.85 && sz > viewPos.z + 0.25);
            if (!isHand && diff > 0.0 && diff < thick) {
                vec2 edge = min(testUV, 1.0 - testUV);
                float fade = clamp(min(edge.x, edge.y) / 0.10, 0.0, 1.0);
                return mix(skyFallback, texture2D(colortex0, testUV).rgb, fade);
            }
        }
        stepSize *= 1.18;
    }
    vec4 skyClip = gbufferProjection * vec4(viewPos + reflView * max(far * 0.45, 96.0), 1.0);
    if (skyClip.w > 0.001) {
        vec2 skyUV = (skyClip.xy / skyClip.w) * 0.5 + 0.5;
        if (skyUV.x > 0.003 && skyUV.x < 0.997 && skyUV.y > 0.003 && skyUV.y < 0.997) {
            if (texture2D(depthtex0, skyUV).r >= 0.998) {
                vec2 edge = min(skyUV, 1.0 - skyUV);
                float skyFade = clamp(min(edge.x, edge.y) / 0.10, 0.0, 1.0);
                return mix(skyFallback, texture2D(colortex0, skyUV).rgb, skyFade);
            }
        }
    }
    return skyFallback;
}
vec2 evalRainPuddleMasks(vec2 coord, float depth, float coverage, float amount, float rainOnly) {
    float amt = clamp(amount, 0.0, 1.0);
    float wetTrigger = (rainOnly > 0.5) ? smoothstep(0.02, 0.85, rainStrength) * amt : amt;
    if (wetTrigger <= 0.002 || depth >= 0.999995) return vec2(0.0);

    vec4 matData = texture2D(colortex1, coord);
    float mat = matData.r * 255.0;
    if (abs(mat - 2.0) < 0.45 || abs(mat - 3.0) < 0.45 || abs(mat - 6.0) < 0.45) return vec2(0.0);

    vec3 wNorm = texture2D(colortex2, coord).xyz * 2.0 - 1.0;
    if (dot(wNorm, wNorm) < 0.01) return vec2(0.0);
    wNorm = normalize(wNorm);

    float flatTop = smoothstep(0.72, 0.92, wNorm.y);
    float skyExposed = smoothstep(0.60, 0.92, matData.b);
    float isFoliage = max(step(abs(mat - 1.0), 0.45), step(abs(mat - 5.0), 0.45));
    float baseWet = skyExposed * wetTrigger;
    if (flatTop <= 0.01) return vec2(0.0, baseWet * 0.6);

    vec3 feetPos = reconstructPuddleFeetPos(coord, depth);
    vec2 worldXZ = feetPos.xz + cameraPosition.xz;
    float distFade = 1.0 - smoothstep(42.0, 96.0, length(feetPos));
    float n = puddleFbm(worldXZ * 0.16);
    float thresh = mix(0.88, 0.24, clamp(coverage, 0.0, 1.0));
    float pool = smoothstep(thresh - 0.10, thresh + 0.08, n)
               * flatTop * skyExposed * wetTrigger * distFade * (1.0 - isFoliage * 0.85);
    return vec2(clamp(pool, 0.0, 1.0), clamp(baseWet, 0.0, 1.0));
}
vec4 evalRainPuddlesColor(vec2 coord, float depth, vec4 sceneCol, vec2 masks,
                          float reflectivity, float rippleSpeed, float wetDarken) {
    float pool = masks.x;
    float wet = masks.y;
    if (pool <= 0.002 && wet <= 0.002) return sceneCol;

    vec3 darkCol = mix(sceneCol.rgb, sceneCol.rgb * (1.0 - clamp(wetDarken, 0.0, 0.8) * 0.65), wet);
    if (pool <= 0.002) return vec4(darkCol, sceneCol.a);

    vec4 clip = vec4(coord * 2.0 - 1.0, depth * 2.0 - 1.0, 1.0);
    vec4 view = gbufferProjectionInverse * clip;
    vec3 viewPos = abs(view.w) > 0.0001 ? (view.xyz / view.w) : vec3(0.0, 0.0, -1.0);
    vec3 feetPos = (gbufferModelViewInverse * vec4(viewPos, 1.0)).xyz;
    vec2 worldXZ = feetPos.xz + cameraPosition.xz;

    vec2 ripOff = (rippleSpeed > 0.01) ? evalPuddleRipples(worldXZ, frameTimeCounter * rippleSpeed) * 0.14 : vec2(0.0);
    vec3 puddleN = normalize(vec3(ripOff.x, 1.0, ripOff.y));
    vec3 vpRaw = mat3(gbufferModelView) * puddleN;
    vec3 viewPuddleN = (dot(vpRaw, vpRaw) > 1e-6) ? normalize(vpRaw) : vec3(0.0, 1.0, 0.0);
    vec3 viewDirW = (dot(feetPos, feetPos) > 1e-6) ? normalize(-feetPos) : vec3(0.0, 1.0, 0.0);

    vec3 upV = (dot(upPosition, upPosition) > 0.0001) ? normalize(upPosition) : vec3(0.0, 1.0, 0.0);
    float sunElev = (dot(sunPosition, sunPosition) > 0.0001) ? dot(normalize(sunPosition), upV) : 0.5;
    float dayMix = clamp(sunElev * 3.0 + 0.15, 0.0, 1.0);
    vec3 skyFallback = mix(vec3(0.08, 0.10, 0.16), vec3(0.45, 0.56, 0.68), dayMix);
    skyFallback = mix(skyFallback, vec3(0.32, 0.37, 0.44), clamp(rainStrength * 0.7, 0.0, 0.7));

    vec3 viewDir = (dot(viewPos, viewPos) > 1e-6) ? normalize(viewPos) : vec3(0.0, 0.0, -1.0);
    vec3 gvnRaw = mat3(gbufferModelView) * vec3(0.0, 1.0, 0.0);
    vec3 geomViewN = (dot(gvnRaw, gvnRaw) > 1e-6) ? normalize(gvnRaw) : vec3(0.0, 1.0, 0.0);
    vec3 reflView = reflect(viewDir, viewPuddleN);
    if (dot(reflView, geomViewN) < 0.02) reflView = reflect(viewDir, geomViewN);
    vec3 reflDir = (dot(reflView, reflView) > 1e-6) ? normalize(reflView) : geomViewN;
    vec3 reflRgb = evalPuddleSSR(coord, viewPos, reflDir, geomViewN, skyFallback);

    float fresnel = pow(clamp(1.0 - max(dot(viewDirW, puddleN), 0.0), 0.0001, 1.0), 3.2);
    float reflWeight = clamp((0.18 + fresnel * 0.78) * clamp(reflectivity, 0.0, 1.0) * pool, 0.0, 0.92);
    return vec4(mix(darkCol * mix(1.0, 0.82, pool), reflRgb, reflWeight), sceneCol.a);
}

// --- Node Statements (inside main()) ---
vec2 pud_mask_n_v = evalRainPuddleMasks(uv, rawDepth, 0.55, 1.0, 1.0);
vec4 res_pud_n = evalRainPuddlesColor(uv, rawDepth, baseColor, pud_mask_n_v, 0.78, 1.0, 0.35);

// --- Output Pin Expressions ---
// out out (vec4) = res_pud_n
// out puddleMask (float) = pud_mask_n_v.x

// =====================================================================
// GENERATED FILE (DEFAULT): shaders/composite.fsh
// =====================================================================
/*
 * Generated by Ambiantica Shader Studio for Iris / Minecraft
 * Shader: Node_fx_rain_puddles (Pass 1/1)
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
vec3 reconstructPuddleFeetPos(vec2 coord, float depth) {
    vec4 clip = vec4(coord * 2.0 - 1.0, depth * 2.0 - 1.0, 1.0);
    vec4 view = gbufferProjectionInverse * clip;
    vec3 viewPos = abs(view.w) > 0.0001 ? (view.xyz / view.w) : vec3(0.0);
    return (gbufferModelViewInverse * vec4(viewPos, 1.0)).xyz;
}


vec2 puddleHash22(vec2 p) {
    vec3 p3 = fract(vec3(p.xyx) * vec3(0.1031, 0.1030, 0.0973));
    p3 += dot(p3, p3.yzx + 33.33);
    return fract((p3.xx + p3.yz) * p3.zy);
}
float puddleNoise(vec2 p) {
    vec2 i = floor(p);
    vec2 f = fract(p);
    vec2 u = f * f * (3.0 - 2.0 * f);
    return mix(mix(puddleHash22(i).x, puddleHash22(i + vec2(1.0, 0.0)).x, u.x),
               mix(puddleHash22(i + vec2(0.0, 1.0)).x, puddleHash22(i + vec2(1.0, 1.0)).x, u.x), u.y);
}
float puddleFbm(vec2 p) {
    float v = 0.0;
    float a = 0.5;
    for (int i = 0; i < 3; i++) {
        v += a * puddleNoise(p);
        p = p * 2.05 + vec2(17.3, 9.2);
        a *= 0.5;
    }
    return v;
}
vec2 evalPuddleRipples(vec2 worldXZ, float t) {
    vec2 totalN = vec2(0.0);
    for (int layer = 0; layer < 2; layer++) {
        vec2 sc = worldXZ * (layer == 0 ? 2.4 : 3.7) + float(layer) * vec2(11.3, 7.1);
        vec2 cell = floor(sc);
        vec2 f = fract(sc) - 0.5;
        vec2 rnd = puddleHash22(cell + float(layer) * 53.0);
        float phase = fract(t * 0.85 + rnd.x);
        vec2 center = (rnd - 0.5) * 0.45;
        vec2 delta = f - center;
        float dist = length(delta);
        float ringR = phase * 0.45;
        float ring = exp(-abs(dist - ringR) * 28.0) * sin((dist - ringR) * 42.0)
                   * (1.0 - phase) * smoothstep(0.0, 0.12, phase);
        vec2 dir = dist > 0.001 ? (delta / dist) : vec2(0.0);
        totalN += dir * ring;
    }
    return totalN;
}
vec3 evalPuddleSSR(vec2 coord, vec3 viewPos, vec3 reflView, vec3 geomViewN, vec3 skyFallback) {
    float viewDist = length(viewPos);
    vec3 marchPos = viewPos + geomViewN * (0.04 + viewDist * 0.003);
    float stepSize = clamp(viewDist * 0.032, 0.20, 1.6);
    for (int i = 0; i < 16; i++) {
        marchPos += reflView * stepSize;
        if (marchPos.z > -max(near, 0.05) * 1.1) break;
        vec4 proj = gbufferProjection * vec4(marchPos, 1.0);
        if (abs(proj.w) < 0.0001) break;
        vec2 testUV = (proj.xy / proj.w) * 0.5 + 0.5;
        if (testUV.x <= 0.003 || testUV.x >= 0.997 || testUV.y <= 0.003 || testUV.y >= 0.997) break;
        float sd = texture2D(depthtex0, testUV).r;
        if (sd < 0.999995) {
            vec4 sv = gbufferProjectionInverse * vec4(testUV * 2.0 - 1.0, sd * 2.0 - 1.0, 1.0);
            float sz = abs(sv.w) > 0.0001 ? (sv.z / sv.w) : -far;
            float diff = sz - marchPos.z;
            float thick = max(stepSize * 2.0, 0.65 + abs(marchPos.z) * 0.05);
            bool isHand = (sz > -0.85 && sz > viewPos.z + 0.25);
            if (!isHand && diff > 0.0 && diff < thick) {
                vec2 edge = min(testUV, 1.0 - testUV);
                float fade = clamp(min(edge.x, edge.y) / 0.10, 0.0, 1.0);
                return mix(skyFallback, texture2D(colortex0, testUV).rgb, fade);
            }
        }
        stepSize *= 1.18;
    }
    vec4 skyClip = gbufferProjection * vec4(viewPos + reflView * max(far * 0.45, 96.0), 1.0);
    if (skyClip.w > 0.001) {
        vec2 skyUV = (skyClip.xy / skyClip.w) * 0.5 + 0.5;
        if (skyUV.x > 0.003 && skyUV.x < 0.997 && skyUV.y > 0.003 && skyUV.y < 0.997) {
            if (texture2D(depthtex0, skyUV).r >= 0.998) {
                vec2 edge = min(skyUV, 1.0 - skyUV);
                float skyFade = clamp(min(edge.x, edge.y) / 0.10, 0.0, 1.0);
                return mix(skyFallback, texture2D(colortex0, skyUV).rgb, skyFade);
            }
        }
    }
    return skyFallback;
}
vec2 evalRainPuddleMasks(vec2 coord, float depth, float coverage, float amount, float rainOnly) {
    float amt = clamp(amount, 0.0, 1.0);
    float wetTrigger = (rainOnly > 0.5) ? smoothstep(0.02, 0.85, rainStrength) * amt : amt;
    if (wetTrigger <= 0.002 || depth >= 0.999995) return vec2(0.0);

    vec4 matData = texture2D(colortex1, coord);
    float mat = matData.r * 255.0;
    if (abs(mat - 2.0) < 0.45 || abs(mat - 3.0) < 0.45 || abs(mat - 6.0) < 0.45) return vec2(0.0);

    vec3 wNorm = texture2D(colortex2, coord).xyz * 2.0 - 1.0;
    if (dot(wNorm, wNorm) < 0.01) return vec2(0.0);
    wNorm = normalize(wNorm);

    float flatTop = smoothstep(0.72, 0.92, wNorm.y);
    float skyExposed = smoothstep(0.60, 0.92, matData.b);
    float isFoliage = max(step(abs(mat - 1.0), 0.45), step(abs(mat - 5.0), 0.45));
    float baseWet = skyExposed * wetTrigger;
    if (flatTop <= 0.01) return vec2(0.0, baseWet * 0.6);

    vec3 feetPos = reconstructPuddleFeetPos(coord, depth);
    vec2 worldXZ = feetPos.xz + cameraPosition.xz;
    float distFade = 1.0 - smoothstep(42.0, 96.0, length(feetPos));
    float n = puddleFbm(worldXZ * 0.16);
    float thresh = mix(0.88, 0.24, clamp(coverage, 0.0, 1.0));
    float pool = smoothstep(thresh - 0.10, thresh + 0.08, n)
               * flatTop * skyExposed * wetTrigger * distFade * (1.0 - isFoliage * 0.85);
    return vec2(clamp(pool, 0.0, 1.0), clamp(baseWet, 0.0, 1.0));
}
vec4 evalRainPuddlesColor(vec2 coord, float depth, vec4 sceneCol, vec2 masks,
                          float reflectivity, float rippleSpeed, float wetDarken) {
    float pool = masks.x;
    float wet = masks.y;
    if (pool <= 0.002 && wet <= 0.002) return sceneCol;

    vec3 darkCol = mix(sceneCol.rgb, sceneCol.rgb * (1.0 - clamp(wetDarken, 0.0, 0.8) * 0.65), wet);
    if (pool <= 0.002) return vec4(darkCol, sceneCol.a);

    vec4 clip = vec4(coord * 2.0 - 1.0, depth * 2.0 - 1.0, 1.0);
    vec4 view = gbufferProjectionInverse * clip;
    vec3 viewPos = abs(view.w) > 0.0001 ? (view.xyz / view.w) : vec3(0.0, 0.0, -1.0);
    vec3 feetPos = (gbufferModelViewInverse * vec4(viewPos, 1.0)).xyz;
    vec2 worldXZ = feetPos.xz + cameraPosition.xz;

    vec2 ripOff = (rippleSpeed > 0.01) ? evalPuddleRipples(worldXZ, frameTimeCounter * rippleSpeed) * 0.14 : vec2(0.0);
    vec3 puddleN = normalize(vec3(ripOff.x, 1.0, ripOff.y));
    vec3 vpRaw = mat3(gbufferModelView) * puddleN;
    vec3 viewPuddleN = (dot(vpRaw, vpRaw) > 1e-6) ? normalize(vpRaw) : vec3(0.0, 1.0, 0.0);
    vec3 viewDirW = (dot(feetPos, feetPos) > 1e-6) ? normalize(-feetPos) : vec3(0.0, 1.0, 0.0);

    vec3 upV = (dot(upPosition, upPosition) > 0.0001) ? normalize(upPosition) : vec3(0.0, 1.0, 0.0);
    float sunElev = (dot(sunPosition, sunPosition) > 0.0001) ? dot(normalize(sunPosition), upV) : 0.5;
    float dayMix = clamp(sunElev * 3.0 + 0.15, 0.0, 1.0);
    vec3 skyFallback = mix(vec3(0.08, 0.10, 0.16), vec3(0.45, 0.56, 0.68), dayMix);
    skyFallback = mix(skyFallback, vec3(0.32, 0.37, 0.44), clamp(rainStrength * 0.7, 0.0, 0.7));

    vec3 viewDir = (dot(viewPos, viewPos) > 1e-6) ? normalize(viewPos) : vec3(0.0, 0.0, -1.0);
    vec3 gvnRaw = mat3(gbufferModelView) * vec3(0.0, 1.0, 0.0);
    vec3 geomViewN = (dot(gvnRaw, gvnRaw) > 1e-6) ? normalize(gvnRaw) : vec3(0.0, 1.0, 0.0);
    vec3 reflView = reflect(viewDir, viewPuddleN);
    if (dot(reflView, geomViewN) < 0.02) reflView = reflect(viewDir, geomViewN);
    vec3 reflDir = (dot(reflView, reflView) > 1e-6) ? normalize(reflView) : geomViewN;
    vec3 reflRgb = evalPuddleSSR(coord, viewPos, reflDir, geomViewN, skyFallback);

    float fresnel = pow(clamp(1.0 - max(dot(viewDirW, puddleN), 0.0), 0.0001, 1.0), 3.2);
    float reflWeight = clamp((0.18 + fresnel * 0.78) * clamp(reflectivity, 0.0, 1.0) * pool, 0.0, 0.92);
    return vec4(mix(darkCol * mix(1.0, 0.82, pool), reflRgb, reflWeight), sceneCol.a);
}


void main() {
    vec2 uv = texcoord.st;
    vec4 baseColor = texture2D(colortex0, uv);
    float rawDepth = texture2D(depthtex0, uv).r;

    // --- Node Evaluations ---
    vec4 tex_tex = texture2D(colortex0, uv);
    vec2 pud_mask_n_v = evalRainPuddleMasks(uv, rawDepth, 0.55, 1.0, 1.0);
    vec4 res_pud_n = evalRainPuddlesColor(uv, rawDepth, tex_tex, pud_mask_n_v, 0.78, 1.0, 0.35);

    // --- Pass Output ---
    gl_FragData[0] = res_pud_n;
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
// SECTION 3: SELECTOR / MODE VARIANTS (1)
// =====================================================================

// ---------------------------------------------------------------------
// VARIANT: mode = ALWAYS
// ---------------------------------------------------------------------
vec2 pud_mask_n_v = evalRainPuddleMasks(uv, rawDepth, 0.55, 1.0, 0.0);
vec4 res_pud_n = evalRainPuddlesColor(uv, rawDepth, baseColor, pud_mask_n_v, 0.78, 1.0, 0.35);
// out out = res_pud_n
// out puddleMask = pud_mask_n_v.x

