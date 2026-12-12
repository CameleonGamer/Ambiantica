package com.ambiantica.nodes.impl;

import com.ambiantica.core.compiler.CompilerContext;
import com.ambiantica.core.graph.Node;
import com.ambiantica.core.graph.NodeCategory;
import com.ambiantica.core.graph.PinType;

/**
 * Accesses celestial orientation (Sun/Moon directions, day/night cycles, sunset orange factor, rain).
 */
public class SunDayNightNode extends Node {

    public SunDayNightNode(String id) {
        super(id, "input_sun_cycle", "Sun & Day/Night Cycle", NodeCategory.INPUT);
        addOutput("isDay", "Is Day (0..1)", PinType.FLOAT);
        addOutput("isNight", "Is Night (0..1)", PinType.FLOAT);
        addOutput("sunsetFactor", "Sunset / Sunrise Factor", PinType.FLOAT);
        addOutput("sunColor", "Sun Light Color", PinType.COLOR);
        addOutput("sunDir", "Sun Direction (Vec3)", PinType.VEC3);
        addOutput("rain", "Rain Strength (0..1)", PinType.FLOAT);
    }

    @Override
    public void compile(CompilerContext ctx) {
        String idSan = getId().replace("-", "_");
        String varSun = "sun_data_" + idSan;

        ctx.requireFunction("""
                vec4 computeSunColor(float isDay, float sunset) {
                    vec3 noonCol = vec3(1.0, 0.98, 0.92);
                    vec3 sunsetCol = vec3(1.0, 0.45, 0.15);
                    vec3 nightCol = vec3(0.08, 0.12, 0.28);
                    vec3 dayColor = mix(noonCol, sunsetCol, sunset);
                    return vec4(mix(nightCol, dayColor, isDay), 1.0);
                }
                """);

        ctx.addStatement("vec3 " + varSun + "_dir = (dot(sunPosition, sunPosition) > 0.0001) ? normalize(sunPosition) : vec3(0.0, 1.0, 0.0);");
        ctx.addStatement("vec3 " + varSun + "_up = (dot(upPosition, upPosition) > 0.0001) ? normalize(upPosition) : vec3(0.0, 1.0, 0.0);");
        ctx.addStatement("float " + varSun + "_elev = dot(" + varSun + "_dir, " + varSun + "_up);");
        ctx.addStatement("float " + varSun + "_day = clamp(" + varSun + "_elev * 3.0, 0.0, 1.0);");
        ctx.addStatement("float " + varSun + "_sunset = clamp(1.0 - abs(" + varSun + "_elev) * 4.0, 0.0, 1.0);");
        ctx.addStatement("vec4 " + varSun + "_color = computeSunColor(" + varSun + "_day, " + varSun + "_sunset);");

        ctx.setPinExpression(getId(), "isDay", varSun + "_day");
        ctx.setPinExpression(getId(), "isNight", "(1.0 - " + varSun + "_day)");
        ctx.setPinExpression(getId(), "sunsetFactor", varSun + "_sunset");
        ctx.setPinExpression(getId(), "sunColor", varSun + "_color");
        ctx.setPinExpression(getId(), "sunDir", varSun + "_dir");
        ctx.setPinExpression(getId(), "rain", "rainStrength");
    }

    @Override
    public Node cloneNode(String newId) {
        return new SunDayNightNode(newId);
    }
}
