/*
 * =====================================================================
 * Ambiantica Node GLSL Export
 * =====================================================================
 * Node Title             : Custom Sun & Orbit
 * Type ID                : atmosphere_custom_sun
 * Category               : ATMOSPHERE
 * Java Source            : src/main/java/com/ambiantica/nodes/impl/CustomSunNode.java
 * Requires Isolated Pass : false
 * Compile Status         : OK
 * GLSL Parse Audit       : OK (0 issues)
 * Mode Variants Tested   : 5
 *
 * INPUT PINS (8):
 *   - color | "Scene Color" | COLOR (vec4) | default = baseColor
 *   - sunCoreColor | "Sun Core Color" | COLOR (vec4) | default = vec4(1.0, 0.96, 0.84, 1.0)
 *   - sunHaloColor | "Corona / Halo Color" | COLOR (vec4) | default = vec4(1.0, 0.56, 0.22, 1.0)
 *   - sunSize | "Sun Size" | FLOAT (float) | default = 1.0
 *   - intensity | "Brightness" | FLOAT (float) | default = 1.65
 *   - orbitTilt | "Orbit Tilt (Deg)" | FLOAT (float) | default = -32.0
 *   - moonTint | "Custom Moon Color" | COLOR (vec4) | default = vec4(0.76, 0.86, 1.0, 1.0)
 *   - replaceMoon | "Replace Moon (0/1)" | FLOAT (float) | default = 1.0
 *
 * OUTPUT PINS (2):
 *   - out | "Result" | COLOR (vec4) => res_sun_n
 *   - sunMask | "Sun Mask (0..1)" | FLOAT (float) => sunm_n
 *
 * DEFAULT PROPERTIES:
 *   - style = CINEMATIC_CORONA
 *
 * REQUIRED SHADER FEATURES: [CUSTOM_SUN, CUSTOM_MOON]
 * WORLD SETTINGS: {sunPathRotation=-32.00}
 * Note: Shared passthrough composite.vsh / final.vsh / final.fsh are in _STANDARD_TEMPLATES.glsl
 */

// =====================================================================
// SECTION 1: DIRECT NODE EMISSION (DEFAULT)
// =====================================================================
// --- Node-Requested Uniforms ---
uniform bool hasSkylight;
uniform int moonPhase;

// --- Node Helper Functions ---
void buildSunFrameW(vec3 dirW, out vec3 rightW, out vec3 upW) {
    vec3 ref = (abs(dirW.y) < 0.92) ? vec3(0.0, 1.0, 0.0) : vec3(0.0, 0.0, 1.0);
    vec3 rRaw = cross(ref, dirW);
    rightW = (dot(rRaw, rRaw) > 1e-6) ? normalize(rRaw) : vec3(1.0, 0.0, 0.0);
    upW = normalize(cross(dirW, rightW));
}
vec3 renderProceduralSunMoon(vec2 coord, float depth, int style, vec3 coreCol, vec3 haloCol, vec3 moonCol,
                             float size, float brightness, float customMoonFlag,
                             out float outSunMask, out float outOcc) {
    outSunMask = 0.0;
    outOcc = 0.0;
    if (depth < 0.999995 || !hasSkylight) return vec3(0.0);

    vec4 clip = vec4(coord * 2.0 - 1.0, 1.0, 1.0);
    vec4 viewH = gbufferProjectionInverse * clip;
    vec3 viewRaw = abs(viewH.w) > 0.0001 ? (viewH.xyz / viewH.w) : vec3(0.0, 0.0, -1.0);
    vec3 vDirRaw = mat3(gbufferModelViewInverse) * viewRaw;
    vec3 vDirW = (dot(vDirRaw, vDirRaw) > 1e-6) ? normalize(vDirRaw) : vec3(0.0, 0.0, -1.0);
    vec3 sunDirW = (dot(sunPosition, sunPosition) > 0.0001)
            ? normalize(mat3(gbufferModelViewInverse) * sunPosition) : vec3(0.0, 1.0, 0.0);
    vec3 moonDirW = (dot(moonPosition, moonPosition) > 0.0001)
            ? normalize(mat3(gbufferModelViewInverse) * moonPosition) : -sunDirW;

    float weatherFade = 1.0 - smoothstep(0.05, 0.85, rainStrength) * 0.92;
    float horizonVis = smoothstep(-0.10, 0.14, vDirW.y);
    float ang = acos(clamp(dot(vDirW, sunDirW), -1.0, 1.0));
    float r = max(0.012, 0.042 * clamp(size, 0.15, 5.0));

    float sunVis = smoothstep(-0.15, 0.08, sunDirW.y);
    vec3 skyContrib = vec3(0.0);
    float discMask = 0.0;

    if (sunVis > 0.001) {
        vec3 sRight, sUp;
        buildSunFrameW(sunDirW, sRight, sUp);
        if (style == 0) {
            float disc = 1.0 - smoothstep(r * 0.78, r * 1.10, ang);
            float limb = pow(clamp(1.0 - ang / (r * 1.15), 0.0001, 1.0), 0.45);
            float bloomHalo = exp(-ang / max(r * 4.2, 0.04)) * 0.48;
            discMask = disc;
            skyContrib = (coreCol * disc * (0.95 + 0.85 * limb) + haloCol * bloomHalo) * brightness;
        } else if (style == 1) {
            float disc = 1.0 - smoothstep(r * 0.82, r * 1.08, ang);
            float limb = pow(clamp(1.0 - ang / (r * 1.12), 0.0001, 1.0), 0.42);
            float corona = exp(-ang / max(r * 3.0, 0.03)) * 0.82 + exp(-ang / max(r * 8.5, 0.08)) * 0.25;
            float rayAng = atan(dot(vDirW, sUp), dot(vDirW, sRight));
            float rays = pow(0.5 + 0.5 * cos(rayAng * 6.0 + frameTimeCounter * 0.12), 4.0)
                    * exp(-ang / max(r * 5.0, 0.05)) * 0.42;
            discMask = disc;
            skyContrib = (coreCol * disc * (1.0 + 0.95 * limb) + haloCol * (corona + rays)) * brightness;
        } else if (style == 2) {
            float innerOcc = 1.0 - smoothstep(r * 0.78, r * 0.94, ang);
            float outerRim = smoothstep(r * 0.78, r * 0.98, ang) * (1.0 - smoothstep(r * 0.98, r * 1.35, ang));
            float corona = exp(-abs(ang - r * 0.96) / max(r * 2.2, 0.02)) * 0.92;
            discMask = outerRim;
            outOcc = innerOcc * sunVis * weatherFade * horizonVis * 0.90;
            skyContrib = (coreCol * outerRim * 1.85 + haloCol * corona * (1.0 - innerOcc * 0.75)) * brightness;
        } else if (style == 3) {
            vec3 sun2Dir = normalize(sunDirW + sRight * 0.13 + sUp * 0.07);
            float ang2 = acos(clamp(dot(vDirW, sun2Dir), -1.0, 1.0));
            float d1 = 1.0 - smoothstep(r * 0.82, r * 1.06, ang);
            float d2 = 1.0 - smoothstep(r * 0.46, r * 0.64, ang2);
            float h1 = exp(-ang / max(r * 3.8, 0.04)) * 0.55;
            float h2 = exp(-ang2 / max(r * 2.8, 0.03)) * 0.45;
            discMask = max(d1, d2);
            skyContrib = (coreCol * (d1 * 1.65 + h1) + mix(haloCol, vec3(0.45, 0.85, 1.0), 0.55) * (d2 * 1.75 + h2)) * brightness;
        } else {
            float front = step(0.0, dot(vDirW, sunDirW));
            float sqDist = max(abs(dot(vDirW, sRight)), abs(dot(vDirW, sUp)));
            float sq = (1.0 - smoothstep(r * 0.85, r * 1.02, sqDist)) * front;
            float softGlow = exp(-ang / max(r * 3.5, 0.04)) * 0.45;
            discMask = sq;
            skyContrib = (coreCol * sq * 1.75 + haloCol * softGlow) * brightness;
        }
        skyContrib *= sunVis;
        outSunMask = discMask * sunVis * weatherFade * horizonVis;
    }

    if (customMoonFlag >= 0.5) {
        float mVis = smoothstep(-0.12, 0.10, moonDirW.y);
        if (mVis > 0.001) {
            float mAng = acos(clamp(dot(vDirW, moonDirW), -1.0, 1.0));
            float mr = r * 0.72;
            float mDisc = 1.0 - smoothstep(mr * 0.86, mr * 1.04, mAng);
            vec3 mRight, mUp;
            buildSunFrameW(moonDirW, mRight, mUp);
            vec2 mLocal = vec2(dot(vDirW, mRight), dot(vDirW, mUp)) / max(mr, 0.001);
            float sphZ = sqrt(max(1.0 - clamp(dot(mLocal, mLocal), 0.0, 1.0), 0.0));
            vec3 sphN = normalize(vec3(mLocal, sphZ));
            float phaseAng = float(moonPhase) * 0.78539816;
            vec3 phaseL = normalize(vec3(sin(phaseAng), 0.12, cos(phaseAng)));
            float phaseLit = smoothstep(-0.12, 0.22, dot(sphN, phaseL));
            float mare = 0.88 + 0.12 * sin(mLocal.x * 5.2 + mLocal.y * 3.7);
            float mHalo = exp(-mAng / max(mr * 4.5, 0.03)) * 0.28 * (0.35 + 0.65 * phaseLit);
            skyContrib += moonCol * (mDisc * mix(0.08, 1.15 * mare, phaseLit) + mHalo) * mVis;
        }
    }

    return skyContrib * weatherFade * horizonVis;
}

// --- Node Statements (inside main()) ---
float sunm_n = 0.0;
float sunocc_n = 0.0;
vec3 sunc_n = renderProceduralSunMoon(uv, rawDepth, 1, (vec4(1.0, 0.96, 0.84, 1.0)).rgb, (vec4(1.0, 0.56, 0.22, 1.0)).rgb, (vec4(0.76, 0.86, 1.0, 1.0)).rgb, 1.0, 1.65, 1.0, sunm_n, sunocc_n);
vec4 res_sun_n = vec4((baseColor).rgb * (1.0 - sunocc_n) + sunc_n, (baseColor).a);

// --- Output Pin Expressions ---
// out out (vec4) = res_sun_n
// out sunMask (float) = sunm_n

// =====================================================================
// GENERATED FILE (DEFAULT): shaders/composite.fsh
// =====================================================================
/*
 * Generated by Ambiantica Shader Studio for Iris / Minecraft
 * Shader: Node_atmosphere_custom_sun (Pass 1/1)
 */

#version 330 compatibility

/* DRAWBUFFERS:0 */

const float sunPathRotation = -32.00;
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
uniform int moonPhase;

varying vec4 texcoord;

// --- Helper Functions ---
void buildSunFrameW(vec3 dirW, out vec3 rightW, out vec3 upW) {
    vec3 ref = (abs(dirW.y) < 0.92) ? vec3(0.0, 1.0, 0.0) : vec3(0.0, 0.0, 1.0);
    vec3 rRaw = cross(ref, dirW);
    rightW = (dot(rRaw, rRaw) > 1e-6) ? normalize(rRaw) : vec3(1.0, 0.0, 0.0);
    upW = normalize(cross(dirW, rightW));
}
vec3 renderProceduralSunMoon(vec2 coord, float depth, int style, vec3 coreCol, vec3 haloCol, vec3 moonCol,
                             float size, float brightness, float customMoonFlag,
                             out float outSunMask, out float outOcc) {
    outSunMask = 0.0;
    outOcc = 0.0;
    if (depth < 0.999995 || !hasSkylight) return vec3(0.0);

    vec4 clip = vec4(coord * 2.0 - 1.0, 1.0, 1.0);
    vec4 viewH = gbufferProjectionInverse * clip;
    vec3 viewRaw = abs(viewH.w) > 0.0001 ? (viewH.xyz / viewH.w) : vec3(0.0, 0.0, -1.0);
    vec3 vDirRaw = mat3(gbufferModelViewInverse) * viewRaw;
    vec3 vDirW = (dot(vDirRaw, vDirRaw) > 1e-6) ? normalize(vDirRaw) : vec3(0.0, 0.0, -1.0);
    vec3 sunDirW = (dot(sunPosition, sunPosition) > 0.0001)
            ? normalize(mat3(gbufferModelViewInverse) * sunPosition) : vec3(0.0, 1.0, 0.0);
    vec3 moonDirW = (dot(moonPosition, moonPosition) > 0.0001)
            ? normalize(mat3(gbufferModelViewInverse) * moonPosition) : -sunDirW;

    float weatherFade = 1.0 - smoothstep(0.05, 0.85, rainStrength) * 0.92;
    float horizonVis = smoothstep(-0.10, 0.14, vDirW.y);
    float ang = acos(clamp(dot(vDirW, sunDirW), -1.0, 1.0));
    float r = max(0.012, 0.042 * clamp(size, 0.15, 5.0));

    float sunVis = smoothstep(-0.15, 0.08, sunDirW.y);
    vec3 skyContrib = vec3(0.0);
    float discMask = 0.0;

    if (sunVis > 0.001) {
        vec3 sRight, sUp;
        buildSunFrameW(sunDirW, sRight, sUp);
        if (style == 0) {
            float disc = 1.0 - smoothstep(r * 0.78, r * 1.10, ang);
            float limb = pow(clamp(1.0 - ang / (r * 1.15), 0.0001, 1.0), 0.45);
            float bloomHalo = exp(-ang / max(r * 4.2, 0.04)) * 0.48;
            discMask = disc;
            skyContrib = (coreCol * disc * (0.95 + 0.85 * limb) + haloCol * bloomHalo) * brightness;
        } else if (style == 1) {
            float disc = 1.0 - smoothstep(r * 0.82, r * 1.08, ang);
            float limb = pow(clamp(1.0 - ang / (r * 1.12), 0.0001, 1.0), 0.42);
            float corona = exp(-ang / max(r * 3.0, 0.03)) * 0.82 + exp(-ang / max(r * 8.5, 0.08)) * 0.25;
            float rayAng = atan(dot(vDirW, sUp), dot(vDirW, sRight));
            float rays = pow(0.5 + 0.5 * cos(rayAng * 6.0 + frameTimeCounter * 0.12), 4.0)
                    * exp(-ang / max(r * 5.0, 0.05)) * 0.42;
            discMask = disc;
            skyContrib = (coreCol * disc * (1.0 + 0.95 * limb) + haloCol * (corona + rays)) * brightness;
        } else if (style == 2) {
            float innerOcc = 1.0 - smoothstep(r * 0.78, r * 0.94, ang);
            float outerRim = smoothstep(r * 0.78, r * 0.98, ang) * (1.0 - smoothstep(r * 0.98, r * 1.35, ang));
            float corona = exp(-abs(ang - r * 0.96) / max(r * 2.2, 0.02)) * 0.92;
            discMask = outerRim;
            outOcc = innerOcc * sunVis * weatherFade * horizonVis * 0.90;
            skyContrib = (coreCol * outerRim * 1.85 + haloCol * corona * (1.0 - innerOcc * 0.75)) * brightness;
        } else if (style == 3) {
            vec3 sun2Dir = normalize(sunDirW + sRight * 0.13 + sUp * 0.07);
            float ang2 = acos(clamp(dot(vDirW, sun2Dir), -1.0, 1.0));
            float d1 = 1.0 - smoothstep(r * 0.82, r * 1.06, ang);
            float d2 = 1.0 - smoothstep(r * 0.46, r * 0.64, ang2);
            float h1 = exp(-ang / max(r * 3.8, 0.04)) * 0.55;
            float h2 = exp(-ang2 / max(r * 2.8, 0.03)) * 0.45;
            discMask = max(d1, d2);
            skyContrib = (coreCol * (d1 * 1.65 + h1) + mix(haloCol, vec3(0.45, 0.85, 1.0), 0.55) * (d2 * 1.75 + h2)) * brightness;
        } else {
            float front = step(0.0, dot(vDirW, sunDirW));
            float sqDist = max(abs(dot(vDirW, sRight)), abs(dot(vDirW, sUp)));
            float sq = (1.0 - smoothstep(r * 0.85, r * 1.02, sqDist)) * front;
            float softGlow = exp(-ang / max(r * 3.5, 0.04)) * 0.45;
            discMask = sq;
            skyContrib = (coreCol * sq * 1.75 + haloCol * softGlow) * brightness;
        }
        skyContrib *= sunVis;
        outSunMask = discMask * sunVis * weatherFade * horizonVis;
    }

    if (customMoonFlag >= 0.5) {
        float mVis = smoothstep(-0.12, 0.10, moonDirW.y);
        if (mVis > 0.001) {
            float mAng = acos(clamp(dot(vDirW, moonDirW), -1.0, 1.0));
            float mr = r * 0.72;
            float mDisc = 1.0 - smoothstep(mr * 0.86, mr * 1.04, mAng);
            vec3 mRight, mUp;
            buildSunFrameW(moonDirW, mRight, mUp);
            vec2 mLocal = vec2(dot(vDirW, mRight), dot(vDirW, mUp)) / max(mr, 0.001);
            float sphZ = sqrt(max(1.0 - clamp(dot(mLocal, mLocal), 0.0, 1.0), 0.0));
            vec3 sphN = normalize(vec3(mLocal, sphZ));
            float phaseAng = float(moonPhase) * 0.78539816;
            vec3 phaseL = normalize(vec3(sin(phaseAng), 0.12, cos(phaseAng)));
            float phaseLit = smoothstep(-0.12, 0.22, dot(sphN, phaseL));
            float mare = 0.88 + 0.12 * sin(mLocal.x * 5.2 + mLocal.y * 3.7);
            float mHalo = exp(-mAng / max(mr * 4.5, 0.03)) * 0.28 * (0.35 + 0.65 * phaseLit);
            skyContrib += moonCol * (mDisc * mix(0.08, 1.15 * mare, phaseLit) + mHalo) * mVis;
        }
    }

    return skyContrib * weatherFade * horizonVis;
}


void main() {
    vec2 uv = texcoord.st;
    vec4 baseColor = texture2D(colortex0, uv);
    float rawDepth = texture2D(depthtex0, uv).r;

    // --- Node Evaluations ---
    vec4 tex_tex = texture2D(colortex0, uv);
    float sunm_n = 0.0;
    float sunocc_n = 0.0;
    vec3 sunc_n = renderProceduralSunMoon(uv, rawDepth, 1, (vec4(1.0, 0.96, 0.84, 1.0)).rgb, (vec4(1.0, 0.56, 0.22, 1.0)).rgb, (vec4(0.76, 0.86, 1.0, 1.0)).rgb, 1.0, 1.65, 1.0, sunm_n, sunocc_n);
    vec4 res_sun_n = vec4((tex_tex).rgb * (1.0 - sunocc_n) + sunc_n, (tex_tex).a);

    // --- Pass Output ---
    gl_FragData[0] = res_sun_n;
}

// =====================================================================
// GENERATED FILE (DEFAULT): shaders/shaders.properties
// =====================================================================
# Ambiantica Shaderpack Configuration
# Built for Iris Shaders & OptiFine
sun=false
moon=false

// =====================================================================
// SECTION 3: SELECTOR / MODE VARIANTS (4)
// =====================================================================

// ---------------------------------------------------------------------
// VARIANT: style = REALISTIC_DISC
// ---------------------------------------------------------------------
uniform bool hasSkylight;
uniform int moonPhase;
float sunm_n = 0.0;
float sunocc_n = 0.0;
vec3 sunc_n = renderProceduralSunMoon(uv, rawDepth, 0, (vec4(1.0, 0.96, 0.84, 1.0)).rgb, (vec4(1.0, 0.56, 0.22, 1.0)).rgb, (vec4(0.76, 0.86, 1.0, 1.0)).rgb, 1.0, 1.65, 1.0, sunm_n, sunocc_n);
vec4 res_sun_n = vec4((baseColor).rgb * (1.0 - sunocc_n) + sunc_n, (baseColor).a);
// out out = res_sun_n
// out sunMask = sunm_n

// ---------------------------------------------------------------------
// VARIANT: style = ECLIPSE
// ---------------------------------------------------------------------
uniform bool hasSkylight;
uniform int moonPhase;
float sunm_n = 0.0;
float sunocc_n = 0.0;
vec3 sunc_n = renderProceduralSunMoon(uv, rawDepth, 2, (vec4(1.0, 0.96, 0.84, 1.0)).rgb, (vec4(1.0, 0.56, 0.22, 1.0)).rgb, (vec4(0.76, 0.86, 1.0, 1.0)).rgb, 1.0, 1.65, 1.0, sunm_n, sunocc_n);
vec4 res_sun_n = vec4((baseColor).rgb * (1.0 - sunocc_n) + sunc_n, (baseColor).a);
// out out = res_sun_n
// out sunMask = sunm_n

// ---------------------------------------------------------------------
// VARIANT: style = BINARY_SUNS
// ---------------------------------------------------------------------
uniform bool hasSkylight;
uniform int moonPhase;
float sunm_n = 0.0;
float sunocc_n = 0.0;
vec3 sunc_n = renderProceduralSunMoon(uv, rawDepth, 3, (vec4(1.0, 0.96, 0.84, 1.0)).rgb, (vec4(1.0, 0.56, 0.22, 1.0)).rgb, (vec4(0.76, 0.86, 1.0, 1.0)).rgb, 1.0, 1.65, 1.0, sunm_n, sunocc_n);
vec4 res_sun_n = vec4((baseColor).rgb * (1.0 - sunocc_n) + sunc_n, (baseColor).a);
// out out = res_sun_n
// out sunMask = sunm_n

// ---------------------------------------------------------------------
// VARIANT: style = STYLIZED_CRISP
// ---------------------------------------------------------------------
uniform bool hasSkylight;
uniform int moonPhase;
float sunm_n = 0.0;
float sunocc_n = 0.0;
vec3 sunc_n = renderProceduralSunMoon(uv, rawDepth, 4, (vec4(1.0, 0.96, 0.84, 1.0)).rgb, (vec4(1.0, 0.56, 0.22, 1.0)).rgb, (vec4(0.76, 0.86, 1.0, 1.0)).rgb, 1.0, 1.65, 1.0, sunm_n, sunocc_n);
vec4 res_sun_n = vec4((baseColor).rgb * (1.0 - sunocc_n) + sunc_n, (baseColor).a);
// out out = res_sun_n
// out sunMask = sunm_n

