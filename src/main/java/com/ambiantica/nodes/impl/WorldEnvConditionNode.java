package com.ambiantica.nodes.impl;

import com.ambiantica.core.compiler.CompilerContext;
import com.ambiantica.core.graph.Node;
import com.ambiantica.core.graph.NodeCategory;
import com.ambiantica.core.graph.PinType;

/**
 * Provides ready-to-use environmental triggers (night/day, rain, storm, cave darkness,
 * full moon, high altitude) for conditional shader switching.
 */
public class WorldEnvConditionNode extends Node {

    public WorldEnvConditionNode(String id) {
        super(id, "cond_world_env", "Time, Weather & Cave Cond", NodeCategory.LOGIC);

        addOutput("isNight", "Is Night (0..1)", PinType.FLOAT);
        addOutput("isDay", "Is Day (0..1)", PinType.FLOAT);
        addOutput("isRaining", "Is Raining (0..1)", PinType.FLOAT);
        addOutput("isThunder", "Is Thunderstorm (0..1)", PinType.FLOAT);
        addOutput("isInCave", "In Cave / Dark (0..1)", PinType.FLOAT);
        addOutput("isFullMoon", "Full Moon Night", PinType.FLOAT);
        addOutput("isHighAltitude", "High Altitude (> Y120)", PinType.FLOAT);
    }

    @Override
    public void compile(CompilerContext ctx) {
        ctx.requireUniform("uniform int moonPhase;");
        ctx.requireUniform("uniform float thunderStrength;");
        ctx.requireUniform("uniform bool hasSkylight;");
        ctx.requireUniform("uniform ivec2 eyeBrightnessSmooth;");

        String idSan = getId().replace("-", "_");
        String varP = "env_" + idSan;

        ctx.addStatement("vec3 " + varP + "_up = (dot(upPosition, upPosition) > 0.0001) ? normalize(upPosition) : vec3(0.0, 1.0, 0.0);");
        ctx.addStatement("float " + varP + "_elev = (dot(sunPosition, sunPosition) > 0.0001) ? dot(normalize(sunPosition), " + varP + "_up) : 0.0;");
        ctx.addStatement("float " + varP + "_night = 1.0 - clamp(" + varP + "_elev * 3.0 + 0.25, 0.0, 1.0);");
        ctx.addStatement("float " + varP + "_day = 1.0 - " + varP + "_night;");
        ctx.addStatement("float " + varP + "_skyLum = clamp(float(eyeBrightnessSmooth.y) / 240.0, 0.0, 1.0);");
        ctx.addStatement("float " + varP + "_cave = hasSkylight ? smoothstep(0.38, 0.04, " + varP + "_skyLum) : 0.0;");
        ctx.addStatement("float " + varP + "_fmoon = (moonPhase == 0) ? " + varP + "_night : 0.0;");
        ctx.addStatement("float " + varP + "_high = smoothstep(110.0, 130.0, cameraPosition.y);");

        ctx.setPinExpression(getId(), "isNight", varP + "_night");
        ctx.setPinExpression(getId(), "isDay", varP + "_day");
        ctx.setPinExpression(getId(), "isRaining", "clamp(rainStrength, 0.0, 1.0)");
        ctx.setPinExpression(getId(), "isThunder", "clamp(thunderStrength, 0.0, 1.0)");
        ctx.setPinExpression(getId(), "isInCave", varP + "_cave");
        ctx.setPinExpression(getId(), "isFullMoon", varP + "_fmoon");
        ctx.setPinExpression(getId(), "isHighAltitude", varP + "_high");
    }

    @Override
    public Node cloneNode(String newId) {
        return new WorldEnvConditionNode(newId);
    }
}
