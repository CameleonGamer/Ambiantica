package com.ambiantica.nodes.impl;

import com.ambiantica.core.compiler.CompilerContext;
import com.ambiantica.core.graph.Node;
import com.ambiantica.core.graph.NodeCategory;
import com.ambiantica.core.graph.PinType;

/**
 * Advanced programmable GLSL expression node with handy built-in snippets and editable
 * custom GLSL formulas for power users.
 */
public class CustomGlslNode extends Node {

    public enum Snippet {
        MIX_AB("Color * LumaPulse", 0),
        INVERT_RGB("Invert / Negative", 1),
        WARM_PULSE("Pulsing Time Wave", 2),
        LUMA_MASK("Luminance Extract", 3),
        RADIAL_VIGNETTE("Custom Radial Mask", 4),
        CONTRAST_CURVE("S-Curve Contrast", 5),
        CUSTOM_EXPR("Custom GLSL Expression", 6);

        private final String label;
        private final int code;

        Snippet(String label, int code) {
            this.label = label;
            this.code = code;
        }

        public String getLabel() { return label; }
        public int getCode() { return code; }
    }

    private static final SelectorSpec SPEC = buildSpec();

    private static SelectorSpec buildSpec() {
        Snippet[] s = Snippet.values();
        String[] vals = new String[s.length], labs = new String[s.length];
        for (int i = 0; i < s.length; i++) {
            vals[i] = s[i].name();
            labs[i] = s[i].getLabel();
        }
        return new SelectorSpec("GLSL Mode:", "Change GLSL Preset", "snippet", vals, labs);
    }

    public CustomGlslNode(String id) {
        super(id, "util_custom_glsl", "Custom GLSL Code", NodeCategory.UTILITY);
        addInput("color", "Color (col)", PinType.COLOR, "baseColor");
        addInput("a", "Float A (a)", PinType.FLOAT, "1.0");
        addInput("b", "Float B (b)", PinType.FLOAT, "0.25");
        addInput("vecIn", "Vec3 (v)", PinType.VEC3, "vec3(1.0, 0.9, 0.8)");

        addOutput("outColor", "Color Output", PinType.COLOR);
        addOutput("outFloat", "Float Output", PinType.FLOAT);
        addOutput("outVec3", "Vec3 Output", PinType.VEC3);

        setProperty("snippet", "MIX_AB");
        setProperty("customColorExpr", "vec4(mix(col.rgb, v * dot(col.rgb, vec3(0.333)), clamp(b, 0.0, 1.0)), col.a)");
        setProperty("customFloatExpr", "clamp(a * (0.5 + 0.5 * sin(t + uv.x * 6.283)), 0.0, 1.0)");
    }

    @Override
    public SelectorSpec getSelectorSpec() {
        return SPEC;
    }

    public Snippet getSnippet() {
        try {
            return Snippet.valueOf(getProperty("snippet", "MIX_AB"));
        } catch (IllegalArgumentException e) {
            return Snippet.MIX_AB;
        }
    }

    @Override
    public void compile(CompilerContext ctx) {
        String col = ctx.getInputExpression(this, "color");
        String a = ctx.getInputExpression(this, "a");
        String b = ctx.getInputExpression(this, "b");
        String v = ctx.getInputExpression(this, "vecIn");

        String idSan = NodeGlslUtil.sanitizeId(getId());
        String vCol = "cglsl_col_" + idSan;
        String vA = "cglsl_a_" + idSan;
        String vB = "cglsl_b_" + idSan;
        String vV = "cglsl_v_" + idSan;
        String vOutC = "cglsl_outc_" + idSan;
        String vOutF = "cglsl_outf_" + idSan;

        ctx.addStatement("vec4 " + vCol + " = " + col + ";");
        ctx.addStatement("float " + vA + " = " + a + ";");
        ctx.addStatement("float " + vB + " = " + b + ";");
        ctx.addStatement("vec3 " + vV + " = " + v + ";");

        Snippet snip = getSnippet();
        String colorExpr;
        String floatExpr;
        switch (snip) {
            case INVERT_RGB -> {
                colorExpr = "vec4(mix(" + vCol + ".rgb, max(vec3(1.0) - " + vCol + ".rgb, vec3(0.0)), clamp(" + vB + ", 0.0, 1.0)), " + vCol + ".a)";
                floatExpr = "(1.0 - clamp(dot(" + vCol + ".rgb, vec3(0.299, 0.587, 0.114)), 0.0, 1.0))";
            }
            case WARM_PULSE -> {
                floatExpr = "(0.5 + 0.5 * sin(frameTimeCounter * max(" + vA + ", 0.1)))";
                colorExpr = "vec4(mix(" + vCol + ".rgb, " + vCol + ".rgb * " + vV + ", clamp(" + vB + " * " + floatExpr + ", 0.0, 1.0)), " + vCol + ".a)";
            }
            case LUMA_MASK -> {
                floatExpr = "dot(" + vCol + ".rgb, vec3(0.2126, 0.7152, 0.0722))";
                colorExpr = "vec4(vec3(" + floatExpr + "), " + vCol + ".a)";
            }
            case RADIAL_VIGNETTE -> {
                floatExpr = "clamp(1.0 - length(uv - vec2(0.5)) * 1.414 * max(" + vA + ", 0.1), 0.0, 1.0)";
                colorExpr = "vec4(" + vCol + ".rgb * mix(1.0, " + floatExpr + ", clamp(" + vB + ", 0.0, 1.0)), " + vCol + ".a)";
            }
            case CONTRAST_CURVE -> {
                floatExpr = "smoothstep(0.05, 0.95, dot(" + vCol + ".rgb, vec3(0.299, 0.587, 0.114)))";
                colorExpr = "vec4(mix(" + vCol + ".rgb, smoothstep(vec3(0.0), vec3(1.0), clamp(" + vCol + ".rgb * max(" + vA + ", 0.1), 0.0, 1.0)), clamp(" + vB + ", 0.0, 1.0)), " + vCol + ".a)";
            }
            case CUSTOM_EXPR -> {
                String rawColor = sanitizeCustomExpr(getProperty("customColorExpr", ""), vCol);
                String rawFloat = sanitizeCustomExpr(getProperty("customFloatExpr", ""), vA);
                colorExpr = replaceAliases(rawColor, vCol, vA, vB, vV);
                floatExpr = replaceAliases(rawFloat, vCol, vA, vB, vV);
            }
            default -> { // MIX_AB
                floatExpr = "clamp(" + vA + " * 0.5 + " + vB + " * 0.5, 0.0, 1.0)";
                colorExpr = "vec4(mix(" + vCol + ".rgb, " + vCol + ".rgb * " + vV + ", clamp(" + vB + ", 0.0, 1.0)), " + vCol + ".a)";
            }
        }

        ctx.addStatement("vec4 " + vOutC + " = " + colorExpr + ";");
        ctx.addStatement("float " + vOutF + " = " + floatExpr + ";");

        ctx.setPinExpression(getId(), "outColor", vOutC);
        ctx.setPinExpression(getId(), "outFloat", vOutF);
        ctx.setPinExpression(getId(), "outVec3", vOutC + ".rgb");
    }

    private static String sanitizeCustomExpr(String expr, String fallback) {
        if (expr == null) return fallback;
        String clean = expr.replace(';', ' ').replace('\r', ' ').replace('\n', ' ').trim();
        if (clean.isEmpty()) return fallback;
        int depth = 0;
        for (int i = 0; i < clean.length(); i++) {
            char c = clean.charAt(i);
            if (c == '(') depth++;
            else if (c == ')') {
                depth--;
                if (depth < 0) return fallback;
            }
        }
        return depth == 0 ? clean : fallback;
    }

    private static String replaceAliases(String expr, String vCol, String vA, String vB, String vV) {
        return expr
                .replaceAll("(?<![.\\w])col\\b", vCol)
                .replaceAll("(?<![.\\w])a\\b", vA)
                .replaceAll("(?<![.\\w])b\\b", vB)
                .replaceAll("(?<![.\\w])v\\b", vV)
                .replaceAll("(?<![.\\w])t\\b", "frameTimeCounter");
    }

    @Override
    public Node cloneNode(String newId) {
        CustomGlslNode node = new CustomGlslNode(newId);
        node.setProperty("snippet", getProperty("snippet", "MIX_AB"));
        node.setProperty("customColorExpr", getProperty("customColorExpr", "vec4(mix(col.rgb, v * dot(col.rgb, vec3(0.333)), clamp(b, 0.0, 1.0)), col.a)"));
        node.setProperty("customFloatExpr", getProperty("customFloatExpr", "clamp(a * (0.5 + 0.5 * sin(t + uv.x * 6.283)), 0.0, 1.0)"));
        return node;
    }
}
