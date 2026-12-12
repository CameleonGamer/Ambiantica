package com.ambiantica.nodes.impl;

import com.ambiantica.core.compiler.CompilerContext;
import com.ambiantica.core.graph.Node;
import com.ambiantica.core.graph.NodeCategory;
import com.ambiantica.core.graph.PinType;

/**
 * One-click curated Cinematic Color Look grades (Teal & Orange, Kodak Gold, Nordic Cold,
 * Autumn Warmth, Matrix Cyber, Vintage Sepia) with adjustable mix & contrast.
 */
public class CinematicLookNode extends Node {

    public enum Look {
        TEAL_ORANGE("Teal & Orange Blockbuster", 0),
        KODAK_WARM("Kodak Golden Film", 1),
        NORDIC_COLD("Nordic Crisp Winter", 2),
        AUTUMN_GOLD("Vibrant Autumn", 3),
        MATRIX_CYBER("Cyber Green / Noir", 4),
        VINTAGE_SEPIA("Warm Vintage Nostalgia", 5);

        private final String label;
        private final int code;

        Look(String label, int code) {
            this.label = label;
            this.code = code;
        }

        public String getLabel() { return label; }
        public int getCode() { return code; }
    }

    private static final SelectorSpec SPEC = buildSpec();

    private static SelectorSpec buildSpec() {
        Look[] l = Look.values();
        String[] vals = new String[l.length], labs = new String[l.length];
        for (int i = 0; i < l.length; i++) {
            vals[i] = l[i].name();
            labs[i] = l[i].getLabel();
        }
        return new SelectorSpec("Film Look:", "Change Cinematic Look", "look", vals, labs);
    }

    public CinematicLookNode(String id) {
        super(id, "color_cinematic_look", "Cinematic Look LUT", NodeCategory.COLOR);
        addInput("color", "Color (RGBA)", PinType.COLOR, "baseColor");
        addInput("mixAmount", "Look Mix (0..1)", PinType.FLOAT, "0.55").withRange(0.0f, 1.0f, 0.02f);
        addInput("contrast", "Filmic Contrast", PinType.FLOAT, "1.06").withRange(0.5f, 1.8f, 0.02f);

        addOutput("out", "Result", PinType.COLOR);
        setProperty("look", "TEAL_ORANGE");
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

    public Look getLook() {
        try {
            return Look.valueOf(getProperty("look", "TEAL_ORANGE"));
        } catch (IllegalArgumentException e) {
            return Look.TEAL_ORANGE;
        }
    }

    @Override
    public void compile(CompilerContext ctx) {
        ctx.requireFunction("""
                vec3 evalCinematicLook(vec3 rgb, float contrast, int lookMode) {
                    vec3 c = max((rgb - 0.5) * contrast + 0.5, vec3(0.0));
                    float lum = dot(c, vec3(0.2126, 0.7152, 0.0722));
                    float sh = 1.0 - smoothstep(0.08, 0.52, lum);
                    float hi = smoothstep(0.45, 0.92, lum);
                    if (lookMode == 1) {
                        vec3 warm = c * vec3(1.06, 1.01, 0.90) + vec3(0.02, 0.01, -0.01) * sh;
                        return max(mix(warm, warm * vec3(1.08, 1.02, 0.90), hi * 0.45), vec3(0.0));
                    }
                    if (lookMode == 2) {
                        vec3 cold = mix(vec3(lum), c, 0.86) * vec3(0.92, 0.98, 1.08);
                        return max(mix(cold, cold * vec3(0.88, 0.96, 1.12), sh * 0.45), vec3(0.0));
                    }
                    if (lookMode == 3) {
                        return max(vec3(c.r * 1.10, c.g * 1.02, c.b * 0.84) + vec3(0.03, 0.01, 0.0) * hi, vec3(0.0));
                    }
                    if (lookMode == 4) {
                        vec3 m = mix(vec3(lum), c, 0.72) * vec3(0.82, 1.08, 0.88);
                        return max(m, vec3(0.0));
                    }
                    if (lookMode == 5) {
                        vec3 sep = vec3(lum * 1.08 + 0.04, lum * 0.94 + 0.01, lum * 0.74);
                        return max(mix(c, sep, 0.78), vec3(0.0));
                    }
                    // TEAL_ORANGE
                    vec3 shCol = c * vec3(0.76, 0.98, 1.12);
                    vec3 hiCol = c * vec3(1.12, 0.98, 0.82);
                    return max(mix(mix(c, shCol, sh * 0.55), hiCol, hi * 0.50), vec3(0.0));
                }
                """);

        String col = ctx.getInputExpression(this, "color");
        String mix = ctx.getInputExpression(this, "mixAmount");
        String con = ctx.getInputExpression(this, "contrast");

        String idSan = getId().replace("-", "_");
        String vRgb = "look_rgb_" + idSan;
        String vOut = "res_look_" + idSan;

        NodeGlslUtil.TargetBinding tb = NodeGlslUtil.requirePostTarget(ctx, NodeGlslUtil.getPostTarget(this), "rawDepth", "uv");
        String effMask = NodeGlslUtil.combinedMaskExpr(mix, tb);

        ctx.addStatement("vec3 " + vRgb + " = evalCinematicLook((" + col + ").rgb, " + con + ", " + getLook().getCode() + ");");
        ctx.addStatement("vec4 " + vOut + " = vec4(mix((" + col + ").rgb, " + vRgb + ", " + effMask + "), (" + col + ").a);");

        ctx.setPinExpression(getId(), "out", vOut);
    }

    @Override
    public Node cloneNode(String newId) {
        CinematicLookNode node = new CinematicLookNode(newId);
        node.setProperty("look", getProperty("look", "TEAL_ORANGE"));
        NodeGlslUtil.copyPostTarget(this, node);
        return node;
    }
}
