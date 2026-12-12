package com.ambiantica.nodes.impl;

import com.ambiantica.core.compiler.CompilerContext;
import com.ambiantica.core.compiler.ShaderFeature;
import com.ambiantica.core.graph.Node;
import com.ambiantica.core.graph.NodeCategory;
import com.ambiantica.core.graph.PinType;

/**
 * Animated shoreline seafoam and wet sand edge darkening where water meets terrain.
 */
public class WaterShorelineFoamNode extends Node {

    public WaterShorelineFoamNode(String id) {
        super(id, "fx_water_shoreline_foam", "Shoreline Foam & Wet Edges", NodeCategory.WATER);
        addInput("color", "Scene Color", PinType.COLOR, "baseColor");
        addInput("foamColor", "Foam Tint", PinType.COLOR, "vec4(0.92, 0.97, 1.0, 1.0)");
        addInput("foamWidth", "Foam Width (m)", PinType.FLOAT, "0.75").withRange(0.05f, 3.5f, 0.05f);
        addInput("speed", "Wave Lap Speed", PinType.FLOAT, "1.35").withRange(0.0f, 5.0f, 0.1f);
        addInput("intensity", "Foam Brightness", PinType.FLOAT, "0.65").withRange(0.0f, 1.5f, 0.05f);

        addOutput("out", "Result", PinType.COLOR);
        addOutput("foamMask", "Foam Mask (0..1)", PinType.FLOAT);
    }

    @Override
    public void compile(CompilerContext ctx) {
        ctx.requireFeature(ShaderFeature.GBUFFERS_TERRAIN);
        ctx.requireFeature(ShaderFeature.GBUFFERS_WATER);
        ctx.requireUniform("uniform sampler2D depthtex1;");
        ctx.requireFunction(NodeGlslUtil.linearizeDepthFn("shoreLinDepth"));
        ctx.requireFunction(NodeGlslUtil.reconstructFeetPosFn("shoreFeetPos"));

        ctx.requireFunction("""
                float shoreHash21(vec2 p) {
                    p = fract(p * vec2(123.34, 456.21));
                    p += dot(p, p + 45.32);
                    return fract(p.x * p.y);
                }
                float shoreNoise(vec2 p) {
                    vec2 i = floor(p);
                    vec2 f = fract(p);
                    vec2 u = f * f * (3.0 - 2.0 * f);
                    return mix(mix(shoreHash21(i), shoreHash21(i + vec2(1.0, 0.0)), u.x),
                               mix(shoreHash21(i + vec2(0.0, 1.0)), shoreHash21(i + vec2(1.0, 1.0)), u.x), u.y);
                }
                float evalShorelineFoamMask(vec2 coord, float d0, float widthM, float speed) {
                    if (d0 >= 0.999995 || widthM <= 0.01) return 0.0;
                    float mat = texture2D(colortex1, coord).r * 255.0;
                    if (abs(mat - 2.0) >= 0.45) return 0.0;

                    float zWater = shoreLinDepth(d0);
                    float d1 = texture2D(depthtex1, coord).r;
                    float zFloor = shoreLinDepth(d1);
                    float gap = max(zFloor - zWater, 0.0);
                    if (gap > widthM * 1.45) return 0.0;

                    vec3 feet = shoreFeetPos(coord, d0);
                    float distFade = 1.0 - smoothstep(48.0, 96.0, length(feet));
                    if (distFade <= 0.01) return 0.0;

                    vec2 wxz = feet.xz + cameraPosition.xz;
                    float t = frameTimeCounter * speed;
                    float n = shoreNoise(wxz * 3.8 + vec2(sin(t * 0.7), cos(t * 0.5)) * 0.45) * 0.65
                            + shoreNoise(wxz * 8.5 - t * 0.4) * 0.35;
                    float edgeBand = 1.0 - smoothstep(0.02, max(widthM, 0.05), gap);
                    float lap = smoothstep(0.28, 0.68, edgeBand + (n - 0.45) * 0.55 + 0.14 * sin(t * 2.2 - gap * 5.0));
                    return clamp(lap * edgeBand * distFade, 0.0, 1.0);
                }
                """);

        String col = ctx.getInputExpression(this, "color");
        String fCol = ctx.getInputExpression(this, "foamColor");
        String width = ctx.getInputExpression(this, "foamWidth");
        String speed = ctx.getInputExpression(this, "speed");
        String intensity = ctx.getInputExpression(this, "intensity");

        String idSan = getId().replace("-", "_");
        String vMask = "foam_m_" + idSan;
        String vOut = "res_foam_" + idSan;

        ctx.addStatement("float " + vMask + " = evalShorelineFoamMask(uv, rawDepth, " + width + ", " + speed + ");");
        ctx.addStatement("vec4 " + vOut + " = vec4(mix((" + col + ").rgb, (" + fCol + ").rgb, clamp(" + vMask + " * " + intensity + ", 0.0, 1.0)), (" + col + ").a);");

        ctx.setPinExpression(getId(), "out", vOut);
        ctx.setPinExpression(getId(), "foamMask", vMask);
    }

    @Override
    public Node cloneNode(String newId) {
        return new WaterShorelineFoamNode(newId);
    }
}
