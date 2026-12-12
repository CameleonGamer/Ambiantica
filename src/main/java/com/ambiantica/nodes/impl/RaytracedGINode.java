package com.ambiantica.nodes.impl;

import com.ambiantica.core.compiler.CompilerContext;
import com.ambiantica.core.compiler.ShaderFeature;
import com.ambiantica.core.graph.Node;
import com.ambiantica.core.graph.NodeCategory;
import com.ambiantica.core.graph.PinType;

/**
 * Real-time Screen-Space Global Illumination (SSGI): casts 3D golden-angle hemisphere rays
 * across the scene to bounce colored diffuse light and sky skylight into shadowed geometry.
 */
public class RaytracedGINode extends Node {

    public enum Quality {
        FAST("Fast (4 Rays)", 4),
        BALANCED("Balanced (6 Rays)", 6),
        HIGH("High (10 Rays)", 10);

        private final String label;
        private final int rays;

        Quality(String label, int rays) {
            this.label = label;
            this.rays = rays;
        }

        public String getLabel() { return label; }
        public int getRays() { return rays; }
    }

    private static final SelectorSpec SPEC = buildSpec();

    private static SelectorSpec buildSpec() {
        Quality[] q = Quality.values();
        String[] vals = new String[q.length], labs = new String[q.length];
        for (int i = 0; i < q.length; i++) {
            vals[i] = q[i].name();
            labs[i] = q[i].getLabel();
        }
        return new SelectorSpec("Ray Quality:", "Change SSGI Ray Quality", "quality", vals, labs);
    }

    public RaytracedGINode(String id) {
        super(id, "rt_global_illumination", "Raytraced GI (SSGI)", NodeCategory.LIGHTING);
        addInput("color", "Scene Color", PinType.COLOR, "baseColor");
        addInput("intensity", "Bounce Strength", PinType.FLOAT, "0.75").withRange(0.0f, 2.5f, 0.05f);
        addInput("radius", "Ray Distance (m)", PinType.FLOAT, "12.0").withRange(2.0f, 36.0f, 1.0f);
        addInput("skyBounce", "Sky Indirect Mix", PinType.FLOAT, "0.30").withRange(0.0f, 1.0f, 0.05f);
        addInput("lightBoost", "Emissive Bounce", PinType.FLOAT, "1.25").withRange(0.0f, 3.0f, 0.05f);

        addOutput("out", "GI Result", PinType.COLOR);
        addOutput("indirectLight", "Indirect Bounce", PinType.COLOR);
        setProperty("quality", "BALANCED");
    }

    @Override
    public SelectorSpec getSelectorSpec() {
        return SPEC;
    }

    @Override
    public boolean requiresIsolatedPass() {
        return true;
    }

    public Quality getQuality() {
        try {
            return Quality.valueOf(getProperty("quality", "BALANCED"));
        } catch (IllegalArgumentException e) {
            return Quality.BALANCED;
        }
    }

    @Override
    public void compile(CompilerContext ctx) {
        ctx.requireFeature(ShaderFeature.GBUFFERS_TERRAIN);
        ctx.requireUniform("uniform bool hasSkylight;");
        ctx.requireFunction(NodeGlslUtil.reconstructViewPosFn("ssgiViewPos"));

        ctx.requireFunction("""
                vec3 evalRaytracedSSGI(vec2 coord, float depth, int rayCount, float radiusM, float skyMix, float emBoost) {
                    if (depth >= 0.999995) return vec3(0.0);
                    vec3 centerPos = ssgiViewPos(coord, depth);
                    vec3 encNraw = texture2D(colortex2, coord).rgb * 2.0 - 1.0;
                    vec3 worldN = (dot(encNraw, encNraw) > 1e-6) ? normalize(encNraw) : vec3(0.0, 1.0, 0.0);
                    vec3 viewNraw = mat3(gbufferModelView) * worldN;
                    vec3 viewN = (dot(viewNraw, viewNraw) > 1e-6) ? normalize(viewNraw) : vec3(0.0, 0.0, 1.0);

                    float seed = fract(sin(dot(gl_FragCoord.xy, vec2(12.9898, 78.233))) * 43758.5453);
                    vec3 tRaw = abs(viewN.y) < 0.9 ? cross(viewN, vec3(0.0, 1.0, 0.0)) : cross(viewN, vec3(1.0, 0.0, 0.0));
                    vec3 tangent = (dot(tRaw, tRaw) > 1e-6) ? normalize(tRaw) : vec3(1.0, 0.0, 0.0);
                    vec3 bitangent = cross(viewN, tangent);

                    float sunElev = (dot(sunPosition, sunPosition) > 0.0001)
                            ? (mat3(gbufferModelViewInverse) * normalize(sunPosition)).y : 0.4;
                    float daySky = mix(0.14, 1.0, clamp(sunElev * 3.0 + 0.25, 0.0, 1.0));

                    vec3 bounceSum = vec3(0.0);
                    float distScale = clamp(length(centerPos) * 0.05, 0.35, 2.0);
                    float marchMax = radiusM * distScale;

                    for (int r = 0; r < rayCount; r++) {
                        float fi = (float(r) + seed) / float(rayCount);
                        float ang = (float(r) + seed) * 2.3999632;
                        float elev = 0.25 + 0.72 * fi;
                        float radXZ = sqrt(max(1.0 - elev * elev, 0.0));
                        vec3 hemi = normalize(tangent * (cos(ang) * radXZ)
                                + bitangent * (sin(ang) * radXZ)
                                + viewN * elev);

                        bool hit = false;
                        for (int s = 1; s <= 4; s++) {
                            float stepDist = marchMax * (float(s) * float(s)) / 16.0;
                            vec3 samplePos = centerPos + hemi * stepDist;
                            vec4 proj = gbufferProjection * vec4(samplePos, 1.0);
                            if (abs(proj.w) < 0.0001) break;
                            vec2 sUV = (proj.xy / proj.w) * 0.5 + 0.5;
                            if (sUV.x <= 0.004 || sUV.x >= 0.996 || sUV.y <= 0.004 || sUV.y >= 0.996) break;

                            float sDepth = texture2D(depthtex0, sUV).r;
                            if (sDepth < 0.999995) {
                                vec3 hitPos = ssgiViewPos(sUV, sDepth);
                                float diffZ = hitPos.z - samplePos.z;
                                if (diffZ > 0.02 && diffZ < max(1.2, stepDist * 0.65)) {
                                    vec3 hitCol = texture2D(colortex0, sUV).rgb;
                                    float lum = dot(hitCol, vec3(0.2126, 0.7152, 0.0722));
                                    float matId = texture2D(colortex1, sUV).r * 255.0;
                                    float isEm = max(step(abs(matId - 3.0), 0.45), step(abs(matId - 6.0), 0.45));
                                    float emBonus = mix(1.0, emBoost, isEm);
                                    float atten = 1.0 - clamp(stepDist / max(marchMax, 0.5), 0.0, 1.0);
                                    bounceSum += hitCol * (0.45 + lum * 0.85) * emBonus * atten;
                                    hit = true;
                                    break;
                                }
                            }
                        }
                        if (!hit && hasSkylight && skyMix > 0.001) {
                            float skyVis = texture2D(colortex1, coord).b;
                            vec3 skyCol = mix(vec3(0.06, 0.09, 0.16), vec3(0.32, 0.52, 0.86), clamp(worldN.y * 0.5 + 0.5, 0.0, 1.0));
                            bounceSum += skyCol * (skyMix * skyVis * daySky);
                        }
                    }
                    return bounceSum / max(float(rayCount), 1.0);
                }
                """);

        String col = ctx.getInputExpression(this, "color");
        String intensity = ctx.getInputExpression(this, "intensity");
        String radius = ctx.getInputExpression(this, "radius");
        String skyBounce = ctx.getInputExpression(this, "skyBounce");
        String lightBoost = ctx.getInputExpression(this, "lightBoost");

        String idSan = getId().replace("-", "_");
        String vGi = "ssgi_" + idSan;
        String vOut = "res_ssgi_" + idSan;

        ctx.addStatement("vec3 " + vGi + " = evalRaytracedSSGI(uv, rawDepth, " + getQuality().getRays() + ", "
                + radius + ", " + skyBounce + ", " + lightBoost + ") * max(" + intensity + ", 0.0);");
        ctx.addStatement("vec4 " + vOut + " = vec4((" + col + ").rgb + " + vGi + " * (0.35 + (" + col + ").rgb * 0.65), (" + col + ").a);");

        ctx.setPinExpression(getId(), "out", vOut);
        ctx.setPinExpression(getId(), "indirectLight", "vec4(" + vGi + ", 1.0)");
    }

    @Override
    public Node cloneNode(String newId) {
        RaytracedGINode node = new RaytracedGINode(newId);
        node.setProperty("quality", getProperty("quality", "BALANCED"));
        return node;
    }
}
