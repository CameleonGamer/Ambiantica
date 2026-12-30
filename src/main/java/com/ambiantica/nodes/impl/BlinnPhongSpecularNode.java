// Modified by AI (Claude) for Ambiantica bug fixes. Original source: https://github.com/CameleonGamer/Ambiantica
package com.ambiantica.nodes.impl;

import com.ambiantica.core.compiler.CompilerContext;
import com.ambiantica.core.compiler.ShaderFeature;
import com.ambiantica.core.graph.Node;
import com.ambiantica.core.graph.NodeCategory;
import com.ambiantica.core.graph.PinType;

/**
 * Blinn-Phong Specular Highlights & Glint. Computes realistic glossy highlights
 * from sunlight/moonlight reflection based on G-buffer surface normals.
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

        ctx.requireFeature(ShaderFeature.GBUFFERS_TERRAIN);
        ctx.requireUniform("uniform vec3 shadowLightPosition;");
        ctx.requireUniform("uniform bool hasSkylight;");
        ctx.requireFunction(NodeGlslUtil.reconstructViewPosFn("specViewPos"));
        ctx.requireFunction(NodeGlslUtil.gbufferWorldNormalFn("specWorldNormal"));
        ctx.requireFunction("""
                float computeBlinnSpecular(vec2 coord, float depth, float shininess, float intensity) {
                    // The hand has its own squeezed depth range, so its reconstructed position is meaningless
                    if (depth >= 0.999995 || depth < 0.563 || !hasSkylight) return 0.0;
                    if (dot(shadowLightPosition, shadowLightPosition) <= 0.0001) return 0.0;
                    vec3 N = normalize(mat3(gbufferModelView) * specWorldNormal(coord));
                    vec3 V = normalize(-specViewPos(coord, depth));
                    // shadowLightPosition is the sun by day and the moon at night; sunPosition lights from below at night
                    vec3 L = normalize(shadowLightPosition);
                    float NdotL = clamp(dot(N, L) * 4.0, 0.0, 1.0);
                    if (NdotL <= 0.001) return 0.0;
                    vec3 Hsum = L + V;
                    vec3 H = (dot(Hsum, Hsum) > 1e-6) ? normalize(Hsum) : N;
                    float NdotH = max(dot(N, H), 0.0001);
                    float moon = (dot(sunPosition, shadowLightPosition) < 0.0) ? 0.25 : 1.0;
                    float elev = smoothstep(0.0, 0.15, dot(L, normalize(upPosition)));
                    // Surfaces without sky access (caves, interiors) never see the sun
                    float skyVis = smoothstep(0.70, 0.95, texture2D(colortex1, coord).b);
                    return pow(NdotH, max(shininess, 1.0)) * intensity * 0.5 * NdotL * moon * elev * skyVis * (1.0 - rainStrength * 0.85);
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
