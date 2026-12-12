package com.ambiantica;

import com.ambiantica.core.compiler.ShaderCompiler;
import com.ambiantica.core.compiler.ShaderCompiler.CompilationResult;
import com.ambiantica.core.graph.Connection;
import com.ambiantica.core.graph.GraphSerializer;
import com.ambiantica.core.graph.Node;
import com.ambiantica.core.graph.NodeGraph;
import com.ambiantica.core.graph.NodeRegistry;
import com.ambiantica.core.graph.Pin;
import org.junit.jupiter.api.Test;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Builds and verifies the complete Ambiantica showcase project containing ALL registered node types (100% coverage),
 * cleanly arranged in non-overlapping visual columns, cohesive in-game, and compiling with zero warnings.
 */
public class AllNodesProjectTest {

    public static NodeGraph buildAllNodesShowcaseGraph() {
        NodeRegistry reg = NodeRegistry.getInstance();
        NodeGraph g = new NodeGraph();

        // --- Pass 0: Inputs, Geometry, Constants & World Conditions ---
        Node nTex = create(g, reg, "input_texture", "n_tex");
        nTex.setProperty("sampler", "colortex0");

        Node nScreen = create(g, reg, "input_screen", "n_screen");
        Node nTime = create(g, reg, "input_time", "n_time");
        Node nDepth = create(g, reg, "input_depth", "n_depth");
        Node nWorldPos = create(g, reg, "input_world_pos", "n_worldpos");
        Node nCam = create(g, reg, "input_camera_info", "n_cam");
        Node nSun = create(g, reg, "input_sun_cycle", "n_sun");
        Node nWorldDyn = create(g, reg, "input_world_dynamics", "n_world_dyn");
        Node nGeom = create(g, reg, "util_surface_geometry", "n_geom");

        Node nCondBiome = create(g, reg, "cond_biome", "n_cond_biome");
        Node nCondEnv = create(g, reg, "cond_world_env", "n_cond_env");
        Node nCondPlayer = create(g, reg, "cond_player_state", "n_cond_player");

        Node nConstFloat = create(g, reg, "const_float", "n_const_float");
        nConstFloat.setProperty("value", "0.007");
        nConstFloat.setProperty("exposed", "true");
        nConstFloat.setProperty("optionName", "Underwater Wobble");
        nConstFloat.setProperty("irisMin", "0.0");
        nConstFloat.setProperty("irisMax", "0.025");
        nConstFloat.setProperty("irisStep", "0.001");

        Node nConstColor = create(g, reg, "const_color", "n_const_color");
        nConstColor.setProperty("hex", "#E6F2FF");
        nConstColor.setProperty("r", "0.90");
        nConstColor.setProperty("g", "0.95");
        nConstColor.setProperty("b", "1.00");
        nConstColor.setProperty("a", "1.00");
        nConstColor.setProperty("exposed", "true");
        nConstColor.setProperty("optionName", "Sky Mist Tint");

        // --- Pass 0: UV, Math, Vector & Logic ---
        Node nUvXform = create(g, reg, "uv_transform", "n_uv_xform");
        setPin(nUvXform, "tiling", "vec2(1.0, 1.0)");
        setPin(nUvXform, "scrollSpeed", "vec2(0.0, 0.0)");

        Node nTrig = create(g, reg, "math_trig", "n_trig");
        setPin(nTrig, "freq", "0.35");

        Node nSmoothstep = create(g, reg, "math_smoothstep", "n_smoothstep");
        setPin(nSmoothstep, "edge0", "15.0");
        setPin(nSmoothstep, "edge1", "120.0");

        Node nRandom = create(g, reg, "math_random", "n_random");
        nRandom.setProperty("mode", "SCREEN_PIXEL");
        setPin(nRandom, "seed", "7.0");
        setPin(nRandom, "minVal", "0.66");
        setPin(nRandom, "maxVal", "0.74");

        Node nVecMath = create(g, reg, "math_vector", "n_vecmath");
        nVecMath.setProperty("operator", "DOT");

        Node nExtMath = create(g, reg, "math_extended", "n_extmath");
        nExtMath.setProperty("operator", "ONE_MINUS");

        Node nMathOp = create(g, reg, "math_op", "n_math_op");
        nMathOp.setProperty("operator", "MULTIPLY");

        Node nMathUwAmt = create(g, reg, "math_op", "n_math_uw_amt");
        nMathUwAmt.setProperty("operator", "MULTIPLY");
        setPin(nMathUwAmt, "b", "0.30");

        Node nMathSkyDay = create(g, reg, "math_op", "n_math_sky_day");
        nMathSkyDay.setProperty("operator", "MULTIPLY");

        Node nMathSpecInt = create(g, reg, "math_op", "n_math_spec_int");
        nMathSpecInt.setProperty("operator", "MULTIPLY");
        setPin(nMathSpecInt, "b", "0.15");

        Node nMathFresnelDay = create(g, reg, "math_op", "n_math_fresnel_day");
        nMathFresnelDay.setProperty("operator", "MULTIPLY");

        Node nMathFresnelInt = create(g, reg, "math_op", "n_math_fresnel_int");
        nMathFresnelInt.setProperty("operator", "MULTIPLY");
        setPin(nMathFresnelInt, "b", "0.12");

        Node nMathCaustics = create(g, reg, "math_op", "n_math_caustics");
        nMathCaustics.setProperty("operator", "MULTIPLY");

        Node nMathClamp = create(g, reg, "math_clamp", "n_math_clamp");
        nMathClamp.setProperty("mode", "SATURATE");
        setPin(nMathClamp, "minVal", "0.0");
        setPin(nMathClamp, "maxVal", "1.0");

        Node nFloatLerp = create(g, reg, "math_lerp_float", "n_float_lerp");
        setPin(nFloatLerp, "a", "0.45");
        setPin(nFloatLerp, "b", "0.95");

        Node nMapRange = create(g, reg, "math_map_range", "n_map_range");
        setPin(nMapRange, "fromMin", "0.0");
        setPin(nMapRange, "fromMax", "1.0");
        setPin(nMapRange, "toMin", "0.45");
        setPin(nMapRange, "toMax", "0.15");

        Node nMapSunLit = create(g, reg, "math_map_range", "n_map_sunlit");
        setPin(nMapSunLit, "fromMin", "-1.0");
        setPin(nMapSunLit, "fromMax", "1.0");
        setPin(nMapSunLit, "toMin", "0.92");
        setPin(nMapSunLit, "toMax", "1.10");

        Node nMapGodrays = create(g, reg, "math_map_range", "n_map_godrays");
        setPin(nMapGodrays, "fromMin", "0.0");
        setPin(nMapGodrays, "fromMax", "1.0");
        setPin(nMapGodrays, "toMin", "0.60");
        setPin(nMapGodrays, "toMax", "1.05");

        Node nMapTorch = create(g, reg, "math_map_range", "n_map_torch");
        setPin(nMapTorch, "fromMin", "0.0");
        setPin(nMapTorch, "fromMax", "1.0");
        setPin(nMapTorch, "toMin", "0.85");
        setPin(nMapTorch, "toMax", "1.45");

        Node nMapFbmWaves = create(g, reg, "math_map_range", "n_map_fbm_waves");
        setPin(nMapFbmWaves, "fromMin", "0.0");
        setPin(nMapFbmWaves, "fromMax", "1.0");
        setPin(nMapFbmWaves, "toMin", "0.35");
        setPin(nMapFbmWaves, "toMax", "0.65");

        Node nVecSplit = create(g, reg, "vec_split", "n_vec_split");
        Node nVecCombine = create(g, reg, "vec_combine", "n_vec_combine");

        Node nLogicCmp = create(g, reg, "logic_compare", "n_logic_cmp");
        nLogicCmp.setProperty("operator", "GREATER");
        setPin(nLogicCmp, "b", "120.0");

        Node nLogicGate = create(g, reg, "logic_gate", "n_logic_gate");
        nLogicGate.setProperty("gate", "OR");

        Node nLogicGateCaustics = create(g, reg, "logic_gate", "n_logic_gate_caustics");
        nLogicGateCaustics.setProperty("gate", "OR");

        Node nIfBranch = create(g, reg, "logic_if_branch", "n_if_branch");
        nIfBranch.setProperty("mode", "SMOOTH");
        setPin(nIfBranch, "trueColor", "vec4(0.84, 0.92, 1.0, 0.10)");
        setPin(nIfBranch, "falseColor", "vec4(0.92, 0.89, 0.83, 0.05)");

        Node nMultiSwitch = create(g, reg, "logic_switch", "n_multi_switch");
        setPin(nMultiSwitch, "selector", "0.0");
        setPin(nMultiSwitch, "color0", "vec4(0.80, 0.88, 0.96, 1.0)");
        setPin(nMultiSwitch, "color1", "vec4(0.75, 0.86, 0.98, 1.0)");
        setPin(nMultiSwitch, "color2", "vec4(0.88, 0.72, 0.62, 1.0)");
        setPin(nMultiSwitch, "color3", "vec4(0.65, 0.74, 0.92, 1.0)");
        setPin(nMultiSwitch, "float0", "0.22");
        setPin(nMultiSwitch, "float2", "0.18");
        setPin(nMultiSwitch, "float3", "0.12");

        Node nColorRamp = create(g, reg, "color_ramp", "n_color_ramp");
        setPin(nColorRamp, "color0", "vec4(0.62, 0.76, 0.94, 1.0)");
        setPin(nColorRamp, "color1", "vec4(1.00, 0.62, 0.36, 1.0)");
        setPin(nColorRamp, "color2", "vec4(0.95, 0.72, 0.48, 1.0)");

        Node nMathLerp = create(g, reg, "math_lerp", "n_math_lerp");
        setPin(nMathLerp, "t", "0.35");

        Node nMathLerpNight = create(g, reg, "math_lerp", "n_math_lerp_night");
        setPin(nMathLerpNight, "a", "vec4(0.025, 0.04, 0.10, 1.0)");

        // --- Pass 0: Noises & Procedural Masks ---
        Node nNoiseSimplex = create(g, reg, "noise_simplex", "n_noise_simplex");
        setPin(nNoiseSimplex, "scale", "5.0");
        setPin(nNoiseSimplex, "speed", "0.05");

        Node nNoiseVoronoi = create(g, reg, "noise_voronoi", "n_noise_voronoi");
        setPin(nNoiseVoronoi, "scale", "8.0");
        setPin(nNoiseVoronoi, "speed", "0.03");

        Node nNoiseFbm = create(g, reg, "noise_fbm", "n_noise_fbm");
        setPin(nNoiseFbm, "scale", "4.0");
        setPin(nNoiseFbm, "octaves", "4.0");
        setPin(nNoiseFbm, "gain", "0.5");
        setPin(nNoiseFbm, "speed", "0.02");

        Node nNoiseWorld3D = create(g, reg, "noise_world_3d", "n_noise_3d");
        nNoiseWorld3D.setProperty("mode", "FBM_3D");
        setPin(nNoiseWorld3D, "scale", "0.22");
        setPin(nNoiseWorld3D, "octaves", "3.0");
        setPin(nNoiseWorld3D, "speed", "0.20");

        Node nMaskShape = create(g, reg, "mask_shape_2d", "n_mask_shape");
        nMaskShape.setProperty("shape", "CIRCLE");
        setPin(nMaskShape, "size", "0.75");
        setPin(nMaskShape, "softness", "0.55");

        Node nMaskBlockMat = create(g, reg, "mask_block_material", "n_mask_mat");

        Node nMaskDepth = create(g, reg, "mask_depth_range", "n_mask_depth");
        setPin(nMaskDepth, "nearDist", "0.0");
        setPin(nMaskDepth, "farDist", "96.0");
        setPin(nMaskDepth, "feather", "18.0");

        Node nMaskTerrain = create(g, reg, "mask_terrain_zone", "n_mask_terrain");

        // --- Pass 0: Sky Dome Branch ---
        Node nSkyGrad = create(g, reg, "atmosphere_sky_gradient", "n_sky");
        setPin(nSkyGrad, "blendStrength", "0.88");

        Node nStarsAurora = create(g, reg, "atmosphere_stars_aurora", "n_stars");
        setPin(nStarsAurora, "starDensity", "0.72");

        Node nMilkyWay = create(g, reg, "atmosphere_milkyway_nebula", "n_milkyway");
        setPin(nMilkyWay, "intensity", "0.95");
        setPin(nMilkyWay, "tiltDeg", "36.0");
        setPin(nMilkyWay, "dustDensity", "0.70");

        Node nCustomSun = create(g, reg, "atmosphere_custom_sun", "n_custom_sun");
        nCustomSun.setProperty("style", "CINEMATIC_CORONA");
        setPin(nCustomSun, "sunSize", "1.0");
        setPin(nCustomSun, "intensity", "1.20");

        Node nClouds = create(g, reg, "atmosphere_clouds", "n_clouds");
        nClouds.setProperty("style", "VOLUMETRIC_LAYERED");
        setPin(nClouds, "coverage", "0.48");
        setPin(nClouds, "density", "0.85");
        setPin(nClouds, "windSpeed", "0.55");

        Node nDimSky = create(g, reg, "atmosphere_dimension_sky", "n_dim_sky");
        nDimSky.setProperty("endStyle", "VOID_VORTEX");
        setPin(nDimSky, "netherHeat", "0.65");
        setPin(nDimSky, "endIntensity", "1.10");

        // --- Pass 0: PBR, Raytraced Shadows, Lighting & Surface Effects ---
        Node nPom = create(g, reg, "pbr_parallax_pom", "n_pom");
        setPin(nPom, "depth", "0.045");
        setPin(nPom, "steps", "16.0");
        setPin(nPom, "selfShadow", "0.60");
        setPin(nPom, "maxDist", "32.0");

        Node nPbrReader = create(g, reg, "pbr_material_reader", "n_pbr_reader");
        nPbrReader.setProperty("mode", "HYBRID");
        setPin(nPbrReader, "normalStrength", "1.0");
        setPin(nPbrReader, "autoBump", "0.32");
        setPin(nPbrReader, "aoStrength", "0.45");

        Node nPbrLight = create(g, reg, "pbr_surface_lighting", "n_pbr_light");
        setPin(nPbrLight, "sunIntensity", "0.95");
        setPin(nPbrLight, "ambientGlow", "0.40");
        setPin(nPbrLight, "emissiveBoost", "1.20");

        Node nRtContact = create(g, reg, "rt_contact_shadows", "n_rt_contact");
        setPin(nRtContact, "strength", "0.48");
        setPin(nRtContact, "rayLength", "2.0");
        setPin(nRtContact, "steps", "12.0");

        Node nShadow = create(g, reg, "lighting_shadow_map", "n_shadow");
        setPin(nShadow, "strength", "0.65");
        setPin(nShadow, "softness", "1.6");

        Node nColoredGlass = create(g, reg, "shadow_colored_glass", "n_colored_glass");
        setPin(nColoredGlass, "tintStrength", "1.15");
        setPin(nColoredGlass, "softness", "1.6");
        setPin(nColoredGlass, "causticBoost", "0.35");

        Node nAmbientDark = create(g, reg, "lighting_ambient_darkness", "n_ambient_dark");
        setPin(nAmbientDark, "caveMinLight", "0.45");
        setPin(nAmbientDark, "nightLift", "0.85");

        Node nSsao = create(g, reg, "lighting_ssao", "n_ssao");
        setPin(nSsao, "radius", "1.30");

        Node nSss = create(g, reg, "lighting_subsurface", "n_sss");

        Node nTorch = create(g, reg, "lighting_torch_emissive", "n_torch");
        setPin(nTorch, "torchWarmth", "0.90");
        setPin(nTorch, "handheldRange", "12.0");

        Node nFlashlight = create(g, reg, "lighting_player_flashlight", "n_flashlight");
        setPin(nFlashlight, "intensity", "0.0");
        setPin(nFlashlight, "range", "24.0");

        Node nSpecular = create(g, reg, "lighting_specular", "n_specular");
        setPin(nSpecular, "shininess", "72.0");

        Node nFresnel = create(g, reg, "lighting_fresnel", "n_fresnel");
        setPin(nFresnel, "rimColor", "vec4(0.65, 0.80, 1.0, 1.0)");
        setPin(nFresnel, "power", "5.5");

        Node nBlockDir = create(g, reg, "fx_block_direction", "n_block_dir");
        setPin(nBlockDir, "topTint", "vec4(1.03, 1.02, 1.00, 1.0)");
        setPin(nBlockDir, "sideTint", "vec4(0.95, 0.97, 1.02, 1.0)");
        setPin(nBlockDir, "topThreshold", "0.65");

        Node nWaving = create(g, reg, "fx_waving_foliage", "n_waving");
        setPin(nWaving, "windStrength", "0.75");
        setPin(nWaving, "windSpeed", "1.0");
        setPin(nWaving, "foliageTint", "vec4(1.0, 1.03, 0.96, 1.0)");

        Node nCaustics = create(g, reg, "fx_water_caustics", "n_caustics");
        setPin(nCaustics, "scale", "6.0");
        setPin(nCaustics, "speed", "1.2");

        Node nWaterAbsorb = create(g, reg, "fx_water_absorption", "n_water_absorb");
        setPin(nWaterAbsorb, "density", "0.28");
        setPin(nWaterAbsorb, "shallowFade", "1.5");
        setPin(nWaterAbsorb, "clarity", "0.25");

        Node nShoreFoam = create(g, reg, "fx_water_shoreline_foam", "n_shore_foam");
        setPin(nShoreFoam, "foamWidth", "0.75");
        setPin(nShoreFoam, "speed", "1.35");
        setPin(nShoreFoam, "intensity", "0.65");

        Node nLava = create(g, reg, "fx_lava_surface", "n_lava");
        setPin(nLava, "glowIntensity", "1.30");
        setPin(nLava, "crustContrast", "0.65");
        setPin(nLava, "flowSpeed", "0.95");

        Node nBlockOverlay = create(g, reg, "fx_block_overlay", "n_block_overlay");
        setPin(nBlockOverlay, "scale", "24.0");
        setPin(nBlockOverlay, "density", "0.22");

        // --- Pass 0: Stylized Accent Sub-Branch + Surface Merge + Atmosphere ---
        Node nOutlines = create(g, reg, "fx_block_outlines", "n_outlines");
        setPin(nOutlines, "outlineColor", "vec4(0.08, 0.09, 0.12, 1.0)");
        setPin(nOutlines, "thickness", "0.80");
        setPin(nOutlines, "sensitivity", "2.0");

        Node nCel = create(g, reg, "lighting_cel_shading", "n_cel");
        setPin(nCel, "bands", "10.0");

        Node nPosterize = create(g, reg, "color_posterize", "n_posterize");
        setPin(nPosterize, "levels", "18.0");

        Node nColorBlend = create(g, reg, "color_blend", "n_blend");
        setPin(nColorBlend, "opacity", "0.05");

        Node nMaskSurface = create(g, reg, "mask_surface", "n_mask_surface");
        setPin(nMaskSurface, "threshold", "0.999995");

        Node nGodrays = create(g, reg, "fx_godrays", "n_godrays");
        nGodrays.setProperty("mode", "ALWAYS");
        setPin(nGodrays, "rayColor", "vec4(0.42, 0.36, 0.24, 1.0)");
        setPin(nGodrays, "maxDistance", "46.0");

        Node nGroundMist = create(g, reg, "atmosphere_ground_mist", "n_ground_mist");
        setPin(nGroundMist, "topY", "70.0");
        setPin(nGroundMist, "thickness", "12.0");
        setPin(nGroundMist, "windSpeed", "0.55");

        Node nRainbow = create(g, reg, "atmosphere_rainbow", "n_rainbow");
        setPin(nRainbow, "radius", "42.0");
        setPin(nRainbow, "width", "3.8");
        setPin(nRainbow, "doubleArc", "0.45");

        Node nParticles = create(g, reg, "fx_ambient_particles", "n_particles");
        nParticles.setProperty("mode", "AUTO_BIOME");
        setPin(nParticles, "density", "0.70");
        setPin(nParticles, "size", "1.0");
        setPin(nParticles, "maxDist", "24.0");

        Node nFog = create(g, reg, "atmosphere_fog", "n_fog");
        setPin(nFog, "density", "0.0040");
        setPin(nFog, "startDist", "32.0");

        Node nRainStyle = create(g, reg, "fx_rain_style", "n_rain_style");
        nRainStyle.setProperty("mode", "SOFT_REALISTIC");
        setPin(nRainStyle, "opacity", "0.80");

        Node nWorldCurve = create(g, reg, "fx_world_curvature", "n_world_curve");
        nWorldCurve.setProperty("mode", "SPHERE_PLANET");
        setPin(nWorldCurve, "curvature", "0.0");
        setPin(nWorldCurve, "startDist", "12.0");

        Node nCustomGlsl = create(g, reg, "util_custom_glsl", "n_custom_glsl");
        nCustomGlsl.setProperty("snippet", "MIX_AB");
        setPin(nCustomGlsl, "b", "0.0");

        // --- Sequential Isolated Screen-Space, Raytraced & Fluid Passes ---
        Node nWaterSurf = create(g, reg, "fx_water_surface", "n_water_surf");
        setPin(nWaterSurf, "waveHeight", "0.05");
        setPin(nWaterSurf, "waveSpeed", "1.1");
        setPin(nWaterSurf, "reflectivity", "0.68");
        setPin(nWaterSurf, "worldReflect", "0.78");
        setPin(nWaterSurf, "sunGlint", "1.10");

        Node nRainPuddles = create(g, reg, "fx_rain_puddles", "n_rain_puddles");
        nRainPuddles.setProperty("mode", "RAIN_AUTO");
        setPin(nRainPuddles, "coverage", "0.55");
        setPin(nRainPuddles, "reflection", "0.65");

        Node nRtGi = create(g, reg, "rt_global_illumination", "n_rt_gi");
        nRtGi.setProperty("quality", "BALANCED");
        setPin(nRtGi, "intensity", "0.45");
        setPin(nRtGi, "radius", "6.0");
        setPin(nRtGi, "skyBounce", "0.28");
        setPin(nRtGi, "lightBoost", "1.10");

        Node nColoredEmissive = create(g, reg, "rt_colored_emissive_light", "n_rt_emissive");
        setPin(nColoredEmissive, "intensity", "0.75");
        setPin(nColoredEmissive, "radius", "10.0");
        setPin(nColoredEmissive, "saturation", "1.35");
        setPin(nColoredEmissive, "samples", "10.0");

        Node nRtSsr = create(g, reg, "rt_ssr_reflections", "n_rt_ssr");
        nRtSsr.setProperty("mode", "AUTO_PBR");
        setPin(nRtSsr, "roughness", "0.22");
        setPin(nRtSsr, "strength", "0.48");
        setPin(nRtSsr, "skyFallback", "0.60");

        Node nDroplets = create(g, reg, "post_screen_droplets", "n_droplets");
        nDroplets.setProperty("mode", "OUTDOOR_RAIN");
        setPin(nDroplets, "dropScale", "1.0");
        setPin(nDroplets, "refraction", "0.014");
        setPin(nDroplets, "slideSpeed", "1.0");
        setPin(nDroplets, "glint", "0.75");

        Node nBloom = create(g, reg, "post_bloom", "n_bloom");
        setPin(nBloom, "threshold", "0.88");
        setPin(nBloom, "intensity", "0.42");
        setPin(nBloom, "radius", "2.4");

        Node nHalation = create(g, reg, "post_halation", "n_halation");
        setPin(nHalation, "threshold", "0.88");
        setPin(nHalation, "intensity", "0.20");
        setPin(nHalation, "radius", "2.8");

        Node nDof = create(g, reg, "post_dof", "n_dof");
        setPin(nDof, "focusDist", "18.0");
        setPin(nDof, "focusRange", "48.0");
        setPin(nDof, "maxBlur", "0.65");

        Node nUwWobble = create(g, reg, "fx_underwater_wobble", "n_uw_wobble");

        Node nBlur = create(g, reg, "post_blur", "n_blur");
        nBlur.setProperty("mode", "RADIAL");
        setPin(nBlur, "radius", "9.0");

        Node nDistortion = create(g, reg, "post_distortion", "n_distortion");
        nDistortion.setProperty("mode", "WAVE");
        setPin(nDistortion, "strength", "0.012");
        setPin(nDistortion, "frequency", "12.0");
        setPin(nDistortion, "speed", "2.0");

        Node nChromAb = create(g, reg, "post_chromatic_aberration", "n_chrom_ab");
        setPin(nChromAb, "offset", "0.0006");

        Node nPixelate = create(g, reg, "fx_pixelate", "n_pixelate");
        setPin(nPixelate, "pixelSize", "1.0");

        Node nCrt = create(g, reg, "post_crt_scanlines", "n_crt");
        setPin(nCrt, "density", "360.0");
        setPin(nCrt, "intensity", "0.0");
        setPin(nCrt, "curvature", "0.0");

        Node nKuwahara = create(g, reg, "post_kuwahara_paint", "n_kuwahara");
        setPin(nKuwahara, "radius", "3.0");
        setPin(nKuwahara, "mixAmount", "0.0");

        Node nSketch = create(g, reg, "post_sketch_blueprint", "n_sketch");
        nSketch.setProperty("mode", "PENCIL_PAPER");
        setPin(nSketch, "mixAmount", "0.0");

        Node nGlitch = create(g, reg, "post_glitch_vhs", "n_glitch");
        setPin(nGlitch, "amount", "0.0");

        Node nTiltShift = create(g, reg, "post_tilt_shift", "n_tilt_shift");
        setPin(nTiltShift, "blurStrength", "0.0");

        Node nSharpen = create(g, reg, "post_sharpen", "n_sharpen");
        setPin(nSharpen, "sharpness", "0.30");
        setPin(nSharpen, "antiHalo", "0.85");
        setPin(nSharpen, "mask", "1.0");

        Node nFxaa = create(g, reg, "post_anti_aliasing", "n_fxaa");
        nFxaa.setProperty("quality", "HIGH_FXAA");
        setPin(nFxaa, "strength", "0.85");

        Node nMotionBlur = create(g, reg, "post_motion_blur", "n_motion_blur");
        setPin(nMotionBlur, "strength", "0.24");
        setPin(nMotionBlur, "samples", "6.0");
        setPin(nMotionBlur, "maxRadius", "0.014");
        setPin(nMotionBlur, "mask", "1.0");

        // --- Final Pass: Grading, Action FX, Looks & Master Output ---
        Node nAutoExp = create(g, reg, "post_auto_exposure", "n_auto_exp");
        setPin(nAutoExp, "targetKey", "1.02");
        setPin(nAutoExp, "minExposure", "0.82");
        setPin(nAutoExp, "maxExposure", "1.65");
        setPin(nAutoExp, "adaptMix", "0.70");

        Node nActionFx = create(g, reg, "post_action_feedback", "n_action_fx");
        setPin(nActionFx, "sprintLines", "0.45");
        setPin(nActionFx, "lowHealthPulse", "0.65");
        setPin(nActionFx, "frostEdge", "0.35");
        setPin(nActionFx, "darknessVignette", "0.65");

        Node nLensFlare = create(g, reg, "post_lens_flare", "n_lens_flare");
        setPin(nLensFlare, "intensity", "0.52");
        setPin(nLensFlare, "anamorphic", "0.32");
        setPin(nLensFlare, "ghosts", "0.60");

        Node nLiftGammaGain = create(g, reg, "color_lift_gamma_gain", "n_lift_gamma");

        Node nGrade = create(g, reg, "color_correction", "n_grade");
        setPin(nGrade, "exposure", "1.02");
        setPin(nGrade, "contrast", "1.05");
        setPin(nGrade, "saturation", "1.08");

        Node nHsv = create(g, reg, "color_hsv_vibrance", "n_hsv");
        setPin(nHsv, "hueShift", "0.0");
        setPin(nHsv, "vibrance", "0.22");
        setPin(nHsv, "saturation", "1.02");
        setPin(nHsv, "valueGain", "1.00");
        setPin(nHsv, "invert", "0.0");

        Node nSplitTone = create(g, reg, "color_split_toning", "n_split_tone");
        setPin(nSplitTone, "temperature", "0.05");
        setPin(nSplitTone, "tintShift", "0.0");
        setPin(nSplitTone, "shadowColor", "vec4(0.62, 0.72, 0.88, 1.0)");
        setPin(nSplitTone, "highlightColor", "vec4(1.0, 0.95, 0.86, 1.0)");
        setPin(nSplitTone, "splitStrength", "0.14");

        Node nChannelMix = create(g, reg, "color_channel_mixer", "n_channel_mix");
        nChannelMix.setProperty("preset", "CUSTOM_WEIGHTS");
        setPin(nChannelMix, "mixAmount", "0.0");

        Node nCineLook = create(g, reg, "color_cinematic_look", "n_cine_look");
        nCineLook.setProperty("look", "TEAL_ORANGE");
        setPin(nCineLook, "mixAmount", "0.22");
        setPin(nCineLook, "contrast", "1.03");

        Node nGradMap = create(g, reg, "color_gradient_map", "n_grad_map");
        setPin(nGradMap, "mixAmount", "0.0");

        Node nToneMap = create(g, reg, "tone_mapping", "n_tonemap");
        nToneMap.setProperty("operator", "ACES");
        setPin(nToneMap, "gamma", "2.2");

        Node nRetroPal = create(g, reg, "post_retro_palette", "n_retro_pal");
        nRetroPal.setProperty("palette", "PICO8");
        setPin(nRetroPal, "mixAmount", "0.0");

        Node nDither = create(g, reg, "color_dither", "n_dither");
        nDither.setProperty("mode", "ANTI_BANDING");

        Node nGrain = create(g, reg, "post_film_grain", "n_grain");
        setPin(nGrain, "intensity", "0.015");
        setPin(nGrain, "speed", "12.0");

        Node nVignette = create(g, reg, "post_vignette", "n_vignette");
        setPin(nVignette, "radius", "0.86");
        setPin(nVignette, "softness", "0.50");
        setPin(nVignette, "vignetteColor", "vec4(0.02, 0.03, 0.05, 1.0)");

        Node nMaster = create(g, reg, "output_master", "n_master");

        // --- Connections (Pass 0 Signals & Procedural Pipelines) ---
        wire(g, nScreen, "uv", nUvXform, "uv");
        wire(g, nUvXform, "outUv", nNoiseSimplex, "uv");
        wire(g, nUvXform, "outUv", nNoiseVoronoi, "uv");
        wire(g, nUvXform, "outUv", nNoiseFbm, "uv");
        wire(g, nUvXform, "outUv", nMaskShape, "uv");

        wire(g, nTime, "sinTime", nTrig, "x");
        wire(g, nTrig, "abs", nStarsAurora, "twinkleSpeed");

        wire(g, nDepth, "linearDepth", nSmoothstep, "value");
        wire(g, nWorldPos, "worldPos", nRandom, "coords");
        wire(g, nRandom, "value", nSsao, "intensity");

        wire(g, nWorldDyn, "wetness", nMathClamp, "value");
        wire(g, nMathClamp, "out", nFloatLerp, "t");
        wire(g, nFloatLerp, "out", nRainbow, "intensity");

        wire(g, nNoiseWorld3D, "noise", nMultiSwitch, "float1");
        wire(g, nMultiSwitch, "outFloat", nGroundMist, "density");
        wire(g, nMultiSwitch, "outColor", nGroundMist, "mistColor");

        wire(g, nCam, "altitudeY", nLogicCmp, "a");
        wire(g, nSun, "sunsetFactor", nColorRamp, "factor");
        wire(g, nSun, "sunDir", nVecMath, "b");
        wire(g, nGeom, "worldNormal", nVecMath, "a");
        wire(g, nVecMath, "val", nMapSunLit, "value");
        wire(g, nMapSunLit, "result", nShadow, "sunBoost");

        // Sky-exposed daylight mask gating Specular & Fresnel so dark caves stay dark
        wire(g, nCondEnv, "isDay", nMathSkyDay, "a");
        wire(g, nMaskBlockMat, "skyLight", nMathSkyDay, "b");
        wire(g, nMathSkyDay, "out", nMathSpecInt, "a");
        wire(g, nMathSpecInt, "out", nSpecular, "intensity");
        wire(g, nGeom, "ndotv", nExtMath, "a");
        wire(g, nExtMath, "out", nMathFresnelDay, "a");
        wire(g, nMathSkyDay, "out", nMathFresnelDay, "b");
        wire(g, nMathFresnelDay, "out", nMathFresnelInt, "a");
        wire(g, nMathFresnelInt, "out", nFresnel, "intensity");

        // Dynamic Day / Sunset / Night Horizon Mist -> Cross-Pass Aux Slot #4 -> Pass 5 VolumetricFog
        wire(g, nConstColor, "rgba", nVecSplit, "vector");
        wire(g, nVecSplit, "r", nVecCombine, "x");
        wire(g, nVecSplit, "g", nVecCombine, "y");
        wire(g, nVecSplit, "b", nVecCombine, "z");
        wire(g, nSmoothstep, "smoothstep", nVecCombine, "w");
        wire(g, nColorRamp, "out", nMathLerp, "a");
        wire(g, nVecCombine, "color", nMathLerp, "b");
        wire(g, nMathLerp, "out", nMathLerpNight, "b");
        wire(g, nCondEnv, "isDay", nMathLerpNight, "t");
        wire(g, nMathLerpNight, "out", nFog, "fogColor");

        wire(g, nCondBiome, "isSnowyBiome", nLogicGate, "a");
        wire(g, nLogicCmp, "result", nLogicGate, "b");
        wire(g, nLogicGate, "out", nIfBranch, "condition");
        wire(g, nIfBranch, "out", nBlockOverlay, "overlayColor");

        wire(g, nNoiseSimplex, "noise", nStarsAurora, "auroraIntensity");

        // Gate Water Caustics exclusively underwater or on water surfaces (never on dry terrain)
        wire(g, nCondPlayer, "isUnderwater", nLogicGateCaustics, "a");
        wire(g, nMaskBlockMat, "isWater", nLogicGateCaustics, "b");
        wire(g, nNoiseVoronoi, "distance", nMathCaustics, "a");
        wire(g, nLogicGateCaustics, "out", nMathCaustics, "b");
        wire(g, nMathCaustics, "out", nCaustics, "intensity");

        wire(g, nNoiseFbm, "noise", nMapFbmWaves, "value");
        wire(g, nMapFbmWaves, "result", nGodrays, "waveStrength");
        wire(g, nMaskTerrain, "topSlope", nBlockOverlay, "topOnly");
        wire(g, nMaskBlockMat, "isEmissive", nMapTorch, "value");
        wire(g, nMapTorch, "result", nTorch, "emissiveBoost");
        wire(g, nMaskDepth, "mask", nSss, "intensity");
        wire(g, nMaskShape, "mask", nMapGodrays, "value");
        wire(g, nMapGodrays, "result", nGodrays, "intensity");

        // --- Cross-Pass Aux Buffers (strictly <= 4 unique slots: colortex3..colortex6) ---
        // Slot 1: cond_world_env:isRaining -> RainPuddles.amount & ScreenDroplets.amount
        wire(g, nCondEnv, "isRaining", nRainPuddles, "amount");
        wire(g, nCondEnv, "isRaining", nDroplets, "amount");

        // Slot 2: math_op (isUnderwater * 0.007) -> UnderwaterWobble.strength
        wire(g, nCondPlayer, "isUnderwater", nMathOp, "a");
        wire(g, nConstFloat, "val", nMathOp, "b");
        wire(g, nMathOp, "out", nUwWobble, "strength");

        // Slot 3: nMathUwAmt (isUnderwater * 0.30) -> UnderwaterWobble.tintMix, Blur.amount, Distortion.amount
        wire(g, nCondPlayer, "isUnderwater", nMathUwAmt, "a");
        wire(g, nMathUwAmt, "out", nUwWobble, "tintMix");
        wire(g, nMathUwAmt, "out", nBlur, "amount");
        wire(g, nMathUwAmt, "out", nDistortion, "amount");

        wire(g, nCondPlayer, "isUnderwater", nMapRange, "value");
        wire(g, nMapRange, "result", nSss, "sunWrap");

        // --- Pass 0 Sky Branch ---
        wire(g, nTex, "rgba", nSkyGrad, "color");
        wire(g, nSkyGrad, "out", nStarsAurora, "color");
        wire(g, nStarsAurora, "out", nMilkyWay, "color");
        wire(g, nMilkyWay, "out", nCustomSun, "color");
        wire(g, nCustomSun, "out", nClouds, "color");
        wire(g, nClouds, "out", nDimSky, "color");
        wire(g, nDimSky, "out", nMaskSurface, "skyColor");

        // --- Pass 0 Terrain, PBR & Lighting Branch ---
        wire(g, nTex, "rgba", nPom, "color");
        wire(g, nPom, "out", nPbrReader, "color");
        wire(g, nPbrReader, "out", nPbrLight, "color");
        wire(g, nPbrLight, "out", nRtContact, "color");
        wire(g, nRtContact, "out", nShadow, "color");
        wire(g, nShadow, "out", nColoredGlass, "color");
        wire(g, nColoredGlass, "out", nAmbientDark, "color");
        wire(g, nAmbientDark, "out", nSsao, "color");
        wire(g, nSsao, "out", nSss, "color");
        wire(g, nSss, "out", nTorch, "color");
        wire(g, nTorch, "out", nFlashlight, "color");
        wire(g, nFlashlight, "out", nSpecular, "baseColor");
        wire(g, nSpecular, "out", nFresnel, "color");
        wire(g, nFresnel, "out", nBlockDir, "color");
        wire(g, nBlockDir, "out", nWaving, "color");
        wire(g, nWaving, "out", nLava, "color");
        wire(g, nLava, "out", nCaustics, "baseColor");
        wire(g, nCaustics, "out", nWaterAbsorb, "color");
        wire(g, nWaterAbsorb, "out", nShoreFoam, "color");
        wire(g, nShoreFoam, "out", nBlockOverlay, "color");

        // Subtle 5% Soft-Light Cel/Outline Accent onto PBR Terrain
        wire(g, nBlockOverlay, "out", nOutlines, "color");
        wire(g, nOutlines, "out", nCel, "color");
        wire(g, nCel, "out", nPosterize, "color");
        wire(g, nBlockOverlay, "out", nColorBlend, "base");
        wire(g, nPosterize, "out", nColorBlend, "blend");
        wire(g, nColorBlend, "softLight", nMaskSurface, "surfaceColor");

        // Merge Sky + Terrain -> Volumetric Rays -> Mist -> Rainbow -> Particles -> Rain Style -> WorldCurve -> CustomGLSL -> Pass 1
        wire(g, nMaskSurface, "out", nGodrays, "color");
        wire(g, nGodrays, "out", nGroundMist, "color");
        wire(g, nGroundMist, "out", nRainbow, "color");
        wire(g, nRainbow, "out", nParticles, "color");
        wire(g, nParticles, "out", nRainStyle, "color");
        wire(g, nRainStyle, "out", nWorldCurve, "color");
        wire(g, nWorldCurve, "out", nCustomGlsl, "color");
        wire(g, nCustomGlsl, "outColor", nWaterSurf, "color");

        // --- Sequential Isolated Screen-Space, Raytraced & Fluid Passes ---
        wire(g, nWaterSurf, "out", nRainPuddles, "color");
        wire(g, nRainPuddles, "out", nRtGi, "color");
        wire(g, nRtGi, "out", nColoredEmissive, "color");
        wire(g, nColoredEmissive, "out", nRtSsr, "color");
        wire(g, nRtSsr, "out", nFog, "color");
        wire(g, nFog, "out", nDroplets, "color");
        wire(g, nDroplets, "out", nBloom, "color");
        wire(g, nBloom, "out", nHalation, "color");
        wire(g, nHalation, "out", nDof, "color");
        wire(g, nDof, "out", nUwWobble, "color");
        wire(g, nUwWobble, "out", nBlur, "color");
        wire(g, nBlur, "out", nDistortion, "color");
        wire(g, nDistortion, "out", nChromAb, "color");
        wire(g, nChromAb, "out", nPixelate, "color");
        wire(g, nPixelate, "outColor", nCrt, "color");
        wire(g, nCrt, "out", nKuwahara, "color");
        wire(g, nKuwahara, "out", nSketch, "color");
        wire(g, nSketch, "out", nGlitch, "color");
        wire(g, nGlitch, "out", nTiltShift, "color");
        wire(g, nTiltShift, "out", nSharpen, "color");
        wire(g, nSharpen, "out", nFxaa, "color");
        wire(g, nFxaa, "out", nMotionBlur, "color");

        // --- Final Pass Grading, Action FX & Master Output ---
        wire(g, nMotionBlur, "out", nAutoExp, "color");
        wire(g, nAutoExp, "out", nActionFx, "color");
        wire(g, nActionFx, "out", nLensFlare, "color");
        wire(g, nLensFlare, "out", nLiftGammaGain, "color");
        wire(g, nLiftGammaGain, "out", nGrade, "color");
        wire(g, nGrade, "out", nHsv, "color");
        wire(g, nHsv, "out", nSplitTone, "color");
        wire(g, nSplitTone, "out", nChannelMix, "color");
        wire(g, nChannelMix, "out", nCineLook, "color");
        wire(g, nCineLook, "out", nGradMap, "color");
        wire(g, nGradMap, "out", nToneMap, "color");
        wire(g, nToneMap, "out", nRetroPal, "color");
        wire(g, nRetroPal, "out", nDither, "color");
        wire(g, nDither, "out", nGrain, "color");
        wire(g, nGrain, "out", nVignette, "color");
        wire(g, nVignette, "out", nMaster, "color");

        layoutShowcaseColumns(
                // Band 1: Pass 0 Columns
                List.of(
                        List.of(nTex, nScreen, nTime, nDepth, nWorldPos, nCam, nSun, nWorldDyn, nGeom),
                        List.of(nCondBiome, nCondEnv, nCondPlayer, nConstFloat, nConstColor),
                        List.of(nUvXform, nTrig, nSmoothstep, nRandom, nVecMath, nExtMath, nVecSplit, nLogicCmp, nColorRamp),
                        List.of(nNoiseSimplex, nNoiseVoronoi, nNoiseFbm, nNoiseWorld3D, nMaskShape, nMaskBlockMat, nMaskDepth, nMaskTerrain),
                        List.of(nMathOp, nMathUwAmt, nMathSkyDay, nMathSpecInt, nMathFresnelDay, nMathFresnelInt, nMathCaustics, nMathClamp, nFloatLerp),
                        List.of(nMapRange, nMapSunLit, nMapGodrays, nMapTorch, nMapFbmWaves, nVecCombine, nLogicGate, nLogicGateCaustics, nMultiSwitch, nMathLerp, nMathLerpNight, nIfBranch),
                        List.of(nSkyGrad, nPom),
                        List.of(nStarsAurora, nPbrReader),
                        List.of(nMilkyWay, nPbrLight),
                        List.of(nCustomSun, nRtContact),
                        List.of(nClouds, nShadow),
                        List.of(nDimSky, nColoredGlass),
                        List.of(nAmbientDark, nSsao),
                        List.of(nSss, nTorch),
                        List.of(nFlashlight, nSpecular),
                        List.of(nFresnel, nBlockDir),
                        List.of(nWaving, nLava),
                        List.of(nCaustics, nWaterAbsorb),
                        List.of(nShoreFoam, nBlockOverlay),
                        List.of(nOutlines, nCel, nPosterize, nColorBlend),
                        List.of(nMaskSurface, nGodrays, nGroundMist, nRainbow, nParticles, nRainStyle, nWorldCurve, nCustomGlsl)
                ),
                // Band 2: Isolated Passes (+ Pass 5 Fog right after SSR)
                List.of(
                        nWaterSurf, nRainPuddles, nRtGi, nColoredEmissive, nRtSsr, nFog,
                        nDroplets, nBloom, nHalation, nDof, nUwWobble, nBlur,
                        nDistortion, nChromAb, nPixelate, nCrt, nKuwahara, nSketch,
                        nGlitch, nTiltShift, nSharpen, nFxaa, nMotionBlur
                ),
                // Band 3: Final Color & Output
                List.of(
                        nAutoExp, nActionFx, nLensFlare, nLiftGammaGain, nGrade, nHsv,
                        nSplitTone, nChannelMix, nCineLook, nGradMap, nToneMap, nRetroPal,
                        nDither, nGrain, nVignette, nMaster
                )
        );

        return g;
    }

    private static void layoutShowcaseColumns(
            List<List<Node>> pass0Cols,
            List<Node> isolatedRow,
            List<Node> finalRow
    ) {
        final double xStart = 60.0;
        final double xStep = 330.0;
        final double yGap = 48.0;

        double maxPass0Bottom = 0.0;
        for (int c = 0; c < pass0Cols.size(); c++) {
            double x = xStart + c * xStep;
            double y = 60.0;
            for (Node n : pass0Cols.get(c)) {
                n.setX(x);
                n.setY(y);
                y += n.getDisplayHeight() + yGap;
            }
            if (y > maxPass0Bottom) maxPass0Bottom = y;
        }

        double isolatedY = Math.ceil((maxPass0Bottom + 140.0) / 50.0) * 50.0;
        double maxIsolatedHeight = 0.0;
        for (int i = 0; i < isolatedRow.size(); i++) {
            Node n = isolatedRow.get(i);
            n.setX(xStart + i * xStep);
            n.setY(isolatedY);
            if (n.getDisplayHeight() > maxIsolatedHeight) {
                maxIsolatedHeight = n.getDisplayHeight();
            }
        }

        double finalY = Math.ceil((isolatedY + maxIsolatedHeight + 140.0) / 50.0) * 50.0;
        for (int i = 0; i < finalRow.size(); i++) {
            Node n = finalRow.get(i);
            n.setX(xStart + i * xStep);
            n.setY(finalY);
        }
    }

    private static Node create(NodeGraph g, NodeRegistry reg, String typeId, String id) {
        Node n = reg.createNode(typeId, id);
        g.addNode(n);
        return n;
    }

    private static void setPin(Node n, String pinId, String value) {
        Pin pin = n.getInputPin(pinId);
        assertNotNull(pin, "Missing input pin '" + pinId + "' on node " + n.getTypeId());
        pin.setDefaultValue(value);
    }

    private static void wire(NodeGraph g, Node from, String fromPin, Node to, String toPin) {
        boolean ok = g.connect(from.getId(), fromPin, to.getId(), toPin);
        assertTrue(ok, "Failed connecting " + from.getTypeId() + ":" + fromPin + " -> " + to.getTypeId() + ":" + toPin);
    }

    private static void assertShowcaseValid(NodeGraph g) {
        NodeRegistry reg = NodeRegistry.getInstance();
        Set<String> registeredTypes = new HashSet<>();
        for (Node t : reg.getAllTemplates()) {
            registeredTypes.add(t.getTypeId());
        }

        Set<String> presentTypes = new HashSet<>();
        for (Node n : g.getNodes()) {
            presentTypes.add(n.getTypeId());
        }

        assertEquals(registeredTypes, presentTypes, "Graph must include every single registered node type");
        assertFalse(g.detectCycle(), "Graph must not contain cycles");

        for (Node node : g.getNodes()) {
            for (Pin in : node.getInputs()) {
                String def = in.getDefaultValue() != null ? in.getDefaultValue().trim() : "";
                switch (in.getType()) {
                    case VEC2 -> assertFalse(isBareNumberLiteral(def),
                            "VEC2 pin '" + in.getId() + "' on " + node.getId() + " has bare float default '" + def + "'");
                    case VEC3 -> assertFalse(isBareNumberLiteral(def),
                            "VEC3 pin '" + in.getId() + "' on " + node.getId() + " has bare float default '" + def + "'");
                    case COLOR -> assertFalse(isBareNumberLiteral(def),
                            "COLOR pin '" + in.getId() + "' on " + node.getId() + " has bare float default '" + def + "'");
                    default -> {}
                }
            }
        }

        assertNotNull(g.getMasterOutputNodeId(), "Master output ID must be set");
        Set<String> reachable = new HashSet<>();
        Deque<String> stack = new ArrayDeque<>();
        stack.push(g.getMasterOutputNodeId());
        while (!stack.isEmpty()) {
            String cur = stack.pop();
            if (!reachable.add(cur)) continue;
            for (Connection c : g.getConnections()) {
                if (c.getToNodeId().equals(cur)) {
                    stack.push(c.getFromNodeId());
                }
            }
        }
        assertEquals(g.getNodes().size(), reachable.size(), "All nodes must be reachable from output_master");

        List<Node> nodes = new ArrayList<>(g.getNodes());
        for (int i = 0; i < nodes.size(); i++) {
            Node a = nodes.get(i);
            for (int j = i + 1; j < nodes.size(); j++) {
                Node b = nodes.get(j);
                boolean xOverlap = a.getX() < b.getX() + b.getWidth() + 10.0 && a.getX() + a.getWidth() + 10.0 > b.getX();
                boolean yOverlap = a.getY() < b.getY() + b.getDisplayHeight() + 10.0 && a.getY() + a.getDisplayHeight() + 10.0 > b.getY();
                assertFalse(xOverlap && yOverlap, "Visual overlap detected between " + a.getId() + " and " + b.getId());
            }
        }

        ShaderCompiler compiler = new ShaderCompiler();
        CompilationResult res = compiler.compile(g, "Tous_Les_Nodes");
        assertTrue(res.isSuccess(), "Shader compilation failed: " + res.getErrors());
        assertTrue(res.getErrors().isEmpty(), "Expected 0 errors, got: " + res.getErrors());
        assertTrue(res.getWarnings().isEmpty(), "Expected 0 warnings (aux buffer limit), got: " + res.getWarnings());
        assertNotNull(res.getShaderPack());

        Map<String, String> files = res.getShaderPack().getFiles();
        assertTrue(files.containsKey("shaders/composite.fsh"));
        assertTrue(files.containsKey("shaders/composite22.fsh"));
        assertTrue(files.containsKey("shaders/final.fsh"));
        assertTrue(files.containsKey("shaders/shaders.properties"));
        for (Map.Entry<String, String> entry : files.entrySet()) {
            String path = entry.getKey();
            if (path.endsWith(".fsh") || path.endsWith(".vsh")) {
                assertBalancedBraces(path, entry.getValue());
            }
        }
    }

    private static void assertBalancedBraces(String path, String source) {
        int depth = 0;
        for (int i = 0; i < source.length(); i++) {
            char ch = source.charAt(i);
            if (ch == '{') depth++;
            else if (ch == '}') depth--;
            assertTrue(depth >= 0, "Negative brace depth in " + path);
        }
        assertEquals(0, depth, "Unbalanced braces in " + path);
    }

    private static boolean isBareNumberLiteral(String expr) {
        if (expr.isEmpty()) return false;
        try {
            Double.parseDouble(expr);
            return true;
        } catch (NumberFormatException ignored) {
            return false;
        }
    }

    @Test
    public void testAllRegisteredNodesShowcaseBuildsCompilesAndRoundTrips() {
        NodeGraph g = buildAllNodesShowcaseGraph();
        assertShowcaseValid(g);

        String json = GraphSerializer.serialize(g);
        NodeGraph reloaded = GraphSerializer.deserialize(json);
        assertEquals(g.getNodes().size(), reloaded.getNodes().size());
        assertEquals(g.getConnections().size(), reloaded.getConnections().size());
        assertShowcaseValid(reloaded);
    }

    @Test
    public void testSavedTousLesNodesProjectFileWhenPresent() throws Exception {
        Path projectPath = Path.of("run", "ambiantica", "projects", "Tous_Les_Nodes.ambiantica");
        if (!Files.exists(projectPath)) {
            return;
        }
        String json = Files.readString(projectPath, StandardCharsets.UTF_8);
        NodeGraph loaded = GraphSerializer.deserialize(json);
        assertShowcaseValid(loaded);
    }

    public static void main(String[] args) throws Exception {
        if (args.length < 1) {
            throw new IllegalArgumentException("Expected output file path argument");
        }
        Path target = Path.of(args[0]);
        NodeGraph graph = buildAllNodesShowcaseGraph();
        assertShowcaseValid(graph);
        Files.createDirectories(target.getParent());
        Files.writeString(target, GraphSerializer.serialize(graph), StandardCharsets.UTF_8);
        System.out.println("WROTE showcase project with " + graph.getNodes().size()
                + " nodes and " + graph.getConnections().size() + " connections to " + target.toAbsolutePath());
    }
}
