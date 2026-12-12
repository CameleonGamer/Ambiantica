package com.ambiantica.nodes.impl;

import com.ambiantica.core.compiler.CompilerContext;
import com.ambiantica.core.graph.Node;
import com.ambiantica.core.graph.NodeCategory;
import com.ambiantica.core.graph.PinType;

/**
 * Procedural animated water caustics reflecting sunlight patterns across surfaces.
 */
public class WaterCausticsNode extends Node {

    public WaterCausticsNode(String id) {
        super(id, "fx_water_caustics", "Water Caustics", NodeCategory.WATER);
        addInput("baseColor", "Base Color", PinType.COLOR, "baseColor");
        addInput("causticColor", "Caustic Color", PinType.COLOR, "vec4(0.35, 0.85, 1.0, 1.0)");
        addInput("scale", "Pattern Scale", PinType.FLOAT, "4.0").withRange(0.5f, 30.0f, 0.5f);
        addInput("speed", "Wave Speed", PinType.FLOAT, "1.5").withRange(0.0f, 6.0f, 0.1f);
        addInput("intensity", "Intensity", PinType.FLOAT, "0.6").withRange(0.0f, 2.0f, 0.05f);

        addOutput("out", "Result", PinType.COLOR);
        addOutput("causticFactor", "Caustic Factor (0..1)", PinType.FLOAT);
    }

    @Override
    public void compile(CompilerContext ctx) {
        String base = ctx.getInputExpression(this, "baseColor");
        String cCol = ctx.getInputExpression(this, "causticColor");
        String scale = ctx.getInputExpression(this, "scale");
        String speed = ctx.getInputExpression(this, "speed");
        String intensity = ctx.getInputExpression(this, "intensity");

        ctx.requireFunction(NodeGlslUtil.reconstructFeetPosFn("reconstructCausticsFeetPos"));
        ctx.requireFunction("""
                float sampleWaterCaustics(vec2 coord, float time, float sc) {
                    vec2 p = coord * sc * 0.38;
                    vec2 p1 = p + vec2(sin(p.y * 2.0 + time * 1.3), cos(p.x * 2.0 + time * 1.1)) * 0.18;
                    vec2 p2 = p * 1.35 + vec2(cos(p.y * 2.8 - time * 0.95), sin(p.x * 2.8 + time * 1.25)) * 0.15;
                    float w1 = sin(p1.x * 6.5 + p1.y * 5.5);
                    float w2 = sin(p2.x * 5.5 - p2.y * 7.5);
                    float c = abs(w1 + w2) * 0.5;
                    return pow(clamp(1.0 - c, 0.0001, 1.0), 3.5);
                }
                """);

        String idSan = getId().replace("-", "_");
        String varC = "caust_" + idSan;
        String varOut = "res_caust_" + idSan;

        ctx.addStatement("float " + varC + "_d = texture2D(depthtex0, uv).r;");
        ctx.addStatement("vec3 " + varC + "_wpos = reconstructCausticsFeetPos(uv, " + varC + "_d) + cameraPosition;");
        ctx.addStatement("float " + varC + "_raw = sampleWaterCaustics(" + varC + "_wpos.xz + " + varC + "_wpos.y * 0.35, frameTimeCounter * (" + speed + "), " + scale + ") * (" + intensity + ") * step(" + varC + "_d, 0.999995);");
        ctx.addStatement("vec4 " + varOut + " = vec4((" + base + ").rgb + (" + cCol + ").rgb * " + varC + "_raw, (" + base + ").a);");

        ctx.setPinExpression(getId(), "out", varOut);
        ctx.setPinExpression(getId(), "causticFactor", varC + "_raw");
    }

    @Override
    public Node cloneNode(String newId) {
        return new WaterCausticsNode(newId);
    }
}
