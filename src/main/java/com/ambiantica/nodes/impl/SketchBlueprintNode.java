// Modified by AI (Claude) for Ambiantica bug fixes. Original source: https://github.com/CameleonGamer/Ambiantica
package com.ambiantica.nodes.impl;

import com.ambiantica.core.compiler.CompilerContext;
import com.ambiantica.core.graph.Node;
import com.ambiantica.core.graph.NodeCategory;
import com.ambiantica.core.graph.PinType;

import java.util.List;

/**
 * Artistic Pencil Sketch, Ink Cross-Hatch, and Architectural Blueprint filter using Sobel color/depth edges.
 */
public class SketchBlueprintNode extends Node {

    public enum Mode {
        PENCIL_PAPER("Pencil Sketch on Paper", 0),
        INK_CROSSHATCH("Ink Pen & Cross-Hatch", 1),
        ARCHITECT_BLUEPRINT("Architect Blueprint", 2);

        private final String label;
        private final int code;

        Mode(String label, int code) {
            this.label = label;
            this.code = code;
        }

        public String getLabel() { return label; }
        public int getCode() { return code; }
    }

    private static final SelectorSpec SPEC = buildSpec();

    private static SelectorSpec buildSpec() {
        Mode[] m = Mode.values();
        String[] vals = new String[m.length], labs = new String[m.length];
        for (int i = 0; i < m.length; i++) {
            vals[i] = m[i].name();
            labs[i] = m[i].getLabel();
        }
        return new SelectorSpec("Sketch Style:", "Change Sketch Style", "mode", vals, labs);
    }

    public SketchBlueprintNode(String id) {
        super(id, "post_sketch_blueprint", "Pencil Sketch & Blueprint", NodeCategory.POST_PROCESSING);
        addInput("color", "Scene Color", PinType.COLOR, "baseColor");
        addInput("inkColor", "Line / Ink Color", PinType.COLOR, "vec4(0.12, 0.14, 0.18, 1.0)");
        addInput("paperColor", "Paper / Grid BG", PinType.COLOR, "vec4(0.95, 0.92, 0.84, 1.0)");
        addInput("edgeStrength", "Contour Strength", PinType.FLOAT, "1.25").withRange(0.2f, 4.0f, 0.05f);
        addInput("hatchDensity", "Hatch Scale", PinType.FLOAT, "24.0").withRange(4.0f, 64.0f, 1.0f);
        addInput("mixAmount", "Effect Mix (0..1)", PinType.FLOAT, "1.0").withRange(0.0f, 1.0f, 0.02f);

        addOutput("out", "Result", PinType.COLOR);
        addOutput("inkMask", "Ink / Edge Mask (0..1)", PinType.FLOAT);
        setProperty("mode", "PENCIL_PAPER");
        setProperty(NodeGlslUtil.TARGET_PROP_KEY, "NO_HAND");
        setProperty(NodeGlslUtil.SPACE_PROP_KEY, "SCREEN");
    }

    @Override
    public SelectorSpec getSelectorSpec() {
        return SPEC;
    }

    @Override
    public SelectorSpec getSecondarySelectorSpec() {
        return NodeGlslUtil.TARGET_SELECTOR_SPEC;
    }

    @Override
    public List<SelectorSpec> getExtraSelectorSpecs() {
        return NodeGlslUtil.TARGET_AND_SPACE_SPECS;
    }

    @Override
    public boolean requiresIsolatedPass() {
        return true;
    }

    public Mode getMode() {
        try {
            return Mode.valueOf(getProperty("mode", "PENCIL_PAPER"));
        } catch (IllegalArgumentException e) {
            return Mode.PENCIL_PAPER;
        }
    }

    @Override
    public void compile(CompilerContext ctx) {
        NodeGlslUtil.PostTarget target = NodeGlslUtil.getPostTarget(this);
        NodeGlslUtil.CoordSpace space = NodeGlslUtil.getCoordSpace(this);
        NodeGlslUtil.TargetBinding tb = NodeGlslUtil.requirePostTarget(ctx, target, "rawDepth", "uv");
        boolean isWorld = space == NodeGlslUtil.CoordSpace.WORLD;
        if (isWorld) {
            NodeGlslUtil.requireWorldSpaceHelpers(ctx);
        }

        String col = ctx.getInputExpression(this, "color");
        String ink = ctx.getInputExpression(this, "inkColor");
        String paper = ctx.getInputExpression(this, "paperColor");
        String edgeStr = ctx.getInputExpression(this, "edgeStrength");
        String hatch = ctx.getInputExpression(this, "hatchDensity");
        String mix = ctx.getInputExpression(this, "mixAmount");

        String idSan = getId().replace("-", "_");
        String vMask = "skt_m_" + idSan;
        String vEffM = "skt_em_" + idSan;
        String vRgb = "skt_rgb_" + idSan;
        String vOut = "res_skt_" + idSan;

        ctx.addStatement("float " + vMask + " = 0.0;");
        ctx.addStatement("float " + vEffM + " = " + NodeGlslUtil.combinedMaskExpr(mix, tb) + ";");

        String matchFn = target == NodeGlslUtil.PostTarget.ALL ? null : tb.matchFnName();
        String fnName = "evalSketchBlueprint" + tb.fnSuffix() + (isWorld ? "World" : "");
        ctx.requireFunction(buildSketchFn(fnName, matchFn, isWorld));

        if (matchFn == null) {
            ctx.addStatement("vec3 " + vRgb + " = " + fnName + "(colortex0, uv, (" + col + ").rgb, (" + ink + ").rgb, ("
                    + paper + ").rgb, " + edgeStr + ", " + hatch + ", " + getMode().getCode() + ", " + vMask + ");");
        } else {
            ctx.addStatement("vec3 " + vRgb + " = " + fnName + "(colortex0, uv, (" + col + ").rgb, (" + ink + ").rgb, ("
                    + paper + ").rgb, " + edgeStr + ", " + hatch + ", " + getMode().getCode() + ", " + tb.modeCode() + ", " + vMask + ");");
        }
        ctx.addStatement(vMask + " *= " + vEffM + ";");
        ctx.addStatement("vec4 " + vOut + " = vec4(mix((" + col + ").rgb, " + vRgb + ", " + vEffM + "), (" + col + ").a);");

        ctx.setPinExpression(getId(), "out", vOut);
        ctx.setPinExpression(getId(), "inkMask", vMask);
    }

    private static String buildSketchFn(String fnName, String matchFn, boolean isWorld) {
        String targetParam = matchFn != null ? ", int targetMode" : "";
        String centerGuard = matchFn != null
                ? "if (!" + matchFn + "(coord, targetMode)) { outMask = 0.0; return baseRgb; }"
                : "";
        String cL = matchFn != null ? matchFn + "(uL, targetMode) ? texture2D(tex, uL).rgb : baseRgb" : "texture2D(tex, uL).rgb";
        String cR = matchFn != null ? matchFn + "(uR, targetMode) ? texture2D(tex, uR).rgb : baseRgb" : "texture2D(tex, uR).rgb";
        String cU = matchFn != null ? matchFn + "(uU, targetMode) ? texture2D(tex, uU).rgb : baseRgb" : "texture2D(tex, uU).rgb";
        String cD = matchFn != null ? matchFn + "(uD, targetMode) ? texture2D(tex, uD).rgb : baseRgb" : "texture2D(tex, uD).rgb";
        String dR = matchFn != null ? matchFn + "(uR, targetMode) ? texture2D(depthtex0, uR).r : dC" : "texture2D(depthtex0, uR).r";
        String dU = matchFn != null ? matchFn + "(uU, targetMode) ? texture2D(depthtex0, uU).r : dC" : "texture2D(depthtex0, uU).r";
        String gUvExpr = isWorld
                ? "vec2 patUv = ambWsTriplanarUv(coord, dC);\n        vec2 gUV = patUv * max(hatchScale, 2.0) * 0.125;"
                : "vec2 gUV = coord * vec2(aspectRatio, 1.0) * max(hatchScale, 2.0);";
        String scExpr = isWorld
                ? """
                vec2 sc;
                    if (dC >= 0.999995) {
                        // The sky has no surface: a stereographic map of the view direction keeps strokes even and world-anchored
                        vec3 skyDir = normalize(mat3(gbufferModelViewInverse) * ambWsViewPos(coord, 0.9999));
                        sc = skyDir.xz / (1.0 + abs(skyDir.y)) * max(hatchScale, 4.0) * 2.5;
                    } else {
                        sc = ambWsTriplanarUv(coord, dC) * max(hatchScale, 4.0) * 0.75;
                    }
                    // Halve the density until a stroke covers several pixels, so far or grazing surfaces do not shimmer
                    float strokeStep = max(fwidth(sc.x + sc.y), fwidth(sc.x - sc.y));
                    sc *= exp2(-clamp(ceil(log2(max(strokeStep, 0.0001) / 0.8)), 0.0, 10.0));"""
                : "vec2 sc = coord * vec2(aspectRatio, 1.0) * max(hatchScale, 4.0) * 6.0;";
        return """
                vec3 %s(sampler2D tex, vec2 coord, vec3 baseRgb, vec3 inkCol, vec3 paperCol,
                        float edgeStr, float hatchScale, int mode%s, out float outMask) {
                    %s
                    vec2 px = vec2(1.0 / max(viewWidth, 1.0), 1.0 / max(viewHeight, 1.0));
                    vec2 uL = clamp(coord - vec2(px.x, 0.0), vec2(0.001), vec2(0.999));
                    vec2 uR = clamp(coord + vec2(px.x, 0.0), vec2(0.001), vec2(0.999));
                    vec2 uU = clamp(coord + vec2(0.0, px.y), vec2(0.001), vec2(0.999));
                    vec2 uD = clamp(coord - vec2(0.0, px.y), vec2(0.001), vec2(0.999));
                    vec3 cL = %s;
                    vec3 cR = %s;
                    vec3 cU = %s;
                    vec3 cD = %s;

                    float edgeCol = length(cR - cL) + length(cU - cD);
                    float dC = texture2D(depthtex0, coord).r;
                    float dR = %s;
                    float dU = %s;
                    float edgeD = (abs(dR - dC) + abs(dU - dC)) * 90.0;

                    float luma = dot(baseRgb, vec3(0.299, 0.587, 0.114));
                    // At night colors differ by very little: compare them relative to the local brightness so outlines survive
                    float edge = clamp((edgeCol * 1.4 / clamp(luma * 5.0, 0.15, 1.0) + edgeD) * edgeStr, 0.0, 1.0);

                    if (mode == 2) {
                        %s
                        vec2 gf = abs(fract(gUV) - 0.5);
                        float grid = step(0.46, max(gf.x, gf.y)) * 0.28;
                        vec3 bpBg = vec3(0.06, 0.22, 0.46) + vec3(0.18, 0.35, 0.58) * grid;
                        vec3 bpLine = vec3(0.88, 0.96, 1.0);
                        float m = clamp(max(edge, grid * 0.5), 0.0, 1.0);
                        outMask = edge;
                        return mix(bpBg * (0.75 + luma * 0.45), bpLine, m);
                    }
                    %s
                    // Darkness never closes the gaps between strokes completely, or a night scene becomes one flat gray
                    float tone = luma + 0.30 * pow(1.0 - clamp(luma, 0.0, 1.0), 3.0);
                    float h1 = step(tone * 1.15, abs(sin(sc.x + sc.y)) * 0.85);
                    float h2 = (mode == 1) ? step(tone * 1.45, abs(sin(sc.x - sc.y)) * 0.85) : 0.0;
                    float hatch = clamp(max(h1, h2) * ((mode == 1) ? 0.55 : 0.38), 0.0, 0.8) * ((dC >= 0.999995) ? 0.35 : 1.0);
                    float m = clamp(max(edge, hatch), 0.0, 1.0);
                    outMask = m;
                    return mix(paperCol * (0.90 + luma * 0.12), inkCol, m);
                }
                """.formatted(fnName, targetParam, centerGuard, cL, cR, cU, cD, dR, dU, gUvExpr, scExpr);
    }

    @Override
    public Node cloneNode(String newId) {
        SketchBlueprintNode node = new SketchBlueprintNode(newId);
        node.setProperty("mode", getProperty("mode", "PENCIL_PAPER"));
        NodeGlslUtil.copyTargetAndSpace(this, node);
        return node;
    }
}
