package com.ambiantica.nodes.impl;

import com.ambiantica.core.compiler.CompilerContext;
import com.ambiantica.core.graph.Node;
import com.ambiantica.core.graph.NodeCategory;
import com.ambiantica.core.graph.PinType;

/**
 * Blinn-Phong Specular Highlights & Glint. Computes realistic glossy highlights
 * from sunlight/moonlight reflection based on reconstructed surface normals.
 */
public class BlinnPhongSpecularNode extends Node {

    public BlinnPhongSpecularNode(String id) {
        super(id, "lighting_specular", "Blinn-Phong Specular", NodeCategory.LIGHTING);
        addInput("baseColor", "Base Color", PinType.COLOR, "baseColor");
        addInput("specularColor", "Highlight Color", PinType.COLOR, "vec4(1.0, 1.0, 1.0, 1.0)");
        addInput("shininess", "Roughness / Shininess", PinType.FLOAT, "32.0").withRange(2.0f, 128.0f, 2.0f);
        addInput("intensity", "Glint Intensity", PinType.FLOAT, "1.2").withRange(0.0f, 4.0f, 0.1f);

        addOutput("out", "Result", PinType.COLOR);
        addOutput("specularFactor", "Specular Factor (0..1)", PinType.FLOAT);
    }

    @Override
    public void compile(CompilerContext ctx) {
        String base = ctx.getInputExpression(this, "baseColor");
        String specCol = ctx.getInputExpression(this, "specularColor");
        String shininess = ctx.getInputExpression(this, "shininess");
        String intensity = ctx.getInputExpression(this, "intensity");

        ctx.requireFunction(NodeGlslUtil.edgeAwareViewNormalFn("calculateSurfaceNormal"));
        ctx.requireFunction("""
                float computeBlinnSpecular(vec2 coord, float depth, float shininess, float intensity) {
                    if (depth >= 0.999995) return 0.0;
                    vec4 pC = gbufferProjectionInverse * vec4(coord * 2.0 - 1.0, depth * 2.0 - 1.0, 1.0);
                    vec3 posC = abs(pC.w) > 0.0001 ? (pC.xyz / pC.w) : vec3(0.0, 0.0, -1.0);
                    vec3 N = calculateSurfaceNormal(coord, depth);
                    vec3 V = (dot(posC, posC) > 1e-6) ? normalize(-posC) : vec3(0.0, 0.0, 1.0);
                    vec3 L = (dot(sunPosition, sunPosition) > 0.0001) ? normalize(sunPosition) : vec3(0.0, 1.0, 0.0);
                    float NdotL = clamp(dot(N, L) * 4.0, 0.0, 1.0);
                    if (NdotL <= 0.001) return 0.0;
                    vec3 Hsum = L + V;
                    vec3 H = (dot(Hsum, Hsum) > 1e-6) ? normalize(Hsum) : N;
                    float NdotH = max(dot(N, H), 0.0001);
                    return pow(NdotH, max(shininess, 1.0)) * intensity * NdotL;
                }
                """);

        String idSan = getId().replace("-", "_");
        String varSpec = "spec_" + idSan;
        String varOut = "res_spec_" + idSan;

        ctx.addStatement("float " + varSpec + " = computeBlinnSpecular(uv, texture2D(depthtex0, uv).r, " + shininess + ", " + intensity + ");");
        ctx.addStatement("vec4 " + varOut + " = vec4((" + base + ").rgb + (" + specCol + ").rgb * " + varSpec + ", (" + base + ").a);");

        ctx.setPinExpression(getId(), "out", varOut);
        ctx.setPinExpression(getId(), "specularFactor", varSpec);
    }

    @Override
    public Node cloneNode(String newId) {
        return new BlinnPhongSpecularNode(newId);
    }
}
