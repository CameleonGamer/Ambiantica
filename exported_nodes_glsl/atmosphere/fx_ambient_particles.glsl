/*
 * =====================================================================
 * Ambiantica Node GLSL Export
 * =====================================================================
 * Node Title             : Ambient Fireflies & Embers
 * Type ID                : fx_ambient_particles
 * Category               : ATMOSPHERE
 * Java Source            : src/main/java/com/ambiantica/nodes/impl/AmbientParticlesNode.java
 * Requires Isolated Pass : false
 * Compile Status         : OK
 * GLSL Parse Audit       : OK (0 issues)
 * Mode Variants Tested   : 4
 *
 * INPUT PINS (6):
 *   - color | "Scene Color" | COLOR (vec4) | default = baseColor
 *   - particleColor | "Particle Tint" | COLOR (vec4) | default = vec4(0.75, 1.0, 0.35, 1.0)
 *   - density | "Particle Density" | FLOAT (float) | default = 0.75
 *   - size | "Particle Size" | FLOAT (float) | default = 1.0
 *   - speed | "Drift Speed" | FLOAT (float) | default = 1.0
 *   - maxDist | "Max View Distance" | FLOAT (float) | default = 24.0
 *
 * OUTPUT PINS (2):
 *   - out | "Result" | COLOR (vec4) => vec4((baseColor).rgb + part_rgb_n, (baseColor).a)
 *   - particleMask | "Particle Glow (0..1)" | FLOAT (float) => part_m_n
 *
 * DEFAULT PROPERTIES:
 *   - mode = AUTO_BIOME
 * Note: Shared passthrough composite.vsh / final.vsh / final.fsh are in _STANDARD_TEMPLATES.glsl
 */

// =====================================================================
// SECTION 1: DIRECT NODE EMISSION (DEFAULT)
// =====================================================================
// --- Node-Requested Uniforms ---
uniform int biome_category;
uniform int biome_precipitation;
uniform bool hasSkylight;

// --- Node Helper Functions ---
float partLinDepth(float depth) {
    if (depth >= 0.999995) return far;
    float ndcZ = depth * 2.0 - 1.0;
    return (2.0 * near * far) / max(far + near - ndcZ * (far - near), 0.0001);
}

vec3 partHash32(vec2 p) {
    vec3 p3 = fract(vec3(p.xyx) * vec3(0.1031, 0.1030, 0.0973));
    p3 += dot(p3, p3.yxz + 33.33);
    return fract((p3.xxy + p3.yzz) * p3.zyx);
}
vec3 evalAmbientParticles(vec2 coord, float depth, int mode, vec3 customTint,
                          float dens, float sz, float spd, float maxD, out float outMask) {
    if (dens <= 0.005) {
        outMask = 0.0;
        return vec3(0.0);
    }
    int activeType = mode;
    vec3 tint = customTint;
    float envGain = 1.0;
    if (mode == 0) {
        if (biome_category == 16) {
            activeType = 3;
            tint = vec3(1.0, 0.48, 0.12);
        } else if (biome_precipitation == 2 && rainStrength > 0.05) {
            activeType = 2;
            tint = vec3(0.92, 0.96, 1.0);
            envGain = clamp(rainStrength, 0.0, 1.0);
        } else {
            activeType = 1;
            vec3 sunUp = (dot(upPosition, upPosition) > 0.0001) ? normalize(upPosition) : vec3(0.0, 1.0, 0.0);
            float sunEl = (dot(sunPosition, sunPosition) > 0.0001) ? dot(normalize(sunPosition), sunUp) : 0.0;
            float nightF = hasSkylight ? smoothstep(0.06, -0.18, sunEl) : 0.0;
            envGain = nightF * (1.0 - rainStrength * 0.85);
        }
    }
    if (envGain <= 0.01) {
        outMask = 0.0;
        return vec3(0.0);
    }
    float sceneDist = (depth < 0.999995) ? partLinDepth(depth) : max(maxD * 2.0, 64.0);
    float t = frameTimeCounter * spd;
    float acc = 0.0;
    for (int layer = 0; layer < 3; layer++) {
        float layerDist = mix(4.5, maxD * 0.85, float(layer) * 0.5);
        if (sceneDist <= layerDist) continue;
        float scale = (11.0 + float(layer) * 7.0);
        vec2 drift = (activeType == 2)
                ? vec2(sin(t * 0.7 + float(layer)) * 0.45, t * (0.9 + float(layer) * 0.25))
                : ((activeType == 3)
                    ? vec2(sin(t * 0.9 + float(layer)) * 0.35, -t * (0.75 + float(layer) * 0.2))
                    : vec2(sin(t * 0.5 + float(layer) * 2.1) * 0.35, cos(t * 0.4 + float(layer)) * 0.25));
        vec2 st = (coord * vec2(aspectRatio, 1.0)) * scale + cameraPosition.xz * (0.35 / (1.0 + float(layer))) + drift;
        vec2 cell = floor(st);
        vec2 f = fract(st) - 0.5;
        vec3 h = partHash32(cell + float(layer) * 41.0);
        if (h.z < clamp(0.16 * dens, 0.01, 0.75)) {
            vec2 off = (h.xy - 0.5) * 0.55 + vec2(sin(t * 1.8 + h.x * 6.28), cos(t * 1.4 + h.y * 6.28)) * 0.14;
            float d = length(f - off);
            float rad = clamp(0.11 * sz / (1.0 + float(layer) * 0.35), 0.02, 0.35);
            float glow = smoothstep(rad, 0.0, d);
            float blink = (activeType == 1) ? pow(0.5 + 0.5 * sin(t * 2.6 + h.z * 25.0), 2.0) : 1.0;
            acc += glow * glow * blink;
        }
    }
    outMask = clamp(acc * envGain, 0.0, 1.0);
    return tint * outMask * ((activeType == 2) ? 0.55 : 0.95);
}

// --- Node Statements (inside main()) ---
float part_m_n = 0.0;
vec3 part_rgb_n = evalAmbientParticles(uv, rawDepth, 0, (vec4(0.75, 1.0, 0.35, 1.0)).rgb, 0.75, 1.0, 1.0, 24.0, part_m_n);

// --- Output Pin Expressions ---
// out out (vec4) = vec4((baseColor).rgb + part_rgb_n, (baseColor).a)
// out particleMask (float) = part_m_n

// =====================================================================
// GENERATED FILE (DEFAULT): shaders/composite.fsh
// =====================================================================
/*
 * Generated by Ambiantica Shader Studio for Iris / Minecraft
 * Shader: Node_fx_ambient_particles (Pass 1/1)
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
uniform int biome_precipitation;
uniform bool hasSkylight;

varying vec4 texcoord;

// --- Helper Functions ---
float partLinDepth(float depth) {
    if (depth >= 0.999995) return far;
    float ndcZ = depth * 2.0 - 1.0;
    return (2.0 * near * far) / max(far + near - ndcZ * (far - near), 0.0001);
}


vec3 partHash32(vec2 p) {
    vec3 p3 = fract(vec3(p.xyx) * vec3(0.1031, 0.1030, 0.0973));
    p3 += dot(p3, p3.yxz + 33.33);
    return fract((p3.xxy + p3.yzz) * p3.zyx);
}
vec3 evalAmbientParticles(vec2 coord, float depth, int mode, vec3 customTint,
                          float dens, float sz, float spd, float maxD, out float outMask) {
    if (dens <= 0.005) {
        outMask = 0.0;
        return vec3(0.0);
    }
    int activeType = mode;
    vec3 tint = customTint;
    float envGain = 1.0;
    if (mode == 0) {
        if (biome_category == 16) {
            activeType = 3;
            tint = vec3(1.0, 0.48, 0.12);
        } else if (biome_precipitation == 2 && rainStrength > 0.05) {
            activeType = 2;
            tint = vec3(0.92, 0.96, 1.0);
            envGain = clamp(rainStrength, 0.0, 1.0);
        } else {
            activeType = 1;
            vec3 sunUp = (dot(upPosition, upPosition) > 0.0001) ? normalize(upPosition) : vec3(0.0, 1.0, 0.0);
            float sunEl = (dot(sunPosition, sunPosition) > 0.0001) ? dot(normalize(sunPosition), sunUp) : 0.0;
            float nightF = hasSkylight ? smoothstep(0.06, -0.18, sunEl) : 0.0;
            envGain = nightF * (1.0 - rainStrength * 0.85);
        }
    }
    if (envGain <= 0.01) {
        outMask = 0.0;
        return vec3(0.0);
    }
    float sceneDist = (depth < 0.999995) ? partLinDepth(depth) : max(maxD * 2.0, 64.0);
    float t = frameTimeCounter * spd;
    float acc = 0.0;
    for (int layer = 0; layer < 3; layer++) {
        float layerDist = mix(4.5, maxD * 0.85, float(layer) * 0.5);
        if (sceneDist <= layerDist) continue;
        float scale = (11.0 + float(layer) * 7.0);
        vec2 drift = (activeType == 2)
                ? vec2(sin(t * 0.7 + float(layer)) * 0.45, t * (0.9 + float(layer) * 0.25))
                : ((activeType == 3)
                    ? vec2(sin(t * 0.9 + float(layer)) * 0.35, -t * (0.75 + float(layer) * 0.2))
                    : vec2(sin(t * 0.5 + float(layer) * 2.1) * 0.35, cos(t * 0.4 + float(layer)) * 0.25));
        vec2 st = (coord * vec2(aspectRatio, 1.0)) * scale + cameraPosition.xz * (0.35 / (1.0 + float(layer))) + drift;
        vec2 cell = floor(st);
        vec2 f = fract(st) - 0.5;
        vec3 h = partHash32(cell + float(layer) * 41.0);
        if (h.z < clamp(0.16 * dens, 0.01, 0.75)) {
            vec2 off = (h.xy - 0.5) * 0.55 + vec2(sin(t * 1.8 + h.x * 6.28), cos(t * 1.4 + h.y * 6.28)) * 0.14;
            float d = length(f - off);
            float rad = clamp(0.11 * sz / (1.0 + float(layer) * 0.35), 0.02, 0.35);
            float glow = smoothstep(rad, 0.0, d);
            float blink = (activeType == 1) ? pow(0.5 + 0.5 * sin(t * 2.6 + h.z * 25.0), 2.0) : 1.0;
            acc += glow * glow * blink;
        }
    }
    outMask = clamp(acc * envGain, 0.0, 1.0);
    return tint * outMask * ((activeType == 2) ? 0.55 : 0.95);
}


void main() {
    vec2 uv = texcoord.st;
    vec4 baseColor = texture2D(colortex0, uv);
    float rawDepth = texture2D(depthtex0, uv).r;

    // --- Node Evaluations ---
    vec4 tex_tex = texture2D(colortex0, uv);
    float part_m_n = 0.0;
    vec3 part_rgb_n = evalAmbientParticles(uv, rawDepth, 0, (vec4(0.75, 1.0, 0.35, 1.0)).rgb, 0.75, 1.0, 1.0, 24.0, part_m_n);

    // --- Pass Output ---
    gl_FragData[0] = vec4((tex_tex).rgb + part_rgb_n, (tex_tex).a);
}

// =====================================================================
// GENERATED FILE (DEFAULT): shaders/shaders.properties
// =====================================================================
# Ambiantica Shaderpack Configuration
# Built for Iris Shaders & OptiFine

// =====================================================================
// SECTION 3: SELECTOR / MODE VARIANTS (3)
// =====================================================================

// ---------------------------------------------------------------------
// VARIANT: mode = FIREFLIES
// ---------------------------------------------------------------------
uniform int biome_category;
uniform int biome_precipitation;
uniform bool hasSkylight;
float part_m_n = 0.0;
vec3 part_rgb_n = evalAmbientParticles(uv, rawDepth, 1, (vec4(0.75, 1.0, 0.35, 1.0)).rgb, 0.75, 1.0, 1.0, 24.0, part_m_n);
// out out = vec4((baseColor).rgb + part_rgb_n, (baseColor).a)
// out particleMask = part_m_n

// ---------------------------------------------------------------------
// VARIANT: mode = SNOWFLAKES
// ---------------------------------------------------------------------
uniform int biome_category;
uniform int biome_precipitation;
uniform bool hasSkylight;
float part_m_n = 0.0;
vec3 part_rgb_n = evalAmbientParticles(uv, rawDepth, 2, (vec4(0.75, 1.0, 0.35, 1.0)).rgb, 0.75, 1.0, 1.0, 24.0, part_m_n);
// out out = vec4((baseColor).rgb + part_rgb_n, (baseColor).a)
// out particleMask = part_m_n

// ---------------------------------------------------------------------
// VARIANT: mode = NETHER_EMBERS
// ---------------------------------------------------------------------
uniform int biome_category;
uniform int biome_precipitation;
uniform bool hasSkylight;
float part_m_n = 0.0;
vec3 part_rgb_n = evalAmbientParticles(uv, rawDepth, 3, (vec4(0.75, 1.0, 0.35, 1.0)).rgb, 0.75, 1.0, 1.0, 24.0, part_m_n);
// out out = vec4((baseColor).rgb + part_rgb_n, (baseColor).a)
// out particleMask = part_m_n

