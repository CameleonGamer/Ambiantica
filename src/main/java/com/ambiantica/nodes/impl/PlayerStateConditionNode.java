package com.ambiantica.nodes.impl;

import com.ambiantica.core.compiler.CompilerContext;
import com.ambiantica.core.graph.Node;
import com.ambiantica.core.graph.NodeCategory;
import com.ambiantica.core.graph.PinType;

/**
 * Exposes live player state conditions from Iris (submerged in water/lava,
 * sneaking, sprinting, low health, night vision, blindness/darkness).
 */
public class PlayerStateConditionNode extends Node {

    public PlayerStateConditionNode(String id) {
        super(id, "cond_player_state", "Player State Condition", NodeCategory.LOGIC);

        addOutput("isUnderwater", "In Water (0/1)", PinType.FLOAT);
        addOutput("isInLava", "In Lava (0/1)", PinType.FLOAT);
        addOutput("isSneaking", "Is Sneaking (0/1)", PinType.FLOAT);
        addOutput("isSprinting", "Is Sprinting (0/1)", PinType.FLOAT);
        addOutput("isLowHealth", "Low Health (<= 30%)", PinType.FLOAT);
        addOutput("hasNightVision", "Night Vision (0..1)", PinType.FLOAT);
        addOutput("isDarkness", "Blind / Darkness (0..1)", PinType.FLOAT);
    }

    @Override
    public void compile(CompilerContext ctx) {
        ctx.requireUniform("uniform int isEyeInWater;");
        ctx.requireUniform("uniform bool is_sneaking;");
        ctx.requireUniform("uniform bool is_sprinting;");
        ctx.requireUniform("uniform float currentPlayerHealth;");
        ctx.requireUniform("uniform float maxPlayerHealth;");
        ctx.requireUniform("uniform float nightVision;");
        ctx.requireUniform("uniform float blindness;");
        ctx.requireUniform("uniform float darknessFactor;");

        String idSan = getId().replace("-", "_");
        String varP = "ply_" + idSan;

        ctx.addStatement("float " + varP + "_water = (isEyeInWater == 1) ? 1.0 : 0.0;");
        ctx.addStatement("float " + varP + "_lava = (isEyeInWater == 2) ? 1.0 : 0.0;");
        ctx.addStatement("float " + varP + "_sneak = is_sneaking ? 1.0 : 0.0;");
        ctx.addStatement("float " + varP + "_sprint = is_sprinting ? 1.0 : 0.0;");
        ctx.addStatement("float " + varP + "_hpRatio = (currentPlayerHealth >= 0.0 && maxPlayerHealth > 0.0) ? (currentPlayerHealth / maxPlayerHealth) : 1.0;");
        ctx.addStatement("float " + varP + "_lowHp = clamp(1.0 - " + varP + "_hpRatio / 0.35, 0.0, 1.0);");

        ctx.setPinExpression(getId(), "isUnderwater", varP + "_water");
        ctx.setPinExpression(getId(), "isInLava", varP + "_lava");
        ctx.setPinExpression(getId(), "isSneaking", varP + "_sneak");
        ctx.setPinExpression(getId(), "isSprinting", varP + "_sprint");
        ctx.setPinExpression(getId(), "isLowHealth", varP + "_lowHp");
        ctx.setPinExpression(getId(), "hasNightVision", "clamp(nightVision, 0.0, 1.0)");
        ctx.setPinExpression(getId(), "isDarkness", "clamp(max(blindness, darknessFactor), 0.0, 1.0)");
    }

    @Override
    public Node cloneNode(String newId) {
        return new PlayerStateConditionNode(newId);
    }
}
