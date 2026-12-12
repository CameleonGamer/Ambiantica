package com.ambiantica.nodes.impl;

import com.ambiantica.core.compiler.CompilerContext;
import com.ambiantica.core.compiler.ShaderFeature;
import com.ambiantica.core.graph.Node;
import com.ambiantica.core.graph.NodeCategory;
import com.ambiantica.core.graph.PinType;

/**
 * Simulates sunlight subsurface scattering (translucent leaf, grass, crop, and ice backlighting)
 * when looking toward the sun through thin organic or translucent blocks.
 */
public class SubsurfaceScatteringNode extends Node {

    public SubsurfaceScatteringNode(String id) {
        super(id, "lighting_subsurface", "Subsurface Scattering (Foliage)", NodeCategory.LIGHTING);
        addInput("color", "Scene Color", PinType.COLOR, "baseColor");
        addInput("scatterTint", "Translucency Tint", PinType.COLOR, "vec4(0.62, 1.0, 0.34, 1.0)");
        addInput("intensity", "Scatter Strength", PinType.FLOAT, "0.65").withRange(0.0f, 2.5f, 0.05f);
        addInput("sunWrap", "Forward Glow Focus", PinType.FLOAT, "0.45").withRange(0.05f, 1.0f, 0.05f);

        addOutput("out", "Result", PinType.COLOR);
        addOutput("sssMask", "Scatter Mask", PinType.FLOAT);
    }

    @Override
    public void compile(CompilerContext ctx) {
        ctx.requireFeature(ShaderFeature.GBUFFERS_TERRAIN);
        ctx.requireUniform("uniform bool hasSkylight;");
        ctx.requireFunction(NodeGlslUtil.reconstructViewPosFn("sssViewPos"));

        ctx.requireFunction("""
                vec3 evalFoliageSSS(vec2 coord, float depth, vec3 baseRgb, vec3 tintRgb, float wrap, float intensity, out float outMask) {
                    outMask = 0.0;
                    if (depth >= 0.999995 || !hasSkylight || intensity <= 0.001) return vec3(0.0);
                    vec4 matData = texture2D(colortex1, coord);
                    float matId = matData.r * 255.0;
                    float isLeaf = step(abs(matId - 1.0), 0.45);
                    float isPlant = step(abs(matId - 5.0), 0.45);
                    float isIceGlass = step(abs(matId - 4.0), 0.45);
                    float matWeight = max(isLeaf, max(isPlant * 0.25, isIceGlass * 0.35));
                    if (matWeight <= 0.01) return vec3(0.0);

                    vec3 viewPos = sssViewPos(coord, depth);
                    vec3 worldFrag = (gbufferModelViewInverse * vec4(viewPos, 1.0)).xyz;
                    vec3 viewDirW = (dot(worldFrag, worldFrag) > 1e-6) ? normalize(worldFrag) : vec3(0.0, 0.0, -1.0);
                    vec3 sunDirW = (dot(sunPosition, sunPosition) > 0.0001)
                            ? normalize(mat3(gbufferModelViewInverse) * sunPosition) : vec3(0.0, 1.0, 0.0);

                    float sunElev = sunDirW.y;
                    float sunDay = smoothstep(-0.08, 0.25, sunElev);
                    if (sunDay <= 0.001) return vec3(0.0);

                    float VdotS = clamp(dot(viewDirW, sunDirW), 0.0, 1.0);
                    float wrapClamped = clamp(wrap, 0.0, 1.0);
                    float backlit = pow(max(VdotS, 0.0001), mix(4.2, 1.5, wrapClamped));
                    // Only tree canopies get gentle ambient translucency; grass/vines only glow lightly when backlit
                    float diffuseCanopy = isLeaf * (0.10 + 0.14 * wrapClamped) * sunDay;
                    float phase = backlit * 0.95 + diffuseCanopy;
                    float skyVis = smoothstep(0.14, 0.72, matData.b);

                    // Preserve internal leaf/twig texture silhouette so transmitted light takes leaf shapes instead of flat squares
                    float colLum = dot(baseRgb, vec3(0.299, 0.587, 0.114));
                    float leafShape = smoothstep(0.025, 0.24, colLum);
                    float sss = matWeight * phase * skyVis * sunDay * (1.0 - rainStrength * 0.75) * leafShape;
                    outMask = clamp(sss, 0.0, 1.0);

                    float normLum = max(colLum, 0.001);
                    float boosted = mix(colLum, max(colLum, 0.18) * (0.35 + 0.65 * leafShape), isLeaf * backlit * 0.65);
                    vec3 leafBase = baseRgb * (boosted / normLum);
                    vec3 scatterColor = mix(leafBase, leafBase * tintRgb, max(isLeaf, isPlant));
                    return scatterColor * (sss * intensity * 1.10);
                }
                """);

        String col = ctx.getInputExpression(this, "color");
        String tint = ctx.getInputExpression(this, "scatterTint");
        String intensity = ctx.getInputExpression(this, "intensity");
        String wrap = ctx.getInputExpression(this, "sunWrap");

        String idSan = getId().replace("-", "_");
        String vSss = "sss_" + idSan;
        String vGlow = "sss_glow_" + idSan;
        String vOut = "res_sss_" + idSan;

        ctx.addStatement("float " + vSss + " = 0.0;");
        ctx.addStatement("vec3 " + vGlow + " = evalFoliageSSS(uv, rawDepth, (" + col + ").rgb, (" + tint + ").rgb, " + wrap + ", " + intensity + ", " + vSss + ");");
        ctx.addStatement("vec4 " + vOut + " = vec4((" + col + ").rgb + " + vGlow + ", (" + col + ").a);");

        ctx.setPinExpression(getId(), "out", vOut);
        ctx.setPinExpression(getId(), "sssMask", vSss);
    }

    @Override
    public Node cloneNode(String newId) {
        return new SubsurfaceScatteringNode(newId);
    }
}
