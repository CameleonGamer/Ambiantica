// Modified by AI (Claude) for Ambiantica bug fixes. Original source: https://github.com/CameleonGamer/Ambiantica
package com.ambiantica.core.compiler;

import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Generates Iris 3D world-stage shaders (gbuffers_terrain, gbuffers_water, gbuffers_entities,
 * shadow.vsh/.fsh, and block.properties) cleanly when world/material features are active.
 */
public final class WorldShaderGenerator {

    private WorldShaderGenerator() {}

    public static void populateWorldFiles(ShaderPack pack, CompilerContext ctx) {
        Set<ShaderFeature> features = ctx.getRequiredFeatures();
        boolean needsWorldBuffers = ctx.hasWorldGbuffers();
        boolean needsWeather = features.contains(ShaderFeature.GBUFFERS_WEATHER);
        if (!needsWorldBuffers && !needsWeather) {
            return;
        }

        if (needsWorldBuffers) {
            float windStrength = parseFloatSafe(ctx.getWorldSetting("windStrength", "-1.0"), -1.0f);
            float windSpeed = parseFloatSafe(ctx.getWorldSetting("windSpeed", "1.4"), 1.4f);
            float waterWaveHeight = parseFloatSafe(ctx.getWorldSetting("waterWaveHeight", "-1.0"), -1.0f);
            float waterWaveSpeed = parseFloatSafe(ctx.getWorldSetting("waterWaveSpeed", "1.2"), 1.2f);
            String terrainTint = ctx.getWorldSetting("terrainTint", "vec4(1.0, 1.0, 1.0, 1.0)");

            boolean pbrEnabled = features.contains(ShaderFeature.PBR_TEXTURES);
            boolean pomEnabled = pbrEnabled && features.contains(ShaderFeature.PBR_POM);
            boolean emissiveEnabled = pbrEnabled && features.contains(ShaderFeature.EMISSIVE_BUFFER);
            int pbrMode = Math.round(parseFloatSafe(ctx.getWorldSetting("pbrMode", "0"), 0.0f));
            float pbrNormalStrength = parseFloatSafe(ctx.getWorldSetting("pbrNormalStrength", "1.0"), 1.0f);
            float pbrAutoBump = parseFloatSafe(ctx.getWorldSetting("pbrAutoBump", "0.35"), 0.35f);
            float pbrAoStrength = parseFloatSafe(ctx.getWorldSetting("pbrAoStrength", "0.50"), 0.50f);
            float pbrPomDepth = parseFloatSafe(ctx.getWorldSetting("pbrPomDepth", "0.06"), 0.06f);
            int pbrPomSteps = Math.max(4, Math.min(48, Math.round(parseFloatSafe(ctx.getWorldSetting("pbrPomSteps", "16"), 16.0f))));
            float pbrPomSelfShadow = parseFloatSafe(ctx.getWorldSetting("pbrPomSelfShadow", "0.65"), 0.65f);
            float pbrPomMaxDist = parseFloatSafe(ctx.getWorldSetting("pbrPomMaxDist", "32.0"), 32.0f);

            boolean wavingEnabled = features.contains(ShaderFeature.WAVING_FOLIAGE) || windStrength > 0.001f;
            if (wavingEnabled && windStrength < 0.0f) {
                windStrength = 0.14f;
            }
            if (windStrength <= 0.0001f) {
                wavingEnabled = false;
                windStrength = 0.0f;
            }
            boolean waterEnabled = features.contains(ShaderFeature.GBUFFERS_WATER) || waterWaveHeight > 0.001f;
            if (waterEnabled && waterWaveHeight < 0.0f) {
                waterWaveHeight = 0.05f;
            }
            if (waterWaveHeight <= 0.0001f) {
                waterEnabled = false;
                waterWaveHeight = 0.0f;
            }

            boolean curveEnabled = features.contains(ShaderFeature.WORLD_CURVATURE);
            int curveMode = Math.round(parseFloatSafe(ctx.getWorldSetting("worldCurveMode", "0"), 0.0f));
            float curveStrength = parseFloatSafe(ctx.getWorldSetting("worldCurveStrength", "0.0012"), 0.0012f);
            // The first 1.5 m stay flat so the held item (never curved) and its enchantment glint keep identical depth
            float curveStart = Math.max(1.5f, parseFloatSafe(ctx.getWorldSetting("worldCurveStart", "8.0"), 8.0f));
            float curveSpeed = Math.max(0.0f, parseFloatSafe(ctx.getWorldSetting("worldCurveSpeed", "1.5"), 1.5f));
            if (Math.abs(curveStrength) <= 0.00001f) {
                curveEnabled = false;
            }

            boolean retroEnabled = features.contains(ShaderFeature.RETRO_SURFACE_FILTER);
            int retroMask = Math.round(parseFloatSafe(ctx.getWorldSetting("retroMask", "0"), 0.0f));
            float retroRadius = Math.max(0.0f, parseFloatSafe(ctx.getWorldSetting("retroSoftness", "0.0"), 0.0f));
            float retroAmount = Math.max(0.0f, Math.min(1.0f, parseFloatSafe(ctx.getWorldSetting("retroAmount", "0.0"), 0.0f)));
            float retroMipBias = Math.max(0.0f, Math.min(1.0f, parseFloatSafe(ctx.getWorldSetting("retroMipBias", "0.18"), 0.18f)));
            boolean retroActive = retroEnabled && retroRadius > 0.01f && retroAmount > 0.001f;
            boolean retroTerrain = retroActive && (retroMask & 1) != 0;
            boolean retroWater = retroActive && (retroMask & 2) != 0;
            boolean retroEntities = retroActive && (retroMask & 4) != 0;
            boolean retroHand = retroActive && (retroMask & 8) != 0;
            String retroHelper = retroActive ? retroTextureHelperGlsl(retroRadius, retroAmount, retroMipBias) : "";

            pack.addFile("shaders/block.properties", generateBlockProperties());
            pack.addFile("shaders/gbuffers_terrain.vsh", generateTerrainVsh(wavingEnabled, windStrength, windSpeed, pbrEnabled, pomEnabled,
                    curveEnabled, curveMode, curveStrength, curveStart, curveSpeed, retroTerrain));
            pack.addFile("shaders/gbuffers_terrain.fsh", generateTerrainFsh(terrainTint, pbrEnabled, pomEnabled, pbrMode,
                    pbrNormalStrength, pbrAutoBump, pbrAoStrength, pbrPomDepth, pbrPomSteps, pbrPomSelfShadow, pbrPomMaxDist,
                    retroTerrain, retroHelper, emissiveEnabled));
            pack.addFile("shaders/gbuffers_water.vsh", generateWaterVsh(waterEnabled, waterWaveHeight, waterWaveSpeed,
                    curveEnabled, curveMode, curveStrength, curveStart, curveSpeed, retroWater || retroTerrain));
            pack.addFile("shaders/gbuffers_water.fsh", generateWaterFsh(pbrEnabled, retroWater, retroTerrain, retroHelper, emissiveEnabled));
            pack.addFile("shaders/gbuffers_entities.vsh", generateEntityVsh(pbrEnabled, curveEnabled, curveMode, curveStrength, curveStart, curveSpeed));
            pack.addFile("shaders/gbuffers_entities.fsh", generateEntityFsh(pbrEnabled, pbrMode, pbrNormalStrength, pbrAutoBump, 0.0f, retroEntities, retroHelper, emissiveEnabled));
            pack.addFile("shaders/gbuffers_hand.vsh", generateEntityVsh(pbrEnabled, false, 0, 0.0f, 0.0f, 1.0f));
            pack.addFile("shaders/gbuffers_hand.fsh", generateEntityFsh(pbrEnabled, pbrMode, pbrNormalStrength, pbrAutoBump, 7.0f / 255.0f, retroHand, retroHelper, emissiveEnabled));
            pack.addFile("shaders/gbuffers_hand_water.vsh", generateEntityVsh(pbrEnabled, false, 0, 0.0f, 0.0f, 1.0f));
            pack.addFile("shaders/gbuffers_hand_water.fsh", generateEntityFsh(pbrEnabled, pbrMode, pbrNormalStrength, pbrAutoBump, 7.0f / 255.0f, retroHand, retroHelper, emissiveEnabled));

            if (features.contains(ShaderFeature.ALBEDO_BUFFER)) {
                for (String program : new String[]{"gbuffers_terrain", "gbuffers_water", "gbuffers_entities", "gbuffers_hand", "gbuffers_hand_water"}) {
                    String path = "shaders/" + program + ".fsh";
                    pack.addFile(path, appendAlbedoOutput(pack.getFile(path)));
                }
            }

            if (curveEnabled) {
                // Programs without a file fall back to the vanilla shader, which ignores the curvature.
                String overlayVsh = generateOverlayVsh(curveMode, curveStrength, curveStart, curveSpeed);
                for (OverlayPass overlay : OverlayPass.values()) {
                    pack.addFile("shaders/" + overlay.program + ".vsh", overlayVsh);
                    pack.addFile("shaders/" + overlay.program + ".fsh", generateOverlayFsh(overlay));
                }
            }

            if (features.contains(ShaderFeature.SHADOW_MAP)) {
                String shadowVsh = generateShadowVsh(wavingEnabled, windStrength, windSpeed,
                        curveEnabled, curveMode, curveStrength, curveStart, curveSpeed);
                for (ShadowPass shadowPass : ShadowPass.values()) {
                    pack.addFile("shaders/" + shadowPass.program + ".vsh", shadowVsh);
                    pack.addFile("shaders/" + shadowPass.program + ".fsh", generateShadowFsh(shadowPass));
                }
            }
        }
        if (needsWeather) {
            int rainMode = Math.round(parseFloatSafe(ctx.getWorldSetting("rainMode", "0"), 0.0f));
            String rainColor = ctx.getWorldSetting("rainColor", "vec4(0.75, 0.85, 0.98, 1.0)");
            float rainOpacity = parseFloatSafe(ctx.getWorldSetting("rainOpacity", "0.85"), 0.85f);
            float rainSlant = parseFloatSafe(ctx.getWorldSetting("rainSlant", "0.22"), 0.22f);
            float rainSpeed = parseFloatSafe(ctx.getWorldSetting("rainSpeed", "1.15"), 1.15f);
            pack.addFile("shaders/gbuffers_weather.vsh", generateWeatherVsh(rainSlant, rainSpeed));
            pack.addFile("shaders/gbuffers_weather.fsh", generateWeatherFsh(rainColor, rainOpacity, rainMode));
        }
    }

    /** Adds colortex9 as the last draw buffer of a surface shader; all of them hold the unlit color in {@code albedo}. */
    private static String appendAlbedoOutput(String fsh) {
        Matcher buffers = Pattern.compile("DRAWBUFFERS:(\\d+)").matcher(fsh);
        if (!buffers.find()) {
            throw new IllegalStateException("Surface shader without DRAWBUFFERS directive");
        }
        int slot = buffers.group(1).length();
        int mainEnd = fsh.lastIndexOf('}');
        return fsh.substring(0, buffers.end()) + "9" + fsh.substring(buffers.end(), mainEnd)
                + "    gl_FragData[" + slot + "] = albedo;\n" + fsh.substring(mainEnd);
    }

    /**
     * Extra geometry passes that must follow the world curvature. gbuffers_line is left out on purpose: Iris
     * cannot link it here (gl_Vertex collides with iris_Position), which hides the block outline entirely.
     */
    private enum OverlayPass {
        SPIDER_EYES("gbuffers_spidereyes", false),
        ARMOR_GLINT("gbuffers_armor_glint", false),
        BEACON_BEAM("gbuffers_beaconbeam", false),
        PARTICLES("gbuffers_particles", true);

        private final String program;
        private final boolean lit;

        OverlayPass(String program, boolean lit) {
            this.program = program;
            this.lit = lit;
        }
    }

    /** shadowcolor0 = blocker albedo, shadowcolor1.r = 1 when the nearest opaque blocker is an entity. */
    private enum ShadowPass {
        TERRAIN("shadow", "01", "    gl_FragData[1] = vec4(0.0, 0.0, 0.0, 1.0);\n"),
        ENTITIES("shadow_entities", "01", "    gl_FragData[1] = vec4(1.0, 0.0, 0.0, 1.0);\n"),
        // Glass must not overwrite the blocker flag of what stands behind it
        TRANSLUCENT("shadow_water", "0", "");

        private final String program;
        private final String drawBuffers;
        private final String blockerFlag;

        ShadowPass(String program, String drawBuffers, String blockerFlag) {
            this.program = program;
            this.drawBuffers = drawBuffers;
            this.blockerFlag = blockerFlag;
        }
    }

    private static String generateOverlayVsh(int curveMode, float curveStrength, float curveStart, float curveSpeed) {
        return """
                /* Generated by Ambiantica Shader Studio */
                #version 330 compatibility

                uniform float frameTimeCounter;
                uniform vec3 cameraPosition;
                uniform mat4 gbufferModelView;
                uniform mat4 gbufferModelViewInverse;

                varying vec4 lmcoord;
                varying vec4 texcoord;
                varying vec4 glcolor;

                """ + curvatureGlslHelper() + """
                void main() {
                    texcoord = gl_TextureMatrix[0] * gl_MultiTexCoord0;
                    lmcoord = gl_TextureMatrix[1] * gl_MultiTexCoord1;
                    glcolor = gl_Color;
                """ + curvedEntityPositionGlsl(curveMode, curveStrength, curveStart, curveSpeed) + """
                }
                """;
    }

    /** Only colortex0 is written so the material IDs and normals underneath stay intact. */
    private static String generateOverlayFsh(OverlayPass overlay) {
        String light = overlay.lit ? "    color *= texture2D(lightmap, lmcoord.st);\n" : "";
        return """
                /* Generated by Ambiantica Shader Studio */
                #version 330 compatibility

                /* DRAWBUFFERS:0 */

                uniform sampler2D gtexture;
                uniform sampler2D lightmap;
                uniform float alphaTestRef;

                varying vec4 lmcoord;
                varying vec4 texcoord;
                varying vec4 glcolor;

                void main() {
                    vec4 color = texture2D(gtexture, texcoord.st) * glcolor;
                    if (color.a < alphaTestRef) discard;
                """ + light + """
                    gl_FragData[0] = color;
                }
                """;
    }

    /**
     * Shared by entities and overlays: overlays such as the enchantment glint use an EQUAL depth test, so both
     * must run the exact same math, and fall back to ftransform() inside the flat radius to match the held item.
     */
    private static String curvedEntityPositionGlsl(int curveMode, float curveStrength, float curveStart, float curveSpeed) {
        return String.format(java.util.Locale.US,
                "    vec4 viewPos = gl_ModelViewMatrix * gl_Vertex;\n" +
                "    vec3 playerPos = (gbufferModelViewInverse * viewPos).xyz;\n" +
                "    vec3 absWorld = playerPos + cameraPosition;\n" +
                "    float curveOffset = evalWorldCurvatureOffset(playerPos, absWorld, %d, %.6f, %.2f, %.2f);\n" +
                "    gl_Position = ftransform();\n" +
                "    if (curveOffset != 0.0) {\n" +
                "        playerPos.y += curveOffset;\n" +
                "        gl_Position = gl_ProjectionMatrix * (gbufferModelView * vec4(playerPos, 1.0));\n" +
                "    }\n",
                curveMode, curveStrength, curveStart, curveSpeed);
    }

    private static String generateBlockProperties() {
        return """
                # Ambiantica Block Material Mapping for Iris (MC 1.21.1+)
                # Iris block tags use the % prefix (# is silently read as an unknown block id)
                # 10001: Ground Grass, Plants, Vines, Flowers, Saplings, Crops & Seagrass (anchored lower vertices)
                block.10001 = minecraft:short_grass minecraft:tall_grass minecraft:fern minecraft:large_fern minecraft:dead_bush minecraft:sugar_cane minecraft:vine minecraft:cave_vines minecraft:cave_vines_plant minecraft:weeping_vines minecraft:weeping_vines_plant minecraft:twisting_vines minecraft:twisting_vines_plant minecraft:hanging_roots minecraft:big_dripleaf minecraft:big_dripleaf_stem minecraft:small_dripleaf minecraft:spore_blossom minecraft:pink_petals minecraft:bamboo minecraft:azalea minecraft:flowering_azalea minecraft:seagrass minecraft:tall_seagrass minecraft:kelp minecraft:kelp_plant minecraft:glow_lichen minecraft:wheat minecraft:carrots minecraft:potatoes minecraft:beetroots minecraft:sweet_berry_bush %minecraft:small_flowers %minecraft:tall_flowers %minecraft:saplings %minecraft:crops
                # 10002: Tree Leaves
                block.10002 = minecraft:oak_leaves minecraft:spruce_leaves minecraft:birch_leaves minecraft:jungle_leaves minecraft:acacia_leaves minecraft:dark_oak_leaves minecraft:mangrove_leaves minecraft:cherry_leaves minecraft:azalea_leaves minecraft:flowering_azalea_leaves %minecraft:leaves
                # 10003: Water
                block.10003 = minecraft:water
                # 10004: Emissive, Torches, Froglights & Glowing Ores
                block.10004 = minecraft:glowstone minecraft:sea_lantern minecraft:shroomlight minecraft:torch minecraft:wall_torch minecraft:soul_torch minecraft:soul_wall_torch minecraft:lantern minecraft:soul_lantern minecraft:redstone_lamp minecraft:jack_o_lantern minecraft:end_rod minecraft:beacon minecraft:campfire minecraft:soul_campfire minecraft:crying_obsidian minecraft:respawn_anchor minecraft:ochre_froglight minecraft:verdant_froglight minecraft:pearlescent_froglight minecraft:amethyst_cluster minecraft:redstone_ore:lit=true minecraft:deepslate_redstone_ore:lit=true minecraft:candle:lit=true minecraft:white_candle:lit=true minecraft:orange_candle:lit=true minecraft:magenta_candle:lit=true minecraft:light_blue_candle:lit=true minecraft:yellow_candle:lit=true minecraft:lime_candle:lit=true minecraft:pink_candle:lit=true minecraft:gray_candle:lit=true minecraft:light_gray_candle:lit=true minecraft:cyan_candle:lit=true minecraft:purple_candle:lit=true minecraft:blue_candle:lit=true minecraft:brown_candle:lit=true minecraft:green_candle:lit=true minecraft:red_candle:lit=true minecraft:black_candle:lit=true
                # 10005: Glass & Ice
                block.10005 = minecraft:glass minecraft:white_stained_glass minecraft:orange_stained_glass minecraft:magenta_stained_glass minecraft:light_blue_stained_glass minecraft:yellow_stained_glass minecraft:lime_stained_glass minecraft:pink_stained_glass minecraft:gray_stained_glass minecraft:light_gray_stained_glass minecraft:cyan_stained_glass minecraft:purple_stained_glass minecraft:blue_stained_glass minecraft:brown_stained_glass minecraft:green_stained_glass minecraft:red_stained_glass minecraft:black_stained_glass minecraft:glass_pane minecraft:white_stained_glass_pane minecraft:orange_stained_glass_pane minecraft:magenta_stained_glass_pane minecraft:light_blue_stained_glass_pane minecraft:yellow_stained_glass_pane minecraft:lime_stained_glass_pane minecraft:pink_stained_glass_pane minecraft:gray_stained_glass_pane minecraft:light_gray_stained_glass_pane minecraft:cyan_stained_glass_pane minecraft:purple_stained_glass_pane minecraft:blue_stained_glass_pane minecraft:brown_stained_glass_pane minecraft:green_stained_glass_pane minecraft:red_stained_glass_pane minecraft:black_stained_glass_pane minecraft:ice minecraft:packed_ice minecraft:blue_ice
                # 10006: Lava & Magma
                block.10006 = minecraft:lava minecraft:magma_block
                """;
    }

    private static String curvatureGlslHelper() {
        return """
                float evalWorldCurvatureOffset(vec3 feetRelPos, vec3 absWorldPos, int mode, float strength, float startDist, float waveSpd) {
                    float dHoriz = (mode == 1) ? abs(feetRelPos.z) : length(feetRelPos.xz);
                    float dEff = max(dHoriz - startDist, 0.0);
                    if (mode == 2) {
                        float t = frameTimeCounter * waveSpd;
                        float wave = sin(absWorldPos.x * 0.14 + t * 1.4) + cos(absWorldPos.z * 0.14 - t * 1.1);
                        return wave * (dEff * 0.08) * (strength * 150.0);
                    }
                    return -(dEff * dEff) * strength;
                }
                """;
    }

    private static String retroTextureHelperGlsl(float radius, float amount, float mipBias) {
        return String.format(java.util.Locale.US, """
                vec4 ambSampleRetroTexture(sampler2D tex, vec2 uv, vec2 dUvDx, vec2 dUvDy, vec2 tileMin, vec2 tileSpan, bool hasTileBounds) {
                    vec4 rawC = textureGrad(tex, uv, dUvDx, dUvDy);
                    if (rawC.a < 0.005) return rawC;
                    vec2 texSz = max(vec2(textureSize(tex, 0)), vec2(1.0));
                    vec2 texel = 1.0 / texSz;
                    vec2 lo = max(vec2(0.0), uv - texel * 1.15);
                    vec2 hi = min(vec2(1.0), uv + texel * 1.15);
                    if (hasTileBounds && tileSpan.x > texel.x * 1.5 && tileSpan.y > texel.y * 1.5) {
                        vec2 pad = min(tileSpan * 0.12, texel * 0.51);
                        lo = min(tileMin + pad, uv);
                        hi = max(tileMin + tileSpan - pad, uv);
                    }
                    float nRad = smoothstep(0.0, 32.0, %.4f) * 0.65 + clamp(%.4f / 10.0, 0.0, 1.0) * 0.35;
                    float sigma = mix(0.22, 1.20, nRad);
                    float sigma2 = max(2.0 * sigma * sigma, 0.04);
                    float mipBoost = (rawC.a > 0.98) ? (1.0 + %.4f * (1.2 + nRad * 1.4)) : 1.0;
                    vec2 dxM = dUvDx * mipBoost;
                    vec2 dyM = dUvDy * mipBoost;

                    vec2 exactTex = uv * texSz;
                    vec2 centerIdx = floor(exactTex);
                    vec2 sub = fract(exactTex) - 0.5;
                    vec3 sumRgb = vec3(0.0);
                    float wSum = 0.0;
                    for (int oy = -1; oy <= 1; oy++) {
                        for (int ox = -1; ox <= 1; ox++) {
                            vec2 off = vec2(float(ox), float(oy));
                            vec2 d = off - sub;
                            float wx = smoothstep(1.5, 0.5, abs(d.x));
                            float wy = smoothstep(1.5, 0.5, abs(d.y));
                            float wGauss = exp(-dot(d, d) / sigma2);
                            vec2 sUv = clamp((centerIdx + off + 0.5) * texel, lo, hi);
                            vec4 sCol = textureGrad(tex, sUv, dxM, dyM);
                            float w = wGauss * wx * wy * sCol.a;
                            sumRgb += sCol.rgb * w;
                            wSum += w;
                        }
                    }
                    vec3 blurRgb = (wSum > 0.0001) ? (sumRgb / wSum) : rawC.rgb;
                    float effMix = clamp(%.4f * mix(0.65, 1.0, clamp(nRad * 2.5, 0.0, 1.0)), 0.0, 1.0);
                    return vec4(mix(rawC.rgb, blurRgb, effMix), rawC.a);
                }
                """, radius, radius, mipBias, amount);
    }

    private static String windGlslHelper() {
        return """
                vec3 computeFoliageWind(vec3 worldPos, float matId, float isTopVertex, float strength, float speed) {
                    if (strength <= 0.0001) return vec3(0.0);
                    float t = frameTimeCounter * speed;
                    if (abs(matId - 10001.0) < 0.5 && isTopVertex > 0.5) {
                        float waveX = sin(t * 2.2 + worldPos.x * 1.4 + worldPos.z * 0.9) * 0.14;
                        float waveZ = cos(t * 1.8 + worldPos.z * 1.3 + worldPos.x * 0.8) * 0.10;
                        return vec3(waveX, 0.0, waveZ) * strength;
                    }
                    if (abs(matId - 10002.0) < 0.5) {
                        float waveX = sin(t * 1.7 + worldPos.x * 0.9 + worldPos.y * 0.7) * 0.28;
                        float waveY = sin(t * 2.3 + worldPos.y * 1.1 + worldPos.z * 0.9) * 0.14;
                        float waveZ = cos(t * 1.5 + worldPos.z * 0.9 + worldPos.x * 0.6) * 0.28;
                        return vec3(waveX, waveY, waveZ) * strength;
                    }
                    return vec3(0.0);
                }
                """;
    }

    private static String generateTerrainVsh(boolean wavingEnabled, float windStrength, float windSpeed,
                                             boolean pbrEnabled, boolean pomEnabled,
                                             boolean curveEnabled, int curveMode, float curveStrength, float curveStart, float curveSpeed,
                                             boolean retroTerrain) {
        StringBuilder vertDeform = new StringBuilder();
        if (wavingEnabled || curveEnabled) {
            vertDeform.append("    vec3 playerPos = (gbufferModelViewInverse * viewPos).xyz;\n");
            vertDeform.append("    vec3 absWorld = playerPos + cameraPosition;\n");
            if (wavingEnabled) {
                vertDeform.append(String.format(java.util.Locale.US,
                        "    float isTopVertex = step(gl_MultiTexCoord0.t, mc_midTexCoord.t);\n" +
                        "    playerPos += computeFoliageWind(absWorld, mc_Entity.x, isTopVertex, %.4f, %.4f);\n",
                        windStrength, windSpeed));
            }
            if (curveEnabled) {
                vertDeform.append(String.format(java.util.Locale.US,
                        "    playerPos.y += evalWorldCurvatureOffset(playerPos, absWorld, %d, %.6f, %.2f, %.2f);\n",
                        curveMode, curveStrength, curveStart, curveSpeed));
            }
            vertDeform.append("    viewPos = gbufferModelView * vec4(playerPos, 1.0);\n");
        }
        String waveCall = vertDeform.toString();

        String pbrAttr = pbrEnabled ? "attribute vec4 at_tangent;\n" : "";
        String retroVaryings = retroTerrain ? "varying vec2 retroTileMin;\nvarying vec2 retroTileSpan;\n" : "";
        String pbrVaryings = (pbrEnabled
                ? "varying vec3 worldTangent;\nvarying float tangentSign;\nvarying vec3 viewPosFrag;\n"
                  + (pomEnabled ? "varying vec2 pomTileMin;\nvarying vec2 pomTileSpan;\n" : "")
                : "") + retroVaryings;
        String retroSetup = retroTerrain
                ? "    vec2 retroHalfTile = abs(texcoord.st - mc_midTexCoord);\n" +
                  "    retroTileMin = mc_midTexCoord - retroHalfTile;\n" +
                  "    retroTileSpan = max(retroHalfTile * 2.0, vec2(1e-6));\n"
                : "";
        String pbrSetup = (pbrEnabled
                ? "    vec3 rawT = gl_NormalMatrix * at_tangent.xyz;\n" +
                  "    vec3 wT = (dot(rawT, rawT) > 1e-8) ? mat3(gbufferModelViewInverse) * normalize(rawT) : vec3(1.0, 0.0, 0.0);\n" +
                  "    worldTangent = (dot(wT, wT) > 1e-8) ? normalize(wT) : vec3(1.0, 0.0, 0.0);\n" +
                  "    tangentSign = (at_tangent.w < 0.0) ? -1.0 : 1.0;\n" +
                  "    viewPosFrag = viewPos.xyz;\n" +
                  (pomEnabled
                      ? "    vec2 halfTile = abs(texcoord.st - mc_midTexCoord);\n" +
                        "    pomTileMin = mc_midTexCoord - halfTile;\n" +
                        "    pomTileSpan = max(halfTile * 2.0, vec2(1e-6));\n"
                      : "")
                : "") + retroSetup;

        return """
                /* Generated by Ambiantica Shader Studio */
                #version 330 compatibility

                attribute vec4 mc_Entity;
                attribute vec2 mc_midTexCoord;
                """ + pbrAttr + """

                uniform float frameTimeCounter;
                uniform vec3 cameraPosition;
                uniform mat4 gbufferModelView;
                uniform mat4 gbufferModelViewInverse;

                varying vec4 lmcoord;
                varying vec4 texcoord;
                varying vec4 glcolor;
                varying vec3 worldNormal;
                varying float materialId;
                """ + pbrVaryings + """

                """ + (wavingEnabled ? windGlslHelper() : "")
                  + (curveEnabled ? curvatureGlslHelper() : "") + """
                void main() {
                    texcoord = gl_TextureMatrix[0] * gl_MultiTexCoord0;
                    lmcoord = gl_TextureMatrix[1] * gl_MultiTexCoord1;
                    glcolor = gl_Color;

                    vec4 viewPos = gl_ModelViewMatrix * gl_Vertex;
                """ + waveCall + """
                    gl_Position = gl_ProjectionMatrix * viewPos;

                    vec3 rawN = gl_NormalMatrix * gl_Normal;
                    vec3 worldRaw = (dot(rawN, rawN) > 1e-8) ? mat3(gbufferModelViewInverse) * normalize(rawN) : vec3(0.0, 1.0, 0.0);
                    worldNormal = (dot(worldRaw, worldRaw) > 1e-8) ? normalize(worldRaw) : vec3(0.0, 1.0, 0.0);
                """ + pbrSetup + """

                    float mat = 0.0;
                    if (abs(mc_Entity.x - 10002.0) < 0.5) mat = 1.0 / 255.0;
                    else if (abs(mc_Entity.x - 10001.0) < 0.5) mat = 5.0 / 255.0;
                    else if (abs(mc_Entity.x - 10003.0) < 0.5) mat = 2.0 / 255.0;
                    else if (abs(mc_Entity.x - 10004.0) < 0.5) mat = 3.0 / 255.0;
                    else if (abs(mc_Entity.x - 10005.0) < 0.5) mat = 4.0 / 255.0;
                    else if (abs(mc_Entity.x - 10006.0) < 0.5) mat = 6.0 / 255.0;
                    materialId = mat;
                }
                """;
    }

    private static String generateTerrainFsh(String terrainTint, boolean pbrEnabled, boolean pomEnabled, int pbrMode,
                                             float normalStrength, float autoBump, float aoStrength,
                                             float pomDepth, int pomSteps, float pomSelfShadow, float pomMaxDist,
                                             boolean retroTerrain, String retroHelper, boolean emissiveEnabled) {
        String retroVaryings = retroTerrain ? "varying vec2 retroTileMin;\nvarying vec2 retroTileSpan;\n" : "";
        String retroFn = retroTerrain ? retroHelper : "";
        if (!pbrEnabled) {
            String albedoSample = retroTerrain
                    ? "    vec2 dUvDx = dFdx(texcoord.st);\n    vec2 dUvDy = dFdy(texcoord.st);\n    vec4 albedo = ambSampleRetroTexture(gtexture, texcoord.st, dUvDx, dUvDy, retroTileMin, retroTileSpan, true) * glcolor;"
                    : "    vec4 albedo = texture2D(gtexture, texcoord.st) * glcolor;";
            return """
                    /* Generated by Ambiantica Shader Studio */
                    #version 330 compatibility

                    /* DRAWBUFFERS:012 */

                    uniform sampler2D gtexture;
                    uniform sampler2D lightmap;
                    uniform float alphaTestRef;

                    varying vec4 lmcoord;
                    varying vec4 texcoord;
                    varying vec4 glcolor;
                    varying vec3 worldNormal;
                    varying float materialId;
                    """ + retroVaryings + "\n" + retroFn + """

                    void main() {
                    """ + albedoSample + """
                        if (albedo.a < alphaTestRef) discard;

                        vec4 lm = texture2D(lightmap, lmcoord.st);
                        vec4 finalCol = albedo * lm * (""" + terrainTint + """
                    );

                        gl_FragData[0] = finalCol;
                        gl_FragData[1] = vec4(materialId, clamp(lmcoord.s, 0.0, 1.0), clamp(lmcoord.t, 0.0, 1.0), 1.0);
                        gl_FragData[2] = vec4(normalize(worldNormal) * 0.5 + 0.5, 1.0);
                    }
                    """;
        }

        String pomVaryings = (pomEnabled
                ? "varying vec2 pomTileMin;\nvarying vec2 pomTileSpan;\nvarying vec3 viewPosFrag;\nuniform vec3 sunPosition;\n"
                : "varying vec3 viewPosFrag;\n") + retroVaryings;
        String pomBlock = (pomEnabled ? """
                    vec2 clampPomUv(vec2 candidate, vec2 pad) {
                        return clamp(candidate, pomTileMin + pad, pomTileMin + pomTileSpan - pad);
                    }
                """ : "") + retroFn;
        String pbrAlbedoExpr = retroTerrain
                ? "ambSampleRetroTexture(gtexture, sampleUv, dUvDx, dUvDy, retroTileMin, retroTileSpan, true) * glcolor"
                : "textureGrad(gtexture, sampleUv, dUvDx, dUvDy) * glcolor";

        return String.format(java.util.Locale.US, """
                /* Generated by Ambiantica Shader Studio */
                #version 330 compatibility

                /* DRAWBUFFERS:%s */

                uniform sampler2D gtexture;
                uniform sampler2D lightmap;
                uniform sampler2D normals;
                uniform sampler2D specular;
                uniform mat4 gbufferModelViewInverse;
                uniform float alphaTestRef;

                varying vec4 lmcoord;
                varying vec4 texcoord;
                varying vec4 glcolor;
                varying vec3 worldNormal;
                varying float materialId;
                varying vec3 worldTangent;
                varying float tangentSign;
                %s

                %s
                void main() {
                    vec2 dUvDx = dFdx(texcoord.st);
                    vec2 dUvDy = dFdy(texcoord.st);
                    vec3 baseN = (dot(worldNormal, worldNormal) > 1e-6) ? normalize(worldNormal) : vec3(0.0, 1.0, 0.0);
                    vec3 rawT = worldTangent - baseN * dot(worldTangent, baseN);
                    vec3 tW = (dot(rawT, rawT) > 1e-6) ? normalize(rawT)
                            : normalize(cross(abs(baseN.y) < 0.9 ? vec3(0.0, 1.0, 0.0) : vec3(1.0, 0.0, 0.0), baseN));
                    vec3 bRaw = cross(tW, baseN) * tangentSign;
                    vec3 bW = (dot(bRaw, bRaw) > 1e-6) ? normalize(bRaw) : normalize(cross(baseN, tW));
                    mat3 tbnW = mat3(tW, bW, baseN);

                    float fragDist = length(viewPosFrag);
                    vec2 sampleUv = texcoord.st;
                    float pomShadow = 1.0;
                    %s

                    vec4 albedo = %s;
                    if (albedo.a < alphaTestRef) discard;

                    vec4 normTex = textureGrad(normals, sampleUv, dUvDx, dUvDy);
                    vec4 specTex = textureGrad(specular, sampleUv, dUvDx, dUvDy);

                    bool isFoliageOrPlant = abs(materialId - 1.0 / 255.0) < 0.002 || abs(materialId - 5.0 / 255.0) < 0.002;
                    vec2 nXY = normTex.xy * 2.0 - 1.0;
                    bool isDummyFlat = (abs(normTex.x - 0.5) < 0.015 && abs(normTex.y - 0.5) < 0.015
                            && normTex.z > 0.992 && normTex.a > 0.992 && dot(specTex.rgb, vec3(1.0)) < 0.01);
                    bool hasPackNormal = (dot(nXY, nXY) > 0.0008) && (%d != 2);
                    vec3 finalWorldN = baseN;
                    if (hasPackNormal) {
                        float nz = sqrt(max(1.0 - dot(nXY, nXY), 0.0));
                        vec3 tsN = normalize(vec3(nXY * %.4f, max(nz, 0.12)));
                        finalWorldN = normalize(tbnW * tsN);
                    } else if (!isFoliageOrPlant && albedo.a > 0.90 && (%d == 2 || (%d == 0 && isDummyFlat)) && %.4f > 0.001) {
                        float distFade = 1.0 - smoothstep(14.0, 38.0, fragDist);
                        if (distFade > 0.01) {
                            vec2 texStep = clamp(max(abs(dUvDx), abs(dUvDy)) * 0.65, vec2(1.0 / 4096.0), vec2(1.0 / 1024.0));
                            vec4 sR = textureGrad(gtexture, sampleUv + vec2(texStep.x, 0.0), dUvDx, dUvDy) * glcolor;
                            vec4 sD = textureGrad(gtexture, sampleUv + vec2(0.0, texStep.y), dUvDx, dUvDy) * glcolor;
                            float lumC = dot(albedo.rgb, vec3(0.299, 0.587, 0.114));
                            float lumR = dot(sR.rgb, vec3(0.299, 0.587, 0.114));
                            float lumD = dot(sD.rgb, vec3(0.299, 0.587, 0.114));
                            float gx = (sR.a > 0.85 && abs(sR.a - albedo.a) < 0.10) ? clamp((lumC - lumR) * (%.4f * 2.2), -0.32, 0.32) : 0.0;
                            float gy = (sD.a > 0.85 && abs(sD.a - albedo.a) < 0.10) ? clamp((lumC - lumD) * (%.4f * 2.2), -0.32, 0.32) : 0.0;
                            vec3 tsAuto = normalize(vec3(gx * distFade, gy * distFade, 1.0));
                            finalWorldN = normalize(tbnW * tsAuto);
                        }
                    }

                    bool hasPackAo = (%d != 2) && !isDummyFlat && (normTex.z < 0.996);
                    float microAo = hasPackAo ? mix(1.0, clamp(normTex.z, 0.32, 1.0), %.4f) : 1.0;
                    float emissive = (specTex.a < 0.996 && specTex.a > 0.002) ? specTex.a : 0.0;
                    float smoothOut = specTex.r;
                    float f0Out = specTex.g;
                    if (%d != 1 && specTex.r < 0.005 && specTex.g < 0.005 && abs(materialId - 4.0 / 255.0) < 0.002) {
                        smoothOut = 0.85;
                        f0Out = 0.04;
                    }

                    vec4 lm = texture2D(lightmap, lmcoord.st);
                    vec4 finalCol = albedo * lm * microAo * pomShadow * (%s);

                    gl_FragData[0] = finalCol;
                    gl_FragData[1] = vec4(materialId, clamp(lmcoord.s, 0.0, 1.0), clamp(lmcoord.t, 0.0, 1.0), 1.0);
                    gl_FragData[2] = vec4(finalWorldN * 0.5 + 0.5, 1.0);
                    gl_FragData[3] = vec4(smoothOut, f0Out, specTex.b, emissive);
                %s
                }
                """,
                emissiveEnabled ? "01278" : "0127",
                pomVaryings,
                pomBlock,
                pomEnabled ? String.format(java.util.Locale.US, """
                    if (%d != 2 && abs(materialId - 1.0 / 255.0) > 0.002 && abs(materialId - 5.0 / 255.0) > 0.002 && pomTileSpan.x > 0.0005 && pomTileSpan.y > 0.0005 && dot(viewPosFrag, viewPosFrag) > 1e-6 && fragDist < %.2f) {
                        vec3 vRaw = mat3(gbufferModelViewInverse) * normalize(-viewPosFrag);
                        vec3 vW = (dot(vRaw, vRaw) > 1e-6) ? normalize(vRaw) : baseN;
                        vec3 vTS = vec3(dot(vW, tW), dot(vW, bW), dot(vW, baseN));
                        vec2 tilePad = min(pomTileSpan * 0.04, max(abs(dUvDx), abs(dUvDy)) * 0.5 + vec2(1e-5));
                        vec2 clampedBase = clampPomUv(sampleUv, tilePad);
                        float h0 = textureGrad(normals, clampedBase, dUvDx, dUvDy).a;
                        if (h0 < 0.998 && abs(vTS.z) > 0.05) {
                            float pomFade = 1.0 - smoothstep(%.2f * 0.65, %.2f, fragDist);
                            vec2 maxOffset = (vTS.xy / max(abs(vTS.z), 0.22)) * pomTileSpan * (%.4f * 1.35 * pomFade);
                            vec2 stepUv = maxOffset / float(%d);
                            float stepLayer = 1.0 / float(%d);
                            float curLayer = 0.0;
                            vec2 curUv = clampedBase;
                            float curH = h0;
                            for (int i = 0; i < %d; i++) {
                                if (curLayer >= curH) break;
                                curUv -= stepUv;
                                curLayer += stepLayer;
                                curH = textureGrad(normals, clampPomUv(curUv, tilePad), dUvDx, dUvDy).a;
                            }
                            vec2 prevUv = curUv + stepUv;
                            float afterD = curH - curLayer;
                            float beforeD = textureGrad(normals, clampPomUv(prevUv, tilePad), dUvDx, dUvDy).a - curLayer + stepLayer;
                            float w = clamp(afterD / max(afterD - beforeD, 0.0001), 0.0, 1.0);
                            sampleUv = clampPomUv(mix(curUv, prevUv, w), tilePad);
                            float hitH = textureGrad(normals, sampleUv, dUvDx, dUvDy).a;
                            if (%.4f > 0.001 && hitH < 0.98 && dot(sunPosition, sunPosition) > 0.0001) {
                                vec3 sW = normalize(mat3(gbufferModelViewInverse) * normalize(sunPosition));
                                vec3 sTS = vec3(dot(sW, tW), dot(sW, bW), dot(sW, baseN));
                                if (sTS.z > 0.08) {
                                    vec2 shStep = (sTS.xy / max(sTS.z, 0.25)) * pomTileSpan * (%.4f * 1.2) / 5.0;
                                    float occ = 0.0;
                                    for (int s = 1; s <= 5; s++) {
                                        float sh = textureGrad(normals, clampPomUv(sampleUv + shStep * float(s), tilePad), dUvDx, dUvDy).a;
                                        occ = max(occ, (sh - (hitH + float(s) * 0.12)) * 2.2);
                                    }
                                    pomShadow = mix(1.0, clamp(1.0 - occ, 0.32, 1.0), %.4f * pomFade);
                                }
                            }
                        }
                    }
                    """, pbrMode, pomMaxDist, pomMaxDist, pomMaxDist, pomDepth, pomSteps, pomSteps, pomSteps, pomSelfShadow, pomDepth, pomSelfShadow) : "",
                pbrAlbedoExpr,
                pbrMode, normalStrength, pbrMode, pbrMode, autoBump, autoBump, autoBump, pbrMode, aoStrength, pbrMode, terrainTint,
                !emissiveEnabled ? "" : """
                    float emitMat = (abs(materialId - 3.0 / 255.0) < 0.002 || abs(materialId - 6.0 / 255.0) < 0.002)
                            ? smoothstep(0.30, 0.70, max(albedo.r, max(albedo.g, albedo.b))) : 0.0;
                    vec3 radiance = albedo.rgb * lm.rgb * max(emitMat, smoothstep(0.02, 0.15, emissive));
                    gl_FragData[4] = vec4(radiance, abs(viewPosFrag.z) * (radiance.r + radiance.g + radiance.b));
                """);
    }

    private static String generateWaterVsh(boolean waterEnabled, float waveHeight, float waveSpeed,
                                           boolean curveEnabled, int curveMode, float curveStrength, float curveStart, float curveSpeed,
                                           boolean anyRetroWater) {
        StringBuilder waveCodeSb = new StringBuilder();
        if (waterEnabled || curveEnabled) {
            waveCodeSb.append("    vec3 playerPos = (gbufferModelViewInverse * viewPos).xyz;\n");
            waveCodeSb.append("    vec3 absWorld = playerPos + cameraPosition;\n");
            if (waterEnabled) {
                waveCodeSb.append(String.format(java.util.Locale.US,
                        "    if (abs(mc_Entity.x - 10003.0) < 0.5) {\n" +
                        "        float t = frameTimeCounter * %.4f;\n" +
                        "        float wave = sin(absWorld.x * 1.9 + t * 2.1) * cos(absWorld.z * 1.7 + t * 1.6) * %.4f;\n" +
                        "        playerPos.y += wave;\n" +
                        "    }\n",
                        waveSpeed, waveHeight));
            }
            if (curveEnabled) {
                waveCodeSb.append(String.format(java.util.Locale.US,
                        "    playerPos.y += evalWorldCurvatureOffset(playerPos, absWorld, %d, %.6f, %.2f, %.2f);\n",
                        curveMode, curveStrength, curveStart, curveSpeed));
            }
            waveCodeSb.append("    viewPos = gbufferModelView * vec4(playerPos, 1.0);\n");
        }
        String waveCode = waveCodeSb.toString();
        String retroAttr = anyRetroWater ? "attribute vec2 mc_midTexCoord;\n" : "";
        String retroVar = anyRetroWater ? "varying vec2 retroTileMin;\nvarying vec2 retroTileSpan;\nvarying float retroHasTile;\n" : "";
        String retroBody = anyRetroWater
                ? """
                    if (dot(mc_midTexCoord, mc_midTexCoord) > 1e-8) {
                        vec2 retroHalfTile = abs(texcoord.st - mc_midTexCoord);
                        retroTileMin = mc_midTexCoord - retroHalfTile;
                        retroTileSpan = max(retroHalfTile * 2.0, vec2(1e-6));
                        retroHasTile = 1.0;
                    } else {
                        retroTileMin = vec2(0.0);
                        retroTileSpan = vec2(0.0);
                        retroHasTile = 0.0;
                    }
                """ : "";

        return """
                /* Generated by Ambiantica Shader Studio */
                #version 330 compatibility

                attribute vec4 mc_Entity;
                """ + retroAttr + """

                uniform float frameTimeCounter;
                uniform vec3 cameraPosition;
                uniform mat4 gbufferModelView;
                uniform mat4 gbufferModelViewInverse;

                varying vec4 lmcoord;
                varying vec4 texcoord;
                varying vec4 glcolor;
                varying vec3 worldNormal;
                varying float isWaterBlock;
                """ + retroVar + """

                """ + (curveEnabled ? curvatureGlslHelper() : "") + """
                void main() {
                    texcoord = gl_TextureMatrix[0] * gl_MultiTexCoord0;
                    lmcoord = gl_TextureMatrix[1] * gl_MultiTexCoord1;
                    glcolor = gl_Color;

                    vec4 viewPos = gl_ModelViewMatrix * gl_Vertex;
                """ + waveCode + """
                    gl_Position = gl_ProjectionMatrix * viewPos;

                    vec3 rawN = gl_NormalMatrix * gl_Normal;
                    vec3 worldRaw = (dot(rawN, rawN) > 1e-8) ? mat3(gbufferModelViewInverse) * normalize(rawN) : vec3(0.0, 1.0, 0.0);
                    worldNormal = (dot(worldRaw, worldRaw) > 1e-8) ? normalize(worldRaw) : vec3(0.0, 1.0, 0.0);
                    isWaterBlock = (abs(mc_Entity.x - 10003.0) < 0.5) ? 1.0 : 0.0;
                """ + retroBody + """
                }
                """;
    }

    private static String generateWaterFsh(boolean pbrEnabled, boolean retroWater, boolean retroGlass, String retroHelper, boolean emissiveEnabled) {
        String db = pbrEnabled ? "/* DRAWBUFFERS:0127" + (emissiveEnabled ? "8" : "") + " */" : "/* DRAWBUFFERS:012 */";
        String pbrOut = pbrEnabled
                ? "    float smoothWater = (isWaterBlock > 0.5) ? 0.94 : 0.85;\n" +
                  "    float f0Water = (isWaterBlock > 0.5) ? 0.02 : 0.04;\n" +
                  // gl_FragData[n] targets the n-th DRAWBUFFERS entry, so colortex7 is slot 3 of "0127"
                  "    gl_FragData[3] = vec4(smoothWater, f0Water, 0.0, 0.0);\n"
                  + (emissiveEnabled ? "    gl_FragData[4] = vec4(0.0);\n" : "")
                : "";
        boolean anyRetro = retroWater || retroGlass;
        String retroVar = anyRetro ? "varying vec2 retroTileMin;\nvarying vec2 retroTileSpan;\nvarying float retroHasTile;\n" : "";
        String retroFn = anyRetro ? retroHelper : "";
        String albedoExpr = anyRetro
                ? "    vec2 dUvDx = dFdx(texcoord.st);\n    vec2 dUvDy = dFdy(texcoord.st);\n    bool useRetroTex = (isWaterBlock > 0.5) ? "
                  + retroWater + " : " + retroGlass + ";\n    vec4 albedo = (useRetroTex ? ambSampleRetroTexture(gtexture, texcoord.st, dUvDx, dUvDy, retroTileMin, retroTileSpan, retroHasTile > 0.5) : texture2D(gtexture, texcoord.st)) * glcolor;"
                : "    vec4 albedo = texture2D(gtexture, texcoord.st) * glcolor;";
        return """
                /* Generated by Ambiantica Shader Studio */
                #version 330 compatibility

                """ + db + """

                uniform sampler2D gtexture;
                uniform sampler2D lightmap;

                varying vec4 lmcoord;
                varying vec4 texcoord;
                varying vec4 glcolor;
                varying vec3 worldNormal;
                varying float isWaterBlock;
                """ + retroVar + "\n" + retroFn + """

                void main() {
                """ + albedoExpr + """
                    if (albedo.a < 0.01) discard;

                    vec4 lm = texture2D(lightmap, lmcoord.st);
                    float mat = (isWaterBlock > 0.5) ? (2.0 / 255.0) : (4.0 / 255.0);

                    gl_FragData[0] = albedo * lm;
                    gl_FragData[1] = vec4(mat, clamp(lmcoord.s, 0.0, 1.0), clamp(lmcoord.t, 0.0, 1.0), 1.0);
                    gl_FragData[2] = vec4(normalize(worldNormal) * 0.5 + 0.5, 1.0);
                """ + pbrOut + """
                }
                """;
    }

    private static String generateEntityVsh(boolean pbrEnabled, boolean curveEnabled, int curveMode,
                                            float curveStrength, float curveStart, float curveSpeed) {
        String pbrAttr = pbrEnabled ? "attribute vec4 at_tangent;\n" : "";
        String pbrVar = pbrEnabled ? "varying vec3 worldTangent;\nvarying float tangentSign;\n" : "";
        String pbrSetup = pbrEnabled
                ? "    vec3 rawT = gl_NormalMatrix * at_tangent.xyz;\n" +
                  "    vec3 wT = (dot(rawT, rawT) > 1e-8) ? mat3(gbufferModelViewInverse) * normalize(rawT) : vec3(1.0, 0.0, 0.0);\n" +
                  "    worldTangent = (dot(wT, wT) > 1e-8) ? normalize(wT) : vec3(1.0, 0.0, 0.0);\n" +
                  "    tangentSign = (at_tangent.w < 0.0) ? -1.0 : 1.0;\n"
                : "";
        String curveUniforms = curveEnabled
                ? "uniform float frameTimeCounter;\nuniform vec3 cameraPosition;\nuniform mat4 gbufferModelView;\n"
                : "";
        String curveHelper = curveEnabled ? curvatureGlslHelper() : "";
        String posTransform = curveEnabled
                ? curvedEntityPositionGlsl(curveMode, curveStrength, curveStart, curveSpeed)
                : "    gl_Position = ftransform();\n";
        return """
                /* Generated by Ambiantica Shader Studio */
                #version 330 compatibility

                """ + pbrAttr + curveUniforms + """
                uniform mat4 gbufferModelViewInverse;

                varying vec4 lmcoord;
                varying vec4 texcoord;
                varying vec4 glcolor;
                varying vec3 worldNormal;
                """ + pbrVar + curveHelper + """

                void main() {
                    texcoord = gl_TextureMatrix[0] * gl_MultiTexCoord0;
                    lmcoord = gl_TextureMatrix[1] * gl_MultiTexCoord1;
                    glcolor = gl_Color;
                """ + posTransform + """

                    vec3 rawN = gl_NormalMatrix * gl_Normal;
                    vec3 worldRaw = (dot(rawN, rawN) > 1e-8) ? mat3(gbufferModelViewInverse) * normalize(rawN) : vec3(0.0, 1.0, 0.0);
                    worldNormal = (dot(worldRaw, worldRaw) > 1e-8) ? normalize(worldRaw) : vec3(0.0, 1.0, 0.0);
                """ + pbrSetup + """
                }
                """;
    }

    private static String generateEntityFsh(boolean pbrEnabled, int pbrMode, float normalStrength, float autoBump, float matIdNormalized,
                                            boolean retroActive, String retroHelper, boolean emissiveEnabled) {
        String retroFn = retroActive ? retroHelper : "";
        if (!pbrEnabled) {
            String albedoLine = retroActive
                    ? "    vec2 dUvDx = dFdx(texcoord.st);\n    vec2 dUvDy = dFdy(texcoord.st);\n    vec4 albedo = ambSampleRetroTexture(gtexture, texcoord.st, dUvDx, dUvDy, vec2(0.0), vec2(0.0), false) * glcolor;"
                    : "    vec4 albedo = texture2D(gtexture, texcoord.st) * glcolor;";
            return String.format(java.util.Locale.US, """
                    /* Generated by Ambiantica Shader Studio */
                    #version 330 compatibility

                    /* DRAWBUFFERS:012 */

                    uniform sampler2D gtexture;
                    uniform sampler2D lightmap;
                    uniform vec4 entityColor;
                    uniform float alphaTestRef;

                    varying vec4 lmcoord;
                    varying vec4 texcoord;
                    varying vec4 glcolor;
                    varying vec3 worldNormal;
                    %s

                    void main() {
                    %s
                        if (albedo.a < alphaTestRef) discard;
                        albedo.rgb = mix(albedo.rgb, entityColor.rgb, entityColor.a);

                        vec4 lm = texture2D(lightmap, lmcoord.st);
                        gl_FragData[0] = albedo * lm;
                        gl_FragData[1] = vec4(%.6f, clamp(lmcoord.s, 0.0, 1.0), clamp(lmcoord.t, 0.0, 1.0), 1.0);
                        gl_FragData[2] = vec4(normalize(worldNormal) * 0.5 + 0.5, 1.0);
                    }
                    """, retroFn, albedoLine, matIdNormalized);
        }
        String pbrAlbedoLine = retroActive
                ? "ambSampleRetroTexture(gtexture, texcoord.st, dUvDx, dUvDy, vec2(0.0), vec2(0.0), false) * glcolor"
                : "texture2D(gtexture, texcoord.st) * glcolor";
        return String.format(java.util.Locale.US, """
                /* Generated by Ambiantica Shader Studio */
                #version 330 compatibility

                /* DRAWBUFFERS:%s */

                uniform sampler2D gtexture;
                uniform sampler2D lightmap;
                uniform sampler2D normals;
                uniform sampler2D specular;
                uniform mat4 gbufferModelViewInverse;
                uniform vec4 entityColor;
                uniform float alphaTestRef;

                varying vec4 lmcoord;
                varying vec4 texcoord;
                varying vec4 glcolor;
                varying vec3 worldNormal;
                varying vec3 worldTangent;
                varying float tangentSign;
                %s

                void main() {
                    vec2 dUvDx = dFdx(texcoord.st);
                    vec2 dUvDy = dFdy(texcoord.st);
                    vec4 albedo = %s;
                    if (albedo.a < alphaTestRef) discard;
                    albedo.rgb = mix(albedo.rgb, entityColor.rgb, entityColor.a);

                    vec4 normTex = texture2D(normals, texcoord.st);
                    vec4 specTex = texture2D(specular, texcoord.st);
                    vec3 baseN = (dot(worldNormal, worldNormal) > 1e-6) ? normalize(worldNormal) : vec3(0.0, 1.0, 0.0);
                    vec3 rawT = worldTangent - baseN * dot(worldTangent, baseN);
                    vec3 tW = (dot(rawT, rawT) > 1e-6) ? normalize(rawT)
                            : normalize(cross(abs(baseN.y) < 0.9 ? vec3(0.0, 1.0, 0.0) : vec3(1.0, 0.0, 0.0), baseN));
                    vec3 bRaw = cross(tW, baseN) * tangentSign;
                    vec3 bW = (dot(bRaw, bRaw) > 1e-6) ? normalize(bRaw) : normalize(cross(baseN, tW));
                    mat3 tbnW = mat3(tW, bW, baseN);

                    vec2 nXY = normTex.xy * 2.0 - 1.0;
                    bool isDummyFlat = (abs(normTex.x - 0.5) < 0.015 && abs(normTex.y - 0.5) < 0.015
                            && normTex.z > 0.992 && normTex.a > 0.992 && dot(specTex.rgb, vec3(1.0)) < 0.01);
                    vec3 finalWorldN = baseN;
                    if (dot(nXY, nXY) > 0.0008 && %d != 2) {
                        vec3 tsN = normalize(vec3(nXY * %.4f, max(sqrt(max(1.0 - dot(nXY, nXY), 0.0)), 0.12)));
                        finalWorldN = normalize(tbnW * tsN);
                    } else if ((%d == 2 || (%d == 0 && isDummyFlat)) && %.4f > 0.001) {
                        vec2 texStep = clamp(max(abs(dUvDx), abs(dUvDy)) * 0.65, vec2(1.0 / 4096.0), vec2(1.0 / 1024.0));
                        vec4 sR = textureGrad(gtexture, texcoord.st + vec2(texStep.x, 0.0), dUvDx, dUvDy) * glcolor;
                        vec4 sD = textureGrad(gtexture, texcoord.st + vec2(0.0, texStep.y), dUvDx, dUvDy) * glcolor;
                        float lumC = dot(albedo.rgb, vec3(0.299, 0.587, 0.114));
                        float lumR = dot(mix(sR.rgb, entityColor.rgb, entityColor.a), vec3(0.299, 0.587, 0.114));
                        float lumD = dot(mix(sD.rgb, entityColor.rgb, entityColor.a), vec3(0.299, 0.587, 0.114));
                        float gx = (abs(sR.a - albedo.a) < 0.15) ? clamp((lumC - lumR) * (%.4f * 2.0), -0.30, 0.30) : 0.0;
                        float gy = (abs(sD.a - albedo.a) < 0.15) ? clamp((lumC - lumD) * (%.4f * 2.0), -0.30, 0.30) : 0.0;
                        vec3 tsAuto = normalize(vec3(gx, gy, 1.0));
                        finalWorldN = normalize(tbnW * tsAuto);
                    }
                    float emissive = (specTex.a < 0.996 && specTex.a > 0.002) ? specTex.a : 0.0;

                    vec4 lm = texture2D(lightmap, lmcoord.st);
                    gl_FragData[0] = albedo * lm;
                    gl_FragData[1] = vec4(%.6f, clamp(lmcoord.s, 0.0, 1.0), clamp(lmcoord.t, 0.0, 1.0), 1.0);
                    gl_FragData[2] = vec4(finalWorldN * 0.5 + 0.5, 1.0);
                    gl_FragData[3] = vec4(specTex.r, specTex.g, specTex.b, emissive);
                %s
                }
                """, emissiveEnabled ? "01278" : "0127", retroFn, pbrAlbedoLine, pbrMode, normalStrength, pbrMode, pbrMode, autoBump, autoBump, autoBump, matIdNormalized,
                emissiveEnabled ? "    gl_FragData[4] = vec4(0.0);" : "");
    }

    private static String generateShadowVsh(boolean wavingEnabled, float windStrength, float windSpeed,
                                            boolean curveEnabled, int curveMode, float curveStrength, float curveStart, float curveSpeed) {
        StringBuilder waveSb = new StringBuilder();
        if (wavingEnabled || curveEnabled) {
            waveSb.append("    vec3 shadowWorld = (shadowModelViewInverse * viewPos).xyz;\n");
            waveSb.append("    vec3 absWorld = shadowWorld + cameraPosition;\n");
            if (wavingEnabled) {
                waveSb.append(String.format(java.util.Locale.US,
                        "    float isTopVertex = step(gl_MultiTexCoord0.t, mc_midTexCoord.t);\n" +
                        "    shadowWorld += computeFoliageWind(absWorld, mc_Entity.x, isTopVertex, %.4f, %.4f);\n",
                        windStrength, windSpeed));
            }
            if (curveEnabled) {
                waveSb.append(String.format(java.util.Locale.US,
                        "    shadowWorld.y += evalWorldCurvatureOffset(shadowWorld, absWorld, %d, %.6f, %.2f, %.2f);\n",
                        curveMode, curveStrength, curveStart, curveSpeed));
            }
            waveSb.append("    viewPos = shadowModelView * vec4(shadowWorld, 1.0);\n");
        }
        String waveCall = waveSb.toString();

        return """
                /* Generated by Ambiantica Shader Studio */
                #version 330 compatibility

                attribute vec4 mc_Entity;
                attribute vec2 mc_midTexCoord;

                uniform float frameTimeCounter;
                uniform vec3 cameraPosition;
                uniform mat4 shadowModelView;
                uniform mat4 shadowModelViewInverse;

                varying vec4 texcoord;
                varying vec4 glcolor;
                varying float isCutoutFoliage;
                varying float isWaterBlock;

                """ + (wavingEnabled ? windGlslHelper() : "")
                  + (curveEnabled ? curvatureGlslHelper() : "") + """
                void main() {
                    texcoord = gl_TextureMatrix[0] * gl_MultiTexCoord0;
                    glcolor = gl_Color;
                    isCutoutFoliage = (abs(mc_Entity.x - 10001.0) < 0.5 || abs(mc_Entity.x - 10002.0) < 0.5) ? 1.0 : 0.0;
                    isWaterBlock = (abs(mc_Entity.x - 10003.0) < 0.5) ? 1.0 : 0.0;

                    vec4 viewPos = gl_ModelViewMatrix * gl_Vertex;
                """ + waveCall + """
                    vec4 sClip = gl_ProjectionMatrix * viewPos;
                    float sDist = length(sClip.xy);
                    sClip.xy /= mix(1.0, max(sDist, 0.0001), 0.85);
                    gl_Position = sClip;
                }
                """;
    }

    private static String generateShadowFsh(ShadowPass pass) {
        return """
                /* Generated by Ambiantica Shader Studio */
                #version 330 compatibility

                /* DRAWBUFFERS:""" + pass.drawBuffers + " */" + """


                uniform sampler2D gtexture;
                uniform float alphaTestRef;

                varying vec4 texcoord;
                varying vec4 glcolor;
                varying float isCutoutFoliage;
                varying float isWaterBlock;

                void main() {
                    // Water is translucent too, but it must not act as stained glass in shadowtex0/shadowcolor0
                    if (isWaterBlock > 0.5) discard;
                    // Sample mip-0 explicitly so 16x16 cutout holes inside tree leaves are never blurred shut,
                    // while allowing translucent stained glass (non-foliage alpha < 0.45) to write into shadowcolor0.
                    vec4 albedo = textureGrad(gtexture, texcoord.st, vec2(0.0), vec2(0.0)) * glcolor;
                    float cutThresh = (isCutoutFoliage > 0.5) ? max(alphaTestRef, 0.45) : max(alphaTestRef, 0.02);
                    if (albedo.a < cutThresh) discard;
                    gl_FragData[0] = albedo;
                """ + pass.blockerFlag + """
                }
                """;
    }

    private static String generateWeatherVsh(float windSlant, float fallSpeed) {
        return String.format(java.util.Locale.US, """
                /* Generated by Ambiantica Shader Studio */
                #version 330 compatibility

                uniform float frameTimeCounter;
                uniform mat4 gbufferModelView;
                uniform mat4 gbufferModelViewInverse;

                varying vec4 lmcoord;
                varying vec4 texcoord;
                varying vec4 glcolor;

                void main() {
                    vec4 rawTex = gl_TextureMatrix[0] * gl_MultiTexCoord0;
                    rawTex.t -= frameTimeCounter * (%.4f - 1.0) * 1.35;
                    texcoord = rawTex;
                    lmcoord = gl_TextureMatrix[1] * gl_MultiTexCoord1;
                    glcolor = gl_Color;

                    vec4 viewPos = gl_ModelViewMatrix * gl_Vertex;
                    float slant = %.4f;
                    if (abs(slant) > 0.0001) {
                        vec3 playerPos = (gbufferModelViewInverse * viewPos).xyz;
                        playerPos.x += playerPos.y * slant;
                        playerPos.z += playerPos.y * (slant * 0.45);
                        viewPos = gbufferModelView * vec4(playerPos, 1.0);
                    }
                    gl_Position = gl_ProjectionMatrix * viewPos;
                }
                """, fallSpeed, windSlant);
    }

    private static String generateWeatherFsh(String rainColor, float opacity, int modeCode) {
        return String.format(java.util.Locale.US, """
                /* Generated by Ambiantica Shader Studio */
                #version 330 compatibility

                /* DRAWBUFFERS:0 */

                uniform sampler2D gtexture;
                uniform sampler2D lightmap;

                varying vec4 lmcoord;
                varying vec4 texcoord;
                varying vec4 glcolor;

                void main() {
                    vec4 tex = texture2D(gtexture, texcoord.st);
                    if (tex.a < 0.004) discard;
                    vec4 lm = texture2D(lightmap, lmcoord.st);
                    vec4 customCol = %s;
                    float op = %.4f;
                    int mode = %d;

                    vec3 rgb;
                    float alpha = tex.a * glcolor.a * op;
                    if (mode == 1) {
                        float luma = dot(tex.rgb, vec3(0.299, 0.587, 0.114));
                        rgb = mix(tex.rgb * glcolor.rgb, customCol.rgb * (0.45 + luma * 0.85), 0.72) * lm.rgb;
                        alpha = clamp(pow(tex.a, 0.72) * glcolor.a * op * 1.25, 0.0, 1.0);
                    } else if (mode == 2) {
                        float luma = clamp(dot(tex.rgb, vec3(0.35, 0.45, 0.20)) * 1.45, 0.25, 1.25);
                        rgb = customCol.rgb * luma * lm.rgb;
                    } else if (mode == 3) {
                        rgb = tex.rgb * glcolor.rgb * customCol.rgb * lm.rgb;
                    } else {
                        float luma = clamp(dot(tex.rgb, vec3(0.30, 0.50, 0.20)) * 1.35, 0.35, 1.2);
                        rgb = mix(tex.rgb * glcolor.rgb, customCol.rgb * luma, 0.65) * lm.rgb;
                        alpha *= 0.78;
                    }
                    gl_FragData[0] = vec4(rgb, clamp(alpha, 0.0, 1.0));
                }
                """, rainColor, opacity, modeCode);
    }

    private static float parseFloatSafe(String s, float fallback) {
        try {
            return Float.parseFloat(s.trim());
        } catch (Exception e) {
            return fallback;
        }
    }
}
