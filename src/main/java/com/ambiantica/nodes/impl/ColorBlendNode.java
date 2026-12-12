package com.ambiantica.nodes.impl;

import com.ambiantica.core.compiler.CompilerContext;
import com.ambiantica.core.graph.Node;
import com.ambiantica.core.graph.NodeCategory;
import com.ambiantica.core.graph.PinType;

/**
 * Professional color blending modes (Multiply, Screen, Overlay, Soft Light, Add)
 * with opacity slider.
 */
public class ColorBlendNode extends Node {

    public ColorBlendNode(String id) {
        super(id, "color_blend", "Color Blend Modes", NodeCategory.COLOR);
        addInput("base", "Base Color", PinType.COLOR, "baseColor");
        addInput("blend", "Blend Color", PinType.COLOR, "vec4(1.0, 1.0, 1.0, 1.0)");
        addInput("opacity", "Opacity (0..1)", PinType.FLOAT, "1.0").withRange(0.0f, 1.0f, 0.02f);

        addOutput("out", "Result (Overlay)", PinType.COLOR);
        addOutput("multiply", "Multiply", PinType.COLOR);
        addOutput("screen", "Screen", PinType.COLOR);
        addOutput("overlay", "Overlay", PinType.COLOR);
        addOutput("softLight", "Soft Light", PinType.COLOR);
        addOutput("add", "Linear Add", PinType.COLOR);
        setProperty(NodeGlslUtil.TARGET_PROP_KEY, "ALL");
    }

    @Override
    public SelectorSpec getSecondarySelectorSpec() {
        return NodeGlslUtil.TARGET_SELECTOR_SPEC;
    }

    @Override
    public void compile(CompilerContext ctx) {
        String base = ctx.getInputExpression(this, "base");
        String blend = ctx.getInputExpression(this, "blend");
        String opacity = ctx.getInputExpression(this, "opacity");

        NodeGlslUtil.PostTarget target = NodeGlslUtil.getPostTarget(this);
        NodeGlslUtil.TargetBinding tb = NodeGlslUtil.requirePostTarget(ctx, target, "rawDepth", "uv");
        String effOpacity = (target == NodeGlslUtil.PostTarget.ALL)
                ? opacity
                : "((" + opacity + ") * " + tb.centerMaskExpr() + ")";

        ctx.requireFunction("""
                vec3 blendMultiply(vec3 base, vec3 blend) {
                    return base * blend;
                }
                vec3 blendScreen(vec3 base, vec3 blend) {
                    return 1.0 - (1.0 - base) * (1.0 - blend);
                }
                vec3 blendOverlay(vec3 base, vec3 blend) {
                    return mix(2.0 * base * blend, 1.0 - 2.0 * (1.0 - base) * (1.0 - blend), step(vec3(0.5), base));
                }
                vec3 blendSoftLight(vec3 base, vec3 blend) {
                    return mix(2.0 * base * blend + base * base * (1.0 - 2.0 * blend),
                               sqrt(max(base, 0.0)) * (2.0 * blend - 1.0) + 2.0 * base * (1.0 - blend),
                               step(vec3(0.5), blend));
                }
                """);

        String idSan = getId().replace("-", "_");
        String varOp = "b_op_" + idSan;
        String varMul = "b_mul_" + idSan;
        String varScr = "b_scr_" + idSan;
        String varOvr = "b_ovr_" + idSan;
        String varSft = "b_sft_" + idSan;
        String varAdd = "b_add_" + idSan;

        ctx.addStatement("float " + varOp + " = " + effOpacity + ";");
        ctx.addStatement("vec3 " + varMul + " = mix((" + base + ").rgb, blendMultiply((" + base + ").rgb, (" + blend + ").rgb), " + varOp + ");");
        ctx.addStatement("vec3 " + varScr + " = mix((" + base + ").rgb, blendScreen((" + base + ").rgb, (" + blend + ").rgb), " + varOp + ");");
        ctx.addStatement("vec3 " + varOvr + " = mix((" + base + ").rgb, blendOverlay((" + base + ").rgb, (" + blend + ").rgb), " + varOp + ");");
        ctx.addStatement("vec3 " + varSft + " = mix((" + base + ").rgb, blendSoftLight((" + base + ").rgb, (" + blend + ").rgb), " + varOp + ");");
        ctx.addStatement("vec3 " + varAdd + " = mix((" + base + ").rgb, (" + base + ").rgb + (" + blend + ").rgb, " + varOp + ");");

        ctx.setPinExpression(getId(), "out", "vec4(" + varOvr + ", (" + base + ").a)");
        ctx.setPinExpression(getId(), "multiply", "vec4(" + varMul + ", (" + base + ").a)");
        ctx.setPinExpression(getId(), "screen", "vec4(" + varScr + ", (" + base + ").a)");
        ctx.setPinExpression(getId(), "overlay", "vec4(" + varOvr + ", (" + base + ").a)");
        ctx.setPinExpression(getId(), "softLight", "vec4(" + varSft + ", (" + base + ").a)");
        ctx.setPinExpression(getId(), "add", "vec4(max(" + varAdd + ", vec3(0.0)), (" + base + ").a)");
    }

    @Override
    public Node cloneNode(String newId) {
        ColorBlendNode node = new ColorBlendNode(newId);
        NodeGlslUtil.copyPostTarget(this, node);
        return node;
    }
}
