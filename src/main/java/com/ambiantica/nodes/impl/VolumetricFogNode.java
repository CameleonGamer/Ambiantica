package com.ambiantica.nodes.impl;

import com.ambiantica.core.compiler.CompilerContext;
import com.ambiantica.core.graph.Node;
import com.ambiantica.core.graph.NodeCategory;
import com.ambiantica.core.graph.PinType;

/**
 * Volumetric depth fog node with distance falloff and sun forward-scattering glow.
 */
public class VolumetricFogNode extends Node {

    public VolumetricFogNode(String id) {
        super(id, "atmosphere_fog", "Atmospheric Fog", NodeCategory.ATMOSPHERE);
        addInput("color", "Scene Color", PinType.COLOR, "baseColor");
        addInput("fogColor", "Fog Color", PinType.COLOR, "vec4(0.7, 0.8, 0.95, 1.0)");
        addInput("density", "Density", PinType.FLOAT, "0.015").withRange(0.0f, 0.1f, 0.002f);
        addInput("startDist", "Start Distance (M)", PinType.FLOAT, "10.0").withRange(0.0f, 200.0f, 2.0f);
        addOutput("out", "Fogged Color", PinType.COLOR);
    }

    @Override
    public void compile(CompilerContext ctx) {
        String col = ctx.getInputExpression(this, "color");
        String fogCol = ctx.getInputExpression(this, "fogColor");
        String density = ctx.getInputExpression(this, "density");
        String startDist = ctx.getInputExpression(this, "startDist");

        ctx.requireUniform("uniform sampler2D depthtex1;");
        ctx.requireFunction("""
                float linearizeDepthAcc(float depth) {
                    if (depth >= 0.999995) return far;
                    float ndcZ = depth * 2.0 - 1.0;
                    return (2.0 * near * far) / max(far + near - ndcZ * (far - near), 0.0001);
                }
                vec3 computeFogViewVec(vec2 coord, float depth) {
                    vec4 clip = vec4(coord * 2.0 - 1.0, depth * 2.0 - 1.0, 1.0);
                    vec4 view = gbufferProjectionInverse * clip;
                    return abs(view.w) > 0.0001 ? (view.xyz / view.w) : vec3(0.0, 0.0, -1.0);
                }
                """);

        String idSan = getId().replace("-", "_");
        String varName = "fog_" + idSan;

        ctx.addStatement("float " + varName + "_rawD0 = texture2D(depthtex0, uv).r;");
        ctx.addStatement("float " + varName + "_rawD1 = texture2D(depthtex1, uv).r;");
        ctx.addStatement("vec3 " + varName + "_viewPos = computeFogViewVec(uv, min(" + varName + "_rawD0, 0.99999));");
        ctx.addStatement("vec3 " + varName + "_dirW = normalize(mat3(gbufferModelViewInverse) * computeFogViewVec(uv, 0.9));");
        ctx.addStatement("bool " + varName + "_isSkyOrCloud = (" + varName + "_rawD0 >= 0.999995) || (" + varName + "_rawD1 >= 0.999995 && " + varName + "_dirW.y >= -0.05);");
        ctx.addStatement("float " + varName + "_effFar = max(far, 64.0);");
        ctx.addStatement("float " + varName + "_horDist = min(" + varName + "_effFar, 280.0);");
        ctx.addStatement("float " + varName + "_dist = (!" + varName + "_isSkyOrCloud) ? min(length(" + varName + "_viewPos), max(" + varName + "_effFar * 2.5, 512.0)) : " + varName + "_effFar;");
        ctx.addStatement("float " + varName + "_surfBase = 1.0 - exp(-max(" + varName + "_dist - " + startDist + ", 0.0) * " + density + ");");
        ctx.addStatement("float " + varName + "_horizonMax = 1.0 - exp(-max(" + varName + "_horDist - " + startDist + ", 0.0) * " + density + ");");
        ctx.addStatement("float " + varName + "_borderBlend = smoothstep(" + varName + "_horDist * 0.60, " + varName + "_horDist * 0.88, " + varName + "_dist);");
        ctx.addStatement("float " + varName + "_surfFactor = mix(" + varName + "_surfBase, " + varName + "_horizonMax, " + varName + "_borderBlend);");
        ctx.addStatement("float " + varName + "_skyElev = max(" + varName + "_dirW.y, 0.0);");
        ctx.addStatement("float " + varName + "_skyHorizon = exp(-" + varName + "_skyElev * 4.8) * smoothstep(0.72, 0.0, " + varName + "_skyElev) * " + varName + "_horizonMax;");
        ctx.addStatement("float " + varName + "_factor = " + varName + "_isSkyOrCloud ? " + varName + "_skyHorizon : " + varName + "_surfFactor;");
        ctx.addStatement("vec4 " + varName + " = vec4(mix(" + col + ".rgb, " + fogCol + ".rgb, clamp(" + varName + "_factor, 0.0, 1.0)), " + col + ".a);");

        ctx.setPinExpression(getId(), "out", varName);
    }

    @Override
    public Node cloneNode(String newId) {
        return new VolumetricFogNode(newId);
    }
}
