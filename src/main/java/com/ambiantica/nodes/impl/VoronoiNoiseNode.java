package com.ambiantica.nodes.impl;

import com.ambiantica.core.compiler.CompilerContext;
import com.ambiantica.core.graph.Node;
import com.ambiantica.core.graph.NodeCategory;
import com.ambiantica.core.graph.PinType;

/**
 * Procedural Voronoi / Worley cellular noise generator.
 * Ideal for water caustics, cracked stone, organic scales, and energy shields.
 */
public class VoronoiNoiseNode extends Node {

    public VoronoiNoiseNode(String id) {
        super(id, "noise_voronoi", "Voronoi Cellular Noise", NodeCategory.NOISE);
        addInput("uv", "Coordinates", PinType.VEC2, "uv");
        addInput("scale", "Cell Scale", PinType.FLOAT, "12.0").withRange(0.5f, 50.0f, 0.5f);
        addInput("speed", "Animation Speed", PinType.FLOAT, "0.5").withRange(0.0f, 5.0f, 0.1f);

        addOutput("distance", "Edge Distance (0..1)", PinType.FLOAT);
        addOutput("cells", "Cell ID Value", PinType.FLOAT);
    }

    @Override
    public void compile(CompilerContext ctx) {
        String uv = ctx.getInputExpression(this, "uv");
        String scale = ctx.getInputExpression(this, "scale");
        String speed = ctx.getInputExpression(this, "speed");

        ctx.requireFunction("""
                vec2 hash22Voronoi(vec2 p) {
                    p = vec2(dot(p, vec2(127.1, 311.7)), dot(p, vec2(269.5, 183.3)));
                    return fract(sin(p) * 43758.5453);
                }
                float voronoiDist(vec2 x, float time) {
                    vec2 n = floor(x);
                    vec2 f = fract(x);
                    float m = 8.0;
                    for (int j = -1; j <= 1; j++) {
                        for (int i = -1; i <= 1; i++) {
                            vec2 g = vec2(float(i), float(j));
                            vec2 o = hash22Voronoi(n + g);
                            vec2 r = g + 0.5 + 0.5 * sin(time + 6.2831 * o) - f;
                            float d = dot(r, r);
                            if (d < m) m = d;
                        }
                    }
                    return sqrt(m);
                }
                """);

        String idSan = getId().replace("-", "_");
        String varVor = "vor_" + idSan;

        ctx.addStatement("float " + varVor + " = voronoiDist((" + uv + ") * " + scale + ", frameTimeCounter * " + speed + ");");

        ctx.setPinExpression(getId(), "distance", varVor);
        ctx.setPinExpression(getId(), "cells", "(1.0 - " + varVor + ")");
    }

    @Override
    public Node cloneNode(String newId) {
        return new VoronoiNoiseNode(newId);
    }
}
