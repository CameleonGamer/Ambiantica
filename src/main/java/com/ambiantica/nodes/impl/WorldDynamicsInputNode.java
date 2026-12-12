package com.ambiantica.nodes.impl;

import com.ambiantica.core.compiler.CompilerContext;
import com.ambiantica.core.graph.Node;
import com.ambiantica.core.graph.NodeCategory;
import com.ambiantica.core.graph.PinType;

/**
 * Exposes Iris dynamic world, weather, moon, status, and eye light uniforms:
 * post-rain wetness, thunderStrength, moonPhase/moonDir, nightVision, blindness,
 * Warden darknessFactor, and smooth eye sky/block brightness.
 */
public class WorldDynamicsInputNode extends Node {

    public WorldDynamicsInputNode(String id) {
        super(id, "input_world_dynamics", "World & Player Dynamics", NodeCategory.INPUT);
        addOutput("wetness", "Post-Rain Wetness (0..1)", PinType.FLOAT);
        addOutput("thunder", "Thunder Strength (0..1)", PinType.FLOAT);
        addOutput("moonPhase", "Moon Phase (0..7)", PinType.FLOAT);
        addOutput("moonDir", "Moon Direction", PinType.VEC3);
        addOutput("nightVision", "Night Vision (0..1)", PinType.FLOAT);
        addOutput("blindness", "Blindness (0..1)", PinType.FLOAT);
        addOutput("darkness", "Darkness Effect (0..1)", PinType.FLOAT);
        addOutput("eyeSkyLight", "Eye Sky Light (0..1)", PinType.FLOAT);
        addOutput("eyeBlockLight", "Eye Block Light (0..1)", PinType.FLOAT);
    }

    @Override
    public void compile(CompilerContext ctx) {
        ctx.requireUniform("uniform float wetness;");
        ctx.requireUniform("uniform float thunderStrength;");
        ctx.requireUniform("uniform int moonPhase;");
        ctx.requireUniform("uniform float nightVision;");
        ctx.requireUniform("uniform float blindness;");
        ctx.requireUniform("uniform float darknessFactor;");
        ctx.requireUniform("uniform ivec2 eyeBrightnessSmooth;");

        String idSan = getId().replace("-", "_");
        String varP = "dyn_" + idSan;

        ctx.addStatement("vec3 " + varP + "_moonDir = (dot(moonPosition, moonPosition) > 0.0001) ? normalize(moonPosition) : vec3(0.0, 1.0, 0.0);");
        ctx.addStatement("float " + varP + "_eyeBlock = clamp(float(eyeBrightnessSmooth.x) / 240.0, 0.0, 1.0);");
        ctx.addStatement("float " + varP + "_eyeSky = clamp(float(eyeBrightnessSmooth.y) / 240.0, 0.0, 1.0);");

        ctx.setPinExpression(getId(), "wetness", "clamp(wetness, 0.0, 1.0)");
        ctx.setPinExpression(getId(), "thunder", "clamp(thunderStrength, 0.0, 1.0)");
        ctx.setPinExpression(getId(), "moonPhase", "float(moonPhase)");
        ctx.setPinExpression(getId(), "moonDir", varP + "_moonDir");
        ctx.setPinExpression(getId(), "nightVision", "clamp(nightVision, 0.0, 1.0)");
        ctx.setPinExpression(getId(), "blindness", "clamp(blindness, 0.0, 1.0)");
        ctx.setPinExpression(getId(), "darkness", "clamp(darknessFactor, 0.0, 1.0)");
        ctx.setPinExpression(getId(), "eyeSkyLight", varP + "_eyeSky");
        ctx.setPinExpression(getId(), "eyeBlockLight", varP + "_eyeBlock");
    }

    @Override
    public Node cloneNode(String newId) {
        return new WorldDynamicsInputNode(newId);
    }
}
