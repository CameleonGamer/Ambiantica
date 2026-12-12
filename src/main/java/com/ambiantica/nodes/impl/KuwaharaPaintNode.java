package com.ambiantica.nodes.impl;

import com.ambiantica.core.compiler.CompilerContext;
import com.ambiantica.core.graph.Node;
import com.ambiantica.core.graph.NodeCategory;
import com.ambiantica.core.graph.PinType;

import java.util.List;

/**
 * Painterly 4-quadrant Kuwahara Oil-Painting / Watercolor filter preserving crisp silhouettes.
 */
public class KuwaharaPaintNode extends Node {

    public KuwaharaPaintNode(String id) {
        super(id, "post_kuwahara_paint", "Oil Paint / Kuwahara Filter", NodeCategory.POST_PROCESSING);
        addInput("color", "Scene Color", PinType.COLOR, "baseColor");
        addInput("radius", "Brush Radius (px)", PinType.FLOAT, "3.0").withRange(1.0f, 5.0f, 1.0f);
        addInput("mixAmount", "Paint Mix (0..1)", PinType.FLOAT, "0.85").withRange(0.0f, 1.0f, 0.02f);
        addInput("sharpEdges", "Stroke Definition", PinType.FLOAT, "1.0").withRange(0.2f, 2.0f, 0.05f);

        addOutput("out", "Result", PinType.COLOR);
        setProperty(NodeGlslUtil.TARGET_PROP_KEY, "NO_HAND");
        setProperty(NodeGlslUtil.SPACE_PROP_KEY, "SCREEN");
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
        String rad = ctx.getInputExpression(this, "radius");
        String mix = ctx.getInputExpression(this, "mixAmount");
        String sharp = ctx.getInputExpression(this, "sharpEdges");

        String idSan = getId().replace("-", "_");
        String vOut = "kuw_" + idSan;

        String matchFn = target == NodeGlslUtil.PostTarget.ALL ? null : tb.matchFnName();
        String fnName = "evalKuwaharaOil" + tb.fnSuffix() + (isWorld ? "World" : "");
        ctx.requireFunction(buildKuwaharaFn(fnName, matchFn, isWorld));

        if (matchFn == null) {
            ctx.addStatement("vec4 " + vOut + " = " + fnName + "(colortex0, uv, " + col + ", " + rad + ", " + mix + ", " + sharp + ");");
        } else {
            ctx.addStatement("vec4 " + vOut + " = " + fnName + "(colortex0, uv, " + col + ", " + rad + ", " + mix + ", " + sharp + ", " + tb.modeCode() + ");");
        }
        ctx.setPinExpression(getId(), "out", vOut);
    }

    private static String buildKuwaharaFn(String fnName, String matchFn, boolean isWorld) {
        String targetParam = matchFn != null ? ", int targetMode" : "";
        String centerGuard = matchFn != null
                ? "if (amt <= 0.002 || !" + matchFn + "(coord, targetMode)) return baseCol;"
                : "if (amt <= 0.002) return baseCol;";
        String pxExpr = isWorld
                ? "vec2 px = vec2(1.0 / max(viewWidth, 1.0), 1.0 / max(viewHeight, 1.0)) * ambWsDistScale(texture2D(depthtex0, coord).r, 6.0, 0.25, 1.8);"
                : "vec2 px = vec2(1.0 / max(viewWidth, 1.0), 1.0 / max(viewHeight, 1.0));";
        String c0 = matchFn != null ? matchFn + "(u0, targetMode) ? texture2D(tex, u0).rgb : baseCol.rgb" : "texture2D(tex, u0).rgb";
        String c1 = matchFn != null ? matchFn + "(u1, targetMode) ? texture2D(tex, u1).rgb : baseCol.rgb" : "texture2D(tex, u1).rgb";
        String c2 = matchFn != null ? matchFn + "(u2, targetMode) ? texture2D(tex, u2).rgb : baseCol.rgb" : "texture2D(tex, u2).rgb";
        String c3 = matchFn != null ? matchFn + "(u3, targetMode) ? texture2D(tex, u3).rgb : baseCol.rgb" : "texture2D(tex, u3).rgb";
        return """
                vec4 %s(sampler2D tex, vec2 coord, vec4 baseCol, float radF, float mixAmt, float sharpness%s) {
                    float amt = clamp(mixAmt, 0.0, 1.0);
                    %s
                    int r = int(clamp(floor(radF + 0.5), 1.0, 5.0));
                    %s

                    vec3 m[4];
                    vec3 s2[4];
                    float n = float((r + 1) * (r + 1));
                    for (int k = 0; k < 4; k++) {
                        m[k] = vec3(0.0);
                        s2[k] = vec3(0.0);
                    }

                    for (int j = -5; j <= 0; j++) {
                        if (j < -r) continue;
                        for (int i = -5; i <= 0; i++) {
                            if (i < -r) continue;
                            vec2 u0 = clamp(coord + vec2(float(i),  float(j))  * px, vec2(0.001), vec2(0.999));
                            vec2 u1 = clamp(coord + vec2(float(i+r), float(j))  * px, vec2(0.001), vec2(0.999));
                            vec2 u2 = clamp(coord + vec2(float(i),  float(j+r)) * px, vec2(0.001), vec2(0.999));
                            vec2 u3 = clamp(coord + vec2(float(i+r), float(j+r)) * px, vec2(0.001), vec2(0.999));
                            vec3 c0 = %s;
                            vec3 c1 = %s;
                            vec3 c2 = %s;
                            vec3 c3 = %s;
                            m[0] += c0; s2[0] += c0 * c0;
                            m[1] += c1; s2[1] += c1 * c1;
                            m[2] += c2; s2[2] += c2 * c2;
                            m[3] += c3; s2[3] += c3 * c3;
                        }
                    }

                    float minVar = 1e6;
                    vec3 bestMean = baseCol.rgb;
                    for (int k = 0; k < 4; k++) {
                        m[k] /= n;
                        vec3 variance = abs(s2[k] / n - m[k] * m[k]);
                        float sigma2 = (variance.r + variance.g + variance.b) * max(sharpness, 0.2);
                        if (sigma2 < minVar) {
                            minVar = sigma2;
                            bestMean = m[k];
                        }
                    }
                    return vec4(mix(baseCol.rgb, bestMean, amt), baseCol.a);
                }
                """.formatted(fnName, targetParam, centerGuard, pxExpr, c0, c1, c2, c3);
    }

    @Override
    public Node cloneNode(String newId) {
        KuwaharaPaintNode node = new KuwaharaPaintNode(newId);
        NodeGlslUtil.copyTargetAndSpace(this, node);
        return node;
    }
}
