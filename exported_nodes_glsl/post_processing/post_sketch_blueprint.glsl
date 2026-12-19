/*
 * =====================================================================
 * Ambiantica Node GLSL Export
 * =====================================================================
 * Node Title             : Pencil Sketch & Blueprint
 * Type ID                : post_sketch_blueprint
 * Category               : POST_PROCESSING
 * Java Source            : src/main/java/com/ambiantica/nodes/impl/SketchBlueprintNode.java
 * Requires Isolated Pass : true
 * Compile Status         : OK
 * GLSL Parse Audit       : OK (0 issues)
 * Mode Variants Tested   : 12
 *
 * INPUT PINS (6):
 *   - color | "Scene Color" | COLOR (vec4) | default = baseColor
 *   - inkColor | "Line / Ink Color" | COLOR (vec4) | default = vec4(0.12, 0.14, 0.18, 1.0)
 *   - paperColor | "Paper / Grid BG" | COLOR (vec4) | default = vec4(0.95, 0.92, 0.84, 1.0)
 *   - edgeStrength | "Contour Strength" | FLOAT (float) | default = 1.25
 *   - hatchDensity | "Hatch Scale" | FLOAT (float) | default = 24.0
 *   - mixAmount | "Effect Mix (0..1)" | FLOAT (float) | default = 1.0
 *
 * OUTPUT PINS (2):
 *   - out | "Result" | COLOR (vec4) => res_skt_n
 *   - inkMask | "Ink / Edge Mask (0..1)" | FLOAT (float) => skt_m_n
 *
 * DEFAULT PROPERTIES:
 *   - mode = PENCIL_PAPER
 *   - targetScope = NO_HAND
 *   - coordSpace = SCREEN
 * Note: Shared passthrough composite.vsh / final.vsh / final.fsh are in _STANDARD_TEMPLATES.glsl
 */

// =====================================================================
// SECTION 1: DIRECT NODE EMISSION (DEFAULT)
// =====================================================================
// --- Node Helper Functions ---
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

vec3 evalSketchBlueprintDepth(sampler2D tex, vec2 coord, vec3 baseRgb, vec3 inkCol, vec3 paperCol,
        float edgeStr, float hatchScale, int mode, int targetMode, out float outMask) {
    if (!ambTargetMatchDepth(coord, targetMode)) { outMask = 0.0; return baseRgb; }
    vec2 px = vec2(1.0 / max(viewWidth, 1.0), 1.0 / max(viewHeight, 1.0));
    vec2 uL = clamp(coord - vec2(px.x, 0.0), vec2(0.001), vec2(0.999));
    vec2 uR = clamp(coord + vec2(px.x, 0.0), vec2(0.001), vec2(0.999));
    vec2 uU = clamp(coord + vec2(0.0, px.y), vec2(0.001), vec2(0.999));
    vec2 uD = clamp(coord - vec2(0.0, px.y), vec2(0.001), vec2(0.999));
    vec3 cL = ambTargetMatchDepth(uL, targetMode) ? texture2D(tex, uL).rgb : baseRgb;
    vec3 cR = ambTargetMatchDepth(uR, targetMode) ? texture2D(tex, uR).rgb : baseRgb;
    vec3 cU = ambTargetMatchDepth(uU, targetMode) ? texture2D(tex, uU).rgb : baseRgb;
    vec3 cD = ambTargetMatchDepth(uD, targetMode) ? texture2D(tex, uD).rgb : baseRgb;

    float edgeCol = length(cR - cL) + length(cU - cD);
    float dC = texture2D(depthtex0, coord).r;
    float dR = ambTargetMatchDepth(uR, targetMode) ? texture2D(depthtex0, uR).r : dC;
    float dU = ambTargetMatchDepth(uU, targetMode) ? texture2D(depthtex0, uU).r : dC;
    float edgeD = (abs(dR - dC) + abs(dU - dC)) * 90.0;

    float edge = clamp((edgeCol * 1.4 + edgeD) * edgeStr, 0.0, 1.0);
    float luma = dot(baseRgb, vec3(0.299, 0.587, 0.114));

    if (mode == 2) {
        vec2 gUV = coord * vec2(aspectRatio, 1.0) * max(hatchScale, 2.0);
        vec2 gf = abs(fract(gUV) - 0.5);
        float grid = step(0.46, max(gf.x, gf.y)) * 0.28;
        vec3 bpBg = vec3(0.06, 0.22, 0.46) + vec3(0.18, 0.35, 0.58) * grid;
        vec3 bpLine = vec3(0.88, 0.96, 1.0);
        float m = clamp(max(edge, grid * 0.5), 0.0, 1.0);
        outMask = edge;
        return mix(bpBg * (0.75 + luma * 0.45), bpLine, m);
    }
    vec2 sc = coord * vec2(aspectRatio, 1.0) * max(hatchScale, 4.0) * 6.0;
    float h1 = step(luma * 1.15, abs(sin(sc.x + sc.y)) * 0.85);
    float h2 = (mode == 1) ? step(luma * 1.45, abs(sin(sc.x - sc.y)) * 0.85) : 0.0;
    float hatch = clamp(max(h1, h2) * ((mode == 1) ? 0.55 : 0.38), 0.0, 0.8);
    float m = clamp(max(edge, hatch), 0.0, 1.0);
    outMask = m;
    return mix(paperCol * (0.90 + luma * 0.12), inkCol, m);
}

// --- Node Statements (inside main()) ---
float skt_m_n = 0.0;
float skt_em_n = (clamp(1.0, 0.0, 1.0) * ambTargetMaskDepth(rawDepth, 1));
vec3 skt_rgb_n = evalSketchBlueprintDepth(colortex0, uv, (baseColor).rgb, (vec4(0.12, 0.14, 0.18, 1.0)).rgb, (vec4(0.95, 0.92, 0.84, 1.0)).rgb, 1.25, 24.0, 0, 1, skt_m_n);
skt_m_n *= skt_em_n;
vec4 res_skt_n = vec4(mix((baseColor).rgb, skt_rgb_n, skt_em_n), (baseColor).a);

// --- Output Pin Expressions ---
// out out (vec4) = res_skt_n
// out inkMask (float) = skt_m_n

// =====================================================================
// GENERATED FILE (DEFAULT): shaders/composite.fsh
// =====================================================================
/*
 * Generated by Ambiantica Shader Studio for Iris / Minecraft
 * Shader: Node_post_sketch_blueprint (Pass 1/1)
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


vec3 evalSketchBlueprintDepth(sampler2D tex, vec2 coord, vec3 baseRgb, vec3 inkCol, vec3 paperCol,
        float edgeStr, float hatchScale, int mode, int targetMode, out float outMask) {
    if (!ambTargetMatchDepth(coord, targetMode)) { outMask = 0.0; return baseRgb; }
    vec2 px = vec2(1.0 / max(viewWidth, 1.0), 1.0 / max(viewHeight, 1.0));
    vec2 uL = clamp(coord - vec2(px.x, 0.0), vec2(0.001), vec2(0.999));
    vec2 uR = clamp(coord + vec2(px.x, 0.0), vec2(0.001), vec2(0.999));
    vec2 uU = clamp(coord + vec2(0.0, px.y), vec2(0.001), vec2(0.999));
    vec2 uD = clamp(coord - vec2(0.0, px.y), vec2(0.001), vec2(0.999));
    vec3 cL = ambTargetMatchDepth(uL, targetMode) ? texture2D(tex, uL).rgb : baseRgb;
    vec3 cR = ambTargetMatchDepth(uR, targetMode) ? texture2D(tex, uR).rgb : baseRgb;
    vec3 cU = ambTargetMatchDepth(uU, targetMode) ? texture2D(tex, uU).rgb : baseRgb;
    vec3 cD = ambTargetMatchDepth(uD, targetMode) ? texture2D(tex, uD).rgb : baseRgb;

    float edgeCol = length(cR - cL) + length(cU - cD);
    float dC = texture2D(depthtex0, coord).r;
    float dR = ambTargetMatchDepth(uR, targetMode) ? texture2D(depthtex0, uR).r : dC;
    float dU = ambTargetMatchDepth(uU, targetMode) ? texture2D(depthtex0, uU).r : dC;
    float edgeD = (abs(dR - dC) + abs(dU - dC)) * 90.0;

    float edge = clamp((edgeCol * 1.4 + edgeD) * edgeStr, 0.0, 1.0);
    float luma = dot(baseRgb, vec3(0.299, 0.587, 0.114));

    if (mode == 2) {
        vec2 gUV = coord * vec2(aspectRatio, 1.0) * max(hatchScale, 2.0);
        vec2 gf = abs(fract(gUV) - 0.5);
        float grid = step(0.46, max(gf.x, gf.y)) * 0.28;
        vec3 bpBg = vec3(0.06, 0.22, 0.46) + vec3(0.18, 0.35, 0.58) * grid;
        vec3 bpLine = vec3(0.88, 0.96, 1.0);
        float m = clamp(max(edge, grid * 0.5), 0.0, 1.0);
        outMask = edge;
        return mix(bpBg * (0.75 + luma * 0.45), bpLine, m);
    }
    vec2 sc = coord * vec2(aspectRatio, 1.0) * max(hatchScale, 4.0) * 6.0;
    float h1 = step(luma * 1.15, abs(sin(sc.x + sc.y)) * 0.85);
    float h2 = (mode == 1) ? step(luma * 1.45, abs(sin(sc.x - sc.y)) * 0.85) : 0.0;
    float hatch = clamp(max(h1, h2) * ((mode == 1) ? 0.55 : 0.38), 0.0, 0.8);
    float m = clamp(max(edge, hatch), 0.0, 1.0);
    outMask = m;
    return mix(paperCol * (0.90 + luma * 0.12), inkCol, m);
}


void main() {
    vec2 uv = texcoord.st;
    vec4 baseColor = texture2D(colortex0, uv);
    float rawDepth = texture2D(depthtex0, uv).r;

    // --- Node Evaluations ---
    vec4 tex_tex = texture2D(colortex0, uv);
    float skt_m_n = 0.0;
    float skt_em_n = (clamp(1.0, 0.0, 1.0) * ambTargetMaskDepth(rawDepth, 1));
    vec3 skt_rgb_n = evalSketchBlueprintDepth(colortex0, uv, (tex_tex).rgb, (vec4(0.12, 0.14, 0.18, 1.0)).rgb, (vec4(0.95, 0.92, 0.84, 1.0)).rgb, 1.25, 24.0, 0, 1, skt_m_n);
    skt_m_n *= skt_em_n;
    vec4 res_skt_n = vec4(mix((tex_tex).rgb, skt_rgb_n, skt_em_n), (tex_tex).a);

    // --- Pass Output ---
    gl_FragData[0] = res_skt_n;
}

// =====================================================================
// GENERATED FILE (DEFAULT): shaders/shaders.properties
// =====================================================================
# Ambiantica Shaderpack Configuration
# Built for Iris Shaders & OptiFine

// =====================================================================
// SECTION 3: SELECTOR / MODE VARIANTS (9)
// =====================================================================

// ---------------------------------------------------------------------
// VARIANT: mode = INK_CROSSHATCH
// ---------------------------------------------------------------------
float skt_m_n = 0.0;
float skt_em_n = (clamp(1.0, 0.0, 1.0) * ambTargetMaskDepth(rawDepth, 1));
vec3 skt_rgb_n = evalSketchBlueprintDepth(colortex0, uv, (baseColor).rgb, (vec4(0.12, 0.14, 0.18, 1.0)).rgb, (vec4(0.95, 0.92, 0.84, 1.0)).rgb, 1.25, 24.0, 1, 1, skt_m_n);
skt_m_n *= skt_em_n;
vec4 res_skt_n = vec4(mix((baseColor).rgb, skt_rgb_n, skt_em_n), (baseColor).a);
// out out = res_skt_n
// out inkMask = skt_m_n

// ---------------------------------------------------------------------
// VARIANT: mode = ARCHITECT_BLUEPRINT
// ---------------------------------------------------------------------
float skt_m_n = 0.0;
float skt_em_n = (clamp(1.0, 0.0, 1.0) * ambTargetMaskDepth(rawDepth, 1));
vec3 skt_rgb_n = evalSketchBlueprintDepth(colortex0, uv, (baseColor).rgb, (vec4(0.12, 0.14, 0.18, 1.0)).rgb, (vec4(0.95, 0.92, 0.84, 1.0)).rgb, 1.25, 24.0, 2, 1, skt_m_n);
skt_m_n *= skt_em_n;
vec4 res_skt_n = vec4(mix((baseColor).rgb, skt_rgb_n, skt_em_n), (baseColor).a);
// out out = res_skt_n
// out inkMask = skt_m_n

// ---------------------------------------------------------------------
// VARIANT: targetScope = ALL
// ---------------------------------------------------------------------
vec3 evalSketchBlueprint(sampler2D tex, vec2 coord, vec3 baseRgb, vec3 inkCol, vec3 paperCol,
        float edgeStr, float hatchScale, int mode, out float outMask) {
    
    vec2 px = vec2(1.0 / max(viewWidth, 1.0), 1.0 / max(viewHeight, 1.0));
    vec2 uL = clamp(coord - vec2(px.x, 0.0), vec2(0.001), vec2(0.999));
    vec2 uR = clamp(coord + vec2(px.x, 0.0), vec2(0.001), vec2(0.999));
    vec2 uU = clamp(coord + vec2(0.0, px.y), vec2(0.001), vec2(0.999));
    vec2 uD = clamp(coord - vec2(0.0, px.y), vec2(0.001), vec2(0.999));
    vec3 cL = texture2D(tex, uL).rgb;
    vec3 cR = texture2D(tex, uR).rgb;
    vec3 cU = texture2D(tex, uU).rgb;
    vec3 cD = texture2D(tex, uD).rgb;

    float edgeCol = length(cR - cL) + length(cU - cD);
    float dC = texture2D(depthtex0, coord).r;
    float dR = texture2D(depthtex0, uR).r;
    float dU = texture2D(depthtex0, uU).r;
    float edgeD = (abs(dR - dC) + abs(dU - dC)) * 90.0;

    float edge = clamp((edgeCol * 1.4 + edgeD) * edgeStr, 0.0, 1.0);
    float luma = dot(baseRgb, vec3(0.299, 0.587, 0.114));

    if (mode == 2) {
        vec2 gUV = coord * vec2(aspectRatio, 1.0) * max(hatchScale, 2.0);
        vec2 gf = abs(fract(gUV) - 0.5);
        float grid = step(0.46, max(gf.x, gf.y)) * 0.28;
        vec3 bpBg = vec3(0.06, 0.22, 0.46) + vec3(0.18, 0.35, 0.58) * grid;
        vec3 bpLine = vec3(0.88, 0.96, 1.0);
        float m = clamp(max(edge, grid * 0.5), 0.0, 1.0);
        outMask = edge;
        return mix(bpBg * (0.75 + luma * 0.45), bpLine, m);
    }
    vec2 sc = coord * vec2(aspectRatio, 1.0) * max(hatchScale, 4.0) * 6.0;
    float h1 = step(luma * 1.15, abs(sin(sc.x + sc.y)) * 0.85);
    float h2 = (mode == 1) ? step(luma * 1.45, abs(sin(sc.x - sc.y)) * 0.85) : 0.0;
    float hatch = clamp(max(h1, h2) * ((mode == 1) ? 0.55 : 0.38), 0.0, 0.8);
    float m = clamp(max(edge, hatch), 0.0, 1.0);
    outMask = m;
    return mix(paperCol * (0.90 + luma * 0.12), inkCol, m);
}

float skt_m_n = 0.0;
float skt_em_n = clamp(1.0, 0.0, 1.0);
vec3 skt_rgb_n = evalSketchBlueprint(colortex0, uv, (baseColor).rgb, (vec4(0.12, 0.14, 0.18, 1.0)).rgb, (vec4(0.95, 0.92, 0.84, 1.0)).rgb, 1.25, 24.0, 0, skt_m_n);
skt_m_n *= skt_em_n;
vec4 res_skt_n = vec4(mix((baseColor).rgb, skt_rgb_n, skt_em_n), (baseColor).a);
// out out = res_skt_n
// out inkMask = skt_m_n

// ---------------------------------------------------------------------
// VARIANT: targetScope = WORLD_BLOCKS
// ---------------------------------------------------------------------
float skt_m_n = 0.0;
float skt_em_n = (clamp(1.0, 0.0, 1.0) * ambTargetMaskDepth(rawDepth, 2));
vec3 skt_rgb_n = evalSketchBlueprintDepth(colortex0, uv, (baseColor).rgb, (vec4(0.12, 0.14, 0.18, 1.0)).rgb, (vec4(0.95, 0.92, 0.84, 1.0)).rgb, 1.25, 24.0, 0, 2, skt_m_n);
skt_m_n *= skt_em_n;
vec4 res_skt_n = vec4(mix((baseColor).rgb, skt_rgb_n, skt_em_n), (baseColor).a);
// out out = res_skt_n
// out inkMask = skt_m_n

// ---------------------------------------------------------------------
// VARIANT: targetScope = SKY_ONLY
// ---------------------------------------------------------------------
float skt_m_n = 0.0;
float skt_em_n = (clamp(1.0, 0.0, 1.0) * ambTargetMaskDepth(rawDepth, 3));
vec3 skt_rgb_n = evalSketchBlueprintDepth(colortex0, uv, (baseColor).rgb, (vec4(0.12, 0.14, 0.18, 1.0)).rgb, (vec4(0.95, 0.92, 0.84, 1.0)).rgb, 1.25, 24.0, 0, 3, skt_m_n);
skt_m_n *= skt_em_n;
vec4 res_skt_n = vec4(mix((baseColor).rgb, skt_rgb_n, skt_em_n), (baseColor).a);
// out out = res_skt_n
// out inkMask = skt_m_n

// ---------------------------------------------------------------------
// VARIANT: targetScope = SOLID_BLOCKS
// ---------------------------------------------------------------------
// features: [GBUFFERS_TERRAIN, GBUFFERS_WATER]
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

vec3 evalSketchBlueprintMat(sampler2D tex, vec2 coord, vec3 baseRgb, vec3 inkCol, vec3 paperCol,
        float edgeStr, float hatchScale, int mode, int targetMode, out float outMask) {
    if (!ambTargetMatchMat(coord, targetMode)) { outMask = 0.0; return baseRgb; }
    vec2 px = vec2(1.0 / max(viewWidth, 1.0), 1.0 / max(viewHeight, 1.0));
    vec2 uL = clamp(coord - vec2(px.x, 0.0), vec2(0.001), vec2(0.999));
    vec2 uR = clamp(coord + vec2(px.x, 0.0), vec2(0.001), vec2(0.999));
    vec2 uU = clamp(coord + vec2(0.0, px.y), vec2(0.001), vec2(0.999));
    vec2 uD = clamp(coord - vec2(0.0, px.y), vec2(0.001), vec2(0.999));
    vec3 cL = ambTargetMatchMat(uL, targetMode) ? texture2D(tex, uL).rgb : baseRgb;
    vec3 cR = ambTargetMatchMat(uR, targetMode) ? texture2D(tex, uR).rgb : baseRgb;
    vec3 cU = ambTargetMatchMat(uU, targetMode) ? texture2D(tex, uU).rgb : baseRgb;
    vec3 cD = ambTargetMatchMat(uD, targetMode) ? texture2D(tex, uD).rgb : baseRgb;

    float edgeCol = length(cR - cL) + length(cU - cD);
    float dC = texture2D(depthtex0, coord).r;
    float dR = ambTargetMatchMat(uR, targetMode) ? texture2D(depthtex0, uR).r : dC;
    float dU = ambTargetMatchMat(uU, targetMode) ? texture2D(depthtex0, uU).r : dC;
    float edgeD = (abs(dR - dC) + abs(dU - dC)) * 90.0;

    float edge = clamp((edgeCol * 1.4 + edgeD) * edgeStr, 0.0, 1.0);
    float luma = dot(baseRgb, vec3(0.299, 0.587, 0.114));

    if (mode == 2) {
        vec2 gUV = coord * vec2(aspectRatio, 1.0) * max(hatchScale, 2.0);
        vec2 gf = abs(fract(gUV) - 0.5);
        float grid = step(0.46, max(gf.x, gf.y)) * 0.28;
        vec3 bpBg = vec3(0.06, 0.22, 0.46) + vec3(0.18, 0.35, 0.58) * grid;
        vec3 bpLine = vec3(0.88, 0.96, 1.0);
        float m = clamp(max(edge, grid * 0.5), 0.0, 1.0);
        outMask = edge;
        return mix(bpBg * (0.75 + luma * 0.45), bpLine, m);
    }
    vec2 sc = coord * vec2(aspectRatio, 1.0) * max(hatchScale, 4.0) * 6.0;
    float h1 = step(luma * 1.15, abs(sin(sc.x + sc.y)) * 0.85);
    float h2 = (mode == 1) ? step(luma * 1.45, abs(sin(sc.x - sc.y)) * 0.85) : 0.0;
    float hatch = clamp(max(h1, h2) * ((mode == 1) ? 0.55 : 0.38), 0.0, 0.8);
    float m = clamp(max(edge, hatch), 0.0, 1.0);
    outMask = m;
    return mix(paperCol * (0.90 + luma * 0.12), inkCol, m);
}

float skt_m_n = 0.0;
float skt_em_n = (clamp(1.0, 0.0, 1.0) * ambTargetMaskMatAt(uv, rawDepth, 4));
vec3 skt_rgb_n = evalSketchBlueprintMat(colortex0, uv, (baseColor).rgb, (vec4(0.12, 0.14, 0.18, 1.0)).rgb, (vec4(0.95, 0.92, 0.84, 1.0)).rgb, 1.25, 24.0, 0, 4, skt_m_n);
skt_m_n *= skt_em_n;
vec4 res_skt_n = vec4(mix((baseColor).rgb, skt_rgb_n, skt_em_n), (baseColor).a);
// out out = res_skt_n
// out inkMask = skt_m_n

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

// ---------------------------------------------------------------------
// VARIANT: targetScope = WATER_ONLY
// ---------------------------------------------------------------------
// features: [GBUFFERS_TERRAIN, GBUFFERS_WATER]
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

vec3 evalSketchBlueprintMat(sampler2D tex, vec2 coord, vec3 baseRgb, vec3 inkCol, vec3 paperCol,
        float edgeStr, float hatchScale, int mode, int targetMode, out float outMask) {
    if (!ambTargetMatchMat(coord, targetMode)) { outMask = 0.0; return baseRgb; }
    vec2 px = vec2(1.0 / max(viewWidth, 1.0), 1.0 / max(viewHeight, 1.0));
    vec2 uL = clamp(coord - vec2(px.x, 0.0), vec2(0.001), vec2(0.999));
    vec2 uR = clamp(coord + vec2(px.x, 0.0), vec2(0.001), vec2(0.999));
    vec2 uU = clamp(coord + vec2(0.0, px.y), vec2(0.001), vec2(0.999));
    vec2 uD = clamp(coord - vec2(0.0, px.y), vec2(0.001), vec2(0.999));
    vec3 cL = ambTargetMatchMat(uL, targetMode) ? texture2D(tex, uL).rgb : baseRgb;
    vec3 cR = ambTargetMatchMat(uR, targetMode) ? texture2D(tex, uR).rgb : baseRgb;
    vec3 cU = ambTargetMatchMat(uU, targetMode) ? texture2D(tex, uU).rgb : baseRgb;
    vec3 cD = ambTargetMatchMat(uD, targetMode) ? texture2D(tex, uD).rgb : baseRgb;

    float edgeCol = length(cR - cL) + length(cU - cD);
    float dC = texture2D(depthtex0, coord).r;
    float dR = ambTargetMatchMat(uR, targetMode) ? texture2D(depthtex0, uR).r : dC;
    float dU = ambTargetMatchMat(uU, targetMode) ? texture2D(depthtex0, uU).r : dC;
    float edgeD = (abs(dR - dC) + abs(dU - dC)) * 90.0;

    float edge = clamp((edgeCol * 1.4 + edgeD) * edgeStr, 0.0, 1.0);
    float luma = dot(baseRgb, vec3(0.299, 0.587, 0.114));

    if (mode == 2) {
        vec2 gUV = coord * vec2(aspectRatio, 1.0) * max(hatchScale, 2.0);
        vec2 gf = abs(fract(gUV) - 0.5);
        float grid = step(0.46, max(gf.x, gf.y)) * 0.28;
        vec3 bpBg = vec3(0.06, 0.22, 0.46) + vec3(0.18, 0.35, 0.58) * grid;
        vec3 bpLine = vec3(0.88, 0.96, 1.0);
        float m = clamp(max(edge, grid * 0.5), 0.0, 1.0);
        outMask = edge;
        return mix(bpBg * (0.75 + luma * 0.45), bpLine, m);
    }
    vec2 sc = coord * vec2(aspectRatio, 1.0) * max(hatchScale, 4.0) * 6.0;
    float h1 = step(luma * 1.15, abs(sin(sc.x + sc.y)) * 0.85);
    float h2 = (mode == 1) ? step(luma * 1.45, abs(sin(sc.x - sc.y)) * 0.85) : 0.0;
    float hatch = clamp(max(h1, h2) * ((mode == 1) ? 0.55 : 0.38), 0.0, 0.8);
    float m = clamp(max(edge, hatch), 0.0, 1.0);
    outMask = m;
    return mix(paperCol * (0.90 + luma * 0.12), inkCol, m);
}

float skt_m_n = 0.0;
float skt_em_n = (clamp(1.0, 0.0, 1.0) * ambTargetMaskMatAt(uv, rawDepth, 5));
vec3 skt_rgb_n = evalSketchBlueprintMat(colortex0, uv, (baseColor).rgb, (vec4(0.12, 0.14, 0.18, 1.0)).rgb, (vec4(0.95, 0.92, 0.84, 1.0)).rgb, 1.25, 24.0, 0, 5, skt_m_n);
skt_m_n *= skt_em_n;
vec4 res_skt_n = vec4(mix((baseColor).rgb, skt_rgb_n, skt_em_n), (baseColor).a);
// out out = res_skt_n
// out inkMask = skt_m_n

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

// ---------------------------------------------------------------------
// VARIANT: targetScope = HAND_ONLY
// ---------------------------------------------------------------------
// features: [GBUFFERS_TERRAIN, GBUFFERS_WATER]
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

vec3 evalSketchBlueprintMat(sampler2D tex, vec2 coord, vec3 baseRgb, vec3 inkCol, vec3 paperCol,
        float edgeStr, float hatchScale, int mode, int targetMode, out float outMask) {
    if (!ambTargetMatchMat(coord, targetMode)) { outMask = 0.0; return baseRgb; }
    vec2 px = vec2(1.0 / max(viewWidth, 1.0), 1.0 / max(viewHeight, 1.0));
    vec2 uL = clamp(coord - vec2(px.x, 0.0), vec2(0.001), vec2(0.999));
    vec2 uR = clamp(coord + vec2(px.x, 0.0), vec2(0.001), vec2(0.999));
    vec2 uU = clamp(coord + vec2(0.0, px.y), vec2(0.001), vec2(0.999));
    vec2 uD = clamp(coord - vec2(0.0, px.y), vec2(0.001), vec2(0.999));
    vec3 cL = ambTargetMatchMat(uL, targetMode) ? texture2D(tex, uL).rgb : baseRgb;
    vec3 cR = ambTargetMatchMat(uR, targetMode) ? texture2D(tex, uR).rgb : baseRgb;
    vec3 cU = ambTargetMatchMat(uU, targetMode) ? texture2D(tex, uU).rgb : baseRgb;
    vec3 cD = ambTargetMatchMat(uD, targetMode) ? texture2D(tex, uD).rgb : baseRgb;

    float edgeCol = length(cR - cL) + length(cU - cD);
    float dC = texture2D(depthtex0, coord).r;
    float dR = ambTargetMatchMat(uR, targetMode) ? texture2D(depthtex0, uR).r : dC;
    float dU = ambTargetMatchMat(uU, targetMode) ? texture2D(depthtex0, uU).r : dC;
    float edgeD = (abs(dR - dC) + abs(dU - dC)) * 90.0;

    float edge = clamp((edgeCol * 1.4 + edgeD) * edgeStr, 0.0, 1.0);
    float luma = dot(baseRgb, vec3(0.299, 0.587, 0.114));

    if (mode == 2) {
        vec2 gUV = coord * vec2(aspectRatio, 1.0) * max(hatchScale, 2.0);
        vec2 gf = abs(fract(gUV) - 0.5);
        float grid = step(0.46, max(gf.x, gf.y)) * 0.28;
        vec3 bpBg = vec3(0.06, 0.22, 0.46) + vec3(0.18, 0.35, 0.58) * grid;
        vec3 bpLine = vec3(0.88, 0.96, 1.0);
        float m = clamp(max(edge, grid * 0.5), 0.0, 1.0);
        outMask = edge;
        return mix(bpBg * (0.75 + luma * 0.45), bpLine, m);
    }
    vec2 sc = coord * vec2(aspectRatio, 1.0) * max(hatchScale, 4.0) * 6.0;
    float h1 = step(luma * 1.15, abs(sin(sc.x + sc.y)) * 0.85);
    float h2 = (mode == 1) ? step(luma * 1.45, abs(sin(sc.x - sc.y)) * 0.85) : 0.0;
    float hatch = clamp(max(h1, h2) * ((mode == 1) ? 0.55 : 0.38), 0.0, 0.8);
    float m = clamp(max(edge, hatch), 0.0, 1.0);
    outMask = m;
    return mix(paperCol * (0.90 + luma * 0.12), inkCol, m);
}

float skt_m_n = 0.0;
float skt_em_n = (clamp(1.0, 0.0, 1.0) * ambTargetMaskMatAt(uv, rawDepth, 6));
vec3 skt_rgb_n = evalSketchBlueprintMat(colortex0, uv, (baseColor).rgb, (vec4(0.12, 0.14, 0.18, 1.0)).rgb, (vec4(0.95, 0.92, 0.84, 1.0)).rgb, 1.25, 24.0, 0, 6, skt_m_n);
skt_m_n *= skt_em_n;
vec4 res_skt_n = vec4(mix((baseColor).rgb, skt_rgb_n, skt_em_n), (baseColor).a);
// out out = res_skt_n
// out inkMask = skt_m_n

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

// ---------------------------------------------------------------------
// VARIANT: coordSpace = WORLD
// ---------------------------------------------------------------------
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

vec3 evalSketchBlueprintDepthWorld(sampler2D tex, vec2 coord, vec3 baseRgb, vec3 inkCol, vec3 paperCol,
        float edgeStr, float hatchScale, int mode, int targetMode, out float outMask) {
    if (!ambTargetMatchDepth(coord, targetMode)) { outMask = 0.0; return baseRgb; }
    vec2 px = vec2(1.0 / max(viewWidth, 1.0), 1.0 / max(viewHeight, 1.0));
    vec2 uL = clamp(coord - vec2(px.x, 0.0), vec2(0.001), vec2(0.999));
    vec2 uR = clamp(coord + vec2(px.x, 0.0), vec2(0.001), vec2(0.999));
    vec2 uU = clamp(coord + vec2(0.0, px.y), vec2(0.001), vec2(0.999));
    vec2 uD = clamp(coord - vec2(0.0, px.y), vec2(0.001), vec2(0.999));
    vec3 cL = ambTargetMatchDepth(uL, targetMode) ? texture2D(tex, uL).rgb : baseRgb;
    vec3 cR = ambTargetMatchDepth(uR, targetMode) ? texture2D(tex, uR).rgb : baseRgb;
    vec3 cU = ambTargetMatchDepth(uU, targetMode) ? texture2D(tex, uU).rgb : baseRgb;
    vec3 cD = ambTargetMatchDepth(uD, targetMode) ? texture2D(tex, uD).rgb : baseRgb;

    float edgeCol = length(cR - cL) + length(cU - cD);
    float dC = texture2D(depthtex0, coord).r;
    float dR = ambTargetMatchDepth(uR, targetMode) ? texture2D(depthtex0, uR).r : dC;
    float dU = ambTargetMatchDepth(uU, targetMode) ? texture2D(depthtex0, uU).r : dC;
    float edgeD = (abs(dR - dC) + abs(dU - dC)) * 90.0;

    float edge = clamp((edgeCol * 1.4 + edgeD) * edgeStr, 0.0, 1.0);
    float luma = dot(baseRgb, vec3(0.299, 0.587, 0.114));

    if (mode == 2) {
        vec2 patUv = ambWsTriplanarUv(coord, dC);
        vec2 gUV = patUv * max(hatchScale, 2.0) * 0.125;
        vec2 gf = abs(fract(gUV) - 0.5);
        float grid = step(0.46, max(gf.x, gf.y)) * 0.28;
        vec3 bpBg = vec3(0.06, 0.22, 0.46) + vec3(0.18, 0.35, 0.58) * grid;
        vec3 bpLine = vec3(0.88, 0.96, 1.0);
        float m = clamp(max(edge, grid * 0.5), 0.0, 1.0);
        outMask = edge;
        return mix(bpBg * (0.75 + luma * 0.45), bpLine, m);
    }
    vec2 sc = ambWsTriplanarUv(coord, dC) * max(hatchScale, 4.0) * 0.75;
    float h1 = step(luma * 1.15, abs(sin(sc.x + sc.y)) * 0.85);
    float h2 = (mode == 1) ? step(luma * 1.45, abs(sin(sc.x - sc.y)) * 0.85) : 0.0;
    float hatch = clamp(max(h1, h2) * ((mode == 1) ? 0.55 : 0.38), 0.0, 0.8);
    float m = clamp(max(edge, hatch), 0.0, 1.0);
    outMask = m;
    return mix(paperCol * (0.90 + luma * 0.12), inkCol, m);
}

float skt_m_n = 0.0;
float skt_em_n = (clamp(1.0, 0.0, 1.0) * ambTargetMaskDepth(rawDepth, 1));
vec3 skt_rgb_n = evalSketchBlueprintDepthWorld(colortex0, uv, (baseColor).rgb, (vec4(0.12, 0.14, 0.18, 1.0)).rgb, (vec4(0.95, 0.92, 0.84, 1.0)).rgb, 1.25, 24.0, 0, 1, skt_m_n);
skt_m_n *= skt_em_n;
vec4 res_skt_n = vec4(mix((baseColor).rgb, skt_rgb_n, skt_em_n), (baseColor).a);
// out out = res_skt_n
// out inkMask = skt_m_n

