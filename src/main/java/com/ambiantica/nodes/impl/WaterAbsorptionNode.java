package com.ambiantica.nodes.impl;

import com.ambiantica.core.compiler.CompilerContext;
import com.ambiantica.core.compiler.ShaderFeature;
import com.ambiantica.core.graph.Node;
import com.ambiantica.core.graph.NodeCategory;
import com.ambiantica.core.graph.PinType;

/**
 * Physical Beer-Lambert optical water depth absorption: shallow water near shores stays clear
 * while deeper ocean columns absorb red first, then green, leaving rich deep teal/indigo tones.
 */
public class WaterAbsorptionNode extends Node {

    public WaterAbsorptionNode(String id) {
        super(id, "fx_water_absorption", "Water Depth Absorption", NodeCategory.WATER);
        addInput("color", "Scene Color", PinType.COLOR, "baseColor");
        addInput("absorbColor", "Deep Water Tint", PinType.COLOR, "vec4(0.06, 0.34, 0.56, 1.0)");
        addInput("density", "Absorption Density", PinType.FLOAT, "0.28").withRange(0.0f, 1.5f, 0.02f);
        addInput("shallowFade", "Shallow Clarity (m)", PinType.FLOAT, "1.5").withRange(0.1f, 8.0f, 0.1f);
        addInput("clarity", "Min Transmittance", PinType.FLOAT, "0.25").withRange(0.0f, 1.0f, 0.02f);

        addOutput("out", "Result", PinType.COLOR);
        addOutput("waterThickness", "Water Depth (0..1)", PinType.FLOAT);
    }

    @Override
    public void compile(CompilerContext ctx) {
        ctx.requireFeature(ShaderFeature.GBUFFERS_TERRAIN);
        ctx.requireFeature(ShaderFeature.GBUFFERS_WATER);
        ctx.requireUniform("uniform sampler2D depthtex1;");
        ctx.requireUniform("uniform int isEyeInWater;");
        ctx.requireFunction(NodeGlslUtil.linearizeDepthFn("absorbLinDepth"));

        String col = ctx.getInputExpression(this, "color");
        String absCol = ctx.getInputExpression(this, "absorbColor");
        String dens = ctx.getInputExpression(this, "density");
        String shallow = ctx.getInputExpression(this, "shallowFade");
        String clarity = ctx.getInputExpression(this, "clarity");

        ctx.requireFunction("""
                vec4 evalWaterAbsorption(vec2 coord, float d0, vec4 baseCol, vec3 deepTint, float dens, float shallowFade, float minClarity, out float outThickNorm) {
                    float mat = texture2D(colortex1, coord).r * 255.0;
                    bool isWaterSurf = (abs(mat - 2.0) < 0.45) && (d0 < 0.999995);
                    if (!isWaterSurf && isEyeInWater != 1) {
                        outThickNorm = 0.0;
                        return baseCol;
                    }
                    float zFront = absorbLinDepth(d0);
                    float d1 = texture2D(depthtex1, coord).r;
                    float zBack = absorbLinDepth(d1);
                    float travelM = (isEyeInWater == 1)
                            ? min(zFront, 42.0)
                            : max(zBack - zFront, 0.0);
                    float shallowW = smoothstep(0.0, max(shallowFade, 0.1), travelM);
                    float trans = clamp(exp(-travelM * max(dens, 0.0)), clamp(minClarity, 0.0, 1.0), 1.0);
                    float mixW = (1.0 - trans) * shallowW;
                    outThickNorm = clamp(mixW, 0.0, 1.0);
                    vec3 absorbed = mix(baseCol.rgb, baseCol.rgb * (deepTint * 1.45) + deepTint * 0.10, mixW);
                    return vec4(absorbed, baseCol.a);
                }
                """);

        String idSan = getId().replace("-", "_");
        String vThick = "wabs_t_" + idSan;
        String vOut = "res_wabs_" + idSan;

        ctx.addStatement("float " + vThick + " = 0.0;");
        ctx.addStatement("vec4 " + vOut + " = evalWaterAbsorption(uv, rawDepth, " + col + ", (" + absCol + ").rgb, "
                + dens + ", " + shallow + ", " + clarity + ", " + vThick + ");");

        ctx.setPinExpression(getId(), "out", vOut);
        ctx.setPinExpression(getId(), "waterThickness", vThick);
    }

    @Override
    public Node cloneNode(String newId) {
        return new WaterAbsorptionNode(newId);
    }
}
