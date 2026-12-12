package com.ambiantica.nodes.impl;

import com.ambiantica.core.compiler.CompilerContext;
import com.ambiantica.core.graph.Node;
import com.ambiantica.core.graph.NodeCategory;
import com.ambiantica.core.graph.PinType;

import java.util.List;

/**
 * Miniature Tilt-Shift diorama lens blur focusing along a configurable screen strip
 * with subtle toy-world vibrancy outside focus.
 */
public class TiltShiftNode extends Node {

    public TiltShiftNode(String id) {
        super(id, "post_tilt_shift", "Tilt-Shift Miniature", NodeCategory.POST_PROCESSING);
        addInput("color", "Scene Color", PinType.COLOR, "baseColor");
        addInput("focusCenterY", "Focus Line Y (0..1)", PinType.FLOAT, "0.52").withRange(0.05f, 0.95f, 0.02f);
        addInput("bandWidth", "Sharp Band Width", PinType.FLOAT, "0.22").withRange(0.04f, 0.65f, 0.02f);
        addInput("blurStrength", "Blur Radius (px)", PinType.FLOAT, "3.5").withRange(0.0f, 10.0f, 0.25f);
        addInput("angleDeg", "Plane Angle (Deg)", PinType.FLOAT, "0.0").withRange(-45.0f, 45.0f, 1.0f);
        addInput("saturationBoost", "Toy Color Boost", PinType.FLOAT, "1.18").withRange(0.5f, 2.0f, 0.05f);
        addInput("mask", "Mask / Mix (0..1)", PinType.FLOAT, "1.0").withRange(0.0f, 1.0f, 0.05f);

        addOutput("out", "Result", PinType.COLOR);
        addOutput("tiltBlurMask", "Blur Mask (0..1)", PinType.FLOAT);
        setProperty(NodeGlslUtil.TARGET_PROP_KEY, "NO_HAND");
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
    public boolean requiresIsolatedPass() {
        return true;
    }

    @Override
    public void compile(CompilerContext ctx) {
        NodeGlslUtil.PostTarget target = NodeGlslUtil.getPostTarget(this);
        NodeGlslUtil.CoordSpace space = NodeGlslUtil.getCoordSpace(this);
        NodeGlslUtil.TargetBinding tb = NodeGlslUtil.requirePostTarget(ctx, target, "rawDepth", "uv");
        boolean isWorld = space == NodeGlslUtil.CoordSpace.WORLD;
        if (isWorld) {
            NodeGlslUtil.requireWorldSpaceHelpers(ctx);
        }

        String col = ctx.getInputExpression(this, "color");
        String cy = ctx.getInputExpression(this, "focusCenterY");
        String bw = ctx.getInputExpression(this, "bandWidth");
        String br = ctx.getInputExpression(this, "blurStrength");
        String ang = ctx.getInputExpression(this, "angleDeg");
        String sat = ctx.getInputExpression(this, "saturationBoost");
        String mask = ctx.getInputExpression(this, "mask");

        String idSan = getId().replace("-", "_");
        String vUserM = "tsh_um_" + idSan;
        String vMask = "tsh_m_" + idSan;
        String vRaw = "tsh_raw_" + idSan;
        String vOut = "res_tsh_" + idSan;

        ctx.addStatement("float " + vUserM + " = clamp(" + mask + ", 0.0, 1.0);");
        ctx.addStatement("float " + vMask + " = 0.0;");

        String matchFn = target == NodeGlslUtil.PostTarget.ALL ? null : tb.matchFnName();
        String fnName = "evalTiltShift" + tb.fnSuffix() + (isWorld ? "World" : "");
        ctx.requireFunction(buildTiltShiftFn(fnName, matchFn, isWorld));

        if (matchFn == null) {
            ctx.addStatement("vec4 " + vRaw + " = " + fnName + "(colortex0, uv, " + col + ", " + cy + ", " + bw + ", "
                    + br + ", " + ang + ", " + sat + ", " + vMask + ");");
        } else {
            ctx.addStatement("vec4 " + vRaw + " = " + fnName + "(colortex0, uv, " + col + ", " + cy + ", " + bw + ", "
                    + br + ", " + ang + ", " + sat + ", " + tb.modeCode() + ", " + vMask + ");");
        }

        ctx.addStatement(vMask + " *= " + vUserM + ";");
        ctx.addStatement("vec4 " + vOut + " = vec4(mix((" + col + ").rgb, " + vRaw + ".rgb, " + vUserM + "), (" + col + ").a);");

        ctx.setPinExpression(getId(), "out", vOut);
        ctx.setPinExpression(getId(), "tiltBlurMask", vMask);
    }

    private static String buildTiltShiftFn(String fnName, String matchFn, boolean isWorld) {
        String targetParam = matchFn != null ? ", int targetMode" : "";
        String centerGuard = matchFn != null
                ? "if (!" + matchFn + "(coord, targetMode)) { outMask = 0.0; return baseCol; }"
                : "";
        String maskBlock = isWorld
                ? """
                  float _d = texture2D(depthtex0, coord).r;
                  vec3 _feet = (_d < 0.999995) ? ambWsFeetPos(coord, _d) : normalize(mat3(gbufferModelViewInverse) * ambWsViewPos(coord, 0.9999)) * 48.0;
                  float rad = angleDeg * 0.01745329;
                  float planePos = _feet.y * cos(rad) - (_feet.x * sin(rad));
                  float rotY = abs(planePos - (centerY - 0.5) * 18.0) / 18.0;
                  """
                : """
                  float rad = angleDeg * 0.01745329;
                  float sn = sin(rad), cs = cos(rad);
                  vec2 dc = coord - vec2(0.5, centerY);
                  float rotY = abs(-dc.x * sn + dc.y * cs);
                  """;
        String pxExpr = isWorld
                ? "vec2 px = vec2(1.0 / max(viewWidth, 1.0), 1.0 / max(viewHeight, 1.0)) * (mask * maxBlurPx * ambWsDistScale(_d, 8.0, 0.2, 2.0));"
                : "vec2 px = vec2(1.0 / max(viewWidth, 1.0), 1.0 / max(viewHeight, 1.0)) * (mask * maxBlurPx);";
        String tapGuard = matchFn != null
                ? "if (!" + matchFn + "(suv, targetMode)) continue;\n        "
                : "";
        return """
                vec4 %s(sampler2D tex, vec2 coord, vec4 baseCol, float centerY, float bandW,
                        float maxBlurPx, float angleDeg, float satBoost%s, out float outMask) {
                    %s
                    %s
                    float hw = max(bandW, 0.02) * 0.5;
                    float mask = smoothstep(hw, hw + 0.28, rotY);
                    outMask = mask;
                    if (maxBlurPx <= 0.02 || mask <= 0.01) {
                        return baseCol;
                    }
                    %s
                    vec3 acc = baseCol.rgb * 2.0;
                    float wSum = 2.0;
                    for (int i = 0; i < 8; i++) {
                        float a = float(i) * 0.78539816;
                        vec2 suv = clamp(coord + vec2(cos(a), sin(a)) * px, vec2(0.001), vec2(0.999));
                        %sacc += texture2D(tex, suv).rgb;
                        wSum += 1.0;
                    }
                    vec3 rgb = acc / wSum;
                    float luma = dot(rgb, vec3(0.2126, 0.7152, 0.0722));
                    rgb = mix(vec3(luma), rgb, satBoost);
                    return vec4(max(rgb, vec3(0.0)), baseCol.a);
                }
                """.formatted(fnName, targetParam, centerGuard, maskBlock, pxExpr, tapGuard);
    }

    @Override
    public Node cloneNode(String newId) {
        TiltShiftNode node = new TiltShiftNode(newId);
        NodeGlslUtil.copyTargetAndSpace(this, node);
        return node;
    }
}
