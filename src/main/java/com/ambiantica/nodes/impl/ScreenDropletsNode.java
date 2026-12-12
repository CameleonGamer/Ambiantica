package com.ambiantica.nodes.impl;

import com.ambiantica.core.compiler.CompilerContext;
import com.ambiantica.core.graph.Node;
import com.ambiantica.core.graph.NodeCategory;
import com.ambiantica.core.graph.PinType;

import java.util.List;

/**
 * Screen-space lens rain droplets with refractive background bending, sliding gravity trails,
 * rim highlights, and automatic outdoor/roof skylight & underwater awareness.
 */
public class ScreenDropletsNode extends Node {

    public enum Mode {
        OUTDOOR_RAIN("Outdoor Rain (Auto)"),
        RAIN_ALWAYS("All Rain (Ignore Roof)"),
        ALWAYS("Always Active");

        private final String label;

        Mode(String label) {
            this.label = label;
        }

        public String getLabel() {
            return label;
        }
    }

    private static final SelectorSpec SPEC = enumSelectorSpec(
            "Droplets Trigger:", "Change Droplets Mode", "mode", Mode.values(), Mode::getLabel);

    public ScreenDropletsNode(String id) {
        super(id, "post_screen_droplets", "Screen Rain Droplets", NodeCategory.POST_PROCESSING);
        setProperty("mode", "OUTDOOR_RAIN");
        addInput("color", "Input Color", PinType.COLOR, "baseColor");
        addInput("dropScale", "Droplet Density", PinType.FLOAT, "6.5").withRange(2.0f, 18.0f, 0.5f);
        addInput("refraction", "Refraction Strength", PinType.FLOAT, "0.045").withRange(0.0f, 0.15f, 0.005f);
        addInput("slideSpeed", "Slide Speed", PinType.FLOAT, "1.0").withRange(0.0f, 3.0f, 0.1f);
        addInput("glint", "Droplet Highlight", PinType.FLOAT, "0.35").withRange(0.0f, 1.0f, 0.05f);
        addInput("amount", "Mask / Mix (0..1)", PinType.FLOAT, "1.0").withRange(0.0f, 1.0f, 0.05f);

        addOutput("out", "Result", PinType.COLOR);
        addOutput("dropMask", "Droplet Mask (0..1)", PinType.FLOAT);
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
        String raw = getProperty("mode", "OUTDOOR_RAIN");
        for (Mode m : Mode.values()) {
            if (m.name().equalsIgnoreCase(raw)) {
                return m;
            }
        }
        return Mode.OUTDOOR_RAIN;
    }

    @Override
    public void compile(CompilerContext ctx) {
        ctx.requireUniform("uniform int isEyeInWater;");
        ctx.requireUniform("uniform ivec2 eyeBrightness;");
        ctx.requireUniform("uniform bool hasSkylight;");
        ctx.requireUniform("uniform float ambDropSkyVis;");
        ctx.registerCustomFloatUniform("ambDropSkyVis", "smooth(if(eyeBrightness.y >= 238, 1.0, 0.0), 3.5, 1.2)");

        String col = ctx.getInputExpression(this, "color");
        String dropScale = ctx.getInputExpression(this, "dropScale");
        String refraction = ctx.getInputExpression(this, "refraction");
        String slideSpeed = ctx.getInputExpression(this, "slideSpeed");
        String glint = ctx.getInputExpression(this, "glint");
        String amount = ctx.getInputExpression(this, "amount");

        int modeCode = switch (getMode()) {
            case RAIN_ALWAYS -> 1;
            case ALWAYS -> 2;
            case OUTDOOR_RAIN -> 0;
        };

        ctx.requireFunction("""
                vec2 dropletHash22(vec2 p) {
                    vec3 p3 = fract(vec3(p.xyx) * vec3(123.34, 345.45, 653.21));
                    p3 += dot(p3, p3.yzx + 34.34);
                    return fract((p3.xx + p3.yz) * p3.zy);
                }
                vec3 sampleDropletLayer(vec2 aspectUv, float t, float scale) {
                    vec2 grid = vec2(max(scale, 1.0) * 1.35, max(scale, 1.0));
                    vec2 st = aspectUv * grid;
                    st.y += t * 0.35;
                    vec2 id = floor(st);
                    vec2 f = fract(st) - 0.5;
                    vec2 rnd = dropletHash22(id);

                    float slidePhase = t * (0.45 + rnd.y * 0.55) + rnd.x * 6.2831;
                    float yOff = -0.34 * sin(slidePhase + sin(slidePhase + sin(slidePhase) * 0.5));
                    float xOff = (rnd.x - 0.5) * 0.52 + sin(st.y * 1.5 + rnd.y * 6.28) * 0.10 * (1.0 - rnd.x);

                    vec2 dropPos = vec2(xOff, yOff);
                    vec2 d = f - dropPos;
                    d.x *= 1.35;
                    float r = length(d);
                    float radius = mix(0.10, 0.21, rnd.y);
                    float mask = smoothstep(radius, radius * 0.42, r);
                    float trailDist = length(vec2(d.x * 1.3, max(0.0, dropPos.y - f.y) * 0.18));
                    float trail = smoothstep(radius * 0.52, radius * 0.14, trailDist)
                                * smoothstep(dropPos.y, dropPos.y + 0.55, f.y)
                                * (1.0 - smoothstep(0.3, 0.9, fract(st.y * 3.0 + rnd.x))) * 0.45;
                    float finalMask = clamp(max(mask, trail), 0.0, 1.0);
                    vec2 normal = (mask > 0.01) ? (d / max(radius, 0.001)) * mask : vec2(0.0);
                    return vec3(normal, finalMask);
                }
                vec3 evalScreenDropletField(vec2 coord, float dropScale, float slideSpeed, float amount, int mode) {
                    float amt = clamp(amount, 0.0, 1.0);
                    float notUw = (isEyeInWater == 0) ? 1.0 : 0.0;
                    float active = amt;
                    if (mode == 0) {
                        // Only direct open sky (eyeBrightness.y == 240); roofs/windows attenuate skylight to <= 224.
                        float skyVis = hasSkylight ? clamp(ambDropSkyVis, 0.0, 1.0) : 0.0;
                        active = smoothstep(0.02, 0.75, rainStrength) * skyVis * notUw * amt;
                    } else if (mode == 1) {
                        active = smoothstep(0.02, 0.75, rainStrength) * notUw * amt;
                    }
                    if (active <= 0.002) return vec3(0.0);

                    float aspect = viewWidth / max(viewHeight, 1.0);
                    vec2 aspectUv = (coord - vec2(0.5)) * vec2(aspect, 1.0);
                    float t = frameTimeCounter * max(slideSpeed, 0.0);
                    vec3 d1 = sampleDropletLayer(aspectUv, t, dropScale);
                    vec3 d2 = sampleDropletLayer(aspectUv + vec2(3.71, 1.93), t * 0.65, dropScale * 1.65) * vec3(0.65, 0.65, 0.75);
                    vec2 combN = d1.xy + d2.xy;
                    float combMask = clamp(max(d1.z, d2.z) * active, 0.0, 1.0);
                    return vec3(combN * active, combMask);
                }
                """);

        NodeGlslUtil.PostTarget target = NodeGlslUtil.getPostTarget(this);
        NodeGlslUtil.CoordSpace space = NodeGlslUtil.getCoordSpace(this);
        NodeGlslUtil.TargetBinding tb = NodeGlslUtil.requirePostTarget(ctx, target, "rawDepth", "uv");
        boolean isWorld = space == NodeGlslUtil.CoordSpace.WORLD;
        if (isWorld) {
            NodeGlslUtil.requireWorldSpaceHelpers(ctx);
        }
        String effAmount = NodeGlslUtil.combinedMaskExpr(amount, tb);

        String idSan = getId().replace("-", "_");
        String varField = "drop_fld_" + idSan;
        String varOut = "res_drop_" + idSan;

        if (isWorld) {
            ctx.requireFunction("""
                    vec3 evalScreenDropletFieldWorld(vec2 coord, float dropScale, float slideSpeed, float amount, int mode) {
                        float amt = clamp(amount, 0.0, 1.0);
                        float notUw = (isEyeInWater == 0) ? 1.0 : 0.0;
                        float active = amt;
                        if (mode == 0) {
                            float skyVis = hasSkylight ? clamp(ambDropSkyVis, 0.0, 1.0) : 0.0;
                            active = smoothstep(0.02, 0.75, rainStrength) * skyVis * notUw * amt;
                        } else if (mode == 1) {
                            active = smoothstep(0.02, 0.75, rainStrength) * notUw * amt;
                        }
                        if (active <= 0.002) return vec3(0.0);

                        float _d = texture2D(depthtex0, coord).r;
                        vec2 worldUv = ambWsTriplanarUv(coord, _d) * 0.28;
                        float t = frameTimeCounter * max(slideSpeed, 0.0);
                        vec3 d1 = sampleDropletLayer(worldUv, t, dropScale);
                        vec3 d2 = sampleDropletLayer(worldUv + vec2(3.71, 1.93), t * 0.65, dropScale * 1.65) * vec3(0.65, 0.65, 0.75);
                        vec2 combN = (d1.xy + d2.xy) * ambWsDistScale(_d, 6.0, 0.2, 2.0);
                        float combMask = clamp(max(d1.z, d2.z) * active, 0.0, 1.0);
                        return vec3(combN * active, combMask);
                    }
                    """);
            ctx.addStatement("vec3 " + varField + " = evalScreenDropletFieldWorld(uv, " + dropScale + ", " + slideSpeed + ", " + effAmount + ", " + modeCode + ");");
        } else {
            ctx.addStatement("vec3 " + varField + " = evalScreenDropletField(uv, " + dropScale + ", " + slideSpeed + ", " + effAmount + ", " + modeCode + ");");
        }

        if (target == NodeGlslUtil.PostTarget.ALL) {
            ctx.requireFunction("""
                    vec4 applyScreenDroplets(sampler2D tex, vec2 coord, vec4 baseCol, vec3 field, float refraction, float glint) {
                        if (field.z <= 0.002) return baseCol;
                        vec2 sampleUv = clamp(coord - field.xy * clamp(refraction, 0.0, 0.2), vec2(0.001), vec2(0.999));
                        vec3 refracted = texture2D(tex, sampleUv).rgb;
                        float spec = clamp(dot(field.xy, normalize(vec2(-0.6, 0.8))), 0.0, 1.0);
                        vec3 lit = refracted + vec3(0.85, 0.92, 1.0) * (pow(max(spec, 0.0001), 3.0) * glint * field.z);
                        return vec4(mix(baseCol.rgb, lit, clamp(field.z * 0.92, 0.0, 1.0)), baseCol.a);
                    }
                    """);
            ctx.addStatement("vec4 " + varOut + " = applyScreenDroplets(colortex0, uv, " + col + ", " + varField + ", " + refraction + ", " + glint + ");");
        } else {
            String fnName = "applyScreenDroplets" + tb.fnSuffix();
            String matchFn = tb.matchFnName();
            ctx.requireFunction("""
                    vec4 %s(sampler2D tex, vec2 coord, vec4 baseCol, vec3 field, float refraction, float glint, int targetMode) {
                        if (field.z <= 0.002 || !%s(coord, targetMode)) return baseCol;
                        vec2 sampleUv = clamp(coord - field.xy * clamp(refraction, 0.0, 0.2), vec2(0.001), vec2(0.999));
                        vec3 refracted = %s(sampleUv, targetMode) ? texture2D(tex, sampleUv).rgb : baseCol.rgb;
                        float spec = clamp(dot(field.xy, normalize(vec2(-0.6, 0.8))), 0.0, 1.0);
                        vec3 lit = refracted + vec3(0.85, 0.92, 1.0) * (pow(max(spec, 0.0001), 3.0) * glint * field.z);
                        return vec4(mix(baseCol.rgb, lit, clamp(field.z * 0.92, 0.0, 1.0)), baseCol.a);
                    }
                    """.formatted(fnName, matchFn, matchFn));
            ctx.addStatement("vec4 " + varOut + " = " + fnName + "(colortex0, uv, " + col + ", " + varField + ", " + refraction + ", " + glint + ", " + tb.modeCode() + ");");
        }

        ctx.setPinExpression(getId(), "out", varOut);
        ctx.setPinExpression(getId(), "dropMask", varField + ".z");
    }

    @Override
    public boolean requiresIsolatedPass() {
        return true;
    }

    @Override
    public Node cloneNode(String newId) {
        ScreenDropletsNode node = new ScreenDropletsNode(newId);
        node.setProperty("mode", getProperty("mode", "OUTDOOR_RAIN"));
        NodeGlslUtil.copyTargetAndSpace(this, node);
        return node;
    }
}
