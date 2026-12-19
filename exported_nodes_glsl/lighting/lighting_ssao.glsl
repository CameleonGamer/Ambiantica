/*
 * =====================================================================
 * Ambiantica Node GLSL Export
 * =====================================================================
 * Node Title             : Ambient Occlusion (SSAO)
 * Type ID                : lighting_ssao
 * Category               : LIGHTING
 * Java Source            : src/main/java/com/ambiantica/nodes/impl/SsaoNode.java
 * Requires Isolated Pass : false
 * Compile Status         : OK
 * GLSL Parse Audit       : OK (0 issues)
 * Mode Variants Tested   : 0
 *
 * INPUT PINS (5):
 *   - color | "Scene Color" | COLOR (vec4) | default = baseColor
 *   - aoColor | "AO Shadow Tint" | COLOR (vec4) | default = vec4(0.06, 0.08, 0.14, 1.0)
 *   - intensity | "AO Strength" | FLOAT (float) | default = 0.85
 *   - radius | "Sample Radius (m)" | FLOAT (float) | default = 1.35
 *   - bias | "Depth Bias" | FLOAT (float) | default = 0.03
 *
 * OUTPUT PINS (2):
 *   - out | "Result" | COLOR (vec4) => res_ssao_n
 *   - aoFactor | "AO Factor (0..1)" | FLOAT (float) => ssao_n
 *
 * DEFAULT PROPERTIES:
 *   (none)
 * Note: Shared passthrough composite.vsh / final.vsh / final.fsh are in _STANDARD_TEMPLATES.glsl
 */

// =====================================================================
// SECTION 1: DIRECT NODE EMISSION (DEFAULT)
// =====================================================================
// --- Node Helper Functions ---
vec3 ssaoViewPos(vec2 coord, float depth) {
    vec4 clip = vec4(coord * 2.0 - 1.0, depth * 2.0 - 1.0, 1.0);
    vec4 view = gbufferProjectionInverse * clip;
    return abs(view.w) > 0.0001 ? (view.xyz / view.w) : vec3(0.0, 0.0, -1.0);
}

vec3 ssaoViewNormal(vec2 coord, float depth) {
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

float evalSceneSSAO(vec2 coord, float depth, float radiusM, float bias) {
    if (depth >= 0.999995) return 1.0;
    vec3 pos = ssaoViewPos(coord, depth);
    float dist = length(pos);
    if (dist > 95.0) return 1.0;

    vec3 norm = ssaoViewNormal(coord, depth);
    float seed = fract(sin(dot(gl_FragCoord.xy, vec2(12.9898, 78.233))) * 43758.5453);
    vec3 randVec = normalize(vec3(cos(seed * 6.28318), sin(seed * 6.28318), 0.35));
    vec3 tRaw = randVec - norm * dot(randVec, norm);
    if (dot(tRaw, tRaw) <= 1e-6) {
        tRaw = abs(norm.y) < 0.9 ? cross(norm, vec3(0.0, 1.0, 0.0)) : cross(norm, vec3(1.0, 0.0, 0.0));
    }
    vec3 tangent = normalize(tRaw);
    vec3 bitangent = cross(norm, tangent);

    float occ = 0.0;
    float effRadius = clamp(radiusM, 0.15, 6.0);
    for (int i = 0; i < 10; i++) {
        float fi = (float(i) + 0.5) / 10.0;
        float ang = float(i) * 2.3999632 + seed * 6.28318;
        vec3 hemi = normalize(tangent * (cos(ang) * 0.75) + bitangent * (sin(ang) * 0.75) + norm * (0.25 + 0.75 * fi));
        vec3 sPos = pos + hemi * (effRadius * mix(0.25, 1.0, fi));

        vec4 proj = gbufferProjection * vec4(sPos, 1.0);
        if (abs(proj.w) < 0.0001) continue;
        vec2 sUV = (proj.xy / proj.w) * 0.5 + 0.5;
        if (sUV.x <= 0.002 || sUV.x >= 0.998 || sUV.y <= 0.002 || sUV.y >= 0.998) continue;

        float sDepth = texture2D(depthtex0, sUV).r;
        if (sDepth < 0.999995) {
            vec3 occPos = ssaoViewPos(sUV, sDepth);
            float rangeCheck = smoothstep(0.0, 1.0, effRadius / max(abs(pos.z - occPos.z), 0.001));
            occ += step(sPos.z + bias, occPos.z) * rangeCheck;
        }
    }
    float ao = clamp(1.0 - (occ / 10.0), 0.0, 1.0);
    return mix(ao, 1.0, smoothstep(75.0, 95.0, dist));
}

// --- Node Statements (inside main()) ---
float ssao_n = evalSceneSSAO(uv, rawDepth, 1.35, 0.03);
float ssao_n_str = clamp((1.0 - ssao_n) * max(0.85, 0.0), 0.0, 0.92);
vec4 res_ssao_n = vec4(mix((baseColor).rgb, (baseColor).rgb * (vec4(0.06, 0.08, 0.14, 1.0)).rgb, ssao_n_str), (baseColor).a);

// --- Output Pin Expressions ---
// out out (vec4) = res_ssao_n
// out aoFactor (float) = ssao_n

// =====================================================================
// GENERATED FILE (DEFAULT): shaders/composite.fsh
// =====================================================================
/*
 * Generated by Ambiantica Shader Studio for Iris / Minecraft
 * Shader: Node_lighting_ssao (Pass 1/1)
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
vec3 ssaoViewPos(vec2 coord, float depth) {
    vec4 clip = vec4(coord * 2.0 - 1.0, depth * 2.0 - 1.0, 1.0);
    vec4 view = gbufferProjectionInverse * clip;
    return abs(view.w) > 0.0001 ? (view.xyz / view.w) : vec3(0.0, 0.0, -1.0);
}


vec3 ssaoViewNormal(vec2 coord, float depth) {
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


float evalSceneSSAO(vec2 coord, float depth, float radiusM, float bias) {
    if (depth >= 0.999995) return 1.0;
    vec3 pos = ssaoViewPos(coord, depth);
    float dist = length(pos);
    if (dist > 95.0) return 1.0;

    vec3 norm = ssaoViewNormal(coord, depth);
    float seed = fract(sin(dot(gl_FragCoord.xy, vec2(12.9898, 78.233))) * 43758.5453);
    vec3 randVec = normalize(vec3(cos(seed * 6.28318), sin(seed * 6.28318), 0.35));
    vec3 tRaw = randVec - norm * dot(randVec, norm);
    if (dot(tRaw, tRaw) <= 1e-6) {
        tRaw = abs(norm.y) < 0.9 ? cross(norm, vec3(0.0, 1.0, 0.0)) : cross(norm, vec3(1.0, 0.0, 0.0));
    }
    vec3 tangent = normalize(tRaw);
    vec3 bitangent = cross(norm, tangent);

    float occ = 0.0;
    float effRadius = clamp(radiusM, 0.15, 6.0);
    for (int i = 0; i < 10; i++) {
        float fi = (float(i) + 0.5) / 10.0;
        float ang = float(i) * 2.3999632 + seed * 6.28318;
        vec3 hemi = normalize(tangent * (cos(ang) * 0.75) + bitangent * (sin(ang) * 0.75) + norm * (0.25 + 0.75 * fi));
        vec3 sPos = pos + hemi * (effRadius * mix(0.25, 1.0, fi));

        vec4 proj = gbufferProjection * vec4(sPos, 1.0);
        if (abs(proj.w) < 0.0001) continue;
        vec2 sUV = (proj.xy / proj.w) * 0.5 + 0.5;
        if (sUV.x <= 0.002 || sUV.x >= 0.998 || sUV.y <= 0.002 || sUV.y >= 0.998) continue;

        float sDepth = texture2D(depthtex0, sUV).r;
        if (sDepth < 0.999995) {
            vec3 occPos = ssaoViewPos(sUV, sDepth);
            float rangeCheck = smoothstep(0.0, 1.0, effRadius / max(abs(pos.z - occPos.z), 0.001));
            occ += step(sPos.z + bias, occPos.z) * rangeCheck;
        }
    }
    float ao = clamp(1.0 - (occ / 10.0), 0.0, 1.0);
    return mix(ao, 1.0, smoothstep(75.0, 95.0, dist));
}


void main() {
    vec2 uv = texcoord.st;
    vec4 baseColor = texture2D(colortex0, uv);
    float rawDepth = texture2D(depthtex0, uv).r;

    // --- Node Evaluations ---
    vec4 tex_tex = texture2D(colortex0, uv);
    float ssao_n = evalSceneSSAO(uv, rawDepth, 1.35, 0.03);
    float ssao_n_str = clamp((1.0 - ssao_n) * max(0.85, 0.0), 0.0, 0.92);
    vec4 res_ssao_n = vec4(mix((tex_tex).rgb, (tex_tex).rgb * (vec4(0.06, 0.08, 0.14, 1.0)).rgb, ssao_n_str), (tex_tex).a);

    // --- Pass Output ---
    gl_FragData[0] = res_ssao_n;
}

// =====================================================================
// GENERATED FILE (DEFAULT): shaders/shaders.properties
// =====================================================================
# Ambiantica Shaderpack Configuration
# Built for Iris Shaders & OptiFine

