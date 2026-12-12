package com.ambiantica.nodes.impl;

import com.ambiantica.core.compiler.CompilerContext;
import com.ambiantica.core.graph.Node;
import com.ambiantica.core.graph.NodeCategory;
import com.ambiantica.core.graph.PinType;

import java.util.List;

/**
 * 4x4 Ordered Bayer Dithering node for eliminating 8-bit sky/fog gradient banding
 * or creating classic retro PS1/16-bit ordered dithering aesthetics.
 */
public class BayerDitherNode extends Node {

    public enum Mode {
        ANTI_BANDING("Anti-Banding (8-bit)", 0),
        RETRO_QUANTIZE("Retro Ordered Dither", 1);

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
        return new SelectorSpec("Dither Mode:", "Change Dither Mode", "mode", vals, labs);
    }

    public BayerDitherNode(String id) {
        super(id, "color_dither", "Bayer Dithering", NodeCategory.COLOR);
        addInput("color", "Color (RGBA)", PinType.COLOR, "baseColor");
        addInput("levels", "Color Levels", PinType.FLOAT, "12.0").withRange(2.0f, 64.0f, 1.0f);
        addInput("strength", "Dither Spread", PinType.FLOAT, "1.0").withRange(0.0f, 2.0f, 0.05f);
        addInput("pixelScale", "Pattern Scale", PinType.FLOAT, "1.0").withRange(1.0f, 8.0f, 1.0f);
        addInput("mask", "Mask / Mix (0..1)", PinType.FLOAT, "1.0").withRange(0.0f, 1.0f, 0.05f);

        addOutput("out", "Result", PinType.COLOR);
        setProperty("mode", "ANTI_BANDING");
        setProperty(NodeGlslUtil.TARGET_PROP_KEY, "ALL");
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
        try {
            return Mode.valueOf(getProperty("mode", "ANTI_BANDING"));
        } catch (IllegalArgumentException e) {
            return Mode.ANTI_BANDING;
        }
    }

    @Override
    public void compile(CompilerContext ctx) {
        ctx.requireFunction("""
                float sampleBayer4x4(vec2 fragPos, float scale) {
                    vec2 p = mod(floor(fragPos / max(scale, 1.0)), 4.0);
                    int idx = int(p.y) * 4 + int(p.x);
                    if (idx == 0) return 0.0 / 16.0;
                    if (idx == 1) return 8.0 / 16.0;
                    if (idx == 2) return 2.0 / 16.0;
                    if (idx == 3) return 10.0 / 16.0;
                    if (idx == 4) return 12.0 / 16.0;
                    if (idx == 5) return 4.0 / 16.0;
                    if (idx == 6) return 14.0 / 16.0;
                    if (idx == 7) return 6.0 / 16.0;
                    if (idx == 8) return 3.0 / 16.0;
                    if (idx == 9) return 11.0 / 16.0;
                    if (idx == 10) return 1.0 / 16.0;
                    if (idx == 11) return 9.0 / 16.0;
                    if (idx == 12) return 15.0 / 16.0;
                    if (idx == 13) return 7.0 / 16.0;
                    if (idx == 14) return 13.0 / 16.0;
                    return 5.0 / 16.0;
                }
                vec3 applyBayerDither(vec3 rgb, vec2 patPos, int mode, float levels, float strength, float scale) {
                    float b = sampleBayer4x4(patPos, scale) - 0.5;
                    if (mode == 0) {
                        return clamp(rgb + b * (strength / 255.0), 0.0, 1.0);
                    }
                    float lv = max(floor(levels), 2.0);
                    vec3 dithered = rgb + b * (strength / lv);
                    return clamp(floor(dithered * lv + 0.5) / lv, 0.0, 1.0);
                }
                """);

        String col = ctx.getInputExpression(this, "color");
        String levels = ctx.getInputExpression(this, "levels");
        String strength = ctx.getInputExpression(this, "strength");
        String scale = ctx.getInputExpression(this, "pixelScale");
        String mask = ctx.getInputExpression(this, "mask");

        NodeGlslUtil.CoordSpace space = NodeGlslUtil.getCoordSpace(this);
        NodeGlslUtil.TargetBinding tb = NodeGlslUtil.requirePostTarget(ctx, NodeGlslUtil.getPostTarget(this), "rawDepth", "uv");
        String effMask = NodeGlslUtil.combinedMaskExpr(mask, tb);

        String patExpr;
        if (space == NodeGlslUtil.CoordSpace.WORLD) {
            NodeGlslUtil.requireWorldSpaceHelpers(ctx);
            patExpr = "floor(ambWsTriplanarUv(uv, rawDepth) * 16.0)";
        } else {
            patExpr = "gl_FragCoord.xy";
        }

        String idSan = getId().replace("-", "_");
        String vOut = "dith_" + idSan;

        ctx.addStatement("vec3 " + vOut + " = applyBayerDither((" + col + ").rgb, " + patExpr + ", " + getMode().getCode() + ", "
                + levels + ", " + strength + ", " + scale + ");");
        ctx.setPinExpression(getId(), "out", "vec4(mix((" + col + ").rgb, " + vOut + ", " + effMask + "), (" + col + ").a)");
    }

    @Override
    public Node cloneNode(String newId) {
        BayerDitherNode node = new BayerDitherNode(newId);
        node.setProperty("mode", getProperty("mode", "ANTI_BANDING"));
        NodeGlslUtil.copyTargetAndSpace(this, node);
        return node;
    }
}
