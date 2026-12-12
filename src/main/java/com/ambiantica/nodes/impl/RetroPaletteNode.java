package com.ambiantica.nodes.impl;

import com.ambiantica.core.compiler.CompilerContext;
import com.ambiantica.core.graph.Node;
import com.ambiantica.core.graph.NodeCategory;
import com.ambiantica.core.graph.PinType;

import java.util.List;

/**
 * Quantizes scene colors onto classic retro hardware palettes (GameBoy DMG, PICO-8, C64, Neon, Noir)
 * with ordered Bayer dithering for crisp pixel-art style.
 */
public class RetroPaletteNode extends Node {

    public enum Palette {
        GAMEBOY("GameBoy Classic (4-Green)", 0),
        PICO8("PICO-8 Fantasy (16-Color)", 1),
        C64("Commodore 64", 2),
        CYBER_NEON("Cyberpunk Neon", 3),
        NOIR_BW("High-Contrast Noir", 4);

        private final String label;
        private final int code;

        Palette(String label, int code) {
            this.label = label;
            this.code = code;
        }

        public String getLabel() { return label; }
        public int getCode() { return code; }
    }

    private static final SelectorSpec SPEC = buildSpec();

    private static SelectorSpec buildSpec() {
        Palette[] p = Palette.values();
        String[] vals = new String[p.length], labs = new String[p.length];
        for (int i = 0; i < p.length; i++) {
            vals[i] = p[i].name();
            labs[i] = p[i].getLabel();
        }
        return new SelectorSpec("Retro Palette:", "Change Retro Palette", "palette", vals, labs);
    }

    public RetroPaletteNode(String id) {
        super(id, "post_retro_palette", "Retro Console Palette", NodeCategory.POST_PROCESSING);
        addInput("color", "Scene Color", PinType.COLOR, "baseColor");
        addInput("mixAmount", "Palette Mix (0..1)", PinType.FLOAT, "1.0").withRange(0.0f, 1.0f, 0.02f);
        addInput("ditherAmount", "Ordered Dither", PinType.FLOAT, "0.25").withRange(0.0f, 1.0f, 0.02f);
        addInput("contrast", "Pre-Contrast", PinType.FLOAT, "1.10").withRange(0.5f, 2.0f, 0.05f);

        addOutput("out", "Result", PinType.COLOR);
        setProperty("palette", "PICO8");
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

    public Palette getPalette() {
        try {
            return Palette.valueOf(getProperty("palette", "PICO8"));
        } catch (IllegalArgumentException e) {
            return Palette.PICO8;
        }
    }

    @Override
    public void compile(CompilerContext ctx) {
        ctx.requireFunction("""
                float retroBayer4(vec2 p) {
                    int ix = int(mod(p.x, 4.0));
                    int iy = int(mod(p.y, 4.0));
                    int idx = iy * 4 + ix;
                    float tbl[16] = float[](
                         0.0,  8.0,  2.0, 10.0,
                        12.0,  4.0, 14.0,  6.0,
                         3.0, 11.0,  1.0,  9.0,
                        15.0,  7.0, 13.0,  5.0
                    );
                    return (tbl[idx] / 16.0) - 0.5;
                }
                vec3 getRetroColor(int palMode, int idx) {
                    if (palMode == 2) {
                        if (idx == 0) return vec3(0.0);
                        if (idx == 1) return vec3(0.24, 0.20, 0.65);
                        if (idx == 2) return vec3(0.53, 0.22, 0.20);
                        if (idx == 3) return vec3(0.42, 0.74, 0.78);
                        if (idx == 4) return vec3(0.45, 0.68, 0.31);
                        if (idx == 5) return vec3(0.78, 0.48, 0.24);
                        if (idx == 6) return vec3(0.93, 0.90, 0.48);
                        return vec3(1.0);
                    }
                    if (palMode == 3) {
                        if (idx == 0) return vec3(0.03, 0.02, 0.09);
                        if (idx == 1) return vec3(0.14, 0.06, 0.32);
                        if (idx == 2) return vec3(0.92, 0.10, 0.58);
                        if (idx == 3) return vec3(0.08, 0.78, 0.96);
                        if (idx == 4) return vec3(0.35, 0.96, 0.62);
                        if (idx == 5) return vec3(1.0, 0.76, 0.18);
                        if (idx == 6) return vec3(0.68, 0.55, 1.0);
                        return vec3(0.98, 0.96, 1.0);
                    }
                    if (idx == 0) return vec3(0.0);
                    if (idx == 1) return vec3(0.11, 0.17, 0.33);
                    if (idx == 2) return vec3(0.49, 0.15, 0.33);
                    if (idx == 3) return vec3(0.0, 0.53, 0.32);
                    if (idx == 4) return vec3(0.67, 0.32, 0.21);
                    if (idx == 5) return vec3(1.0, 0.47, 0.66);
                    if (idx == 6) return vec3(0.16, 0.68, 1.0);
                    return vec3(1.0, 0.95, 0.91);
                }
                vec3 evalRetroPalette(vec3 rgb, vec2 patPos, float dither, float contrast, int palMode) {
                    vec3 c = clamp((rgb - 0.5) * contrast + 0.5 + retroBayer4(patPos) * (dither * 0.16), 0.0, 1.0);
                    float lum = dot(c, vec3(0.299, 0.587, 0.114));
                    if (palMode == 0) {
                        int idx = int(clamp(floor(lum * 3.99), 0.0, 3.0));
                        if (idx == 0) return vec3(0.06, 0.22, 0.06);
                        if (idx == 1) return vec3(0.19, 0.38, 0.19);
                        if (idx == 2) return vec3(0.55, 0.67, 0.06);
                        return vec3(0.61, 0.74, 0.06);
                    }
                    if (palMode == 4) {
                        return (lum < 0.25) ? vec3(0.04) : ((lum < 0.55) ? vec3(0.32) : ((lum < 0.80) ? vec3(0.72) : vec3(0.96)));
                    }
                    float bestD = 1e6;
                    vec3 best = vec3(0.0);
                    for (int i = 0; i < 8; i++) {
                        vec3 cand = getRetroColor(palMode, i);
                        vec3 diff = c - cand;
                        float d2 = dot(diff, diff);
                        if (d2 < bestD) { bestD = d2; best = cand; }
                    }
                    return best;
                }
                """);

        NodeGlslUtil.PostTarget target = NodeGlslUtil.getPostTarget(this);
        NodeGlslUtil.CoordSpace space = NodeGlslUtil.getCoordSpace(this);
        NodeGlslUtil.TargetBinding tb = NodeGlslUtil.requirePostTarget(ctx, target, "rawDepth", "uv");

        String patExpr;
        if (space == NodeGlslUtil.CoordSpace.WORLD) {
            NodeGlslUtil.requireWorldSpaceHelpers(ctx);
            patExpr = "floor(ambWsTriplanarUv(uv, rawDepth) * 16.0)";
        } else {
            patExpr = "gl_FragCoord.xy";
        }

        String col = ctx.getInputExpression(this, "color");
        String mix = ctx.getInputExpression(this, "mixAmount");
        String dither = ctx.getInputExpression(this, "ditherAmount");
        String con = ctx.getInputExpression(this, "contrast");

        String idSan = getId().replace("-", "_");
        String vMask = "ret_m_" + idSan;
        String vQuant = "ret_" + idSan;
        String vOut = "res_ret_" + idSan;

        ctx.addStatement("float " + vMask + " = " + NodeGlslUtil.combinedMaskExpr(mix, tb) + ";");
        ctx.addStatement("vec3 " + vQuant + " = (" + vMask + " > 0.001) ? evalRetroPalette((" + col + ").rgb, " + patExpr + ", " + dither + ", " + con + ", " + getPalette().getCode() + ") : (" + col + ").rgb;");
        ctx.addStatement("vec4 " + vOut + " = vec4(mix((" + col + ").rgb, " + vQuant + ", " + vMask + "), (" + col + ").a);");

        ctx.setPinExpression(getId(), "out", vOut);
    }

    @Override
    public Node cloneNode(String newId) {
        RetroPaletteNode node = new RetroPaletteNode(newId);
        node.setProperty("palette", getProperty("palette", "PICO8"));
        NodeGlslUtil.copyTargetAndSpace(this, node);
        return node;
    }
}
