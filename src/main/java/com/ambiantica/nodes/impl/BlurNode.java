package com.ambiantica.nodes.impl;

import com.ambiantica.core.compiler.CompilerContext;
import com.ambiantica.core.compiler.ShaderFeature;
import com.ambiantica.core.graph.Node;
import com.ambiantica.core.graph.NodeCategory;
import com.ambiantica.core.graph.PinType;

import java.util.List;

/**
 * General-purpose Blur node supporting screen-space Gaussian, Radial/Zoom, Directional motion,
 * peripheral Edge softness, edge-preserving Surface Blur, and 3D Retro Surface texture filtering
 * (N64/PS2-style blurry block/water/entity textures).
 */
public class BlurNode extends Node {

    public enum Mode {
        GAUSSIAN("Gaussian Soft"),
        RADIAL("Radial / Zoom"),
        DIRECTIONAL("Directional Motion"),
        EDGE("Edge / Lens Softness"),
        SURFACE("Surface Blur"),
        RETRO_SURFACE("Retro Surface (N64/PS2)");

        private final String label;

        Mode(String label) {
            this.label = label;
        }

        public String getLabel() {
            return label;
        }
    }

    private static final SelectorSpec SPEC = enumSelectorSpec(
            "Blur Mode:", "Change Blur Mode", "mode", Mode.values(), Mode::getLabel);

    public BlurNode(String id) {
        super(id, "post_blur", "Blur Effect", NodeCategory.POST_PROCESSING);
        addInput("color", "Input Color", PinType.COLOR, "baseColor");
        addInput("radius", "Blur Radius (px)", PinType.FLOAT, "6.0").withRange(0.0f, 32.0f, 0.5f);
        addInput("amount", "Mask / Mix (0..1)", PinType.FLOAT, "1.0").withRange(0.0f, 1.0f, 0.05f);
        addInput("angle", "Angle (deg, Dir.)", PinType.FLOAT, "0.0").withRange(0.0f, 360.0f, 5.0f);
        addInput("threshold", "Edge Threshold (Surf.)", PinType.FLOAT, "0.18").withRange(0.01f, 1.0f, 0.02f);

        addOutput("out", "Result", PinType.COLOR);
        setProperty("mode", "GAUSSIAN");
        setProperty(NodeGlslUtil.TARGET_PROP_KEY, "NO_HAND");
        setProperty(NodeGlslUtil.SPACE_PROP_KEY, "SCREEN");
    }

    @Override
    public SelectorSpec getSelectorSpec() {
        return SPEC;
    }

    @Override
    public SelectorSpec getSecondarySelectorSpec() {
        return NodeGlslUtil.TARGET_SELECTOR_SPEC;
    }

    @Override
    public List<SelectorSpec> getExtraSelectorSpecs() {
        return NodeGlslUtil.TARGET_AND_SPACE_SPECS;
    }

    public Mode getMode() {
        String raw = getProperty("mode", "GAUSSIAN");
        for (Mode m : Mode.values()) {
            if (m.name().equalsIgnoreCase(raw)) {
                return m;
            }
        }
        return Mode.GAUSSIAN;
    }

    @Override
    public void compile(CompilerContext ctx) {
        String col = ctx.getInputExpression(this, "color");
        String idSan = getId().replace("-", "_");
        String varOut = "blur_" + idSan;
        NodeGlslUtil.PostTarget target = NodeGlslUtil.getPostTarget(this);

        if (getMode() == Mode.RETRO_SURFACE) {
            int retroMask = switch (target) {
                case ALL -> 1 | 2 | 4 | 8;
                case NO_HAND, WORLD_BLOCKS -> 1 | 2 | 4;
                case SOLID_BLOCKS -> 1 | 4;
                case WATER_ONLY -> 2;
                case HAND_ONLY -> 8;
                case SKY_ONLY -> 0;
            };

            Float radVal = ctx.resolveConstantFloat(this, "radius");
            if (radVal == null) {
                ctx.addWarning("BlurNode Retro Surface 'radius' uses default 6.0 in G-Buffer pass (only Float Constant is supported).");
                radVal = 6.0f;
            }
            Float amtVal = ctx.resolveConstantFloat(this, "amount");
            if (amtVal == null) {
                ctx.addWarning("BlurNode Retro Surface 'amount' uses default 1.0 in G-Buffer pass (only Float Constant is supported).");
                amtVal = 1.0f;
            }
            Float mipVal = ctx.resolveConstantFloat(this, "threshold");
            if (mipVal == null) {
                mipVal = 0.18f;
            }

            if (retroMask != 0) {
                int prevMask = Math.round(NodeGlslUtil.parseFloatSafe(ctx.getWorldSetting("retroMask", "0"), 0.0f));
                int combinedMask = prevMask | retroMask;
                float prevRad = NodeGlslUtil.parseFloatSafe(ctx.getWorldSetting("retroSoftness", "0.0"), 0.0f);
                float prevAmt = NodeGlslUtil.parseFloatSafe(ctx.getWorldSetting("retroAmount", "0.0"), 0.0f);
                float prevMip = NodeGlslUtil.parseFloatSafe(ctx.getWorldSetting("retroMipBias", "0.0"), 0.0f);

                ctx.requireFeature(ShaderFeature.GBUFFERS_TERRAIN);
                if ((combinedMask & 2) != 0) {
                    ctx.requireFeature(ShaderFeature.GBUFFERS_WATER);
                }
                ctx.requireFeature(ShaderFeature.RETRO_SURFACE_FILTER);
                ctx.setWorldSetting("retroMask", String.valueOf(combinedMask));
                ctx.setWorldSetting("retroSoftness", String.valueOf(Math.max(prevRad, Math.max(0.0f, radVal))));
                ctx.setWorldSetting("retroAmount", String.valueOf(Math.max(prevAmt, Math.max(0.0f, Math.min(1.0f, amtVal)))));
                ctx.setWorldSetting("retroMipBias", String.valueOf(Math.max(prevMip, Math.max(0.0f, Math.min(1.0f, mipVal)))));
            }

            ctx.addStatement("vec4 " + varOut + " = " + col + ";");
            ctx.setPinExpression(getId(), "out", varOut);
            return;
        }

        String radius = ctx.getInputExpression(this, "radius");
        String amount = ctx.getInputExpression(this, "amount");
        String angle = ctx.getInputExpression(this, "angle");
        String threshold = ctx.getInputExpression(this, "threshold");

        int modeCode = switch (getMode()) {
            case RADIAL -> 1;
            case DIRECTIONAL -> 2;
            case EDGE -> 3;
            case SURFACE -> 4;
            case GAUSSIAN, RETRO_SURFACE -> 0;
        };

        ctx.requireFunction(NodeGlslUtil.linearizeDepthFn("ambBlurLinDepth"));

        NodeGlslUtil.CoordSpace space = NodeGlslUtil.getCoordSpace(this);
        NodeGlslUtil.TargetBinding tb = NodeGlslUtil.requirePostTarget(ctx, target, "rawDepth", "uv");
        boolean isWorld = space == NodeGlslUtil.CoordSpace.WORLD;
        if (isWorld) {
            NodeGlslUtil.requireWorldSpaceHelpers(ctx);
        }

        if (target == NodeGlslUtil.PostTarget.ALL) {
            String fnName = isWorld ? "applyPostBlurWorld" : "applyPostBlur";
            ctx.requireFunction(buildBlurGlslFn(fnName, null, isWorld));
            ctx.addStatement("vec4 " + varOut + " = " + fnName + "(colortex0, uv, " + col + ", "
                    + radius + ", " + amount + ", " + angle + ", " + threshold + ", " + modeCode + ");");
        } else {
            String fnName = "applyPostBlur" + tb.fnSuffix() + (isWorld ? "World" : "");
            ctx.requireFunction(buildBlurGlslFn(fnName, tb.matchFnName(), isWorld));
            ctx.addStatement("vec4 " + varOut + " = " + fnName + "(colortex0, uv, " + col + ", "
                    + radius + ", " + amount + ", " + angle + ", " + threshold + ", "
                    + tb.modeCode() + ", " + modeCode + ");");
        }
        ctx.setPinExpression(getId(), "out", varOut);
    }

    private static String buildBlurGlslFn(String fnName, String matchFn, boolean isWorld) {
        boolean hasTarget = matchFn != null;
        String targetParam = hasTarget ? ", int targetMode" : "";
        String centerGuard = hasTarget
                ? "if (!" + matchFn + "(coord, targetMode)) return baseCol;"
                : "";
        String sampleGuard = hasTarget
                ? "if (!" + matchFn + "(suv, targetMode)) continue;"
                : "";
        String radScaleLine = isWorld
                ? "float _dBlur = texture2D(depthtex0, coord).r;\n    float rad = max(radiusPx, 0.0) * amt * ambWsDistScale(_dBlur, 6.0, 0.15, 2.5);"
                : "float rad = max(radiusPx, 0.0) * amt;";
        String dirVecLine = isWorld
                ? "vec3 _wDir = vec3(cos(a), 0.0, sin(a));\n        vec2 _vDir = (mat3(gbufferModelView) * _wDir).xy;\n        vec2 stepVec = (dot(_vDir, _vDir) > 1e-5 ? normalize(_vDir) : vec2(cos(a), sin(a))) * texel * rad;"
                : "vec2 stepVec = vec2(cos(a), sin(a)) * texel * rad;";
        return """
                vec4 %s(sampler2D tex, vec2 coord, vec4 baseCol, float radiusPx, float amount, float angleDeg, float threshold%s, int mode) {
                    %s
                    float amt = clamp(amount, 0.0, 1.0);
                    %s
                    if (rad <= 0.01) return baseCol;
                    vec2 texel = vec2(1.0 / max(viewWidth, 1.0), 1.0 / max(viewHeight, 1.0));
                    if (mode == 1) {
                        vec2 toCenter = coord - vec2(0.5);
                        float span = clamp(rad * 0.0035, 0.0, 0.35);
                        vec3 sum = baseCol.rgb;
                        float wSum = 1.0;
                        for (int i = 1; i <= 9; i++) {
                            float t = float(i) / 9.0;
                            float w = 1.0 - t * 0.55;
                            vec2 suv = clamp(coord - toCenter * (t * span), vec2(0.001), vec2(0.999));
                            %s
                            sum += texture2D(tex, suv).rgb * w;
                            wSum += w;
                        }
                        return vec4(sum / wSum, baseCol.a);
                    } else if (mode == 2) {
                        float a = angleDeg * 0.017453292;
                        %s
                        vec3 sum = baseCol.rgb;
                        float wSum = 1.0;
                        for (int i = -5; i <= 5; i++) {
                            if (i == 0) continue;
                            float t = float(i) / 5.0;
                            float w = exp(-1.5 * t * t);
                            vec2 suv = clamp(coord + stepVec * t, vec2(0.001), vec2(0.999));
                            %s
                            sum += texture2D(tex, suv).rgb * w;
                            wSum += w;
                        }
                        return vec4(sum / wSum, baseCol.a);
                    } else if (mode == 4) {
                        vec2 scale = texel * min(rad, 22.0);
                        float th = clamp(threshold, 0.01, 1.0);
                        float centerD = texture2D(depthtex0, coord).r;
                        bool centerSky = centerD >= 0.999995;
                        float centerLin = ambBlurLinDepth(centerD);
                        float depthTol = max(0.5, centerLin * 0.10) * (0.35 + th * 2.0);
                        float colorDenom = max(2.0 * th * th * 0.35, 0.0002);
                        vec3 sum = baseCol.rgb * 1.25;
                        float wSum = 1.25;
                        for (int i = 0; i < 20; i++) {
                            float rNorm = sqrt((float(i) + 0.5) / 20.0);
                            float theta = float(i) * 2.3999632 + 0.35;
                            vec2 suv = clamp(coord + vec2(cos(theta), sin(theta)) * (rNorm * scale), vec2(0.001), vec2(0.999));
                            %s
                            float nD = texture2D(depthtex0, suv).r;
                            bool nSky = nD >= 0.999995;
                            if (nSky != centerSky) continue;
                            vec3 sc = texture2D(tex, suv).rgb;
                            float wSpatial = exp(-2.0 * rNorm * rNorm);
                            vec3 dc = sc - baseCol.rgb;
                            float wColor = exp(-dot(dc, dc) / colorDenom);
                            float dd = abs(ambBlurLinDepth(nD) - centerLin) / depthTol;
                            float wDepth = centerSky ? 1.0 : exp(-2.0 * dd * dd);
                            float w = wSpatial * wColor * wDepth;
                            sum += sc * w;
                            wSum += w;
                        }
                        return vec4(sum / wSum, baseCol.a);
                    }
                    float diskRad = (mode == 3) ? rad * smoothstep(0.20, 1.05, length(coord - vec2(0.5)) * 1.41421356) : rad;
                    if (diskRad <= 0.01) return baseCol;
                    vec2 scale = texel * diskRad;
                    vec3 sum = baseCol.rgb * 1.2;
                    float wSum = 1.2;
                    for (int i = 0; i < 12; i++) {
                        float rNorm = sqrt((float(i) + 0.5) / 12.0);
                        float theta = float(i) * 2.3999632 + 0.35;
                        float w = exp(-2.0 * rNorm * rNorm);
                        vec2 suv = clamp(coord + vec2(cos(theta), sin(theta)) * (rNorm * scale), vec2(0.001), vec2(0.999));
                        %s
                        sum += texture2D(tex, suv).rgb * w;
                        wSum += w;
                    }
                    return vec4(sum / wSum, baseCol.a);
                }
                """.formatted(fnName, targetParam, centerGuard, radScaleLine, sampleGuard, dirVecLine, sampleGuard, sampleGuard, sampleGuard);
    }

    @Override
    public boolean requiresIsolatedPass() {
        return getMode() != Mode.RETRO_SURFACE;
    }

    @Override
    public Node cloneNode(String newId) {
        BlurNode node = new BlurNode(newId);
        node.setProperty("mode", getProperty("mode", "GAUSSIAN"));
        NodeGlslUtil.copyTargetAndSpace(this, node);
        return node;
    }
}
