package com.ambiantica.nodes.impl;

import com.ambiantica.core.compiler.CompilerContext;
import com.ambiantica.core.graph.Node;
import com.ambiantica.core.graph.NodeCategory;
import com.ambiantica.core.graph.PinType;

/**
 * Replaces flat sky colors with a smooth atmospheric gradient (zenith, horizon, sunset glow,
 * night sky, and overcast rain desaturation) strictly across sky pixels.
 */
public class CustomSkyGradientNode extends Node {

    public CustomSkyGradientNode(String id) {
        super(id, "atmosphere_sky_gradient", "Custom Sky Gradient", NodeCategory.ATMOSPHERE);
        addInput("color", "Scene Color", PinType.COLOR, "baseColor");
        addInput("zenithColor", "Day Zenith", PinType.COLOR, "vec4(0.14, 0.42, 0.88, 1.0)");
        addInput("horizonColor", "Day Horizon", PinType.COLOR, "vec4(0.64, 0.82, 0.98, 1.0)");
        addInput("sunsetColor", "Sunset Glow", PinType.COLOR, "vec4(1.0, 0.46, 0.16, 1.0)");
        addInput("nightZenith", "Night Zenith", PinType.COLOR, "vec4(0.02, 0.04, 0.12, 1.0)");
        addInput("blendStrength", "Sky Override Mix", PinType.FLOAT, "0.85").withRange(0.0f, 1.0f, 0.02f);

        addOutput("out", "Result", PinType.COLOR);
        addOutput("skyColor", "Sky Gradient Only", PinType.COLOR);
    }

    @Override
    public void compile(CompilerContext ctx) {
        ctx.requireUniform("uniform bool hasSkylight;");
        ctx.requireFunction("""
                vec3 evalAtmosphereSkyGradient(vec2 coord, vec3 dayZenith, vec3 dayHorizon, vec3 sunsetCol, vec3 nightZen) {
                    vec4 clip = vec4(coord * 2.0 - 1.0, 1.0, 1.0);
                    vec4 view = gbufferProjectionInverse * clip;
                    vec3 vPos = abs(view.w) > 0.0001 ? (view.xyz / view.w) : vec3(0.0, 0.0, -1.0);
                    vec3 worldRaw = mat3(gbufferModelViewInverse) * vPos;
                    vec3 worldDir = (dot(worldRaw, worldRaw) > 1e-6) ? normalize(worldRaw) : vec3(0.0, 1.0, 0.0);
                    vec3 sunDirW = (dot(sunPosition, sunPosition) > 0.0001)
                            ? normalize(mat3(gbufferModelViewInverse) * sunPosition) : vec3(0.0, 1.0, 0.0);

                    float elev = clamp(worldDir.y, 0.0, 1.0);
                    float sunElev = sunDirW.y;
                    float dayWeight = clamp(sunElev * 3.0 + 0.25, 0.0, 1.0);
                    float sunsetWeight = clamp(1.0 - abs(sunElev) * 4.5, 0.0, 1.0);
                    float sunFocus = pow(max(dot(worldDir, sunDirW), 0.0001), 4.0) * sunsetWeight;

                    vec3 nightHoriz = nightZen * 1.9 + vec3(0.03, 0.05, 0.10);
                    vec3 zen = mix(nightZen, dayZenith, dayWeight);
                    vec3 horiz = mix(nightHoriz, dayHorizon, dayWeight);
                    horiz = mix(horiz, sunsetCol, clamp(sunsetWeight * 0.72 + sunFocus * 0.55, 0.0, 1.0));

                    float domeCurve = pow(max(elev, 0.0001), 0.48);
                    vec3 sky = mix(horiz, zen, domeCurve);

                    float luma = dot(sky, vec3(0.2126, 0.7152, 0.0722));
                    vec3 stormSky = mix(vec3(0.22, 0.25, 0.30), vec3(luma * 0.65), 0.35);
                    sky = mix(sky, stormSky, clamp(rainStrength, 0.0, 1.0) * 0.78);
                    return sky;
                }
                """);

        String col = ctx.getInputExpression(this, "color");
        String zen = ctx.getInputExpression(this, "zenithColor");
        String hor = ctx.getInputExpression(this, "horizonColor");
        String sun = ctx.getInputExpression(this, "sunsetColor");
        String nZen = ctx.getInputExpression(this, "nightZenith");
        String mixStr = ctx.getInputExpression(this, "blendStrength");

        String idSan = getId().replace("-", "_");
        String vSky = "skygrad_" + idSan;
        String vOut = "res_skyg_" + idSan;

        ctx.addStatement("vec3 " + vSky + " = hasSkylight ? evalAtmosphereSkyGradient(uv, (" + zen + ").rgb, (" + hor + ").rgb, (" + sun + ").rgb, (" + nZen + ").rgb) : (" + col + ").rgb;");
        ctx.addStatement("float " + vSky + "_mask = (rawDepth >= 0.999995 && hasSkylight) ? clamp(" + mixStr + ", 0.0, 1.0) : 0.0;");
        ctx.addStatement("vec4 " + vOut + " = vec4(mix((" + col + ").rgb, " + vSky + ", " + vSky + "_mask), (" + col + ").a);");

        ctx.setPinExpression(getId(), "out", vOut);
        ctx.setPinExpression(getId(), "skyColor", "vec4(" + vSky + ", 1.0)");
    }

    @Override
    public Node cloneNode(String newId) {
        return new CustomSkyGradientNode(newId);
    }
}
