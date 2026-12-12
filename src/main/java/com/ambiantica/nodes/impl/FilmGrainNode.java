package com.ambiantica.nodes.impl;

import com.ambiantica.core.compiler.CompilerContext;
import com.ambiantica.core.graph.Node;
import com.ambiantica.core.graph.NodeCategory;
import com.ambiantica.core.graph.PinType;

import java.util.List;

/**
 * Adds photographic film grain and animated noise for cinematic or gritty retro looks.
 */
public class FilmGrainNode extends Node {

    public FilmGrainNode(String id) {
        super(id, "post_film_grain", "Film Grain", NodeCategory.POST_PROCESSING);
        addInput("color", "Input Color", PinType.COLOR, "baseColor");
        addInput("intensity", "Grain Strength", PinType.FLOAT, "0.08").withRange(0.0f, 0.5f, 0.01f);
        addInput("speed", "Noise Speed", PinType.FLOAT, "12.0").withRange(0.0f, 30.0f, 1.0f);
        addInput("mask", "Mask / Mix (0..1)", PinType.FLOAT, "1.0").withRange(0.0f, 1.0f, 0.05f);

        addOutput("out", "Result", PinType.COLOR);
        addOutput("noise", "Grain Mask", PinType.FLOAT);
        setProperty(NodeGlslUtil.TARGET_PROP_KEY, "ALL");
        setProperty(NodeGlslUtil.SPACE_PROP_KEY, "SCREEN");
    }

    @Override
    public SelectorSpec getSecondarySelectorSpec() {
        return NodeGlslUtil.TARGET_SELECTOR_SPEC;
    }

    @Override
    public List<SelectorSpec> getExtraSelectorSpecs() {
        return NodeGlslUtil.TARGET_AND_SPACE_SPECS;
    }

    @Override
    public void compile(CompilerContext ctx) {
        String col = ctx.getInputExpression(this, "color");
        String intensity = ctx.getInputExpression(this, "intensity");
        String speed = ctx.getInputExpression(this, "speed");
        String mask = ctx.getInputExpression(this, "mask");

        NodeGlslUtil.PostTarget target = NodeGlslUtil.getPostTarget(this);
        NodeGlslUtil.CoordSpace space = NodeGlslUtil.getCoordSpace(this);
        NodeGlslUtil.TargetBinding tb = NodeGlslUtil.requirePostTarget(ctx, target, "rawDepth", "uv");
        String effMask = NodeGlslUtil.combinedMaskExpr(mask, tb);

        ctx.requireFunction("""
                float grainHash(vec2 p) {
                    p = fract(p * vec2(443.897, 441.423));
                    p += dot(p, p.yx + 19.19);
                    return fract((p.x + p.y) * p.x);
                }
                """);

        String coordExpr;
        if (space == NodeGlslUtil.CoordSpace.WORLD) {
            NodeGlslUtil.requireWorldSpaceHelpers(ctx);
            coordExpr = "floor(ambWsTriplanarUv(uv, rawDepth) * 32.0)";
        } else {
            coordExpr = "uv * vec2(viewWidth, viewHeight)";
        }

        String idSan = getId().replace("-", "_");
        String varGrain = "grain_" + idSan;
        String varOut = "res_grain_" + idSan;

        ctx.addStatement("float " + varGrain + "_m = " + effMask + ";");
        ctx.addStatement("float " + varGrain + "_raw = grainHash(" + coordExpr + " + fract(frameTimeCounter * " + speed + ") * 100.0) * " + varGrain + "_m;");
        ctx.addStatement("float " + varGrain + " = (" + varGrain + "_raw - 0.5 * " + varGrain + "_m) * (" + intensity + ");");
        ctx.addStatement("vec4 " + varOut + " = vec4(clamp((" + col + ").rgb + vec3(" + varGrain + "), 0.0, 1.0), (" + col + ").a);");

        ctx.setPinExpression(getId(), "out", varOut);
        ctx.setPinExpression(getId(), "noise", varGrain + "_raw");
    }

    @Override
    public Node cloneNode(String newId) {
        FilmGrainNode node = new FilmGrainNode(newId);
        NodeGlslUtil.copyTargetAndSpace(this, node);
        return node;
    }
}
