package com.ambiantica.core.preset;

import com.ambiantica.core.graph.Node;
import com.ambiantica.core.graph.NodeGraph;
import com.ambiantica.core.graph.NodeRegistry;
import com.ambiantica.nodes.impl.*;

import java.util.ArrayList;
import java.util.List;

/**
 * Built-in starting templates and presets for quick shader creation.
 */
public class PresetLibrary {

    public record Preset(String id, String name, String description, String category) {}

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
        return list;
    }

    public static NodeGraph createPresetGraph(String presetId) {
        NodeRegistry reg = NodeRegistry.getInstance();
        NodeGraph graph = new NodeGraph();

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
