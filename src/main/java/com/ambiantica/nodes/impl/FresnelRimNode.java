// Modified by AI (Claude) for Ambiantica bug fixes. Original source: https://github.com/CameleonGamer/Ambiantica
package com.ambiantica.nodes.impl;

import com.ambiantica.core.compiler.CompilerContext;
import com.ambiantica.core.compiler.ShaderFeature;
import com.ambiantica.core.graph.Node;
import com.ambiantica.core.graph.NodeCategory;
import com.ambiantica.core.graph.PinType;

/**
 * Computes a Fresnel rim lighting effect on the silhouettes of 3D geometry. Block faces are flat, so a pure
 * Fresnel term floods whole faces: it is therefore concentrated where the surface ends against something behind it.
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

        ctx.requireFeature(ShaderFeature.GBUFFERS_TERRAIN);
        ctx.requireFunction(NodeGlslUtil.reconstructViewPosFn("rimViewPos"));
        ctx.requireFunction(NodeGlslUtil.gbufferWorldNormalFn("rimWorldNormal"));
        ctx.requireFunction("""
                float evalSilhouetteRim(vec2 coord, float depth, float power) {
                    if (depth >= 0.999995 || depth < 0.563) return 0.0;
                    vec3 pos = rimViewPos(coord, depth);
                    float dist = length(pos);
                    vec3 N = normalize(mat3(gbufferModelView) * rimWorldNormal(coord));
                    // The angle to the per-pixel eye direction stays stable when the camera rotates (N.z does not)
                    float fres = pow(clamp(1.0 - abs(dot(N, pos / max(dist, 0.0001))), 0.0001, 1.0), max(power, 0.001));

                    float px = clamp(0.5 * abs(gbufferProjection[1][1]) * 0.07 * viewHeight / max(-pos.z, 0.1), 1.5, 12.0);
                    vec2 stepUv = px / vec2(max(viewWidth, 1.0), max(viewHeight, 1.0));
                    float hits = 0.0;
                    for (int i = 0; i < 8; i++) {
                        float ang = float(i) * 0.78539816;
                        vec2 sUV = coord + vec2(cos(ang), sin(ang)) * stepUv;
                        float d = texture2D(depthtex0, sUV).r;
                        if (d < 0.563) continue;
                        if (d >= 0.999995) {
                            hits += 1.0;
                            continue;
                        }
                        float gap = dot(pos - rimViewPos(sUV, d), N) - dist * 0.004;
                        hits += smoothstep(0.12, 0.35, gap);
                    }
                    float edge = smoothstep(0.0, 0.4, hits / 8.0) * (1.0 - smoothstep(48.0, 96.0, dist));
                    return edge * mix(0.3, 1.0, fres) + fres * 0.03;
                }
                """);

        String idSan = getId().replace("-", "_");
        String varRim = "rim_" + idSan;
        String varOut = "res_rim_" + idSan;

        ctx.addStatement("float " + varRim + "_d = texture2D(depthtex0, uv).r;");
        ctx.addStatement("float " + varRim + "_val = evalSilhouetteRim(uv, " + varRim + "_d, " + power + ") * " + intensity + ";");
        ctx.addStatement("vec4 " + varOut + " = vec4((" + col + ").rgb + (" + rimCol + ").rgb * " + varRim + "_val, (" + col + ").a);");

        ctx.setPinExpression(getId(), "out", varOut);
        ctx.setPinExpression(getId(), "rimFactor", varRim + "_val");
    }

    @Override
    public Node cloneNode(String newId) {
        return new FresnelRimNode(newId);
    }
}
