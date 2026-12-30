// Modified by AI (Claude) for Ambiantica bug fixes. Original source: https://github.com/CameleonGamer/Ambiantica
package com.ambiantica.nodes.impl;

import com.ambiantica.core.compiler.CompilerContext;
import com.ambiantica.core.compiler.ShaderFeature;
import com.ambiantica.core.graph.Node;
import com.ambiantica.core.graph.NodeCategory;
import com.ambiantica.core.graph.PinType;

/**
 * Projects a directional forward flashlight / miner's lantern cone from the camera onto nearby blocks.
 */
public class PlayerFlashlightNode extends Node {

    public PlayerFlashlightNode(String id) {
        super(id, "lighting_player_flashlight", "Player Flashlight Beam", NodeCategory.LIGHTING);
        addInput("color", "Scene Color", PinType.COLOR, "baseColor");
        addInput("lightColor", "Beam Color", PinType.COLOR, "vec4(1.0, 0.92, 0.78, 1.0)");
        addInput("intensity", "Beam Brightness", PinType.FLOAT, "1.15").withRange(0.0f, 4.0f, 0.05f);
        addInput("range", "Range (Meters)", PinType.FLOAT, "24.0").withRange(4.0f, 64.0f, 1.0f);
        addInput("coneAngle", "Beam Width", PinType.FLOAT, "0.35").withRange(0.05f, 0.95f, 0.02f);
        addInput("softEdge", "Edge Softness", PinType.FLOAT, "0.35").withRange(0.05f, 1.0f, 0.02f);

        addOutput("out", "Result", PinType.COLOR);
        addOutput("beamMask", "Beam Mask (0..1)", PinType.FLOAT);
    }

    @Override
    public void compile(CompilerContext ctx) {
        // The scene color already contains Minecraft's darkness: multiplying it cannot light a cave, the unlit color can
        ctx.requireFeature(ShaderFeature.GBUFFERS_TERRAIN);
        ctx.requireFeature(ShaderFeature.ALBEDO_BUFFER);
        ctx.requireUniform("uniform sampler2D colortex9;");
        ctx.requireFunction(NodeGlslUtil.gbufferWorldNormalFn("flashWorldNormal"));
        ctx.requireFunction(NodeGlslUtil.reconstructViewPosFn("flashViewPos"));

        ctx.requireFunction("""
                float evalFlashlightBeam(vec2 coord, float depth, float rangeM, float coneW, float soft) {
                    if (depth >= 0.999995 || depth < 0.563 || rangeM <= 0.1) return 0.0;
                    vec3 vPos = flashViewPos(coord, depth);
                    float dist = length(vPos);
                    if (dist >= rangeM || dist < 0.1) return 0.0;

                    vec3 vDir = vPos / dist;
                    float radialAng = length(vDir.xy / max(-vDir.z, 0.15));
                    float outerR = max(coneW, 0.05) * (1.0 + soft * 0.85);
                    float spot = 1.0 - smoothstep(coneW * (1.0 - soft * 0.5), outerR, radialAng);
                    if (spot <= 0.001) return 0.0;

                    vec3 vN = normalize(mat3(gbufferModelView) * flashWorldNormal(coord));
                    float facing = clamp(dot(vN, -vDir) * 0.7 + 0.3, 0.15, 1.0);
                    float distFade = pow(clamp(1.0 - dist / max(rangeM, 0.5), 0.0, 1.0), 1.65);
                    return clamp(spot * facing * distFade * smoothstep(0.2, 0.9, dist), 0.0, 1.0);
                }
                """);

        String col = ctx.getInputExpression(this, "color");
        String lCol = ctx.getInputExpression(this, "lightColor");
        String intensity = ctx.getInputExpression(this, "intensity");
        String range = ctx.getInputExpression(this, "range");
        String cone = ctx.getInputExpression(this, "coneAngle");
        String soft = ctx.getInputExpression(this, "softEdge");

        String idSan = getId().replace("-", "_");
        String vMask = "flsh_m_" + idSan;
        String vDark = "flsh_d_" + idSan;
        String vOut = "res_flsh_" + idSan;

        ctx.addStatement("float " + vMask + " = evalFlashlightBeam(uv, rawDepth, " + range + ", " + cone + ", " + soft + ");");
        // Already lit pixels need no lamp: without this the beam burns the picture white in daylight
        ctx.addStatement("float " + vDark + " = pow(1.0 - clamp(dot((" + col + ").rgb, vec3(0.299, 0.587, 0.114)), 0.0, 1.0), 4.0);");
        ctx.addStatement("vec4 " + vOut + " = vec4((" + col + ").rgb + texture2D(colortex9, uv).rgb * (" + lCol + ").rgb * (" + vMask + " * max(" + intensity + ", 0.0) * " + vDark + "), (" + col + ").a);");

        ctx.setPinExpression(getId(), "out", vOut);
        ctx.setPinExpression(getId(), "beamMask", vMask);
    }

    @Override
    public Node cloneNode(String newId) {
        return new PlayerFlashlightNode(newId);
    }
}
