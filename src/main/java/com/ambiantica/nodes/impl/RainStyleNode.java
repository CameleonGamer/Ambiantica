package com.ambiantica.nodes.impl;

import com.ambiantica.core.compiler.CompilerContext;
import com.ambiantica.core.compiler.ShaderFeature;
import com.ambiantica.core.graph.Node;
import com.ambiantica.core.graph.NodeCategory;
import com.ambiantica.core.graph.PinType;

/**
 * Customizes Minecraft 3D falling rain and snow appearance (gbuffers_weather):
 * tint/color, opacity, diagonal wind slant, fall speed, and visual render style.
 */
public class RainStyleNode extends Node {

    public enum Mode {
        SOFT_REALISTIC("Soft Realistic"),
        HEAVY_STORM("Heavy Storm"),
        COLORED("Stylized / Colored"),
        VANILLA_TINTED("Tinted Vanilla");

        private final String label;

        Mode(String label) {
            this.label = label;
        }

        public String getLabel() {
            return label;
        }
    }

    private static final SelectorSpec SPEC = enumSelectorSpec(
            "Rain Style:", "Change Rain Style", "mode", Mode.values(), Mode::getLabel);

    public RainStyleNode(String id) {
        super(id, "fx_rain_style", "Rain & Weather Style", NodeCategory.ATMOSPHERE);
        setProperty("mode", "SOFT_REALISTIC");
        addInput("color", "Pass-Through Color", PinType.COLOR, "baseColor");
        addInput("rainColor", "Rain Tint / Color", PinType.COLOR, "vec4(0.75, 0.85, 0.98, 1.0)");
        addInput("opacity", "Rain Opacity", PinType.FLOAT, "0.85").withRange(0.0f, 1.5f, 0.05f);
        addInput("windSlant", "Wind Slant Angle", PinType.FLOAT, "0.22").withRange(-0.8f, 0.8f, 0.02f);
        addInput("fallSpeed", "Fall Speed Mult", PinType.FLOAT, "1.15").withRange(0.2f, 3.0f, 0.05f);

        addOutput("out", "Result", PinType.COLOR);
        addOutput("isRaining", "Rain Strength (0..1)", PinType.FLOAT);
    }

    @Override
    public SelectorSpec getSelectorSpec() {
        return SPEC;
    }

    public Mode getMode() {
        String raw = getProperty("mode", "SOFT_REALISTIC");
        for (Mode m : Mode.values()) {
            if (m.name().equalsIgnoreCase(raw)) {
                return m;
            }
        }
        return Mode.SOFT_REALISTIC;
    }

    @Override
    public void compile(CompilerContext ctx) {
        ctx.requireFeature(ShaderFeature.GBUFFERS_WEATHER);

        int modeCode = switch (getMode()) {
            case HEAVY_STORM -> 1;
            case COLORED -> 2;
            case VANILLA_TINTED -> 3;
            case SOFT_REALISTIC -> 0;
        };
        ctx.setWorldSetting("rainMode", String.valueOf(modeCode));

        String rainCol = ctx.resolveConstantVec4(this, "rainColor");
        if (rainCol == null) {
            ctx.addWarning("Rain & Weather Style 'rainColor' requires a static/Color Constant value in gbuffers_weather.");
            rainCol = "vec4(0.75, 0.85, 0.98, 1.0)";
        }
        ctx.setWorldSetting("rainColor", rainCol);

        Float opacityVal = ctx.resolveConstantFloat(this, "opacity");
        if (opacityVal == null) {
            ctx.addWarning("Rain & Weather Style 'opacity' requires a Float Constant in gbuffers_weather.");
            opacityVal = 0.85f;
        }
        ctx.setWorldSetting("rainOpacity", String.valueOf(Math.max(0.0f, opacityVal)));

        Float slantVal = ctx.resolveConstantFloat(this, "windSlant");
        if (slantVal == null) {
            ctx.addWarning("Rain & Weather Style 'windSlant' requires a Float Constant in gbuffers_weather.");
            slantVal = 0.22f;
        }
        ctx.setWorldSetting("rainSlant", String.valueOf(slantVal));

        Float speedVal = ctx.resolveConstantFloat(this, "fallSpeed");
        if (speedVal == null) {
            ctx.addWarning("Rain & Weather Style 'fallSpeed' requires a Float Constant in gbuffers_weather.");
            speedVal = 1.15f;
        }
        ctx.setWorldSetting("rainSpeed", String.valueOf(Math.max(0.1f, speedVal)));

        ctx.setPinExpression(getId(), "out", ctx.getInputExpression(this, "color"));
        ctx.setPinExpression(getId(), "isRaining", "clamp(rainStrength, 0.0, 1.0)");
    }

    @Override
    public Node cloneNode(String newId) {
        RainStyleNode node = new RainStyleNode(newId);
        node.setProperty("mode", getProperty("mode", "SOFT_REALISTIC"));
        return node;
    }
}
