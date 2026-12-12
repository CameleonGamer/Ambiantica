package com.ambiantica.nodes.impl;

import com.ambiantica.core.compiler.CompilerContext;
import com.ambiantica.core.graph.Node;
import com.ambiantica.core.graph.NodeCategory;
import com.ambiantica.core.graph.PinType;

import java.util.Locale;
import java.util.TreeSet;

/**
 * Constant float value exposed via a studio slider and optionally as an Iris Shader Option
 * configurable as either a continuous Iris Slider or discrete Click Values.
 */
public class FloatConstantNode extends Node {

    public FloatConstantNode(String id) {
        super(id, "const_float", "Float Value", NodeCategory.MATH);
        addOutput("val", "Value", PinType.FLOAT);
        setProperty("value", "1.0");
        setProperty("exposed", "false");
        setProperty("optionName", "");
        setProperty("irisType", "SLIDER");
        setProperty("irisMin", "");
        setProperty("irisMax", "");
        setProperty("irisStep", "");
        setProperty("irisChoices", "");
    }

    public boolean isExposed() {
        return "true".equalsIgnoreCase(getProperty("exposed", "false"));
    }

    public boolean isIrisSliderMode() {
        return !"BUTTONS".equalsIgnoreCase(getProperty("irisType", "SLIDER"));
    }

    public String getOptionLabel() {
        String custom = getProperty("optionName", "").trim();
        return custom.isEmpty() ? (getTitle() + " (" + getId() + ")") : custom;
    }

    public String getMacroName() {
        String base = getProperty("optionName", "").trim();
        String raw = base.isEmpty() ? getId() : (base + "_" + getId());
        String clean = raw.toUpperCase(Locale.ROOT).replaceAll("[^A-Z0-9]+", "_");
        clean = clean.replaceAll("^_+|_+$", "");
        if (clean.isEmpty()) clean = "VAL";
        return "AMBIANTICA_" + clean;
    }

    @Override
    public void compile(CompilerContext ctx) {
        float val = NodeGlslUtil.parseFloatSafe(getProperty("value", "1.0"), 1.0f);
        String formatted = String.format(Locale.US, "%.4f", val);

        if (isExposed()) {
            String macro = getMacroName();
            boolean sliderMode = isIrisSliderMode();
            String defLine = buildFloatDefine(macro, val, sliderMode);
            ctx.registerExposedOption(macro, getOptionLabel(), defLine, sliderMode);
            ctx.setPinExpression(getId(), "val", macro);
        } else {
            ctx.setPinExpression(getId(), "val", formatted);
        }
    }

    private String buildFloatDefine(String macro, float defaultVal, boolean sliderMode) {
        TreeSet<Float> steps = new TreeSet<>();
        float roundedDefault = Math.round(defaultVal * 10000.0f) / 10000.0f;

        if (!sliderMode) {
            String choicesRaw = getProperty("irisChoices", "").trim();
            if (!choicesRaw.isEmpty()) {
                String[] tokens = choicesRaw.split("[\\s,;]+");
                for (String tok : tokens) {
                    if (tok.isEmpty()) continue;
                    try {
                        float parsed = Float.parseFloat(tok.replace(',', '.'));
                        if (Float.isFinite(parsed)) {
                            steps.add(Math.round(parsed * 10000.0f) / 10000.0f);
                        }
                    } catch (NumberFormatException ignored) {}
                }
            }
        }

        if (steps.isEmpty()) {
            float defMin = (defaultVal >= 0.0f && defaultVal <= 2.5f) ? 0.0f : Math.min(-2.0f, defaultVal - 2.0f);
            float defMax = (defaultVal >= 0.0f && defaultVal <= 2.5f) ? 3.0f : Math.max(5.0f, defaultVal + 2.0f);
            float min = NodeGlslUtil.parseFloatSafe(getProperty("irisMin", ""), defMin);
            float max = NodeGlslUtil.parseFloatSafe(getProperty("irisMax", ""), defMax);
            if (max <= min) {
                max = min + 1.0f;
            }
            float defStep = (max - min) <= 4.0f ? 0.1f : 0.25f;
            float step = Math.max(0.001f, NodeGlslUtil.parseFloatSafe(getProperty("irisStep", ""), defStep));
            // Cap step count around 120 so Iris slider remains smooth without bloating composite.fsh
            if ((max - min) / step > 120.0f) {
                step = (max - min) / 120.0f;
            }
            for (float v = min; v <= max + step * 0.01f; v += step) {
                steps.add(Math.round(v * 1000.0f) / 1000.0f);
            }
            if (sliderMode) {
                roundedDefault = Math.max(min, Math.min(max, roundedDefault));
            }
        }
        steps.add(roundedDefault);

        StringBuilder sb = new StringBuilder();
        sb.append("#define ").append(macro).append(" ")
                .append(String.format(Locale.US, "%.4f", roundedDefault))
                .append(" // [");
        boolean first = true;
        for (float v : steps) {
            if (!first) sb.append(" ");
            sb.append(String.format(Locale.US, "%.4f", v));
            first = false;
        }
        sb.append("]");
        return sb.toString();
    }

    @Override
    public Node cloneNode(String newId) {
        FloatConstantNode node = new FloatConstantNode(newId);
        node.setProperty("value", getProperty("value", "1.0"));
        node.setProperty("exposed", getProperty("exposed", "false"));
        node.setProperty("optionName", getProperty("optionName", ""));
        node.setProperty("irisType", getProperty("irisType", "SLIDER"));
        node.setProperty("irisMin", getProperty("irisMin", ""));
        node.setProperty("irisMax", getProperty("irisMax", ""));
        node.setProperty("irisStep", getProperty("irisStep", ""));
        node.setProperty("irisChoices", getProperty("irisChoices", ""));
        return node;
    }
}
