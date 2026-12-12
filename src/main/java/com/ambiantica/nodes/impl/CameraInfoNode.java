package com.ambiantica.nodes.impl;

import com.ambiantica.core.compiler.CompilerContext;
import com.ambiantica.core.graph.Node;
import com.ambiantica.core.graph.NodeCategory;
import com.ambiantica.core.graph.PinType;

/**
 * Accesses camera position in world space, view resolution, aspect ratio,
 * rain strength, and whether the player is submerged underwater.
 */
public class CameraInfoNode extends Node {

    public CameraInfoNode(String id) {
        super(id, "input_camera_info", "Camera & Player State", NodeCategory.INPUT);

        addOutput("cameraPos", "Camera Pos (Vec3)", PinType.VEC3);
        addOutput("altitudeY", "Eye Altitude (Y)", PinType.FLOAT);
        addOutput("resolution", "Resolution (Vec2)", PinType.VEC2);
        addOutput("aspectRatio", "Aspect Ratio", PinType.FLOAT);
        addOutput("rainStrength", "Rain Strength (0..1)", PinType.FLOAT);
        addOutput("isUnderwater", "Is Underwater (0 or 1)", PinType.FLOAT);
    }

    @Override
    public void compile(CompilerContext ctx) {
        ctx.requireUniform("uniform int isEyeInWater;");

        String idSan = getId().replace("-", "_");
        String varCam = "cam_state_" + idSan;

        ctx.addStatement("float " + varCam + "_water = (isEyeInWater == 1) ? 1.0 : 0.0;");

        ctx.setPinExpression(getId(), "cameraPos", "cameraPosition");
        ctx.setPinExpression(getId(), "altitudeY", "cameraPosition.y");
        ctx.setPinExpression(getId(), "resolution", "vec2(viewWidth, viewHeight)");
        ctx.setPinExpression(getId(), "aspectRatio", "aspectRatio");
        ctx.setPinExpression(getId(), "rainStrength", "rainStrength");
        ctx.setPinExpression(getId(), "isUnderwater", varCam + "_water");
    }

    @Override
    public Node cloneNode(String newId) {
        return new CameraInfoNode(newId);
    }
}
