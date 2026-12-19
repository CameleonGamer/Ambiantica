/*
 * =====================================================================
 * Ambiantica Node GLSL Export
 * =====================================================================
 * Node Title             : Milky Way & Nebula Sky
 * Type ID                : atmosphere_milkyway_nebula
 * Category               : ATMOSPHERE
 * Java Source            : src/main/java/com/ambiantica/nodes/impl/MilkyWayNebulaNode.java
 * Requires Isolated Pass : false
 * Compile Status         : OK
 * GLSL Parse Audit       : OK (0 issues)
 * Mode Variants Tested   : 0
 *
 * INPUT PINS (6):
 *   - color | "Scene Color" | COLOR (vec4) | default = baseColor
 *   - nebulaColorA | "Core Glow Color" | COLOR (vec4) | default = vec4(0.32, 0.52, 0.96, 1.0)
 *   - nebulaColorB | "Cosmic Dust Accent" | COLOR (vec4) | default = vec4(0.84, 0.34, 0.72, 1.0)
 *   - intensity | "Brightness" | FLOAT (float) | default = 0.95
 *   - tiltDeg | "Galactic Tilt (Deg)" | FLOAT (float) | default = 36.0
 *   - dustDensity | "Dust Rifts" | FLOAT (float) | default = 0.70
 *
 * OUTPUT PINS (2):
 *   - out | "Result" | COLOR (vec4) => vec4((baseColor).rgb + mw_rgb_n, (baseColor).a)
 *   - milkyWayMask | "Galactic Mask (0..1)" | FLOAT (float) => mw_m_n
 *
 * DEFAULT PROPERTIES:
 *   (none)
 *
 * REQUIRED SHADER FEATURES: [CUSTOM_SUN]
 * Note: Shared passthrough composite.vsh / final.vsh / final.fsh are in _STANDARD_TEMPLATES.glsl
 */

// =====================================================================
// SECTION 1: DIRECT NODE EMISSION (DEFAULT)
// =====================================================================
// --- Node-Requested Uniforms ---
uniform bool hasSkylight;

// --- Node Helper Functions ---
vec3 mwFeetPos(vec2 coord, float depth) {
    vec4 clip = vec4(coord * 2.0 - 1.0, depth * 2.0 - 1.0, 1.0);
    vec4 view = gbufferProjectionInverse * clip;
    vec3 viewPos = abs(view.w) > 0.0001 ? (view.xyz / view.w) : vec3(0.0);
    return (gbufferModelViewInverse * vec4(viewPos, 1.0)).xyz;
}

float mwHash(vec3 p) {
    p = fract(p * 0.1031);
    p += dot(p, p.zyx + 31.32);
    return fract((p.x + p.y) * p.z);
}
float mwNoise3(vec3 x) {
    vec3 i = floor(x);
    vec3 f = fract(x);
    vec3 u = f * f * (3.0 - 2.0 * f);
    return mix(
        mix(mix(mwHash(i + vec3(0.0, 0.0, 0.0)), mwHash(i + vec3(1.0, 0.0, 0.0)), u.x),
            mix(mwHash(i + vec3(0.0, 1.0, 0.0)), mwHash(i + vec3(1.0, 1.0, 0.0)), u.x), u.y),
        mix(mix(mwHash(i + vec3(0.0, 0.0, 1.0)), mwHash(i + vec3(1.0, 0.0, 1.0)), u.x),
            mix(mwHash(i + vec3(0.0, 1.0, 1.0)), mwHash(i + vec3(1.0, 1.0, 1.0)), u.x), u.y),
        u.z
    );
}
float mwFbm3(vec3 p) {
    float s = 0.0, a = 0.5;
    for (int i = 0; i < 4; i++) {
        s += mwNoise3(p) * a;
        p = p * 2.05 + vec3(11.3, 5.7, 17.1);
        a *= 0.5;
    }
    return s;
}
vec3 evalMilkyWaySky(vec2 coord, float depth, vec3 colA, vec3 colB, float tiltDeg, float dustStr, out float outMask) {
    if (!hasSkylight || depth < 0.999995) {
        outMask = 0.0;
        return vec3(0.0);
    }
    vec3 upW = vec3(0.0, 1.0, 0.0);
    vec3 dirRaw = mwFeetPos(coord, 0.999);
    vec3 dirW = (dot(dirRaw, dirRaw) > 1e-6) ? normalize(dirRaw) : upW;
    if (dirW.y <= -0.02) {
        outMask = 0.0;
        return vec3(0.0);
    }
    vec3 sunUp = (dot(upPosition, upPosition) > 0.0001) ? normalize(upPosition) : upW;
    float sunElev = (dot(sunPosition, sunPosition) > 0.0001) ? dot(normalize(sunPosition), sunUp) : 0.0;
    float nightVis = smoothstep(0.04, -0.22, sunElev) * (1.0 - clamp(rainStrength, 0.0, 1.0) * 0.90) * smoothstep(-0.02, 0.25, dirW.y);
    if (nightVis <= 0.002) {
        outMask = 0.0;
        return vec3(0.0);
    }
    float rad = tiltDeg * 0.01745329;
    float cs = cos(rad), sn = sin(rad);
    vec3 gDir = vec3(dirW.x, dirW.y * cs - dirW.z * sn, dirW.y * sn + dirW.z * cs);
    float band = exp(-pow(max(abs(gDir.y) * 3.8, 0.0001), 1.6));
    float coreBulge = exp(-length(vec2(gDir.x - 0.35, gDir.y) * vec2(1.4, 2.8)) * 2.4);
    float cloudF = mwFbm3(gDir * 3.4);
    float detailF = mwFbm3(gDir * 8.2 + vec3(4.1, -2.3, 1.7));
    float dustLane = smoothstep(0.38, 0.68, mwFbm3(gDir * vec3(4.5, 11.0, 4.5))) * clamp(dustStr, 0.0, 1.5);
    float bandEnergy = clamp((band * 0.72 + coreBulge * 0.45) * (0.45 + cloudF * 0.75 + detailF * 0.35) * (1.0 - dustLane * 0.62), 0.0, 1.2);
    vec3 neb = mix(colA, colB, clamp(cloudF * 1.15 - 0.15, 0.0, 1.0));
    vec3 coreWhite = mix(neb, vec3(0.95, 0.94, 1.0), coreBulge * 0.45);
    outMask = clamp(bandEnergy * nightVis, 0.0, 1.0);
    return coreWhite * outMask * 0.48;
}

// --- Node Statements (inside main()) ---
float mw_m_n = 0.0;
vec3 mw_rgb_n = evalMilkyWaySky(uv, rawDepth, (vec4(0.32, 0.52, 0.96, 1.0)).rgb, (vec4(0.84, 0.34, 0.72, 1.0)).rgb, 36.0, 0.70, mw_m_n) * max(0.95, 0.0);

// --- Output Pin Expressions ---
// out out (vec4) = vec4((baseColor).rgb + mw_rgb_n, (baseColor).a)
// out milkyWayMask (float) = mw_m_n

// =====================================================================
// GENERATED FILE (DEFAULT): shaders/composite.fsh
// =====================================================================
/*
 * Generated by Ambiantica Shader Studio for Iris / Minecraft
 * Shader: Node_atmosphere_milkyway_nebula (Pass 1/1)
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
uniform bool hasSkylight;

varying vec4 texcoord;

// --- Helper Functions ---
vec3 mwFeetPos(vec2 coord, float depth) {
    vec4 clip = vec4(coord * 2.0 - 1.0, depth * 2.0 - 1.0, 1.0);
    vec4 view = gbufferProjectionInverse * clip;
    vec3 viewPos = abs(view.w) > 0.0001 ? (view.xyz / view.w) : vec3(0.0);
    return (gbufferModelViewInverse * vec4(viewPos, 1.0)).xyz;
}


float mwHash(vec3 p) {
    p = fract(p * 0.1031);
    p += dot(p, p.zyx + 31.32);
    return fract((p.x + p.y) * p.z);
}
float mwNoise3(vec3 x) {
    vec3 i = floor(x);
    vec3 f = fract(x);
    vec3 u = f * f * (3.0 - 2.0 * f);
    return mix(
        mix(mix(mwHash(i + vec3(0.0, 0.0, 0.0)), mwHash(i + vec3(1.0, 0.0, 0.0)), u.x),
            mix(mwHash(i + vec3(0.0, 1.0, 0.0)), mwHash(i + vec3(1.0, 1.0, 0.0)), u.x), u.y),
        mix(mix(mwHash(i + vec3(0.0, 0.0, 1.0)), mwHash(i + vec3(1.0, 0.0, 1.0)), u.x),
            mix(mwHash(i + vec3(0.0, 1.0, 1.0)), mwHash(i + vec3(1.0, 1.0, 1.0)), u.x), u.y),
        u.z
    );
}
float mwFbm3(vec3 p) {
    float s = 0.0, a = 0.5;
    for (int i = 0; i < 4; i++) {
        s += mwNoise3(p) * a;
        p = p * 2.05 + vec3(11.3, 5.7, 17.1);
        a *= 0.5;
    }
    return s;
}
vec3 evalMilkyWaySky(vec2 coord, float depth, vec3 colA, vec3 colB, float tiltDeg, float dustStr, out float outMask) {
    if (!hasSkylight || depth < 0.999995) {
        outMask = 0.0;
        return vec3(0.0);
    }
    vec3 upW = vec3(0.0, 1.0, 0.0);
    vec3 dirRaw = mwFeetPos(coord, 0.999);
    vec3 dirW = (dot(dirRaw, dirRaw) > 1e-6) ? normalize(dirRaw) : upW;
    if (dirW.y <= -0.02) {
        outMask = 0.0;
        return vec3(0.0);
    }
    vec3 sunUp = (dot(upPosition, upPosition) > 0.0001) ? normalize(upPosition) : upW;
    float sunElev = (dot(sunPosition, sunPosition) > 0.0001) ? dot(normalize(sunPosition), sunUp) : 0.0;
    float nightVis = smoothstep(0.04, -0.22, sunElev) * (1.0 - clamp(rainStrength, 0.0, 1.0) * 0.90) * smoothstep(-0.02, 0.25, dirW.y);
    if (nightVis <= 0.002) {
        outMask = 0.0;
        return vec3(0.0);
    }
    float rad = tiltDeg * 0.01745329;
    float cs = cos(rad), sn = sin(rad);
    vec3 gDir = vec3(dirW.x, dirW.y * cs - dirW.z * sn, dirW.y * sn + dirW.z * cs);
    float band = exp(-pow(max(abs(gDir.y) * 3.8, 0.0001), 1.6));
    float coreBulge = exp(-length(vec2(gDir.x - 0.35, gDir.y) * vec2(1.4, 2.8)) * 2.4);
    float cloudF = mwFbm3(gDir * 3.4);
    float detailF = mwFbm3(gDir * 8.2 + vec3(4.1, -2.3, 1.7));
    float dustLane = smoothstep(0.38, 0.68, mwFbm3(gDir * vec3(4.5, 11.0, 4.5))) * clamp(dustStr, 0.0, 1.5);
    float bandEnergy = clamp((band * 0.72 + coreBulge * 0.45) * (0.45 + cloudF * 0.75 + detailF * 0.35) * (1.0 - dustLane * 0.62), 0.0, 1.2);
    vec3 neb = mix(colA, colB, clamp(cloudF * 1.15 - 0.15, 0.0, 1.0));
    vec3 coreWhite = mix(neb, vec3(0.95, 0.94, 1.0), coreBulge * 0.45);
    outMask = clamp(bandEnergy * nightVis, 0.0, 1.0);
    return coreWhite * outMask * 0.48;
}


void main() {
    vec2 uv = texcoord.st;
    vec4 baseColor = texture2D(colortex0, uv);
    float rawDepth = texture2D(depthtex0, uv).r;

    // --- Node Evaluations ---
    vec4 tex_tex = texture2D(colortex0, uv);
    float mw_m_n = 0.0;
    vec3 mw_rgb_n = evalMilkyWaySky(uv, rawDepth, (vec4(0.32, 0.52, 0.96, 1.0)).rgb, (vec4(0.84, 0.34, 0.72, 1.0)).rgb, 36.0, 0.70, mw_m_n) * max(0.95, 0.0);

    // --- Pass Output ---
    gl_FragData[0] = vec4((tex_tex).rgb + mw_rgb_n, (tex_tex).a);
}

// =====================================================================
// GENERATED FILE (DEFAULT): shaders/shaders.properties
// =====================================================================
# Ambiantica Shaderpack Configuration
# Built for Iris Shaders & OptiFine
sun=false

