package com.ambiantica.nodes.impl;

import com.ambiantica.core.compiler.CompilerContext;
import com.ambiantica.core.graph.Node;
import com.ambiantica.core.graph.NodeCategory;
import com.ambiantica.core.graph.PinType;

/**
 * High Dynamic Range Tone Mapping operators (ACES, Reinhard, Filmic, PBR Neutral).
 */
public class ToneMappingNode extends Node {

    public enum Operator {
        ACES("ACES Film"),
        REINHARD("Reinhard"),
        FILMIC("Uncharted 2 Filmic"),
        NEUTRAL("PBR Neutral");

        private final String label;

        Operator(String label) {
            this.label = label;
        }

        public String getLabel() {
            return label;
        }
    }

    private static final SelectorSpec SPEC = enumSelectorSpec(
            "Tone Mapping Curve:", "Change Tone Mapping", "operator", Operator.values(), Operator::getLabel);

    public ToneMappingNode(String id) {
        super(id, "tone_mapping", "Tone Mapping", NodeCategory.POST_PROCESSING);
        addInput("color", "HDR Color", PinType.COLOR, "baseColor");
        addInput("gamma", "Gamma", PinType.FLOAT, "2.2").withRange(1.0f, 3.2f, 0.05f);
        addInput("mask", "Mask / Mix (0..1)", PinType.FLOAT, "1.0").withRange(0.0f, 1.0f, 0.05f);
        addOutput("out", "LDR Result", PinType.COLOR);
        setProperty("operator", "ACES");
        setProperty(NodeGlslUtil.TARGET_PROP_KEY, "ALL");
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
    public void compile(CompilerContext ctx) {
        String col = ctx.getInputExpression(this, "color");
        String gamma = ctx.getInputExpression(this, "gamma");
        String mask = ctx.getInputExpression(this, "mask");
        String opStr = getProperty("operator", "ACES");

        NodeGlslUtil.TargetBinding tb = NodeGlslUtil.requirePostTarget(ctx, NodeGlslUtil.getPostTarget(this), "rawDepth", "uv");
        String effMask = NodeGlslUtil.combinedMaskExpr(mask, tb);

        ctx.requireFunction("""
                vec3 tonemapACES(vec3 x) {
                    vec3 v = x * 1.45;
                    float a = 2.51;
                    float b = 0.03;
                    float c = 2.43;
                    float d = 0.59;
                    float e = 0.14;
                    return clamp((v * (a * v + b)) / (v * (c * v + d) + e), 0.0, 1.0);
                }
                vec3 tonemapReinhard(vec3 x) {
                    vec3 v = x * 1.55;
                    float whiteSq = 1.65 * 1.65;
                    return clamp((v * (vec3(1.0) + v / whiteSq)) / (vec3(1.0) + v), 0.0, 1.0);
                }
                vec3 tonemapFilmicCurve(vec3 x) {
                    return ((x * (0.22 * x + 0.03) + 0.002) / (x * (0.22 * x + 0.30) + 0.06)) - (0.01 / 0.30);
                }
                vec3 tonemapFilmic(vec3 x) {
                    vec3 curr = tonemapFilmicCurve(x * 1.85);
                    vec3 whiteScale = 1.0 / max(tonemapFilmicCurve(vec3(3.2)), vec3(0.0001));
                    return clamp(curr * whiteScale, 0.0, 1.0);
                }
                vec3 tonemapNeutral(vec3 color) {
                    vec3 x = color * 1.15;
                    float startCompression = 0.8 - 0.04;
                    float desaturation = 0.15;
                    float xMin = min(x.r, min(x.g, x.b));
                    float offset = xMin < 0.08 ? xMin - 6.25 * xMin * xMin : 0.04;
                    x -= offset;
                    float peak = max(x.r, max(x.g, x.b));
                    if (peak < startCompression) return clamp(x, 0.0, 1.0);
                    float d = 1.0 - startCompression;
                    float newPeak = 1.0 - d * d / (peak + d - startCompression);
                    x *= newPeak / max(peak, 0.0001);
                    float g = 1.0 - 1.0 / (desaturation * (peak - newPeak) + 1.0);
                    return clamp(mix(x, vec3(newPeak), g), 0.0, 1.0);
                }
                """);

        String func = switch (opStr.toUpperCase(java.util.Locale.ROOT)) {
            case "REINHARD" -> "tonemapReinhard";
            case "FILMIC" -> "tonemapFilmic";
            case "NEUTRAL" -> "tonemapNeutral";
            default -> "tonemapACES";
        };
        String idSan = getId().replace("-", "_");
        String varName = "tone_" + idSan;

        // Minecraft colortex0 arrives gamma-encoded (~2.2); linearize before curve so shadows aren't washed out
        ctx.addStatement("vec3 " + varName + "_lin = pow(max((" + col + ").rgb, vec3(0.0001)), vec3(2.2));");
        ctx.addStatement("vec3 " + varName + "_mapped = " + func + "(" + varName + "_lin);");
        ctx.addStatement("vec3 " + varName + "_gamma = pow(max(" + varName + "_mapped, vec3(0.0001)), vec3(1.0 / max(" + gamma + ", 0.1)));");
        ctx.addStatement("vec4 " + varName + " = vec4(mix((" + col + ").rgb, " + varName + "_gamma, " + effMask + "), (" + col + ").a);");
        ctx.setPinExpression(getId(), "out", varName);
    }

    @Override
    public Node cloneNode(String newId) {
        ToneMappingNode node = new ToneMappingNode(newId);
        node.setProperty("operator", getProperty("operator", "ACES"));
        NodeGlslUtil.copyPostTarget(this, node);
        return node;
    }
}
