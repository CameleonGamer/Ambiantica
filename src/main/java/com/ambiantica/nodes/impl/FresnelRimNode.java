package com.ambiantica.nodes.impl;

import com.ambiantica.core.compiler.CompilerContext;
import com.ambiantica.core.graph.Node;
import com.ambiantica.core.graph.NodeCategory;
import com.ambiantica.core.graph.PinType;

/**
 * Computes a Fresnel rim lighting effect on glancing edges of 3D geometry.
 * Ideal for magical glows, sci-fi energy shields, velvet/fabric sheen, or toon character outlines.
 */
public class FresnelRimNode extends Node {

    public FresnelRimNode(String id) {
        super(id, "lighting_fresnel", "Fresnel / Rim Light", NodeCategory.LIGHTING);
        addInput("color", "Base Color", PinType.COLOR, "baseColor");
        addInput("rimColor", "Rim Color", PinType.COLOR, "vec4(0.3, 0.8, 1.0, 1.0)");
        addInput("power", "Falloff Power", PinType.FLOAT, "3.0").withRange(0.5f, 10.0f, 0.25f);
        addInput("intensity", "Intensity", PinType.FLOAT, "1.5").withRange(0.0f, 5.0f, 0.1f);

        addOutput("out", "Result", PinType.COLOR);
        addOutput("rimFactor", "Rim Factor (0..1)", PinType.FLOAT);
    }

    @Override
    public void compile(CompilerContext ctx) {
        String col = ctx.getInputExpression(this, "color");
        String rimCol = ctx.getInputExpression(this, "rimColor");
        String power = ctx.getInputExpression(this, "power");
        String intensity = ctx.getInputExpression(this, "intensity");

        ctx.requireFunction(NodeGlslUtil.edgeAwareViewNormalFn("calculateViewNormal"));

        String idSan = getId().replace("-", "_");
        String varRim = "rim_" + idSan;
        String varOut = "res_rim_" + idSan;

        ctx.addStatement("float " + varRim + "_d = texture2D(depthtex0, uv).r;");
        ctx.addStatement("vec3 " + varRim + "_norm = calculateViewNormal(uv, " + varRim + "_d);");
        ctx.addStatement("float " + varRim + "_val = pow(clamp(1.0 - abs(" + varRim + "_norm.z), 0.0001, 1.0), max(" + power + ", 0.001)) * " + intensity + " * step(" + varRim + "_d, 0.999995);");
        ctx.addStatement("vec4 " + varOut + " = vec4((" + col + ").rgb + (" + rimCol + ").rgb * " + varRim + "_val, (" + col + ").a);");

        ctx.setPinExpression(getId(), "out", varOut);
        ctx.setPinExpression(getId(), "rimFactor", varRim + "_val");
    }

    @Override
    public Node cloneNode(String newId) {
        return new FresnelRimNode(newId);
    }
}
