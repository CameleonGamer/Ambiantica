package com.ambiantica.nodes.impl;

import com.ambiantica.core.compiler.CompilerContext;
import com.ambiantica.core.graph.Node;
import com.ambiantica.core.graph.NodeCategory;
import com.ambiantica.core.graph.PinType;

/**
 * Adds cinematic solar Lens Flare (sunburst halo, hexagonal ghost rings, and anamorphic streak)
 * occluded smoothly by foreground terrain and blocks using the depth buffer.
 */
public class SunLensFlareNode extends Node {

    public SunLensFlareNode(String id) {
        super(id, "post_lens_flare", "Sun Lens Flare", NodeCategory.POST_PROCESSING);
        addInput("color", "Scene Color", PinType.COLOR, "baseColor");
        addInput("flareColor", "Flare Tint", PinType.COLOR, "vec4(1.0, 0.78, 0.45, 1.0)");
        addInput("intensity", "Flare Intensity", PinType.FLOAT, "0.70").withRange(0.0f, 2.5f, 0.05f);
        addInput("anamorphic", "Horizontal Streak", PinType.FLOAT, "0.55").withRange(0.0f, 2.0f, 0.05f);
        addInput("ghosts", "Lens Ghosts", PinType.FLOAT, "0.75").withRange(0.0f, 2.0f, 0.05f);
        addInput("mask", "Mask / Mix (0..1)", PinType.FLOAT, "1.0").withRange(0.0f, 1.0f, 0.05f);

        addOutput("out", "Result", PinType.COLOR);
        addOutput("flareLayer", "Flare Layer Only", PinType.COLOR);
        setProperty(NodeGlslUtil.TARGET_PROP_KEY, "ALL");
    }

    @Override
    public SelectorSpec getSecondarySelectorSpec() {
        return NodeGlslUtil.TARGET_SELECTOR_SPEC;
    }

    @Override
    public void compile(CompilerContext ctx) {
        ctx.requireUniform("uniform bool hasSkylight;");
        ctx.requireFunction("""
                vec3 evalSunLensFlare(vec2 coord, vec3 flareCol, float intensity, float streakStr, float ghostStr) {
                    if (!hasSkylight || intensity <= 0.001 || dot(sunPosition, sunPosition) <= 0.0001) return vec3(0.0);
                    vec3 sunDirV = normalize(sunPosition);
                    if (sunDirV.z > -0.05) return vec3(0.0);

                    vec3 upV = (dot(upPosition, upPosition) > 0.0001) ? normalize(upPosition) : vec3(0.0, 1.0, 0.0);
                    float sunElev = dot(sunDirV, upV);
                    float dayVis = clamp(sunElev * 5.0 + 0.35, 0.0, 1.0) * (1.0 - smoothstep(0.05, 0.75, rainStrength) * 0.92);
                    if (dayVis <= 0.001) return vec3(0.0);

                    vec4 clip = gbufferProjection * vec4(sunDirV * 100.0, 1.0);
                    if (clip.w <= 0.0001) return vec3(0.0);
                    vec2 sunUV = (clip.xy / clip.w) * 0.5 + 0.5;
                    if (sunUV.x < -0.25 || sunUV.x > 1.25 || sunUV.y < -0.25 || sunUV.y > 1.25) return vec3(0.0);

                    // 5-tap depth visibility check so mountains/buildings smoothly block flare
                    float vis = 0.0;
                    vec2 tapR = vec2(0.012 / max(aspectRatio, 0.5), 0.012);
                    for (int i = 0; i < 5; i++) {
                        vec2 off = (i == 0) ? vec2(0.0) : vec2(cos(float(i) * 1.5708), sin(float(i) * 1.5708)) * tapR;
                        vec2 p = clamp(sunUV + off, vec2(0.001), vec2(0.999));
                        vis += step(0.99999, texture2D(depthtex0, p).r) * 0.20;
                    }
                    if (vis <= 0.01) return vec3(0.0);

                    vec2 aspect = vec2(aspectRatio, 1.0);
                    vec2 delta = (coord - sunUV) * aspect;
                    float dist = length(delta);

                    float coreGlow = exp(-dist * 7.5) * 0.65;
                    float streak = exp(-abs(delta.y) * 52.0) * exp(-abs(delta.x) * 2.8) * streakStr * 0.65;

                    vec2 toCenter = vec2(0.5) - sunUV;
                    vec3 ghostAcc = vec3(0.0);
                    for (int g = 1; g <= 4; g++) {
                        float t = float(g) * 0.42;
                        vec2 gPos = sunUV + toCenter * (t * 1.45);
                        float gD = length((coord - gPos) * aspect);
                        float ringR = 0.035 + float(g) * 0.018;
                        float disc = smoothstep(ringR, ringR * 0.55, gD);
                        float ring = smoothstep(ringR * 0.02, 0.0, abs(gD - ringR)) * 0.45;
                        vec3 gTint = mix(flareCol, vec3(0.35, 0.72, 1.0), fract(float(g) * 0.37));
                        ghostAcc += gTint * (disc * 0.14 + ring) * ghostStr;
                    }

                    vec2 edgeFade = smoothstep(-0.25, 0.05, sunUV) * smoothstep(1.25, 0.95, sunUV);
                    return (flareCol * (coreGlow + streak) + ghostAcc) * (vis * dayVis * intensity * edgeFade.x * edgeFade.y);
                }
                """);

        String col = ctx.getInputExpression(this, "color");
        String flareCol = ctx.getInputExpression(this, "flareColor");
        String intensity = ctx.getInputExpression(this, "intensity");
        String streak = ctx.getInputExpression(this, "anamorphic");
        String ghosts = ctx.getInputExpression(this, "ghosts");
        String mask = ctx.getInputExpression(this, "mask");

        NodeGlslUtil.TargetBinding tb = NodeGlslUtil.requirePostTarget(ctx, NodeGlslUtil.getPostTarget(this), "rawDepth", "uv");
        String effMask = NodeGlslUtil.combinedMaskExpr(mask, tb);

        String idSan = getId().replace("-", "_");
        String vFlare = "flr_" + idSan;
        String vOut = "res_flr_" + idSan;

        ctx.addStatement("vec3 " + vFlare + " = evalSunLensFlare(uv, (" + flareCol + ").rgb, " + intensity + ", " + streak + ", " + ghosts + ") * " + effMask + ";");
        ctx.addStatement("vec4 " + vOut + " = vec4((" + col + ").rgb + " + vFlare + ", (" + col + ").a);");

        ctx.setPinExpression(getId(), "out", vOut);
        ctx.setPinExpression(getId(), "flareLayer", "vec4(" + vFlare + ", 1.0)");
    }

    @Override
    public Node cloneNode(String newId) {
        SunLensFlareNode node = new SunLensFlareNode(newId);
        NodeGlslUtil.copyPostTarget(this, node);
        return node;
    }
}
