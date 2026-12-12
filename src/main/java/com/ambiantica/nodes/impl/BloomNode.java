package com.ambiantica.nodes.impl;

import com.ambiantica.core.compiler.CompilerContext;
import com.ambiantica.core.graph.Node;
import com.ambiantica.core.graph.NodeCategory;
import com.ambiantica.core.graph.PinType;

import java.util.List;

/**
 * Optical Bloom / Glare effect that radiates a soft halo of light from bright pixels (torches, sun, lava).
 */
public class BloomNode extends Node {

    public BloomNode(String id) {
        super(id, "post_bloom", "Bloom & Glow", NodeCategory.POST_PROCESSING);
        addInput("color", "Input Color", PinType.COLOR, "baseColor");
        addInput("threshold", "Brightness Threshold", PinType.FLOAT, "0.85").withRange(0.0f, 1.0f, 0.02f);
        addInput("intensity", "Bloom Intensity", PinType.FLOAT, "0.75").withRange(0.0f, 3.0f, 0.05f);
        addInput("radius", "Blur Radius", PinType.FLOAT, "2.5").withRange(0.5f, 10.0f, 0.25f);
        addInput("mask", "Mask / Mix (0..1)", PinType.FLOAT, "1.0").withRange(0.0f, 1.0f, 0.05f);

        addOutput("out", "Result", PinType.COLOR);
        addOutput("bloomOnly", "Bloom Halo Only", PinType.COLOR);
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
    public void compile(CompilerContext ctx) {
        String col = ctx.getInputExpression(this, "color");
        String thresh = ctx.getInputExpression(this, "threshold");
        String intensity = ctx.getInputExpression(this, "intensity");
        String radius = ctx.getInputExpression(this, "radius");
        String mask = ctx.getInputExpression(this, "mask");

        NodeGlslUtil.PostTarget target = NodeGlslUtil.getPostTarget(this);
        NodeGlslUtil.CoordSpace space = NodeGlslUtil.getCoordSpace(this);
        NodeGlslUtil.TargetBinding tb = NodeGlslUtil.requirePostTarget(ctx, target, "rawDepth", "uv");
        boolean isWorld = space == NodeGlslUtil.CoordSpace.WORLD;
        if (isWorld) {
            NodeGlslUtil.requireWorldSpaceHelpers(ctx);
        }

        String idSan = getId().replace("-", "_");
        String varBloom = "bloom_" + idSan;
        String varOut = "res_bloom_" + idSan;

        String matchFn = target == NodeGlslUtil.PostTarget.ALL ? null : tb.matchFnName();
        String fnName = "sampleBloom" + tb.fnSuffix() + (isWorld ? "World" : "");
        ctx.requireFunction(buildBloomFn(fnName, matchFn, isWorld));

        if (matchFn == null) {
            ctx.addStatement("vec4 " + varBloom + " = vec4(" + fnName + "(colortex0, uv, " + thresh + ", " + radius + ", " + intensity + ").rgb * clamp(" + mask + ", 0.0, 1.0), 1.0);");
        } else {
            ctx.addStatement("vec4 " + varBloom + " = vec4(" + fnName + "(colortex0, uv, " + thresh + ", " + radius + ", " + intensity + ", " + tb.modeCode() + ").rgb * clamp(" + mask + ", 0.0, 1.0), 1.0);");
        }
        ctx.addStatement("vec4 " + varOut + " = vec4((" + col + ").rgb + " + varBloom + ".rgb, (" + col + ").a);");

        ctx.setPinExpression(getId(), "out", varOut);
        ctx.setPinExpression(getId(), "bloomOnly", varBloom);
    }

    private static String buildBloomFn(String fnName, String matchFn, boolean isWorld) {
        String targetParam = matchFn != null ? ", int targetMode" : "";
        String centerGuard = matchFn != null
                ? "if (!" + matchFn + "(coord, targetMode)) return vec4(0.0, 0.0, 0.0, 1.0);"
                : "";
        String sampleGuard = matchFn != null
                ? "if (!" + matchFn + "(sampleUv, targetMode)) continue;"
                : "";
        String radScale = isWorld
                ? "vec2 baseTexel = vec2(1.0 / max(viewWidth, 1.0), 1.0 / max(viewHeight, 1.0)) * radius * ambWsDistScale(texture2D(depthtex0, coord).r, 8.0, 0.18, 2.2);"
                : "vec2 baseTexel = vec2(1.0 / max(viewWidth, 1.0), 1.0 / max(viewHeight, 1.0)) * radius;";
        return """
                vec4 %s(sampler2D tex, vec2 coord, float thresh, float radius, float intensity%s) {
                    %s
                    %s
                    vec4 sum = vec4(0.0);
                    vec2 offsets[8] = vec2[](
                        vec2(-1.0, -1.0), vec2(0.0, -1.0), vec2(1.0, -1.0),
                        vec2(-1.0,  0.0),                  vec2(1.0,  0.0),
                        vec2(-1.0,  1.0), vec2(0.0,  1.0), vec2(1.0,  1.0)
                    );
                    for (int ring = 0; ring < 2; ring++) {
                        float scale = (ring == 0) ? 0.55 : 1.45;
                        float ringW = (ring == 0) ? 0.65 : 0.35;
                        for (int i = 0; i < 8; i++) {
                            vec2 sampleUv = clamp(coord + offsets[i] * baseTexel * scale, vec2(0.001), vec2(0.999));
                            %s
                            vec4 s = texture2D(tex, sampleUv);
                            float lum = dot(s.rgb, vec3(0.2126, 0.7152, 0.0722));
                            float weight = clamp((lum - thresh) / max(1.0 - thresh, 0.001), 0.0, 1.0);
                            sum += vec4(s.rgb * weight * ringW, 0.0);
                        }
                    }
                    return vec4((sum.rgb / 8.0) * intensity, 1.0);
                }
                """.formatted(fnName, targetParam, centerGuard, radScale, sampleGuard);
    }

    @Override
    public boolean requiresIsolatedPass() {
        return true;
    }

    @Override
    public Node cloneNode(String newId) {
        BloomNode node = new BloomNode(newId);
        NodeGlslUtil.copyTargetAndSpace(this, node);
        return node;
    }
}
