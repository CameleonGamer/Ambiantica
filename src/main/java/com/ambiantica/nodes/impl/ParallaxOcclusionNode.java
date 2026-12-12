package com.ambiantica.nodes.impl;

import com.ambiantica.core.compiler.CompilerContext;
import com.ambiantica.core.compiler.ShaderFeature;
import com.ambiantica.core.graph.Node;
import com.ambiantica.core.graph.NodeCategory;
import com.ambiantica.core.graph.PinType;

/**
 * Enables raymarched Parallax Occlusion Mapping (POM) + self-shadowing in gbuffers_terrain
 * using LabPBR heightmaps (normals.a) so block relief exhibits true 3D depth.
 */
public class ParallaxOcclusionNode extends Node {

    public ParallaxOcclusionNode(String id) {
        super(id, "pbr_parallax_pom", "PBR Parallax Relief (POM)", NodeCategory.LIGHTING);
        addInput("color", "Scene Color", PinType.COLOR, "baseColor");
        addInput("depth", "Relief Depth", PinType.FLOAT, "0.06").withRange(0.0f, 0.25f, 0.005f);
        addInput("steps", "Raymarch Steps", PinType.FLOAT, "16.0").withRange(4.0f, 48.0f, 1.0f);
        addInput("selfShadow", "Self-Shadowing", PinType.FLOAT, "0.65").withRange(0.0f, 1.0f, 0.05f);
        addInput("maxDist", "Max Distance (m)", PinType.FLOAT, "32.0").withRange(8.0f, 96.0f, 2.0f);

        addOutput("out", "Result", PinType.COLOR);
    }

    @Override
    public void compile(CompilerContext ctx) {
        ctx.requireFeature(ShaderFeature.GBUFFERS_TERRAIN);
        ctx.requireFeature(ShaderFeature.PBR_TEXTURES);
        ctx.requireFeature(ShaderFeature.PBR_POM);

        Float d = ctx.resolveConstantFloat(this, "depth");
        if (d != null) ctx.setWorldSetting("pbrPomDepth", String.valueOf(Math.max(0.0f, Math.min(0.30f, d))));
        Float s = ctx.resolveConstantFloat(this, "steps");
        if (s != null) ctx.setWorldSetting("pbrPomSteps", String.valueOf(Math.max(4, Math.min(48, Math.round(s)))));
        Float sh = ctx.resolveConstantFloat(this, "selfShadow");
        if (sh != null) ctx.setWorldSetting("pbrPomSelfShadow", String.valueOf(Math.max(0.0f, Math.min(1.0f, sh))));
        Float md = ctx.resolveConstantFloat(this, "maxDist");
        if (md != null) ctx.setWorldSetting("pbrPomMaxDist", String.valueOf(Math.max(4.0f, md)));

        String col = ctx.getInputExpression(this, "color");
        ctx.setPinExpression(getId(), "out", col);
    }

    @Override
    public Node cloneNode(String newId) {
        return new ParallaxOcclusionNode(newId);
    }
}
