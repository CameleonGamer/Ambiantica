package com.ambiantica.nodes.impl;

import com.ambiantica.core.compiler.CompilerContext;
import com.ambiantica.core.graph.Node;
import com.ambiantica.core.graph.NodeCategory;
import com.ambiantica.core.graph.PinType;

/**
 * Cartoon / Anime Cel-Shading node. Quantizes continuous lighting into sharp bands.
 */
public class CelShadingNode extends Node {

    public CelShadingNode(String id) {
        super(id, "lighting_cel_shading", "Toon / Cel Shading", NodeCategory.LIGHTING);
        addInput("color", "Base Color", PinType.COLOR, "baseColor");
        addInput("bands", "Shading Bands", PinType.FLOAT, "3.0").withRange(2.0f, 12.0f, 1.0f);
        addInput("shadowTint", "Shadow Tint", PinType.COLOR, "vec4(0.2, 0.25, 0.4, 1.0)");
        addInput("highlightTint", "Highlight Tint", PinType.COLOR, "vec4(1.0, 1.0, 0.9, 1.0)");
        addOutput("out", "Toon Result", PinType.COLOR);
    }

    @Override
    public void compile(CompilerContext ctx) {
        String col = ctx.getInputExpression(this, "color");
        String bands = ctx.getInputExpression(this, "bands");
        String shadowTint = ctx.getInputExpression(this, "shadowTint");
        String highlightTint = ctx.getInputExpression(this, "highlightTint");

        ctx.requireFunction("""
                vec4 applyCelShading(vec4 col, float bands, vec4 shadow, vec4 highlight) {
                    float lum = clamp(dot(col.rgb, vec3(0.299, 0.587, 0.114)), 0.0, 0.9999);
                    float stepped = clamp(floor(lum * max(bands, 2.0)) / max(bands - 1.0, 1.0), 0.0, 1.0);
                    vec3 tinted = mix(shadow.rgb * col.rgb, highlight.rgb * col.rgb, stepped);
                    return vec4(tinted, col.a);
                }
                """);

        String idSan = getId().replace("-", "_");
        String varName = "cel_" + idSan;
        ctx.addStatement("vec4 " + varName + " = applyCelShading(" + col + ", " + bands + ", " + shadowTint + ", " + highlightTint + ");");
        ctx.setPinExpression(getId(), "out", varName);
    }

    @Override
    public Node cloneNode(String newId) {
        return new CelShadingNode(newId);
    }
}
