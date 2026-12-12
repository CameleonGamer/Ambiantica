package com.ambiantica.nodes.impl;

import com.ambiantica.core.compiler.CompilerContext;
import com.ambiantica.core.graph.Node;
import com.ambiantica.core.graph.NodeCategory;
import com.ambiantica.core.graph.PinType;

/**
 * Constant RGBA / Hex Color node with a visual color picker.
 */
public class ColorConstantNode extends Node {

    public ColorConstantNode(String id) {
        super(id, "const_color", "Color Constant", NodeCategory.COLOR);
        addOutput("rgba", "RGBA", PinType.COLOR);
        addOutput("rgb", "RGB", PinType.VEC3);
        setProperty("hex", "#FF8800");
        setProperty("r", "1.0");
        setProperty("g", "0.53");
        setProperty("b", "0.0");
        setProperty("a", "1.0");
        setProperty("exposed", "false");
        setProperty("optionName", "");
        setProperty("irisType", "SLIDER");
    }

    public boolean isExposed() {
        return "true".equalsIgnoreCase(getProperty("exposed", "false"));
    }

    public boolean isIrisSliderMode() {
        return !"BUTTONS".equalsIgnoreCase(getProperty("irisType", "SLIDER"));
    }

    public String getOptionBaseLabel() {
        String custom = getProperty("optionName", "").trim();
        return custom.isEmpty() ? getId() : custom;
    }

    private String getMacroPrefix() {
        String custom = getProperty("optionName", "").trim();
        String raw = custom.isEmpty() ? getId() : (custom + "_" + getId());
        String clean = raw.toUpperCase(java.util.Locale.ROOT).replaceAll("[^A-Z0-9]+", "_");
        clean = clean.replaceAll("^_+|_+$", "");
        if (clean.isEmpty()) clean = "COL";
        return "AMBIANTICA_" + clean;
    }

    @Override
    public void compile(CompilerContext ctx) {
        float r = NodeGlslUtil.parseFloatSafe(getProperty("r", "1.0"), 1.0f);
        float g = NodeGlslUtil.parseFloatSafe(getProperty("g", "0.53"), 0.53f);
        float b = NodeGlslUtil.parseFloatSafe(getProperty("b", "0.0"), 0.0f);
        float a = NodeGlslUtil.parseFloatSafe(getProperty("a", "1.0"), 1.0f);

        if (isExposed()) {
            String prefix = getMacroPrefix();
            String label = getOptionBaseLabel();
            String mR = prefix + "_R";
            String mG = prefix + "_G";
            String mB = prefix + "_B";
            boolean asSlider = isIrisSliderMode();
            ctx.registerExposedOption(mR, label + " Red", buildUnitChannelDefine(mR, r), asSlider);
            ctx.registerExposedOption(mG, label + " Green", buildUnitChannelDefine(mG, g), asSlider);
            ctx.registerExposedOption(mB, label + " Blue", buildUnitChannelDefine(mB, b), asSlider);

            String aStr = String.format(java.util.Locale.US, "%.3f", a);
            ctx.setPinExpression(getId(), "rgba", "vec4(" + mR + ", " + mG + ", " + mB + ", " + aStr + ")");
            ctx.setPinExpression(getId(), "rgb", "vec3(" + mR + ", " + mG + ", " + mB + ")");
        } else {
            String vec4Str = String.format(java.util.Locale.US, "vec4(%.3f, %.3f, %.3f, %.3f)", r, g, b, a);
            String vec3Str = String.format(java.util.Locale.US, "vec3(%.3f, %.3f, %.3f)", r, g, b);
            ctx.setPinExpression(getId(), "rgba", vec4Str);
            ctx.setPinExpression(getId(), "rgb", vec3Str);
        }
    }

    private String buildUnitChannelDefine(String macro, float defaultVal) {
        float clamped = Math.max(0.0f, Math.min(1.0f, Math.round(defaultVal * 1000f) / 1000f));
        java.util.TreeSet<Float> steps = new java.util.TreeSet<>();
        for (int i = 0; i <= 20; i++) {
            steps.add(Math.round(i * 0.05f * 1000f) / 1000f);
        }
        steps.add(clamped);
        StringBuilder sb = new StringBuilder();
        sb.append("#define ").append(macro).append(" ")
                .append(String.format(java.util.Locale.US, "%.3f", clamped))
                .append(" // [");
        boolean first = true;
        for (float v : steps) {
            if (!first) sb.append(" ");
            sb.append(String.format(java.util.Locale.US, "%.3f", v));
            first = false;
        }
        sb.append("]");
        return sb.toString();
    }

    @Override
    public Node cloneNode(String newId) {
        ColorConstantNode node = new ColorConstantNode(newId);
        node.setProperty("hex", getProperty("hex", "#FF8800"));
        node.setProperty("r", getProperty("r", "1.0"));
        node.setProperty("g", getProperty("g", "0.53"));
        node.setProperty("b", getProperty("b", "0.0"));
        node.setProperty("a", getProperty("a", "1.0"));
        node.setProperty("exposed", getProperty("exposed", "false"));
        node.setProperty("optionName", getProperty("optionName", ""));
        node.setProperty("irisType", getProperty("irisType", "SLIDER"));
        return node;
    }
}
