package com.ambiantica.nodes.impl;

import com.ambiantica.core.compiler.CompilerContext;
import com.ambiantica.core.graph.Node;
import com.ambiantica.core.graph.NodeCategory;
import com.ambiantica.core.graph.PinType;

import java.util.List;

/**
 * Animated Glitch / VHS tape distortion pass with horizontal tracking slices, chroma tear,
 * and tape snow noise, completely bypassed when Mix / Mask is 0.
 */
public class GlitchVhsNode extends Node {

    public GlitchVhsNode(String id) {
        super(id, "post_glitch_vhs", "Glitch & VHS Tear", NodeCategory.POST_PROCESSING);
        addInput("color", "Scene Color", PinType.COLOR, "baseColor");
        addInput("amount", "Mask / Mix (0..1)", PinType.FLOAT, "0.65").withRange(0.0f, 1.0f, 0.02f);
        addInput("glitchIntensity", "Tear Strength", PinType.FLOAT, "0.45").withRange(0.0f, 2.0f, 0.05f);
        addInput("blockTear", "Slice Frequency", PinType.FLOAT, "0.35").withRange(0.0f, 1.0f, 0.02f);
        addInput("chromaSplit", "VHS Chroma Offset", PinType.FLOAT, "0.010").withRange(0.0f, 0.06f, 0.001f);
        addInput("speed", "Glitch Speed", PinType.FLOAT, "4.0").withRange(0.0f, 15.0f, 0.2f);

        addOutput("out", "Result", PinType.COLOR);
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
        ctx.requireFunction("""
                float vhsHash(vec2 p) {
                    p = fract(p * vec2(234.34, 435.345));
                    p += dot(p, p + 34.23);
                    return fract(p.x * p.y);
                }
                """);

        NodeGlslUtil.PostTarget target = NodeGlslUtil.getPostTarget(this);
        NodeGlslUtil.CoordSpace space = NodeGlslUtil.getCoordSpace(this);
        NodeGlslUtil.TargetBinding tb = NodeGlslUtil.requirePostTarget(ctx, target, "rawDepth", "uv");
        boolean isWorld = space == NodeGlslUtil.CoordSpace.WORLD;
        if (isWorld) {
            NodeGlslUtil.requireWorldSpaceHelpers(ctx);
        }

        String col = ctx.getInputExpression(this, "color");
        String amt = ctx.getInputExpression(this, "amount");
        String tear = ctx.getInputExpression(this, "glitchIntensity");
        String blk = ctx.getInputExpression(this, "blockTear");
        String chr = ctx.getInputExpression(this, "chromaSplit");
        String spd = ctx.getInputExpression(this, "speed");

        String idSan = getId().replace("-", "_");
        String vOut = "vhs_" + idSan;

        String matchFn = target == NodeGlslUtil.PostTarget.ALL ? null : tb.matchFnName();
        String fnName = "evalGlitchVhs" + tb.fnSuffix() + (isWorld ? "World" : "");
        ctx.requireFunction(buildGlitchFn(fnName, matchFn, isWorld));

        if (matchFn == null) {
            ctx.addStatement("vec4 " + vOut + " = " + fnName + "(colortex0, uv, " + col + ", " + amt + ", "
                    + tear + ", " + blk + ", " + chr + ", " + spd + ");");
        } else {
            ctx.addStatement("vec4 " + vOut + " = " + fnName + "(colortex0, uv, " + col + ", " + amt + ", "
                    + tear + ", " + blk + ", " + chr + ", " + spd + ", " + tb.modeCode() + ");");
        }
        ctx.setPinExpression(getId(), "out", vOut);
    }

    private static String buildGlitchFn(String fnName, String matchFn, boolean isWorld) {
        String targetParam = matchFn != null ? ", int targetMode" : "";
        String centerGuard = matchFn != null
                ? "if (amt <= 0.002 || !" + matchFn + "(coord, targetMode)) return baseCol;"
                : "if (amt <= 0.002) return baseCol;";
        String patSetup = isWorld
                ? """
                  float _d = texture2D(depthtex0, coord).r;
                  vec2 wUv = ambWsTriplanarUv(coord, _d);
                  float dScale = ambWsDistScale(_d, 6.0, 0.2, 2.0);
                  float band = floor(wUv.y * 6.0);
                  float jitterWave = sin(wUv.y * 28.0 + frameTimeCounter * 45.0) * 0.0012 * tearStr * dScale;
                  float shiftScale = dScale;
                  vec2 snowPos = floor(wUv * 32.0);
                  """
                : """
                  float band = floor(coord.y * 28.0);
                  float jitterWave = sin(coord.y * 140.0 + frameTimeCounter * 45.0) * 0.0012 * tearStr;
                  float shiftScale = 1.0;
                  vec2 snowPos = coord * 240.0;
                  """;
        String sampleCode = matchFn != null
                ? """
                  vec2 suv = %s(cand, targetMode) ? cand : coord;
                  vec3 cG = (suv == coord) ? baseCol.rgb : texture2D(tex, suv).rgb;
                  vec2 uR = clamp(suv + vec2(sep, 0.0), vec2(0.001), vec2(0.999));
                  vec2 uB = clamp(suv - vec2(sep, 0.0), vec2(0.001), vec2(0.999));
                  float r = %s(uR, targetMode) ? texture2D(tex, uR).r : cG.r;
                  float b = %s(uB, targetMode) ? texture2D(tex, uB).b : cG.b;
                  float g = cG.g;
                  """.formatted(matchFn, matchFn, matchFn)
                : """
                  float r = texture2D(tex, clamp(cand + vec2(sep, 0.0), vec2(0.001), vec2(0.999))).r;
                  float g = texture2D(tex, cand).g;
                  float b = texture2D(tex, clamp(cand - vec2(sep, 0.0), vec2(0.001), vec2(0.999))).b;
                  """;
        return """
                vec4 %s(sampler2D tex, vec2 coord, vec4 baseCol, float amount, float tearStr,
                        float blockFreq, float chroma, float speed%s) {
                    float amt = clamp(amount, 0.0, 1.0);
                    %s

                    float qt = floor(frameTimeCounter * max(speed, 0.5) * 4.0);
                    %s
                    float hBand = vhsHash(vec2(band, qt));
                    float trigger = step(1.0 - clamp(blockFreq, 0.0, 1.0) * 0.55, hBand);
                    float shiftX = (vhsHash(vec2(band + 13.0, qt)) - 0.5) * 0.08 * tearStr * trigger * shiftScale;
                    vec2 cand = clamp(coord + vec2(shiftX + jitterWave, 0.0), vec2(0.001), vec2(0.999));
                    float sep = chroma * (0.5 + trigger * 1.8) * shiftScale;
                    %s
                    float snow = (vhsHash(snowPos + qt) - 0.5) * 0.08 * tearStr;
                    vec3 vhsRgb = clamp(vec3(r, g, b) + vec3(snow), 0.0, 1.0);
                    return vec4(mix(baseCol.rgb, vhsRgb, amt), baseCol.a);
                }
                """.formatted(fnName, targetParam, centerGuard, patSetup, sampleCode);
    }

    @Override
    public Node cloneNode(String newId) {
        GlitchVhsNode node = new GlitchVhsNode(newId);
        NodeGlslUtil.copyTargetAndSpace(this, node);
        return node;
    }
}
