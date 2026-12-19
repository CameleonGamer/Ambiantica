/*
 * =====================================================================
 * Ambiantica Node GLSL Export
 * =====================================================================
 * Node Title             : Block Detail Overlay
 * Type ID                : fx_block_overlay
 * Category               : NOISE
 * Java Source            : src/main/java/com/ambiantica/nodes/impl/BlockDetailOverlayNode.java
 * Requires Isolated Pass : false
 * Compile Status         : OK
 * GLSL Parse Audit       : OK (0 issues)
 * Mode Variants Tested   : 0
 *
 * INPUT PINS (5):
 *   - color | "Block Color" | COLOR (vec4) | default = baseColor
 *   - overlayColor | "Detail Color" | COLOR (vec4) | default = vec4(0.3, 0.75, 0.35, 1.0)
 *   - scale | "Pattern Scale" | FLOAT (float) | default = 25.0
 *   - density | "Detail Density" | FLOAT (float) | default = 0.55
 *   - topOnly | "Top Faces Only (0/1)" | FLOAT (float) | default = 1.0
 *
 * OUTPUT PINS (2):
 *   - out | "Result" | COLOR (vec4) => res_det_n
 *   - mask | "Detail Mask (0..1)" | FLOAT (float) => det_mask_n
 *
 * DEFAULT PROPERTIES:
 *   (none)
 * Note: Shared passthrough composite.vsh / final.vsh / final.fsh are in _STANDARD_TEMPLATES.glsl
 */

// =====================================================================
// SECTION 1: DIRECT NODE EMISSION (DEFAULT)
// =====================================================================
// --- Node Helper Functions ---
vec3 reconstructDetailViewN(vec2 coord, float depth) {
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

vec3 reconstructDetailFeetPos(vec2 coord, float depth) {
    vec4 clip = vec4(coord * 2.0 - 1.0, depth * 2.0 - 1.0, 1.0);
    vec4 view = gbufferProjectionInverse * clip;
    vec3 viewPos = abs(view.w) > 0.0001 ? (view.xyz / view.w) : vec3(0.0);
    return (gbufferModelViewInverse * vec4(viewPos, 1.0)).xyz;
}

float hash21Detail(vec2 p) {
    p = fract(p * vec2(123.34, 456.21));
    p += dot(p, p + 45.32);
    return fract(p.x * p.y);
}
float valueNoiseDetail(vec2 p) {
    vec2 i = floor(p);
    vec2 f = fract(p);
    vec2 u = f * f * (3.0 - 2.0 * f);
    return mix(mix(hash21Detail(i + vec2(0.0,0.0)), hash21Detail(i + vec2(1.0,0.0)), u.x),
               mix(hash21Detail(i + vec2(0.0,1.0)), hash21Detail(i + vec2(1.0,1.0)), u.x), u.y);
}
vec3 reconstructDetailNormal(vec2 coord, float depth) {
    if (depth >= 0.999995) return vec3(0.0, 0.0, 0.0);
    vec3 viewN = reconstructDetailViewN(coord, depth);
    vec3 worldN = mat3(gbufferModelViewInverse) * viewN;
    return (dot(worldN, worldN) > 1e-8) ? normalize(worldN) : vec3(0.0, 1.0, 0.0);
}
float sampleTriplanarBlockDetail(vec3 wpos, vec3 wnorm, float sc) {
    vec3 blend = abs(wnorm);
    blend /= max(blend.x + blend.y + blend.z, 0.0001);
    float nXY = valueNoiseDetail(wpos.xy * sc);
    float nXZ = valueNoiseDetail(wpos.xz * sc);
    float nZY = valueNoiseDetail(wpos.zy * sc);
    return nZY * blend.x + nXZ * blend.y + nXY * blend.z;
}

// --- Node Statements (inside main()) ---
float det_mask_n_d = texture2D(depthtex0, uv).r;
vec3 det_mask_n_wnorm = reconstructDetailNormal(uv, det_mask_n_d);
vec3 det_mask_n_wpos = reconstructDetailFeetPos(uv, det_mask_n_d) + cameraPosition;
float det_mask_n_noise = sampleTriplanarBlockDetail(det_mask_n_wpos, det_mask_n_wnorm, (25.0) * 0.25);
float det_mask_n_isSurf = step(det_mask_n_d, 0.999995);
float det_mask_n_isTop = step(0.65, det_mask_n_wnorm.y);
float det_mask_n_dirFilter = mix(1.0, det_mask_n_isTop, clamp(1.0, 0.0, 1.0));
float det_mask_n = step(1.0 - 0.55, det_mask_n_noise) * det_mask_n_isSurf * det_mask_n_dirFilter;
vec4 res_det_n = vec4(mix((baseColor).rgb, (vec4(0.3, 0.75, 0.35, 1.0)).rgb, det_mask_n * (vec4(0.3, 0.75, 0.35, 1.0)).a), (baseColor).a);

// --- Output Pin Expressions ---
// out out (vec4) = res_det_n
// out mask (float) = det_mask_n

// =====================================================================
// GENERATED FILE (DEFAULT): shaders/composite.fsh
// =====================================================================
/*
 * Generated by Ambiantica Shader Studio for Iris / Minecraft
 * Shader: Node_fx_block_overlay (Pass 1/1)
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
vec3 reconstructDetailViewN(vec2 coord, float depth) {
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


vec3 reconstructDetailFeetPos(vec2 coord, float depth) {
    vec4 clip = vec4(coord * 2.0 - 1.0, depth * 2.0 - 1.0, 1.0);
    vec4 view = gbufferProjectionInverse * clip;
    vec3 viewPos = abs(view.w) > 0.0001 ? (view.xyz / view.w) : vec3(0.0);
    return (gbufferModelViewInverse * vec4(viewPos, 1.0)).xyz;
}


float hash21Detail(vec2 p) {
    p = fract(p * vec2(123.34, 456.21));
    p += dot(p, p + 45.32);
    return fract(p.x * p.y);
}
float valueNoiseDetail(vec2 p) {
    vec2 i = floor(p);
    vec2 f = fract(p);
    vec2 u = f * f * (3.0 - 2.0 * f);
    return mix(mix(hash21Detail(i + vec2(0.0,0.0)), hash21Detail(i + vec2(1.0,0.0)), u.x),
               mix(hash21Detail(i + vec2(0.0,1.0)), hash21Detail(i + vec2(1.0,1.0)), u.x), u.y);
}
vec3 reconstructDetailNormal(vec2 coord, float depth) {
    if (depth >= 0.999995) return vec3(0.0, 0.0, 0.0);
    vec3 viewN = reconstructDetailViewN(coord, depth);
    vec3 worldN = mat3(gbufferModelViewInverse) * viewN;
    return (dot(worldN, worldN) > 1e-8) ? normalize(worldN) : vec3(0.0, 1.0, 0.0);
}
float sampleTriplanarBlockDetail(vec3 wpos, vec3 wnorm, float sc) {
    vec3 blend = abs(wnorm);
    blend /= max(blend.x + blend.y + blend.z, 0.0001);
    float nXY = valueNoiseDetail(wpos.xy * sc);
    float nXZ = valueNoiseDetail(wpos.xz * sc);
    float nZY = valueNoiseDetail(wpos.zy * sc);
    return nZY * blend.x + nXZ * blend.y + nXY * blend.z;
}


void main() {
    vec2 uv = texcoord.st;
    vec4 baseColor = texture2D(colortex0, uv);
    float rawDepth = texture2D(depthtex0, uv).r;

    // --- Node Evaluations ---
    vec4 tex_tex = texture2D(colortex0, uv);
    float det_mask_n_d = texture2D(depthtex0, uv).r;
    vec3 det_mask_n_wnorm = reconstructDetailNormal(uv, det_mask_n_d);
    vec3 det_mask_n_wpos = reconstructDetailFeetPos(uv, det_mask_n_d) + cameraPosition;
    float det_mask_n_noise = sampleTriplanarBlockDetail(det_mask_n_wpos, det_mask_n_wnorm, (25.0) * 0.25);
    float det_mask_n_isSurf = step(det_mask_n_d, 0.999995);
    float det_mask_n_isTop = step(0.65, det_mask_n_wnorm.y);
    float det_mask_n_dirFilter = mix(1.0, det_mask_n_isTop, clamp(1.0, 0.0, 1.0));
    float det_mask_n = step(1.0 - 0.55, det_mask_n_noise) * det_mask_n_isSurf * det_mask_n_dirFilter;
    vec4 res_det_n = vec4(mix((tex_tex).rgb, (vec4(0.3, 0.75, 0.35, 1.0)).rgb, det_mask_n * (vec4(0.3, 0.75, 0.35, 1.0)).a), (tex_tex).a);

    // --- Pass Output ---
    gl_FragData[0] = res_det_n;
}

// =====================================================================
// GENERATED FILE (DEFAULT): shaders/shaders.properties
// =====================================================================
# Ambiantica Shaderpack Configuration
# Built for Iris Shaders & OptiFine

