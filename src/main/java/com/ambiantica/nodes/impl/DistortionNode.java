package com.ambiantica.nodes.impl;

import com.ambiantica.core.compiler.CompilerContext;
import com.ambiantica.core.graph.Node;
import com.ambiantica.core.graph.NodeCategory;
import com.ambiantica.core.graph.PinType;

import java.util.List;

/**
 * Multi-mode screen and UV distortion node supporting Heat Haze, Fluid Wave,
 * Circular Shockwave, Lens Barrel/Fisheye, and Vortex Swirl with maskable Mix amount.
 */
public class DistortionNode extends Node {

    public enum Mode {
        HEAT("Heat Haze"),
        WAVE("Fluid Wave"),
        RIPPLE("Circular Shockwave"),
        LENS("Lens Barrel / Fisheye"),
        SWIRL("Vortex Swirl");

        private final String label;

        Mode(String label) {
            this.label = label;
        }

        public String getLabel() {
            return label;
        }
    }

    private static final SelectorSpec SPEC = enumSelectorSpec(
            "Distortion Mode:", "Change Distortion Mode", "mode", Mode.values(), Mode::getLabel);

    public DistortionNode(String id) {
        super(id, "post_distortion", "Screen / UV Distortion", NodeCategory.POST_PROCESSING);
        addInput("color", "Input Color", PinType.COLOR, "baseColor");
        addInput("uv", "Input UV (Vec2)", PinType.VEC2, "uv");
        addInput("strength", "Distortion Strength", PinType.FLOAT, "0.01").withRange(-0.1f, 0.1f, 0.002f);
        addInput("frequency", "Frequency / Scale", PinType.FLOAT, "14.0").withRange(1.0f, 60.0f, 0.5f);
        addInput("speed", "Animation Speed", PinType.FLOAT, "2.5").withRange(0.0f, 15.0f, 0.2f);
        addInput("amount", "Mask / Mix (0..1)", PinType.FLOAT, "1.0").withRange(0.0f, 1.0f, 0.05f);

        addOutput("out", "Result", PinType.COLOR);
        addOutput("outUv", "Distorted UV (Vec2)", PinType.VEC2);
        setProperty("mode", "HEAT");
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

    public Mode getMode() {
        String raw = getProperty("mode", "HEAT");
        for (Mode m : Mode.values()) {
            if (m.name().equalsIgnoreCase(raw)) {
                return m;
            }
        }
        return Mode.HEAT;
    }

    @Override
    public void compile(CompilerContext ctx) {
        String col = ctx.getInputExpression(this, "color");
        String inUv = ctx.getInputExpression(this, "uv");
        String strength = ctx.getInputExpression(this, "strength");
        String freq = ctx.getInputExpression(this, "frequency");
        String speed = ctx.getInputExpression(this, "speed");
        String amount = ctx.getInputExpression(this, "amount");

        int modeCode = switch (getMode()) {
            case WAVE -> 1;
            case RIPPLE -> 2;
            case LENS -> 3;
            case SWIRL -> 4;
            case HEAT -> 0;
        };

        ctx.requireFunction("""
                vec2 computeDistortedUv(vec2 coord, float strength, float freq, float speed, float amount, int mode) {
                    float eff = strength * clamp(amount, 0.0, 1.0);
                    if (abs(eff) <= 0.00001) return coord;
                    float t = frameTimeCounter * speed;
                    float f = max(freq, 0.1);
                    if (mode == 1) {
                        vec2 offset = vec2(
                            sin(coord.y * f + t),
                            cos(coord.x * (f * 0.85) + t * 1.15)
                        ) * eff;
                        return clamp(coord + offset, 0.001, 0.999);
                    } else if (mode == 2) {
                        float aspect = viewWidth / max(viewHeight, 1.0);
                        vec2 cc = coord - vec2(0.5);
                        vec2 ccA = vec2(cc.x * aspect, cc.y);
                        float dist = length(ccA);
                        vec2 dir = dist > 0.0001 ? ccA / dist : vec2(0.0);
                        dir.x /= max(aspect, 0.001);
                        float wave = sin(dist * (f * 2.0) - t * 2.5) / (1.0 + dist * 2.5);
                        float edgeFade = smoothstep(0.0, 0.04, dist) * (1.0 - smoothstep(0.45, 0.85, dist));
                        return clamp(coord + dir * (wave * eff * 1.6 * edgeFade), 0.001, 0.999);
                    } else if (mode == 3) {
                        vec2 cc = coord - vec2(0.5);
                        float r2 = dot(cc, cc);
                        return clamp(coord + cc * (r2 * eff * 20.0), 0.001, 0.999);
                    } else if (mode == 4) {
                        float aspect = viewWidth / max(viewHeight, 1.0);
                        vec2 cc = coord - vec2(0.5);
                        vec2 ccA = vec2(cc.x * aspect, cc.y);
                        float r = length(ccA);
                        float falloff = max(0.0, 1.0 - r / 0.72);
                        float angle = eff * 25.0 * falloff * falloff;
                        float s = sin(angle);
                        float c = cos(angle);
                        vec2 rotatedA = vec2(ccA.x * c - ccA.y * s, ccA.x * s + ccA.y * c);
                        return clamp(vec2(rotatedA.x / max(aspect, 0.001), rotatedA.y) + vec2(0.5), 0.001, 0.999);
                    }
                    float yRise = coord.y - t * 0.25;
                    float w1 = sin(yRise * f * 1.2 + coord.x * (f * 0.45) + t);
                    float w2 = cos(yRise * (f * 2.15) - coord.x * (f * 0.85) + t * 1.6) * 0.45;
                    float w3 = sin(coord.x * (f * 1.1) + coord.y * (f * 0.6) - t * 1.25) * 0.35;
                    vec2 heatOff = vec2(w1 + w2, (w2 + w3) * 0.55) * (eff * 0.65);
                    return clamp(coord + heatOff, 0.001, 0.999);
                }
                """);

        NodeGlslUtil.PostTarget target = NodeGlslUtil.getPostTarget(this);
        NodeGlslUtil.CoordSpace space = NodeGlslUtil.getCoordSpace(this);
        NodeGlslUtil.TargetBinding tb = NodeGlslUtil.requirePostTarget(ctx, target, "rawDepth", "uv");

        String uvFn = "computeDistortedUv";
        if (space == NodeGlslUtil.CoordSpace.WORLD) {
            NodeGlslUtil.requireWorldSpaceHelpers(ctx);
            ctx.requireFunction("""
                    vec2 computeDistortedUvWorld(vec2 coord, float strength, float freq, float speed, float amount, int mode) {
                        float eff = strength * clamp(amount, 0.0, 1.0);
                        if (abs(eff) <= 0.00001) return coord;
                        float d = texture2D(depthtex0, coord).r;
                        vec2 wUv = ambWsTriplanarUv(coord, d);
                        float dScale = ambWsDistScale(d, 6.0, 0.15, 2.2);
                        float t = frameTimeCounter * speed;
                        float f = max(freq, 0.1) * 0.25;
                        if (mode == 1) {
                            vec2 offset = vec2(
                                sin(wUv.y * f + t),
                                cos(wUv.x * (f * 0.85) + t * 1.15)
                            ) * (eff * dScale);
                            return clamp(coord + offset, vec2(0.001), vec2(0.999));
                        } else if (mode == 2) {
                            vec2 cell = fract(wUv * 0.25) - 0.5;
                            float dist = length(cell);
                            vec2 dir = dist > 0.0001 ? cell / dist : vec2(0.0);
                            float wave = sin(dist * (f * 6.0) - t * 2.5) / (1.0 + dist * 3.5);
                            return clamp(coord + dir * (wave * eff * dScale * 0.85), vec2(0.001), vec2(0.999));
                        } else if (mode == 3) {
                            vec2 cc = fract(wUv * 0.2) - 0.5;
                            float r2 = dot(cc, cc);
                            return clamp(coord + cc * (r2 * eff * dScale * 6.0), vec2(0.001), vec2(0.999));
                        } else if (mode == 4) {
                            vec2 cc = fract(wUv * 0.2) - 0.5;
                            float r = length(cc);
                            float angle = sin(r * f * 4.0 - t) * eff * dScale * 8.0;
                            vec2 offset = vec2(-cc.y, cc.x) * angle;
                            return clamp(coord + offset, vec2(0.001), vec2(0.999));
                        }
                        float yRise = wUv.y - t * 0.4;
                        float w1 = sin(yRise * f * 1.2 + wUv.x * (f * 0.45) + t);
                        float w2 = cos(yRise * (f * 2.15) - wUv.x * (f * 0.85) + t * 1.6) * 0.45;
                        float w3 = sin(wUv.x * (f * 1.1) + wUv.y * (f * 0.6) - t * 1.25) * 0.35;
                        vec2 heatOff = vec2(w1 + w2, (w2 + w3) * 0.55) * (eff * dScale * 0.65);
                        return clamp(coord + heatOff, vec2(0.001), vec2(0.999));
                    }
                    """);
            uvFn = "computeDistortedUvWorld";
        }

        String idSan = getId().replace("-", "_");
        String varUv = "dist_uv_" + idSan;
        String varOut = "dist_" + idSan;
        String uvCheck = "uv".equals(inUv.trim()) ? "false" : "true";

        if (target == NodeGlslUtil.PostTarget.ALL) {
            ctx.addStatement("vec2 " + varUv + " = " + uvFn + "(" + inUv + ", " + strength + ", " + freq + ", " + speed + ", " + amount + ", " + modeCode + ");");
            ctx.addStatement("vec4 " + varOut + " = (abs((" + strength + ") * clamp(" + amount + ", 0.0, 1.0)) > 0.00001 || " + uvCheck + ") ? texture2D(colortex0, " + varUv + ") : (" + col + ");");
        } else {
            String varRawUv = "dist_ruv_" + idSan;
            String varOk = "dist_ok_" + idSan;
            ctx.addStatement("vec2 " + varRawUv + " = " + uvFn + "(" + inUv + ", " + strength + ", " + freq + ", " + speed + ", " + amount + ", " + modeCode + ");");
            ctx.addStatement("bool " + varOk + " = (" + tb.centerMaskExpr() + " > 0.5) && " + tb.matchFnName() + "(" + varRawUv + ", " + tb.modeCode() + ");");
            ctx.addStatement("vec2 " + varUv + " = " + varOk + " ? " + varRawUv + " : " + inUv + ";");
            ctx.addStatement("vec4 " + varOut + " = (" + varOk + " && (abs((" + strength + ") * clamp(" + amount + ", 0.0, 1.0)) > 0.00001 || " + uvCheck + ")) ? texture2D(colortex0, " + varUv + ") : (" + col + ");");
        }

        ctx.setPinExpression(getId(), "outUv", varUv);
        ctx.setPinExpression(getId(), "out", varOut);
    }

    @Override
    public boolean requiresIsolatedPass() {
        return true;
    }

    @Override
    public Node cloneNode(String newId) {
        DistortionNode node = new DistortionNode(newId);
        node.setProperty("mode", getProperty("mode", "HEAT"));
        NodeGlslUtil.copyTargetAndSpace(this, node);
        return node;
    }
}
