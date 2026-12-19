/*
 * =====================================================================
 * Ambiantica Node GLSL Export
 * =====================================================================
 * Node Title             : Nether & End Atmosphere
 * Type ID                : atmosphere_dimension_sky
 * Category               : ATMOSPHERE
 * Java Source            : src/main/java/com/ambiantica/nodes/impl/DimensionSkyNode.java
 * Requires Isolated Pass : false
 * Compile Status         : OK
 * GLSL Parse Audit       : OK (0 issues)
 * Mode Variants Tested   : 3
 *
 * INPUT PINS (6):
 *   - color | "Scene Color" | COLOR (vec4) | default = baseColor
 *   - netherTint | "Nether Heat Haze" | COLOR (vec4) | default = vec4(0.36, 0.08, 0.03, 1.0)
 *   - endColorA | "End Nebula A" | COLOR (vec4) | default = vec4(0.18, 0.04, 0.36, 1.0)
 *   - endColorB | "End Nebula B" | COLOR (vec4) | default = vec4(0.45, 0.82, 1.0, 1.0)
 *   - netherHeat | "Nether Haze Mix" | FLOAT (float) | default = 0.65
 *   - endIntensity | "End Sky Intensity" | FLOAT (float) | default = 1.10
 *
 * OUTPUT PINS (2):
 *   - out | "Result" | COLOR (vec4) => vec4(dim_rgb_n, (baseColor).a)
 *   - dimSkyMask | "Active Dim Mask (0..1)" | FLOAT (float) => dim_m_n
 *
 * DEFAULT PROPERTIES:
 *   - endStyle = VOID_VORTEX
 * Note: Shared passthrough composite.vsh / final.vsh / final.fsh are in _STANDARD_TEMPLATES.glsl
 */

// =====================================================================
// SECTION 1: DIRECT NODE EMISSION (DEFAULT)
// =====================================================================
// --- Node-Requested Uniforms ---
uniform int biome_category;

// --- Node Helper Functions ---
vec3 dimViewPos(vec2 coord, float depth) {
    vec4 clip = vec4(coord * 2.0 - 1.0, depth * 2.0 - 1.0, 1.0);
    vec4 view = gbufferProjectionInverse * clip;
    return abs(view.w) > 0.0001 ? (view.xyz / view.w) : vec3(0.0, 0.0, -1.0);
}

float dimHash21(vec2 p) {
    p = fract(p * vec2(123.34, 456.21));
    p += dot(p, p + 45.32);
    return fract(p.x * p.y);
}
float dimNoise(vec2 p) {
    vec2 i = floor(p);
    vec2 f = fract(p);
    vec2 u = f * f * (3.0 - 2.0 * f);
    return mix(mix(dimHash21(i), dimHash21(i + vec2(1.0, 0.0)), u.x),
               mix(dimHash21(i + vec2(0.0, 1.0)), dimHash21(i + vec2(1.0, 1.0)), u.x), u.y);
}
vec3 evalDimensionAtmosphere(vec2 coord, float depth, vec3 baseRgb, vec3 netherCol, vec3 endA, vec3 endB,
                             float netherMix, float endInt, int endMode, out float outMask) {
    bool isNether = (biome_category == 16);
    bool isEnd = (biome_category == 8);
    if (!isNether && !isEnd) {
        outMask = 0.0;
        return baseRgb;
    }
    vec3 vp = dimViewPos(coord, min(depth, 0.99999));
    vec3 dirRaw = mat3(gbufferModelViewInverse) * vp;
    vec3 dirW = (dot(dirRaw, dirRaw) > 1e-6) ? normalize(dirRaw) : vec3(0.0, 1.0, 0.0);
    float dist = length(vp);
    if (isNether) {
        float fog = (depth >= 0.999995) ? 0.85 : (1.0 - exp(-max(dist - 14.0, 0.0) * 0.016));
        float m = clamp(fog * clamp(netherMix, 0.0, 1.5), 0.0, 0.88);
        outMask = m;
        return mix(baseRgb, netherCol, m);
    }
    // The End sky & horizon
    if (depth < 0.999995) {
        float voidFog = (1.0 - exp(-max(dist - 40.0, 0.0) * 0.008)) * 0.55;
        outMask = voidFog;
        return mix(baseRgb, mix(vec3(0.04, 0.02, 0.09), endA, 0.55), voidFog);
    }
    float theta = atan(dirW.z, dirW.x);
    float r = length(dirW.xz) / max(abs(dirW.y) + 0.35, 0.25);
    float swirl = sin(theta * 3.0 + r * 2.2 - frameTimeCounter * 0.45) * 0.5 + 0.5;
    float cloud = dimNoise(vec2(theta * 2.0, r * 2.5 - frameTimeCounter * 0.08));
    vec3 voidBg = mix(vec3(0.02, 0.01, 0.05), endA, clamp(cloud * 0.85, 0.0, 1.0));
    if (endMode == 0) {
        float rings = smoothstep(0.35, 0.95, swirl) * exp(-abs(dirW.y - 0.35) * 2.4);
        voidBg += endB * rings * 0.42;
    } else if (endMode == 1) {
        float stars = pow(clamp(dimHash21(floor(dirW.xz * 180.0 + dirW.y * 90.0)), 0.0001, 1.0), 18.0);
        voidBg += endB * (cloud * 0.45 + stars * 1.8);
    } else {
        vec3 bhDir = normalize(vec3(0.45, 0.58, -0.68));
        float dAng = acos(clamp(dot(dirW, bhDir), -0.99999, 0.99999));
        float core = smoothstep(0.11, 0.09, dAng);
        float halo = exp(-abs(dAng - 0.13) * 26.0) * 1.4;
        voidBg = voidBg * (1.0 - core) + endB * halo;
    }
    outMask = 1.0;
    return mix(baseRgb, voidBg * max(endInt, 0.0), 0.92);
}

// --- Node Statements (inside main()) ---
float dim_m_n = 0.0;
vec3 dim_rgb_n = evalDimensionAtmosphere(uv, rawDepth, (baseColor).rgb, (vec4(0.36, 0.08, 0.03, 1.0)).rgb, (vec4(0.18, 0.04, 0.36, 1.0)).rgb, (vec4(0.45, 0.82, 1.0, 1.0)).rgb, 0.65, 1.10, 0, dim_m_n);

// --- Output Pin Expressions ---
// out out (vec4) = vec4(dim_rgb_n, (baseColor).a)
// out dimSkyMask (float) = dim_m_n

// =====================================================================
// GENERATED FILE (DEFAULT): shaders/composite.fsh
// =====================================================================
/*
 * Generated by Ambiantica Shader Studio for Iris / Minecraft
 * Shader: Node_atmosphere_dimension_sky (Pass 1/1)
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
uniform int biome_category;

varying vec4 texcoord;

// --- Helper Functions ---
vec3 dimViewPos(vec2 coord, float depth) {
    vec4 clip = vec4(coord * 2.0 - 1.0, depth * 2.0 - 1.0, 1.0);
    vec4 view = gbufferProjectionInverse * clip;
    return abs(view.w) > 0.0001 ? (view.xyz / view.w) : vec3(0.0, 0.0, -1.0);
}


float dimHash21(vec2 p) {
    p = fract(p * vec2(123.34, 456.21));
    p += dot(p, p + 45.32);
    return fract(p.x * p.y);
}
float dimNoise(vec2 p) {
    vec2 i = floor(p);
    vec2 f = fract(p);
    vec2 u = f * f * (3.0 - 2.0 * f);
    return mix(mix(dimHash21(i), dimHash21(i + vec2(1.0, 0.0)), u.x),
               mix(dimHash21(i + vec2(0.0, 1.0)), dimHash21(i + vec2(1.0, 1.0)), u.x), u.y);
}
vec3 evalDimensionAtmosphere(vec2 coord, float depth, vec3 baseRgb, vec3 netherCol, vec3 endA, vec3 endB,
                             float netherMix, float endInt, int endMode, out float outMask) {
    bool isNether = (biome_category == 16);
    bool isEnd = (biome_category == 8);
    if (!isNether && !isEnd) {
        outMask = 0.0;
        return baseRgb;
    }
    vec3 vp = dimViewPos(coord, min(depth, 0.99999));
    vec3 dirRaw = mat3(gbufferModelViewInverse) * vp;
    vec3 dirW = (dot(dirRaw, dirRaw) > 1e-6) ? normalize(dirRaw) : vec3(0.0, 1.0, 0.0);
    float dist = length(vp);
    if (isNether) {
        float fog = (depth >= 0.999995) ? 0.85 : (1.0 - exp(-max(dist - 14.0, 0.0) * 0.016));
        float m = clamp(fog * clamp(netherMix, 0.0, 1.5), 0.0, 0.88);
        outMask = m;
        return mix(baseRgb, netherCol, m);
    }
    // The End sky & horizon
    if (depth < 0.999995) {
        float voidFog = (1.0 - exp(-max(dist - 40.0, 0.0) * 0.008)) * 0.55;
        outMask = voidFog;
        return mix(baseRgb, mix(vec3(0.04, 0.02, 0.09), endA, 0.55), voidFog);
    }
    float theta = atan(dirW.z, dirW.x);
    float r = length(dirW.xz) / max(abs(dirW.y) + 0.35, 0.25);
    float swirl = sin(theta * 3.0 + r * 2.2 - frameTimeCounter * 0.45) * 0.5 + 0.5;
    float cloud = dimNoise(vec2(theta * 2.0, r * 2.5 - frameTimeCounter * 0.08));
    vec3 voidBg = mix(vec3(0.02, 0.01, 0.05), endA, clamp(cloud * 0.85, 0.0, 1.0));
    if (endMode == 0) {
        float rings = smoothstep(0.35, 0.95, swirl) * exp(-abs(dirW.y - 0.35) * 2.4);
        voidBg += endB * rings * 0.42;
    } else if (endMode == 1) {
        float stars = pow(clamp(dimHash21(floor(dirW.xz * 180.0 + dirW.y * 90.0)), 0.0001, 1.0), 18.0);
        voidBg += endB * (cloud * 0.45 + stars * 1.8);
    } else {
        vec3 bhDir = normalize(vec3(0.45, 0.58, -0.68));
        float dAng = acos(clamp(dot(dirW, bhDir), -0.99999, 0.99999));
        float core = smoothstep(0.11, 0.09, dAng);
        float halo = exp(-abs(dAng - 0.13) * 26.0) * 1.4;
        voidBg = voidBg * (1.0 - core) + endB * halo;
    }
    outMask = 1.0;
    return mix(baseRgb, voidBg * max(endInt, 0.0), 0.92);
}


void main() {
    vec2 uv = texcoord.st;
    vec4 baseColor = texture2D(colortex0, uv);
    float rawDepth = texture2D(depthtex0, uv).r;

    // --- Node Evaluations ---
    vec4 tex_tex = texture2D(colortex0, uv);
    float dim_m_n = 0.0;
    vec3 dim_rgb_n = evalDimensionAtmosphere(uv, rawDepth, (tex_tex).rgb, (vec4(0.36, 0.08, 0.03, 1.0)).rgb, (vec4(0.18, 0.04, 0.36, 1.0)).rgb, (vec4(0.45, 0.82, 1.0, 1.0)).rgb, 0.65, 1.10, 0, dim_m_n);

    // --- Pass Output ---
    gl_FragData[0] = vec4(dim_rgb_n, (tex_tex).a);
}

// =====================================================================
// GENERATED FILE (DEFAULT): shaders/shaders.properties
// =====================================================================
# Ambiantica Shaderpack Configuration
# Built for Iris Shaders & OptiFine

// =====================================================================
// SECTION 3: SELECTOR / MODE VARIANTS (2)
// =====================================================================

// ---------------------------------------------------------------------
// VARIANT: endStyle = PURPLE_NEBULA
// ---------------------------------------------------------------------
uniform int biome_category;
float dim_m_n = 0.0;
vec3 dim_rgb_n = evalDimensionAtmosphere(uv, rawDepth, (baseColor).rgb, (vec4(0.36, 0.08, 0.03, 1.0)).rgb, (vec4(0.18, 0.04, 0.36, 1.0)).rgb, (vec4(0.45, 0.82, 1.0, 1.0)).rgb, 0.65, 1.10, 1, dim_m_n);
// out out = vec4(dim_rgb_n, (baseColor).a)
// out dimSkyMask = dim_m_n

// ---------------------------------------------------------------------
// VARIANT: endStyle = BLACK_HOLE
// ---------------------------------------------------------------------
uniform int biome_category;
float dim_m_n = 0.0;
vec3 dim_rgb_n = evalDimensionAtmosphere(uv, rawDepth, (baseColor).rgb, (vec4(0.36, 0.08, 0.03, 1.0)).rgb, (vec4(0.18, 0.04, 0.36, 1.0)).rgb, (vec4(0.45, 0.82, 1.0, 1.0)).rgb, 0.65, 1.10, 2, dim_m_n);
// out out = vec4(dim_rgb_n, (baseColor).a)
// out dimSkyMask = dim_m_n

