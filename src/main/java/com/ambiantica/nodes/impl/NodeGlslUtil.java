// Modified by AI (Claude) for Ambiantica bug fixes. Original source: https://github.com/CameleonGamer/Ambiantica
package com.ambiantica.nodes.impl;

import com.ambiantica.core.compiler.CompilerContext;
import com.ambiantica.core.compiler.ShaderFeature;
import com.ambiantica.core.graph.Node;

import java.util.List;

/**
 * Shared GLSL snippet generators, target-surface masks, coordinate spaces, and utility helpers.
 */
final class NodeGlslUtil {
    private NodeGlslUtil() {}

    /**
     * Restricts a post-processing or color effect to a surface scope (all pixels, world+sky without
     * first-person hand, world blocks, sky only, solid non-water blocks, water only, or hand only)
     * without adding G-buffer overhead when unused.
     */
    public enum PostTarget {
        ALL(0, "All (+ Hand)", false),
        NO_HAND(1, "World + Sky (No Hand)", false),
        WORLD_BLOCKS(2, "World Blocks", false),
        SKY_ONLY(3, "Sky Only", false),
        SOLID_BLOCKS(4, "Solid (No Water)", true),
        WATER_ONLY(5, "Water Only", true),
        HAND_ONLY(6, "Hand / Held Item", true);

        private final int code;
        private final String label;
        private final boolean usesMaterial;

        PostTarget(int code, String label, boolean usesMaterial) {
            this.code = code;
            this.label = label;
            this.usesMaterial = usesMaterial;
        }

        public int getCode() {
            return code;
        }

        public String getLabel() {
            return label;
        }

        public boolean usesMaterial() {
            return usesMaterial;
        }
    }

    public static final String TARGET_PROP_KEY = "targetScope";

    public static final Node.SelectorSpec TARGET_SELECTOR_SPEC = Node.enumSelectorSpec(
            "Apply To:", "Change Target Surface", TARGET_PROP_KEY,
            PostTarget.values(), PostTarget::getLabel);

    public static PostTarget getPostTarget(Node node) {
        String raw = node.getProperty(TARGET_PROP_KEY, PostTarget.ALL.name());
        for (PostTarget t : PostTarget.values()) {
            if (t.name().equalsIgnoreCase(raw)) {
                return t;
            }
        }
        return PostTarget.ALL;
    }

    /** Selects whether screen-pattern/spatial effects move with the camera or anchor to the 3D world. */
    public enum CoordSpace {
        SCREEN(0, "Screen (Camera)"),
        WORLD(1, "World Locked (3D)");

        private final int code;
        private final String label;

        CoordSpace(int code, String label) {
            this.code = code;
            this.label = label;
        }

        public int getCode() {
            return code;
        }

        public String getLabel() {
            return label;
        }
    }

    public static final String SPACE_PROP_KEY = "coordSpace";

    public static final Node.SelectorSpec SPACE_SELECTOR_SPEC = Node.enumSelectorSpec(
            "Coord Space:", "Change Coordinate Space", SPACE_PROP_KEY,
            CoordSpace.values(), CoordSpace::getLabel);

    public static final List<Node.SelectorSpec> TARGET_AND_SPACE_SPECS = List.of(
            TARGET_SELECTOR_SPEC,
            SPACE_SELECTOR_SPEC
    );

    public static CoordSpace getCoordSpace(Node node) {
        String raw = node.getProperty(SPACE_PROP_KEY, CoordSpace.SCREEN.name());
        for (CoordSpace c : CoordSpace.values()) {
            if (c.name().equalsIgnoreCase(raw)) {
                return c;
            }
        }
        return CoordSpace.SCREEN;
    }

    public static void copyCoordSpace(Node source, Node target) {
        String fallback = target.getProperty(SPACE_PROP_KEY, CoordSpace.SCREEN.name());
        target.setProperty(SPACE_PROP_KEY, source.getProperty(SPACE_PROP_KEY, fallback));
    }

    public static void copyPostTarget(Node source, Node target) {
        String fallback = target.getProperty(TARGET_PROP_KEY, PostTarget.ALL.name());
        target.setProperty(TARGET_PROP_KEY, source.getProperty(TARGET_PROP_KEY, fallback));
    }

    /** Copies both {@code targetScope} and {@code coordSpace} properties cleanly on node clone. */
    public static void copyTargetAndSpace(Node source, Node target) {
        copyPostTarget(source, target);
        copyCoordSpace(source, target);
    }

    /**
     * Registers GLSL helpers for 3D world-locked reprojection, triplanar world UVs,
     * distance-aware scaling, and coplanar voxel/sky pixelation using standard composite uniforms.
     */
    static void requireWorldSpaceHelpers(CompilerContext ctx) {
        ctx.requireFunction(reconstructViewPosFn("ambWsViewPos"));
        ctx.requireFunction(reconstructFeetPosFn("ambWsFeetPos"));
        ctx.requireFunction(edgeAwareViewNormalFn("ambWsViewNormal"));
        ctx.requireFunction(linearizeDepthFn("ambWsLinDepth"));
        ctx.requireFunction("""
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
                """);
        ctx.requireFunction("""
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
                """);
    }

    record TargetBinding(
            PostTarget target,
            int modeCode,
            String fnSuffix,
            String matchFnName,
            String centerMaskExpr
    ) {}

    /**
     * Registers minimal GLSL target-matching helpers and required Iris features for {@code target}.
     */
    static TargetBinding requirePostTarget(CompilerContext ctx, PostTarget target, String depthExpr, String uvExpr) {
        if (target == PostTarget.ALL) {
            return new TargetBinding(target, 0, "", "", "1.0");
        }
        if (target.usesMaterial()) {
            ctx.requireFeature(ShaderFeature.GBUFFERS_TERRAIN);
            ctx.requireFeature(ShaderFeature.GBUFFERS_WATER);
            ctx.requireUniform("uniform sampler2D colortex1;");
            ctx.requireFunction("""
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
                    """);
            return new TargetBinding(target, target.getCode(), "Mat", "ambTargetMatchMat",
                    "ambTargetMaskMatAt(" + uvExpr + ", " + depthExpr + ", " + target.getCode() + ")");
        }
        ctx.requireFunction("""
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
                """);
        return new TargetBinding(target, target.getCode(), "Depth", "ambTargetMatchDepth",
                "ambTargetMaskDepth(" + depthExpr + ", " + target.getCode() + ")");
    }

    /** Combines a user mask expression {@code 0..1} with a surface {@link TargetBinding}. */
    static String combinedMaskExpr(String maskExpr, TargetBinding tb) {
        if (tb.target() == PostTarget.ALL) {
            return "clamp(" + maskExpr + ", 0.0, 1.0)";
        }
        return "(clamp(" + maskExpr + ", 0.0, 1.0) * " + tb.centerMaskExpr() + ")";
    }

    /** Converts an arbitrary node ID into a guaranteed valid GLSL identifier suffix. */
    static String sanitizeId(String nodeId) {
        if (nodeId == null || nodeId.isEmpty()) return "n";
        String clean = nodeId.replaceAll("[^A-Za-z0-9_]", "_");
        return clean.isEmpty() ? "n" : clean;
    }

    /** Parses a finite float cleanly (accepting localized commas), returning {@code fallback} otherwise. */
    static float parseFloatSafe(String raw, float fallback) {
        if (raw == null) return fallback;
        try {
            float parsed = Float.parseFloat(raw.trim().replace(',', '.'));
            return Float.isFinite(parsed) ? parsed : fallback;
        } catch (NumberFormatException e) {
            return fallback;
        }
    }

    /**
     * Generates a view-space normal reconstruction function using minimum-depth-delta
     * neighbors so block silhouettes against sky/background never invert or streak normals.
     */
    static String edgeAwareViewNormalFn(String fnName) {
        return """
                vec3 %s(vec2 coord, float depth) {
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
                """.formatted(fnName);
    }

    /** Iris raises the wetness uniform with a 60 s half-life by default: a short shower would hardly wet the ground. */
    private static final String FAST_WETTING_CONST = "const float wetnessHalflife = 50.0;";

    /**
     * Declares groundMoisture(): 1 under rain, then a steady fall to 0 about two minutes after it.
     * Never emit drynessHalflife: Iris 1.8.14-beta.1 stores it into the wetting half-life, so the ground always dries with
     * a 20 s half-life. The logarithm turns that exponential decay into a linear one (six half-lives = 120 s).
     */
    static void requireGroundMoisture(CompilerContext ctx) {
        ctx.requireUniform("uniform float wetness;");
        ctx.requireConstant(FAST_WETTING_CONST);
        ctx.requireFunction("""
                float groundMoisture() {
                    float drying = clamp(1.0 + log2(max(wetness, 0.0001)) / 6.0, 0.0, 1.0);
                    return max(rainStrength, drying);
                }
                """);
    }

    /** Depth below which a depthtex0 sample belongs to the first-person hand (Iris squeezes hand depth to 0.4375..0.5625). */
    static final String HAND_DEPTH_MAX = "0.563";

    /**
     * Reads the true world-space surface normal written by the G-buffer passes (colortex2). Unlike depth
     * derivatives it is exact on block edges, cutout foliage and distant faces, and never depends on the camera.
     */
    static String gbufferWorldNormalFn(String fnName) {
        return """
                vec3 %s(vec2 coord) {
                    vec3 enc = texture2D(colortex2, coord).rgb * 2.0 - 1.0;
                    return (dot(enc, enc) > 1e-6) ? normalize(enc) : vec3(0.0, 1.0, 0.0);
                }
                """.formatted(fnName);
    }

    /**
     * Reconstructs player feet-space 3D position from screen UV and depthtex0 depth.
     */
    static String reconstructFeetPosFn(String fnName) {
        return """
                vec3 %s(vec2 coord, float depth) {
                    vec4 clip = vec4(coord * 2.0 - 1.0, depth * 2.0 - 1.0, 1.0);
                    vec4 view = gbufferProjectionInverse * clip;
                    vec3 viewPos = abs(view.w) > 0.0001 ? (view.xyz / view.w) : vec3(0.0);
                    return (gbufferModelViewInverse * vec4(viewPos, 1.0)).xyz;
                }
                """.formatted(fnName);
    }

    /**
     * Reconstructs view-space 3D position from screen UV and depthtex0 depth.
     */
    static String reconstructViewPosFn(String fnName) {
        return """
                vec3 %s(vec2 coord, float depth) {
                    vec4 clip = vec4(coord * 2.0 - 1.0, depth * 2.0 - 1.0, 1.0);
                    vec4 view = gbufferProjectionInverse * clip;
                    return abs(view.w) > 0.0001 ? (view.xyz / view.w) : vec3(0.0, 0.0, -1.0);
                }
                """.formatted(fnName);
    }

    /**
     * Converts raw hardware depth buffer value (0..1) into view-space meters.
     */
    static String linearizeDepthFn(String fnName) {
        return """
                float %s(float depth) {
                    if (depth >= 0.999995) return far;
                    float ndcZ = depth * 2.0 - 1.0;
                    return (2.0 * near * far) / max(far + near - ndcZ * (far - near), 0.0001);
                }
                """.formatted(fnName);
    }
}
