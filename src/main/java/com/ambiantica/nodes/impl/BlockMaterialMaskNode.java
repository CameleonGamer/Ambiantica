package com.ambiantica.nodes.impl;

import com.ambiantica.core.compiler.CompilerContext;
import com.ambiantica.core.compiler.ShaderFeature;
import com.ambiantica.core.graph.Node;
import com.ambiantica.core.graph.NodeCategory;
import com.ambiantica.core.graph.PinType;

/**
 * Exposes real Minecraft G-Buffer block material categories (via mc_Entity & block.properties),
 * native torch/sky lightmap channels, and true G-Buffer world normals.
 */
public class BlockMaterialMaskNode extends Node {

    public BlockMaterialMaskNode(String id) {
        super(id, "mask_block_material", "Block Material & Lightmap", NodeCategory.UTILITY);

        addOutput("isFoliage", "Leaves & Grass (0/1)", PinType.FLOAT);
        addOutput("isWater", "Water Blocks (0/1)", PinType.FLOAT);
        addOutput("isEmissive", "Ores / Lava / Torches", PinType.FLOAT);
        addOutput("isGlass", "Glass & Ice (0/1)", PinType.FLOAT);
        addOutput("torchLight", "Torch Light (0..1)", PinType.FLOAT);
        addOutput("skyLight", "Sky Light (0..1)", PinType.FLOAT);
        addOutput("worldNormal", "G-Buffer Normal (Vec3)", PinType.VEC3);
    }

    @Override
    public void compile(CompilerContext ctx) {
        ctx.requireFeature(ShaderFeature.GBUFFERS_TERRAIN);

        String idSan = getId().replace("-", "_");
        String varData = "matdata_" + idSan;
        String varId = "matid_" + idSan;
        String varNorm = "gnorm_" + idSan;

        ctx.addStatement("vec4 " + varData + " = texture2D(colortex1, uv);");
        ctx.addStatement("float " + varId + " = " + varData + ".r * 255.0;");
        ctx.addStatement("float " + varId + "_surf = step(rawDepth, 0.999995);");
        ctx.addStatement("vec3 " + varNorm + "_raw = texture2D(colortex2, uv).rgb * 2.0 - 1.0;");
        ctx.addStatement("vec3 " + varNorm + " = (dot(" + varNorm + "_raw, " + varNorm + "_raw) > 1e-6) ? normalize(" + varNorm + "_raw) : vec3(0.0, 1.0, 0.0);");

        ctx.setPinExpression(getId(), "isFoliage", "(max(step(abs(" + varId + " - 1.0), 0.45), step(abs(" + varId + " - 5.0), 0.45)) * " + varId + "_surf)");
        ctx.setPinExpression(getId(), "isWater", "(step(abs(" + varId + " - 2.0), 0.45) * " + varId + "_surf)");
        ctx.setPinExpression(getId(), "isEmissive", "(max(step(abs(" + varId + " - 3.0), 0.45), step(abs(" + varId + " - 6.0), 0.45)) * " + varId + "_surf)");
        ctx.setPinExpression(getId(), "isGlass", "(step(abs(" + varId + " - 4.0), 0.45) * " + varId + "_surf)");
        ctx.setPinExpression(getId(), "torchLight", "(" + varData + ".g * " + varId + "_surf)");
        ctx.setPinExpression(getId(), "skyLight", "mix(1.0, " + varData + ".b, " + varId + "_surf)");
        ctx.setPinExpression(getId(), "worldNormal", varNorm);
    }

    @Override
    public Node cloneNode(String newId) {
        return new BlockMaterialMaskNode(newId);
    }
}
