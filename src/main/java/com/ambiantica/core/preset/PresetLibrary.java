// Modified by AI (Claude) for Ambiantica bug fixes. Original source: https://github.com/CameleonGamer/Ambiantica
package com.ambiantica.core.preset;

import com.ambiantica.core.graph.Node;
import com.ambiantica.core.graph.NodeGraph;
import com.ambiantica.core.graph.NodeRegistry;
import com.ambiantica.nodes.impl.*;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Built-in starting templates and presets for quick shader creation.
 */
public class PresetLibrary {

    public record Preset(String id, String name, String description, String category) {}

    /** One node of a linear chain: pin overrides, then node properties. */
    private record Step(String typeId, Map<String, String> pins, Map<String, String> props) {
        private static Step of(String typeId, String... pins) {
            return new Step(typeId, pairs(pins), Map.of());
        }

        private Step with(String... properties) {
            return new Step(typeId, pins, pairs(properties));
        }

        private static Map<String, String> pairs(String... kv) {
            Map<String, String> map = new LinkedHashMap<>();
            for (int i = 0; i < kv.length; i += 2) {
                map.put(kv[i], kv[i + 1]);
            }
            return map;
        }
    }

    /** Presets that are a single color chain: scene, then lighting, sky, atmosphere, and lens effects last. */
    private static final Map<String, List<Step>> CHAIN_PRESETS = Map.of(
            "golden_autumn_rays", List.of(
                    Step.of("fx_waving_foliage", "foliageTint", "vec4(1.60, 0.88, 0.30, 1.0)", "recolor", "0.85", "windStrength", "1.3", "windSpeed", "1.2"),
                    Step.of("lighting_shadow_map", "shadowColor", "vec4(0.46, 0.38, 0.46, 1.0)", "strength", "0.65", "softness", "2.2", "sunBoost", "1.18"),
                    Step.of("lighting_subsurface", "scatterTint", "vec4(1.0, 0.62, 0.20, 1.0)", "intensity", "1.70"),
                    Step.of("atmosphere_sky_gradient", "zenithColor", "vec4(0.36, 0.50, 0.74, 1.0)", "horizonColor", "vec4(1.0, 0.80, 0.54, 1.0)", "blendStrength", "0.75"),
                    Step.of("atmosphere_ground_mist", "mistColor", "vec4(1.0, 0.86, 0.66, 1.0)", "topY", "72.0", "density", "0.28"),
                    Step.of("fx_godrays", "rayColor", "vec4(1.0, 0.70, 0.34, 1.0)", "intensity", "0.32", "maxDistance", "64.0", "waveStrength", "0.0").with("mode", "ALWAYS"),
                    Step.of("color_cinematic_look", "mixAmount", "0.45").with("look", "AUTUMN_GOLD")),
            "aurora_firefly_night", List.of(
                    Step.of("lighting_ambient_darkness", "nightAmbientTint", "vec4(0.16, 0.30, 0.52, 1.0)", "nightLift", "0.90"),
                    Step.of("lighting_torch_emissive", "torchTint", "vec4(1.0, 0.56, 0.22, 1.0)"),
                    Step.of("atmosphere_milkyway_nebula", "intensity", "1.10"),
                    Step.of("atmosphere_stars_aurora", "auroraIntensity", "1.0", "starDensity", "1.20"),
                    Step.of("fx_ambient_particles", "density", "1.20", "size", "1.20", "maxDist", "28.0").with("mode", "AUTO_BIOME"),
                    Step.of("post_bloom", "threshold", "0.72", "intensity", "0.55")),
            "thunderstorm_rainbow", List.of(
                    Step.of("fx_waving_foliage", "windStrength", "2.4", "windSpeed", "2.6"),
                    Step.of("fx_rain_style", "rainColor", "vec4(0.66, 0.76, 0.90, 1.0)", "windSlant", "0.42", "fallSpeed", "1.60").with("mode", "HEAVY_STORM"),
                    Step.of("fx_rain_puddles", "coverage", "0.60", "reflection", "0.95", "wetDarken", "0.42").with("mode", "RAIN_AUTO"),
                    Step.of("atmosphere_rainbow", "intensity", "1.0", "minRain", "0.05"),
                    Step.of("color_cinematic_look", "mixAmount", "0.40").with("look", "NORDIC_COLD"),
                    Step.of("post_screen_droplets", "refraction", "0.035").with("mode", "OUTDOOR_RAIN")),
            "tiny_planet_diorama", List.of(
                    Step.of("fx_world_curvature", "curvature", "0.0028", "startDist", "8.0").with("mode", "SPHERE_PLANET"),
                    Step.of("lighting_shadow_map", "shadowColor", "vec4(0.42, 0.46, 0.66, 1.0)", "strength", "0.60", "softness", "2.0"),
                    Step.of("lighting_ssao", "intensity", "1.0", "radius", "1.60"),
                    Step.of("color_hsv_vibrance", "vibrance", "0.45", "saturation", "1.12", "valueGain", "1.06"),
                    Step.of("post_tilt_shift", "bandWidth", "0.20", "blurStrength", "4.0", "saturationBoost", "1.12")),
            "pencil_sketchbook", List.of(
                    Step.of("lighting_ssao", "aoColor", "vec4(0.10, 0.10, 0.10, 1.0)", "intensity", "1.20", "radius", "1.80"),
                    Step.of("post_sketch_blueprint", "edgeStrength", "1.10", "hatchDensity", "24.0").with("mode", "PENCIL_PAPER", "coordSpace", "WORLD"),
                    Step.of("post_vignette", "radius", "0.88", "softness", "0.50", "vignetteColor", "vec4(0.42, 0.34, 0.24, 1.0)")),
            "void_and_inferno", List.of(
                    Step.of("fx_lava_surface", "glowIntensity", "1.60"),
                    Step.of("rt_colored_emissive_light", "intensity", "0.75", "radius", "12.0"),
                    Step.of("atmosphere_dimension_sky", "netherHeat", "0.80", "endIntensity", "1.0").with("endStyle", "BLACK_HOLE"),
                    Step.of("fx_ambient_particles", "density", "1.10", "maxDist", "28.0").with("mode", "AUTO_BIOME"),
                    Step.of("post_bloom", "threshold", "0.75", "intensity", "0.45"),
                    Step.of("post_vignette", "radius", "1.05")),
            "stained_glass_cathedral", List.of(
                    Step.of("lighting_shadow_map", "shadowColor", "vec4(0.46, 0.47, 0.56, 1.0)", "strength", "0.60", "sunBoost", "1.12"),
                    Step.of("shadow_colored_glass", "tintStrength", "1.60", "softness", "2.0", "causticBoost", "0.80"),
                    Step.of("lighting_ssao", "intensity", "0.75", "radius", "2.0"),
                    Step.of("fx_godrays", "rayColor", "vec4(1.0, 0.88, 0.68, 1.0)", "intensity", "0.36", "maxDistance", "36.0", "waveStrength", "0.0").with("mode", "ALWAYS"),
                    Step.of("color_cinematic_look", "mixAmount", "0.40").with("look", "KODAK_WARM"),
                    Step.of("post_halation", "intensity", "0.40")),
            "found_footage_horror", List.of(
                    Step.of("lighting_ambient_darkness", "caveMinLight", "0.10", "nightLift", "0.15", "nightAmbientTint", "vec4(0.10, 0.14, 0.18, 1.0)"),
                    Step.of("lighting_player_flashlight", "lightColor", "vec4(0.92, 0.96, 1.0, 1.0)", "intensity", "3.0", "range", "40.0", "coneAngle", "0.45", "softEdge", "0.60"),
                    Step.of("color_correction", "exposure", "0.90", "contrast", "1.08", "saturation", "0.42", "tint", "vec4(0.90, 1.0, 0.92, 1.0)"),
                    Step.of("post_glitch_vhs", "amount", "0.40", "glitchIntensity", "0.22", "blockTear", "0.12", "chromaSplit", "0.004", "speed", "3.0"),
                    Step.of("post_film_grain", "intensity", "0.10"),
                    Step.of("post_vignette", "radius", "0.90", "softness", "0.55")));

    private static void buildChain(NodeGraph graph, NodeRegistry reg, List<Step> steps) {
        List<Node> nodes = new ArrayList<>();
        nodes.add(reg.createNode("input_texture", "n_tex"));
        for (int i = 0; i < steps.size(); i++) {
            Step step = steps.get(i);
            Node node = reg.createNode(step.typeId(), "n_" + (i + 1));
            step.pins().forEach((pin, value) -> node.getInputPin(pin).setDefaultValue(value));
            step.props().forEach(node::setProperty);
            nodes.add(node);
        }
        nodes.add(reg.createNode("output_master", "n_out"));

        for (int i = 0; i < nodes.size(); i++) {
            Node node = nodes.get(i);
            node.setX(50 + (i % 5) * 260);
            node.setY(120 + (i / 5) * 320);
            graph.addNode(node);
            if (i > 0) {
                graph.connect(nodes.get(i - 1).getId(), i == 1 ? "rgba" : "out", node.getId(), "color");
            }
        }
    }

    public static List<Preset> getAvailablePresets() {
        List<Preset> list = new ArrayList<>();
        list.add(new Preset("realistic_cinematic", "Realistic Cinematic ACES", "Volumetric depth fog, ACES filmic tone curve, subtle vignette.", "Realistic"));
        list.add(new Preset("anime_cel_shaded", "Anime / Toon Shading", "Banded cel-shading with stylized shadows and warm highlights.", "Stylized / Cartoon"));
        list.add(new Preset("comic_block_outlines", "Manga / Comic Blocks", "Bold geometric block outlines with cel-shading.", "Stylized / Comic"));
        list.add(new Preset("dreamy_fantasy", "Dreamy Fantasy Atmosphere", "Soft glowing atmosphere, color grading with golden tint.", "Fantasy"));
        list.add(new Preset("cyberpunk_neon_bloom", "Cyberpunk Neon & Bloom", "Optical glowing bloom halos, sci-fi Fresnel rim lighting, high contrast.", "Sci-Fi"));
        list.add(new Preset("retro_arcade_crt", "Retro Arcade & PS1", "Pixelation mosaic, CRT scanlines, chromatic dispersion, subtle film grain.", "Retro"));
        list.add(new Preset("tropical_water_caustics", "Tropical Ocean & Caustics", "Animated sunlight caustic patterns across surfaces and aquatic grading.", "Nature"));
        list.add(new Preset("vibrant_3d_shadows", "Vibrant 3D Shadows & Water", "Realtime shadow mapping, waving leaves/grass, reflective 3D water, ACES + Bloom.", "Realistic"));
        list.add(new Preset("glowing_ores_fantasy", "Glowing Ores & Torchlight", "Material mask isolating emissive ores/lava/torches with soft bloom.", "Fantasy"));
        list.add(new Preset("adaptive_night_biome", "Adaptive Night, Biome & Water", "Switches effects by nightfall, snowy biomes, and swimming underwater.", "Conditions"));
        list.add(new Preset("golden_autumn_rays", "Golden Autumn Sunrays", "Amber foliage swaying in low sun, glowing leaves, light shafts and morning ground mist.", "Nature"));
        list.add(new Preset("aurora_firefly_night", "Aurora & Firefly Night", "Milky Way, green aurora and drifting fireflies over moonlit terrain with warm torchlight.", "Fantasy"));
        list.add(new Preset("thunderstorm_rainbow", "Thunderstorm & Rainbow", "Heavy slanted rain, reflective puddles, wet lens and a rainbow while the ground dries.", "Nature"));
        list.add(new Preset("tiny_planet_diorama", "Tiny Planet Diorama", "World curved into a small globe, toy-like miniature focus and candy colors.", "Stylized / Miniature"));
        list.add(new Preset("pencil_sketchbook", "Pencil Sketchbook", "Hand-drawn pencil hatching on cream paper with soft contact shading.", "Stylized / Comic"));
        list.add(new Preset("void_and_inferno", "Void & Inferno (Nether / End)", "Black hole over the End, ember haze, molten lava and colored light in the Nether.", "Fantasy"));
        list.add(new Preset("stained_glass_cathedral", "Stained-Glass Cathedral", "Sunlight colored by stained glass, visible light shafts, deep corners and warm film halation.", "Realistic"));
        list.add(new Preset("found_footage_horror", "Found Footage Horror", "Crushed darkness, a flashlight beam, washed-out colors and a failing VHS tape.", "Horror"));
        return list;
    }

    public static NodeGraph createPresetGraph(String presetId) {
        NodeRegistry reg = NodeRegistry.getInstance();
        NodeGraph graph = new NodeGraph();

        if (CHAIN_PRESETS.containsKey(presetId)) {
            buildChain(graph, reg, CHAIN_PRESETS.get(presetId));
            return graph;
        }

        if ("comic_block_outlines".equals(presetId)) {
            // Manga / Comic Block Outlines Preset
            Node tex = reg.createNode("input_texture", "n_tex");
            tex.setX(50);
            tex.setY(150);

            Node cel = reg.createNode("lighting_cel_shading", "n_cel");
            cel.setX(280);
            cel.setY(150);

            Node outline = reg.createNode("fx_block_outlines", "n_outline");
            outline.setX(520);
            outline.setY(150);
            outline.getInputPin("thickness").setDefaultValue("1.3");

            Node out = reg.createNode("output_master", "n_out");
            out.setX(760);
            out.setY(150);

            graph.addNode(tex);
            graph.addNode(cel);
            graph.addNode(outline);
            graph.addNode(out);

            graph.connect(tex.getId(), "rgba", cel.getId(), "color");
            graph.connect(cel.getId(), "out", outline.getId(), "color");
            graph.connect(outline.getId(), "out", out.getId(), "color");

        } else if ("anime_cel_shaded".equals(presetId)) {
            // Anime / Toon preset
            TextureInputNode tex = (TextureInputNode) reg.createNode("input_texture", "n_tex");
            tex.setX(50);
            tex.setY(150);

            CelShadingNode cel = (CelShadingNode) reg.createNode("lighting_cel_shading", "n_cel");
            cel.setX(300);
            cel.setY(150);

            ColorCorrectionNode grade = (ColorCorrectionNode) reg.createNode("color_correction", "n_grade");
            grade.setX(550);
            grade.setY(150);
            grade.getInputPin("saturation").setDefaultValue("1.35");
            grade.getInputPin("contrast").setDefaultValue("1.1");

            OutputNode out = (OutputNode) reg.createNode("output_master", "n_out");
            out.setX(800);
            out.setY(150);

            graph.addNode(tex);
            graph.addNode(cel);
            graph.addNode(grade);
            graph.addNode(out);

            graph.connect(tex.getId(), "rgba", cel.getId(), "color");
            graph.connect(cel.getId(), "out", grade.getId(), "color");
            graph.connect(grade.getId(), "out", out.getId(), "color");

        } else if ("dreamy_fantasy".equals(presetId)) {
            // Dreamy fantasy preset
            TextureInputNode tex = (TextureInputNode) reg.createNode("input_texture", "n_tex");
            tex.setX(50);
            tex.setY(150);

            ColorConstantNode tint = (ColorConstantNode) reg.createNode("const_color", "n_tint");
            tint.setX(50);
            tint.setY(350);
            tint.setProperty("r", "1.05");
            tint.setProperty("g", "0.95");
            tint.setProperty("b", "1.1");

            ColorCorrectionNode grade = (ColorCorrectionNode) reg.createNode("color_correction", "n_grade");
            grade.setX(320);
            grade.setY(150);

            VignetteNode vig = (VignetteNode) reg.createNode("post_vignette", "n_vig");
            vig.setX(580);
            vig.setY(150);

            OutputNode out = (OutputNode) reg.createNode("output_master", "n_out");
            out.setX(820);
            out.setY(150);

            graph.addNode(tex);
            graph.addNode(tint);
            graph.addNode(grade);
            graph.addNode(vig);
            graph.addNode(out);

            graph.connect(tex.getId(), "rgba", grade.getId(), "color");
            graph.connect(tint.getId(), "rgba", grade.getId(), "tint");
            graph.connect(grade.getId(), "out", vig.getId(), "color");
            graph.connect(vig.getId(), "out", out.getId(), "color");

        } else if ("cyberpunk_neon_bloom".equals(presetId)) {
            // Cyberpunk Neon & Bloom
            Node tex = reg.createNode("input_texture", "n_tex");
            tex.setX(50);
            tex.setY(150);

            Node rim = reg.createNode("lighting_fresnel", "n_rim");
            rim.setX(300);
            rim.setY(150);
            rim.getInputPin("rimColor").setDefaultValue("vec4(0.1, 0.8, 1.0, 1.0)");
            rim.getInputPin("power").setDefaultValue("2.5");

            Node bloom = reg.createNode("post_bloom", "n_bloom");
            bloom.setX(550);
            bloom.setY(150);
            bloom.getInputPin("intensity").setDefaultValue("0.85");

            Node vig = reg.createNode("post_vignette", "n_vig");
            vig.setX(800);
            vig.setY(150);

            Node out = reg.createNode("output_master", "n_out");
            out.setX(1050);
            out.setY(150);

            graph.addNode(tex);
            graph.addNode(rim);
            graph.addNode(bloom);
            graph.addNode(vig);
            graph.addNode(out);

            graph.connect(tex.getId(), "rgba", rim.getId(), "color");
            graph.connect(rim.getId(), "out", bloom.getId(), "color");
            graph.connect(bloom.getId(), "out", vig.getId(), "color");
            graph.connect(vig.getId(), "out", out.getId(), "color");

        } else if ("retro_arcade_crt".equals(presetId)) {
            // Retro Arcade & PS1
            Node tex = reg.createNode("input_texture", "n_tex");
            tex.setX(50);
            tex.setY(150);

            Node pix = reg.createNode("fx_pixelate", "n_pix");
            pix.setX(280);
            pix.setY(150);
            pix.getInputPin("pixelSize").setDefaultValue("3.0");

            Node crt = reg.createNode("post_crt_scanlines", "n_crt");
            crt.setX(520);
            crt.setY(150);

            Node ca = reg.createNode("post_chromatic_aberration", "n_ca");
            ca.setX(760);
            ca.setY(150);

            Node out = reg.createNode("output_master", "n_out");
            out.setX(1000);
            out.setY(150);

            graph.addNode(tex);
            graph.addNode(pix);
            graph.addNode(crt);
            graph.addNode(ca);
            graph.addNode(out);

            graph.connect(tex.getId(), "rgba", pix.getId(), "color");
            graph.connect(pix.getId(), "outColor", crt.getId(), "color");
            graph.connect(crt.getId(), "out", ca.getId(), "color");
            graph.connect(ca.getId(), "out", out.getId(), "color");

        } else if ("tropical_water_caustics".equals(presetId)) {
            // Tropical Ocean & Caustics
            Node tex = reg.createNode("input_texture", "n_tex");
            tex.setX(50);
            tex.setY(150);

            Node caust = reg.createNode("fx_water_caustics", "n_caust");
            caust.setX(300);
            caust.setY(150);
            caust.getInputPin("intensity").setDefaultValue("0.65");

            Node grade = reg.createNode("color_correction", "n_grade");
            grade.setX(550);
            grade.setY(150);
            grade.getInputPin("saturation").setDefaultValue("1.25");

            Node out = reg.createNode("output_master", "n_out");
            out.setX(800);
            out.setY(150);

            graph.addNode(tex);
            graph.addNode(caust);
            graph.addNode(grade);
            graph.addNode(out);

            graph.connect(tex.getId(), "rgba", caust.getId(), "baseColor");
            graph.connect(caust.getId(), "out", grade.getId(), "color");
            graph.connect(grade.getId(), "out", out.getId(), "color");

        } else if ("vibrant_3d_shadows".equals(presetId)) {
            Node tex = reg.createNode("input_texture", "n_tex");
            tex.setX(20);
            tex.setY(160);

            Node wind = reg.createNode("fx_waving_foliage", "n_wind");
            wind.setX(250);
            wind.setY(160);

            Node water = reg.createNode("fx_water_surface", "n_water");
            water.setX(480);
            water.setY(160);

            Node shadows = reg.createNode("lighting_shadow_map", "n_shadow");
            shadows.setX(710);
            shadows.setY(160);

            Node bloom = reg.createNode("post_bloom", "n_bloom");
            bloom.setX(940);
            bloom.setY(160);
            bloom.getInputPin("threshold").setDefaultValue("0.78");
            bloom.getInputPin("intensity").setDefaultValue("0.55");

            Node tone = reg.createNode("tone_mapping", "n_tone");
            tone.setX(1170);
            tone.setY(160);

            Node out = reg.createNode("output_master", "n_out");
            out.setX(1400);
            out.setY(160);

            graph.addNode(tex);
            graph.addNode(wind);
            graph.addNode(water);
            graph.addNode(shadows);
            graph.addNode(bloom);
            graph.addNode(tone);
            graph.addNode(out);

            graph.connect(tex.getId(), "rgba", wind.getId(), "color");
            graph.connect(wind.getId(), "out", water.getId(), "color");
            graph.connect(water.getId(), "out", shadows.getId(), "color");
            graph.connect(shadows.getId(), "out", bloom.getId(), "color");
            graph.connect(bloom.getId(), "out", tone.getId(), "color");
            graph.connect(tone.getId(), "out", out.getId(), "color");

        } else if ("glowing_ores_fantasy".equals(presetId)) {
            Node tex = reg.createNode("input_texture", "n_tex");
            tex.setX(40);
            tex.setY(100);

            Node mat = reg.createNode("mask_block_material", "n_mat");
            mat.setX(40);
            mat.setY(280);

            Node boost = reg.createNode("color_correction", "n_boost");
            boost.setX(300);
            boost.setY(280);
            boost.getInputPin("exposure").setDefaultValue("2.1");
            boost.getInputPin("saturation").setDefaultValue("1.4");

            Node mixEmissive = reg.createNode("math_lerp", "n_mix");
            mixEmissive.setX(560);
            mixEmissive.setY(160);

            Node bloom = reg.createNode("post_bloom", "n_bloom");
            bloom.setX(800);
            bloom.setY(160);
            bloom.getInputPin("threshold").setDefaultValue("0.72");
            bloom.getInputPin("intensity").setDefaultValue("0.9");

            Node out = reg.createNode("output_master", "n_out");
            out.setX(1040);
            out.setY(160);

            graph.addNode(tex);
            graph.addNode(mat);
            graph.addNode(boost);
            graph.addNode(mixEmissive);
            graph.addNode(bloom);
            graph.addNode(out);

            graph.connect(tex.getId(), "rgba", boost.getId(), "color");
            graph.connect(tex.getId(), "rgba", mixEmissive.getId(), "a");
            graph.connect(boost.getId(), "out", mixEmissive.getId(), "b");
            graph.connect(mat.getId(), "isEmissive", mixEmissive.getId(), "t");
            graph.connect(mixEmissive.getId(), "out", bloom.getId(), "color");
            graph.connect(bloom.getId(), "out", out.getId(), "color");

        } else if ("adaptive_night_biome".equals(presetId)) {
            Node tex = reg.createNode("input_texture", "n_tex");
            tex.setX(20);
            tex.setY(180);

            Node env = reg.createNode("cond_world_env", "n_env");
            env.setX(20);
            env.setY(20);

            Node bio = reg.createNode("cond_biome", "n_bio");
            bio.setX(260);
            bio.setY(20);

            Node ply = reg.createNode("cond_player_state", "n_ply");
            ply.setX(520);
            ply.setY(20);

            Node nightGrade = reg.createNode("color_correction", "n_night_grade");
            nightGrade.setX(260);
            nightGrade.setY(260);
            nightGrade.getInputPin("exposure").setDefaultValue("1.15");
            nightGrade.getInputPin("tint").setDefaultValue("vec4(0.68, 0.80, 1.15, 1.0)");

            Node ifNight = reg.createNode("logic_if_branch", "n_if_night");
            ifNight.setX(520);
            ifNight.setY(220);

            Node frostVig = reg.createNode("post_vignette", "n_frost");
            frostVig.setX(760);
            frostVig.setY(280);
            frostVig.getInputPin("vignetteColor").setDefaultValue("vec4(0.75, 0.90, 1.0, 0.65)");
            frostVig.getInputPin("radius").setDefaultValue("0.65");

            Node ifSnow = reg.createNode("logic_if_branch", "n_if_snow");
            ifSnow.setX(1000);
            ifSnow.setY(220);

            Node waterFx = reg.createNode("fx_underwater_wobble", "n_waterfx");
            waterFx.setX(1240);
            waterFx.setY(290);

            Node ifWater = reg.createNode("logic_if_branch", "n_if_water");
            ifWater.setX(1480);
            ifWater.setY(200);
            ifWater.setProperty("mode", "HARD");

            Node out = reg.createNode("output_master", "n_out");
            out.setX(1720);
            out.setY(200);

            graph.addNode(tex);
            graph.addNode(env);
            graph.addNode(bio);
            graph.addNode(ply);
            graph.addNode(nightGrade);
            graph.addNode(ifNight);
            graph.addNode(frostVig);
            graph.addNode(ifSnow);
            graph.addNode(waterFx);
            graph.addNode(ifWater);
            graph.addNode(out);

            graph.connect(tex.getId(), "rgba", nightGrade.getId(), "color");
            graph.connect(env.getId(), "isNight", ifNight.getId(), "condition");
            graph.connect(nightGrade.getId(), "out", ifNight.getId(), "trueColor");
            graph.connect(tex.getId(), "rgba", ifNight.getId(), "falseColor");

            graph.connect(ifNight.getId(), "out", frostVig.getId(), "color");
            graph.connect(bio.getId(), "isSnowyBiome", ifSnow.getId(), "condition");
            graph.connect(frostVig.getId(), "out", ifSnow.getId(), "trueColor");
            graph.connect(ifNight.getId(), "out", ifSnow.getId(), "falseColor");

            graph.connect(ifSnow.getId(), "out", waterFx.getId(), "color");
            graph.connect(ply.getId(), "isUnderwater", ifWater.getId(), "condition");
            graph.connect(waterFx.getId(), "out", ifWater.getId(), "trueColor");
            graph.connect(ifSnow.getId(), "out", ifWater.getId(), "falseColor");

            graph.connect(ifWater.getId(), "out", out.getId(), "color");

        } else {
            // Default: Realistic Cinematic ACES
            TextureInputNode tex = (TextureInputNode) reg.createNode("input_texture", "n_tex");
            tex.setX(50);
            tex.setY(150);

            VolumetricFogNode fog = (VolumetricFogNode) reg.createNode("atmosphere_fog", "n_fog");
            fog.setX(300);
            fog.setY(150);

            ToneMappingNode tone = (ToneMappingNode) reg.createNode("tone_mapping", "n_tone");
            tone.setX(550);
            tone.setY(150);

            VignetteNode vig = (VignetteNode) reg.createNode("post_vignette", "n_vig");
            vig.setX(800);
            vig.setY(150);

            OutputNode out = (OutputNode) reg.createNode("output_master", "n_out");
            out.setX(1050);
            out.setY(150);

            graph.addNode(tex);
            graph.addNode(fog);
            graph.addNode(tone);
            graph.addNode(vig);
            graph.addNode(out);

            graph.connect(tex.getId(), "rgba", fog.getId(), "color");
            graph.connect(fog.getId(), "out", tone.getId(), "color");
            graph.connect(tone.getId(), "out", vig.getId(), "color");
            graph.connect(vig.getId(), "out", out.getId(), "color");
        }

        return graph;
    }
}
