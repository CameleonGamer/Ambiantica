// Modified by AI (Claude) for Ambiantica bug fixes. Original source: https://github.com/CameleonGamer/Ambiantica
package com.ambiantica.nodes.impl;

import com.ambiantica.core.compiler.CompilerContext;
import com.ambiantica.core.compiler.ShaderFeature;
import com.ambiantica.core.graph.Node;
import com.ambiantica.core.graph.NodeCategory;
import com.ambiantica.core.graph.PinType;

/**
 * Projects colored sunlight through stained glass onto shadowed terrain using
 * Iris shadowtex0, shadowtex1, and shadowcolor0 buffers.
 */
public class ColoredGlassShadowsNode extends Node {

    public ColoredGlassShadowsNode(String id) {
        super(id, "shadow_colored_glass", "Colored Stained-Glass Shadows", NodeCategory.LIGHTING);
        addInput("color", "Scene Color", PinType.COLOR, "baseColor");
        addInput("tintStrength", "Glass Tint Strength", PinType.FLOAT, "1.15").withRange(0.0f, 3.0f, 0.05f);
        addInput("softness", "PCF Softness", PinType.FLOAT, "1.6").withRange(0.25f, 4.0f, 0.25f);
        addInput("causticBoost", "Stained Glow", PinType.FLOAT, "0.35").withRange(0.0f, 2.0f, 0.05f);

        addOutput("out", "Result", PinType.COLOR);
        addOutput("glassColorMask", "Projected Glass Color", PinType.COLOR);
    }

    @Override
    public void compile(CompilerContext ctx) {
        ctx.requireFeature(ShaderFeature.GBUFFERS_TERRAIN);
        ctx.requireFeature(ShaderFeature.SHADOW_MAP);
        ctx.requireUniform("uniform sampler2D shadowtex0;");
        ctx.requireUniform("uniform sampler2D shadowtex1;");
        ctx.requireUniform("uniform sampler2D shadowcolor0;");
        ctx.requireUniform("uniform sampler2D shadowcolor1;");
        ctx.requireUniform("uniform vec3 shadowLightPosition;");
        ctx.requireUniform("uniform mat4 shadowProjection;");
        ctx.requireUniform("uniform mat4 shadowModelView;");

        ctx.requireFunction("""
                vec4 evalColoredGlassTransmission(vec2 coord, float depth, float softness, out float direct) {
                    direct = 0.0;
                    // The first-person hand is not at its reconstructed world position
                    if (depth >= 0.999995 || depth < 0.563) return vec4(0.0);
                    vec4 matData = texture2D(colortex1, coord);
                    float matId = matData.r * 255.0;
                    // Glass itself sits behind its own front face in the shadow map: never tint it
                    if (matData.a < 0.5 || abs(matId - 4.0) < 0.45) return vec4(0.0);
                    vec4 clip = vec4(coord * 2.0 - 1.0, depth * 2.0 - 1.0, 1.0);
                    vec4 view = gbufferProjectionInverse * clip;
                    vec3 viewPos = abs(view.w) > 0.0001 ? (view.xyz / view.w) : vec3(0.0);
                    vec4 feetPos = gbufferModelViewInverse * vec4(viewPos, 1.0);
                    float dist = length(feetPos.xyz);
                    if (dist >= 220.0) return vec4(0.0);

                    vec3 encNraw = texture2D(colortex2, coord).rgb * 2.0 - 1.0;
                    vec3 worldN = (dot(encNraw, encNraw) > 1e-6) ? normalize(encNraw) : vec3(0.0, 1.0, 0.0);
                    bool isFoliage = abs(matId - 1.0) < 0.45 || abs(matId - 5.0) < 0.45;
                    vec3 lightDirW = normalize(mat3(gbufferModelViewInverse) * shadowLightPosition + vec3(0.0, 0.0001, 0.0));
                    float facing = isFoliage ? 1.0 : smoothstep(0.0, 0.15, dot(worldN, lightDirW));
                    if (facing <= 0.0) return vec4(0.0);
                    vec4 sClip = shadowProjection * (shadowModelView * vec4(feetPos.xyz + worldN * (0.02 + dist * 0.002), 1.0));
                    vec3 sNdc = abs(sClip.w) > 0.0001 ? (sClip.xyz / sClip.w) : vec3(0.0);
                    float sDist = length(sNdc.xy);
                    float distort = mix(1.0, max(sDist, 0.0001), 0.85);
                    sNdc.xy /= distort;
                    vec3 sCoord = sNdc * 0.5 + 0.5;
                    if (sCoord.x < 0.001 || sCoord.x > 0.999 || sCoord.y < 0.001 || sCoord.y > 0.999 || sCoord.z >= 1.0) {
                        return vec4(0.0);
                    }
                    float bias = 0.00026 * clamp(distort, 0.2, 1.25);
                    float texel = max(softness, 0.25) / 3072.0;
                    vec3 colAcc = vec3(0.0);
                    float hitW = 0.0;
                    for (int x = -1; x <= 1; x++) {
                        for (int y = -1; y <= 1; y++) {
                            vec2 suv = clamp(sCoord.xy + vec2(float(x), float(y)) * texel, vec2(0.001), vec2(0.999));
                            float d0 = texture2D(shadowtex0, suv).r;
                            float d1 = texture2D(shadowtex1, suv).r;
                            // Opaque surfaces have d0 == d1: without this test their own shadow acne counted as glass
                            float fragZ = sCoord.z - bias;
                            if (d0 < d1 - 0.00001 && fragZ > d0) {
                                bool lit = fragZ <= d1;
                                // An entity standing between the glass and the ground shades the light but must not
                                // cut an untinted hole in it. The flag is linearly filtered, so any trace of it
                                // counts, otherwise a pale outline surrounds the shadow (600 = shadow depth range in blocks)
                                bool entityShade = !lit && matData.b > 0.2 && (fragZ - d1) * 600.0 < 8.0
                                        && texture2D(shadowcolor1, suv).r > 0.01;
                                if (lit || entityShade) {
                                    colAcc += texture2D(shadowcolor0, suv).rgb;
                                    hitW += 1.0;
                                    direct += lit ? 1.0 : 0.0;
                                }
                            }
                        }
                    }
                    if (hitW <= 0.001) return vec4(0.0);
                    float fade = (1.0 - smoothstep(170.0, 220.0, dist)) * (1.0 - rainStrength * 0.75);
                    float cov = (hitW / 9.0) * fade * facing;
                    direct /= hitW;
                    return vec4(colAcc / hitW, cov);
                }
                """);

        String col = ctx.getInputExpression(this, "color");
        String str = ctx.getInputExpression(this, "tintStrength");
        String soft = ctx.getInputExpression(this, "softness");
        String boost = ctx.getInputExpression(this, "causticBoost");

        String idSan = getId().replace("-", "_");
        String vGlass = "cgls_" + idSan;
        String vOut = "res_cgls_" + idSan;

        ctx.addStatement("float " + vGlass + "_direct = 0.0;");
        ctx.addStatement("vec4 " + vGlass + " = evalColoredGlassTransmission(uv, rawDepth, " + soft + ", " + vGlass + "_direct);");
        ctx.addStatement("vec3 " + vOut + "_tinted = mix((" + col + ").rgb, (" + col + ").rgb * mix(vec3(1.0), " + vGlass + ".rgb * 1.45, clamp(" + str + ", 0.0, 2.5)), " + vGlass + ".a);");
        ctx.addStatement("vec4 " + vOut + " = vec4(" + vOut + "_tinted + " + vGlass + ".rgb * (" + vGlass + ".a * max(" + boost + ", 0.0) * 0.25 * " + vGlass + "_direct), (" + col + ").a);");

        ctx.setPinExpression(getId(), "out", vOut);
        ctx.setPinExpression(getId(), "glassColorMask", vGlass);
    }

    @Override
    public Node cloneNode(String newId) {
        return new ColoredGlassShadowsNode(newId);
    }
}
