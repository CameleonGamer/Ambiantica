package com.ambiantica.nodes.impl;

import com.ambiantica.core.compiler.CompilerContext;
import com.ambiantica.core.graph.Node;
import com.ambiantica.core.graph.NodeCategory;
import com.ambiantica.core.graph.PinType;

/**
 * Reconstructs 3D World-Space Coordinates (X, Y, Z in Minecraft blocks)
 * and true 3D camera distance using the depth buffer and projection matrices.
 */
public class WorldPositionNode extends Node {

    public WorldPositionNode(String id) {
        super(id, "input_world_pos", "3D World Position & Distance", NodeCategory.INPUT);
        addInput("uv", "Screen Coordinates", PinType.VEC2, "uv");

        addOutput("worldPos", "World Position (Vec3)", PinType.VEC3);
        addOutput("worldX", "World X (Blocks)", PinType.FLOAT);
        addOutput("worldY", "World Y (Altitude)", PinType.FLOAT);
        addOutput("worldZ", "World Z (Blocks)", PinType.FLOAT);
        addOutput("distance", "Eye Distance (Blocks)", PinType.FLOAT);
    }

    @Override
    public void compile(CompilerContext ctx) {
        String uv = ctx.getInputExpression(this, "uv");

        ctx.requireFunction("""
                vec3 screenToWorldPos(vec2 coord, float depth) {
                    float projD = (depth >= 0.999995) ? 0.9 : depth;
                    vec4 clip = vec4(coord * 2.0 - 1.0, projD * 2.0 - 1.0, 1.0);
                    vec4 view = gbufferProjectionInverse * clip;
                    vec3 viewPos = abs(view.w) > 0.0001 ? (view.xyz / view.w) : vec3(0.0, 0.0, -1.0);
                    if (depth >= 0.999995) {
                        vec3 worldDir = mat3(gbufferModelViewInverse) * viewPos;
                        float dirLen = length(worldDir);
                        vec3 unitDir = (dirLen > 0.0001) ? (worldDir / dirLen) : vec3(0.0, 0.0, -1.0);
                        return unitDir * max(far, 192.0) + cameraPosition;
                    }
                    vec4 world = gbufferModelViewInverse * vec4(viewPos, 1.0);
                    return world.xyz + cameraPosition;
                }
                float screenToDistance(vec2 coord, float depth) {
                    if (depth >= 0.999995) return max(far, 192.0);
                    vec4 clip = vec4(coord * 2.0 - 1.0, depth * 2.0 - 1.0, 1.0);
                    vec4 view = gbufferProjectionInverse * clip;
                    vec3 viewPos = abs(view.w) > 0.0001 ? (view.xyz / view.w) : vec3(0.0);
                    return length(viewPos);
                }
                """);

        String idSan = getId().replace("-", "_");
        String varWp = "worldpos_" + idSan;
        String varDist = "dist_" + idSan;

        ctx.addStatement("float " + varWp + "_d = texture2D(depthtex0, " + uv + ").r;");
        ctx.addStatement("vec3 " + varWp + " = screenToWorldPos(" + uv + ", " + varWp + "_d);");
        ctx.addStatement("float " + varDist + " = screenToDistance(" + uv + ", " + varWp + "_d);");

        ctx.setPinExpression(getId(), "worldPos", varWp);
        ctx.setPinExpression(getId(), "worldX", varWp + ".x");
        ctx.setPinExpression(getId(), "worldY", varWp + ".y");
        ctx.setPinExpression(getId(), "worldZ", varWp + ".z");
        ctx.setPinExpression(getId(), "distance", varDist);
    }

    @Override
    public Node cloneNode(String newId) {
        return new WorldPositionNode(newId);
    }
}
