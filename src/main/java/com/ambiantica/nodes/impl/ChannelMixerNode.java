package com.ambiantica.nodes.impl;

import com.ambiantica.core.compiler.CompilerContext;
import com.ambiantica.core.graph.Node;
import com.ambiantica.core.graph.NodeCategory;
import com.ambiantica.core.graph.PinType;

/**
 * RGB Channel Matrix Mixer with quick presets (Monochrome Red Filter, Infrared Aerochrome,
 * Channel Swap, Teal-Orange bias, or Custom Matrix).
 */
public class ChannelMixerNode extends Node {

    public enum Preset {
        CUSTOM_WEIGHTS("Custom Matrix", 0),
        MONOCHROME_RED_FILTER("Dramatic Noir B&W", 1),
        INFRARED_FOLIAGE("Infrared Pink Foliage", 2),
        SWAP_RB("Swap Red <-> Blue", 3),
        CINEMATIC_TEAL("Cool Teal Shadow Mix", 4);

        private final String label;
        private final int code;

        Preset(String label, int code) {
            this.label = label;
            this.code = code;
        }

        public String getLabel() { return label; }
        public int getCode() { return code; }
    }

    private static final SelectorSpec SPEC = buildSpec();

    private static SelectorSpec buildSpec() {
        Preset[] p = Preset.values();
        String[] vals = new String[p.length], labs = new String[p.length];
        for (int i = 0; i < p.length; i++) {
            vals[i] = p[i].name();
            labs[i] = p[i].getLabel();
        }
        return new SelectorSpec("Channel Preset:", "Change Channel Preset", "preset", vals, labs);
    }

    public ChannelMixerNode(String id) {
        super(id, "color_channel_mixer", "RGB Channel Mixer", NodeCategory.COLOR);
        addInput("color", "Color (RGBA)", PinType.COLOR, "baseColor");
        addInput("redWeight", "Red Out (R,G,B)", PinType.VEC3, "vec3(1.0, 0.0, 0.0)");
        addInput("greenWeight", "Green Out (R,G,B)", PinType.VEC3, "vec3(0.0, 1.0, 0.0)");
        addInput("blueWeight", "Blue Out (R,G,B)", PinType.VEC3, "vec3(0.0, 0.0, 1.0)");
        addInput("mixAmount", "Effect Mix (0..1)", PinType.FLOAT, "1.0").withRange(0.0f, 1.0f, 0.02f);

        addOutput("out", "Result", PinType.COLOR);
        addOutput("monoOut", "Monochrome Luma", PinType.FLOAT);
        setProperty("preset", "CUSTOM_WEIGHTS");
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

    public Preset getPreset() {
        try {
            return Preset.valueOf(getProperty("preset", "CUSTOM_WEIGHTS"));
        } catch (IllegalArgumentException e) {
            return Preset.CUSTOM_WEIGHTS;
        }
    }

    @Override
    public void compile(CompilerContext ctx) {
        ctx.requireFunction("""
                vec3 evalChannelMixer(vec3 rgb, vec3 rw, vec3 gw, vec3 bw, int mode, out float outMono) {
                    vec3 mixed;
                    if (mode == 1) {
                        float bwVal = clamp(dot(rgb, vec3(0.55, 0.35, 0.10)), 0.0, 1.5);
                        mixed = vec3(bwVal);
                    } else if (mode == 2) {
                        mixed = vec3(dot(rgb, vec3(0.2, 0.85, 0.0)), dot(rgb, vec3(0.65, 0.20, 0.20)), dot(rgb, vec3(0.10, 0.30, 0.70)));
                    } else if (mode == 3) {
                        mixed = rgb.bgr;
                    } else if (mode == 4) {
                        mixed = vec3(dot(rgb, vec3(0.88, 0.08, -0.04)), dot(rgb, vec3(0.04, 0.96, 0.06)), dot(rgb, vec3(-0.04, 0.18, 0.94)));
                    } else {
                        mixed = vec3(dot(rgb, rw), dot(rgb, gw), dot(rgb, bw));
                    }
                    mixed = max(mixed, vec3(0.0));
                    outMono = dot(mixed, vec3(0.2126, 0.7152, 0.0722));
                    return mixed;
                }
                """);

        String col = ctx.getInputExpression(this, "color");
        String rw = ctx.getInputExpression(this, "redWeight");
        String gw = ctx.getInputExpression(this, "greenWeight");
        String bw = ctx.getInputExpression(this, "blueWeight");
        String mix = ctx.getInputExpression(this, "mixAmount");

        String idSan = getId().replace("-", "_");
        String vMono = "chm_m_" + idSan;
        String vRgb = "chm_rgb_" + idSan;
        String vOut = "res_chm_" + idSan;

        NodeGlslUtil.TargetBinding tb = NodeGlslUtil.requirePostTarget(ctx, NodeGlslUtil.getPostTarget(this), "rawDepth", "uv");
        String effMask = NodeGlslUtil.combinedMaskExpr(mix, tb);

        ctx.addStatement("float " + vMono + " = 0.0;");
        ctx.addStatement("vec3 " + vRgb + " = evalChannelMixer((" + col + ").rgb, " + rw + ", " + gw + ", " + bw + ", " + getPreset().getCode() + ", " + vMono + ");");
        ctx.addStatement("vec4 " + vOut + " = vec4(mix((" + col + ").rgb, " + vRgb + ", " + effMask + "), (" + col + ").a);");

        ctx.setPinExpression(getId(), "out", vOut);
        ctx.setPinExpression(getId(), "monoOut", vMono);
    }

    @Override
    public Node cloneNode(String newId) {
        ChannelMixerNode node = new ChannelMixerNode(newId);
        node.setProperty("preset", getProperty("preset", "CUSTOM_WEIGHTS"));
        NodeGlslUtil.copyPostTarget(this, node);
        return node;
    }
}
