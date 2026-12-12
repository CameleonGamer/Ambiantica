package com.ambiantica.nodes.impl;

import com.ambiantica.core.compiler.CompilerContext;
import com.ambiantica.core.compiler.ShaderFeature;
import com.ambiantica.core.graph.Node;
import com.ambiantica.core.graph.NodeCategory;
import com.ambiantica.core.graph.PinType;

/**
 * Unified Master Output Node combining final screen post-processing color with optional
 * world-stage parameters (block tinting, foliage wind, and water displacement).
 */
public class OutputNode extends Node {

    public OutputNode(String id) {
        super(id, "output_master", "Master Output", NodeCategory.OUTPUT);
        addInput("color", "Screen Color (RGBA)", PinType.COLOR, "baseColor");
        addInput("terrainTint", "World Block Tint", PinType.COLOR, "vec4(1.0, 1.0, 1.0, 1.0)");
        addInput("windStrength", "Foliage Wind", PinType.FLOAT, "0.0").withRange(0.0f, 3.0f, 0.05f);
        addInput("waterWaveHeight", "Water Waves", PinType.FLOAT, "0.0").withRange(0.0f, 0.4f, 0.01f);
    }

    @Override
    public void compile(CompilerContext ctx) {
        String expr = ctx.getInputExpression(this, "color");
        ctx.setPinExpression(getId(), "color", expr);

        // World Block Tint (constant color / unlinked default valid inside gbuffers_terrain.fsh)
        String constTint = ctx.resolveConstantVec4(this, "terrainTint");
        if (constTint == null) {
            ctx.addWarning("Master Output 'terrainTint' only supports static/Color Constant values in G-Buffer pass.");
        } else if (ctx.getIncomingConnection(getId(), "terrainTint") != null
                || !"vec4(1.0, 1.0, 1.0, 1.0)".equals(constTint.trim())) {
            ctx.requireFeature(ShaderFeature.GBUFFERS_TERRAIN);
            ctx.setWorldSetting("terrainTint", constTint);
        }

        // Foliage Wind
        Float windVal = ctx.resolveConstantFloat(this, "windStrength");
        if (windVal != null && windVal > 0.001f) {
            ctx.requireFeature(ShaderFeature.GBUFFERS_TERRAIN);
            ctx.requireFeature(ShaderFeature.WAVING_FOLIAGE);
            ctx.setWorldSetting("windStrength", String.valueOf(windVal * 0.14f));
        } else if (ctx.getIncomingConnection(getId(), "windStrength") != null && windVal == null) {
            ctx.addWarning("Master Output 'windStrength' requires a Float Constant in vertex shader.");
        }

        // Water Waves
        Float waveVal = ctx.resolveConstantFloat(this, "waterWaveHeight");
        if (waveVal != null && waveVal > 0.001f) {
            ctx.requireFeature(ShaderFeature.GBUFFERS_TERRAIN);
            ctx.requireFeature(ShaderFeature.GBUFFERS_WATER);
            ctx.setWorldSetting("waterWaveHeight", String.valueOf(waveVal));
        } else if (ctx.getIncomingConnection(getId(), "waterWaveHeight") != null && waveVal == null) {
            ctx.addWarning("Master Output 'waterWaveHeight' requires a Float Constant in vertex shader.");
        }
    }

    @Override
    public Node cloneNode(String newId) {
        return new OutputNode(newId);
    }
}

