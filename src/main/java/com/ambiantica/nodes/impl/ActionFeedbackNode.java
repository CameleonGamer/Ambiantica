package com.ambiantica.nodes.impl;

import com.ambiantica.core.compiler.CompilerContext;
import com.ambiantica.core.graph.Node;
import com.ambiantica.core.graph.NodeCategory;
import com.ambiantica.core.graph.PinType;

/**
 * Dynamic gameplay feedback overlays: radial sprint speed lines, low-health heartbeat pulse,
 * cold biome frost border, and Warden darkness edge darkening.
 */
public class ActionFeedbackNode extends Node {

    public ActionFeedbackNode(String id) {
        super(id, "post_action_feedback", "Action & Gameplay FX", NodeCategory.POST_PROCESSING);
        addInput("color", "Scene Color", PinType.COLOR, "baseColor");
        addInput("sprintLines", "Sprint Speed Lines", PinType.FLOAT, "0.50").withRange(0.0f, 1.5f, 0.05f);
        addInput("lowHealthPulse", "Low-HP Pulse", PinType.FLOAT, "0.65").withRange(0.0f, 1.5f, 0.05f);
        addInput("frostEdge", "Snow Biome Frost", PinType.FLOAT, "0.40").withRange(0.0f, 1.5f, 0.05f);
        addInput("darknessVignette", "Darkness Edge", PinType.FLOAT, "0.65").withRange(0.0f, 1.5f, 0.05f);
        addInput("mask", "Mask / Mix (0..1)", PinType.FLOAT, "1.0").withRange(0.0f, 1.0f, 0.05f);

        addOutput("out", "Result", PinType.COLOR);
        addOutput("feedbackMask", "Feedback Mask (0..1)", PinType.FLOAT);
        setProperty(NodeGlslUtil.TARGET_PROP_KEY, "ALL");
    }

    @Override
    public SelectorSpec getSecondarySelectorSpec() {
        return NodeGlslUtil.TARGET_SELECTOR_SPEC;
    }

    @Override
    public void compile(CompilerContext ctx) {
        ctx.requireUniform("uniform bool is_sprinting;");
        ctx.requireUniform("uniform float currentPlayerHealth;");
        ctx.requireUniform("uniform float maxPlayerHealth;");
        ctx.requireUniform("uniform int biome_precipitation;");
        ctx.requireUniform("uniform float darknessFactor;");

        ctx.requireFunction("""
                vec3 evalActionFeedbackFX(vec2 coord, vec3 baseRgb, float sprintStr, float hpStr,
                                          float frostStr, float darkStr, out float outMask) {
                    vec2 delta = (coord - vec2(0.5)) * vec2(aspectRatio, 1.0);
                    float r = length(delta);
                    float edge = smoothstep(0.32, 0.88, r);
                    vec3 res = baseRgb;
                    float m = 0.0;

                    if (is_sprinting && sprintStr > 0.01) {
                        float ang = atan(delta.y, delta.x);
                        float streak = pow(max(sin(ang * 38.0 + sin(frameTimeCounter * 14.0) * 1.2) * 0.5 + 0.5, 0.0001), 6.0);
                        float lines = streak * smoothstep(0.42, 0.85, r) * clamp(sprintStr, 0.0, 1.5) * 0.22;
                        res += vec3(0.85, 0.92, 1.0) * lines;
                        m = max(m, lines);
                    }

                    float hpRatio = (currentPlayerHealth >= 0.0 && maxPlayerHealth > 0.0) ? (currentPlayerHealth / maxPlayerHealth) : 1.0;
                    float lowHp = clamp(1.0 - hpRatio / 0.35, 0.0, 1.0);
                    if (lowHp > 0.01 && hpStr > 0.01) {
                        float beat = 0.65 + 0.35 * sin(frameTimeCounter * 6.5);
                        float dmgMask = clamp(edge * lowHp * beat * clamp(hpStr, 0.0, 1.5), 0.0, 0.75);
                        float luma = dot(res, vec3(0.299, 0.587, 0.114));
                        res = mix(res, mix(vec3(luma), vec3(0.75, 0.04, 0.04), 0.75), dmgMask * 0.72);
                        m = max(m, dmgMask);
                    }

                    if (biome_precipitation == 2 && frostStr > 0.01) {
                        float frost = smoothstep(0.55, 0.96, r) * clamp(frostStr, 0.0, 1.5) * 0.35;
                        res = mix(res, vec3(0.82, 0.93, 1.0), frost);
                        m = max(m, frost);
                    }

                    float dark = clamp(darknessFactor, 0.0, 1.0);
                    if (dark > 0.01 && darkStr > 0.01) {
                        float dv = clamp(smoothstep(0.18, 0.78, r) * dark * clamp(darkStr, 0.0, 1.5), 0.0, 0.95);
                        res *= (1.0 - dv);
                        m = max(m, dv);
                    }
                    outMask = clamp(m, 0.0, 1.0);
                    return res;
                }
                """);

        String col = ctx.getInputExpression(this, "color");
        String sprint = ctx.getInputExpression(this, "sprintLines");
        String hp = ctx.getInputExpression(this, "lowHealthPulse");
        String frost = ctx.getInputExpression(this, "frostEdge");
        String dark = ctx.getInputExpression(this, "darknessVignette");
        String mask = ctx.getInputExpression(this, "mask");

        NodeGlslUtil.TargetBinding tb = NodeGlslUtil.requirePostTarget(ctx, NodeGlslUtil.getPostTarget(this), "rawDepth", "uv");
        String effMask = NodeGlslUtil.combinedMaskExpr(mask, tb);

        String idSan = getId().replace("-", "_");
        String vEffM = "actfx_em_" + idSan;
        String vMask = "actfx_m_" + idSan;
        String vRgb = "actfx_rgb_" + idSan;

        ctx.addStatement("float " + vEffM + " = " + effMask + ";");
        ctx.addStatement("float " + vMask + " = 0.0;");
        ctx.addStatement("vec3 " + vRgb + " = evalActionFeedbackFX(uv, (" + col + ").rgb, " + sprint + ", "
                + hp + ", " + frost + ", " + dark + ", " + vMask + ");");
        ctx.addStatement(vMask + " *= " + vEffM + ";");

        ctx.setPinExpression(getId(), "out", "vec4(mix((" + col + ").rgb, " + vRgb + ", " + vEffM + "), (" + col + ").a)");
        ctx.setPinExpression(getId(), "feedbackMask", vMask);
    }

    @Override
    public Node cloneNode(String newId) {
        ActionFeedbackNode node = new ActionFeedbackNode(newId);
        NodeGlslUtil.copyPostTarget(this, node);
        return node;
    }
}
