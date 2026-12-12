package com.ambiantica.core.graph;

import com.ambiantica.nodes.impl.*;

import java.util.*;
import java.util.function.Function;

/**
 * Registry containing all available node templates.
 */
public class NodeRegistry {
    private static final NodeRegistry INSTANCE = new NodeRegistry();

    public static NodeRegistry getInstance() {
        return INSTANCE;
    }

    private final Map<String, Function<String, Node>> factories = new LinkedHashMap<>();
    private final Map<String, Node> templates = new LinkedHashMap<>();

    private NodeRegistry() {
        registerDefaultNodes();
    }

    public void register(String typeId, Function<String, Node> factory) {
        factories.put(typeId, factory);
        templates.put(typeId, factory.apply("template"));
    }

    public Node createNode(String typeId, String id) {
        Function<String, Node> factory = factories.get(typeId);
        if (factory == null) {
            throw new IllegalArgumentException("Unknown node typeId: " + typeId);
        }
        return factory.apply(id);
    }

    public Collection<Node> getAllTemplates() {
        return Collections.unmodifiableCollection(templates.values());
    }

    public List<Node> getTemplatesByCategory(NodeCategory category) {
        List<Node> list = new ArrayList<>();
        for (Node n : templates.values()) {
            if (n.getCategory() == category) {
                list.add(n);
            }
        }
        return list;
    }

    private void registerDefaultNodes() {
        // Output / Master
        register("output_master", OutputNode::new);

        // Inputs
        register("input_texture", TextureInputNode::new);
        register("input_time", TimeInputNode::new);
        register("input_screen", ScreenCoordsNode::new);
        register("input_depth", DepthInputNode::new);
        register("input_sun_cycle", SunDayNightNode::new);
        register("input_world_pos", WorldPositionNode::new);
        register("input_camera_info", CameraInfoNode::new);
        register("input_world_dynamics", WorldDynamicsInputNode::new);

        // Math & Vector Operations
        register("math_op", MathOpNode::new);
        register("math_lerp", LerpNode::new);
        register("math_lerp_float", FloatLerpNode::new);
        register("math_clamp", MathClampNode::new);
        register("math_smoothstep", StepSmoothstepNode::new);
        register("math_trig", TrigMathNode::new);
        register("math_extended", ExtendedMathNode::new);
        register("math_map_range", MapRangeNode::new);
        register("math_random", RandomNode::new);
        register("math_vector", VectorMathNode::new);
        register("vec_split", VectorSplitNode::new);
        register("vec_combine", VectorCombineNode::new);
        register("const_float", FloatConstantNode::new);
        register("const_color", ColorConstantNode::new);

        // Conditions & Logic
        register("cond_biome", BiomeConditionNode::new);
        register("cond_world_env", WorldEnvConditionNode::new);
        register("cond_player_state", PlayerStateConditionNode::new);
        register("logic_compare", CompareNode::new);
        register("logic_gate", LogicGateNode::new);
        register("logic_if_branch", IfBranchNode::new);
        register("logic_switch", MultiSwitchNode::new);

        // Color & Grading
        register("color_correction", ColorCorrectionNode::new);
        register("color_hsv_vibrance", HsvVibranceNode::new);
        register("color_split_toning", WhiteBalanceSplitToneNode::new);
        register("color_lift_gamma_gain", LiftGammaGainNode::new);
        register("color_channel_mixer", ChannelMixerNode::new);
        register("color_cinematic_look", CinematicLookNode::new);
        register("color_gradient_map", GradientMapNode::new);
        register("color_dither", BayerDitherNode::new);
        register("tone_mapping", ToneMappingNode::new);
        register("color_posterize", PosterizeNode::new);
        register("color_blend", ColorBlendNode::new);
        register("color_ramp", ColorRampNode::new);

        // Lighting, PBR & Raytracing
        register("lighting_cel_shading", CelShadingNode::new);
        register("lighting_fresnel", FresnelRimNode::new);
        register("lighting_specular", BlinnPhongSpecularNode::new);
        register("lighting_shadow_map", ShadowLightNode::new);
        register("shadow_colored_glass", ColoredGlassShadowsNode::new);
        register("lighting_ssao", SsaoNode::new);
        register("lighting_torch_emissive", TorchEmissiveLightNode::new);
        register("lighting_subsurface", SubsurfaceScatteringNode::new);
        register("lighting_ambient_darkness", AmbientDarknessNode::new);
        register("lighting_player_flashlight", PlayerFlashlightNode::new);
        register("pbr_material_reader", PBRTextureReaderNode::new);
        register("pbr_parallax_pom", ParallaxOcclusionNode::new);
        register("pbr_surface_lighting", PbrSurfaceLightingNode::new);
        register("rt_global_illumination", RaytracedGINode::new);
        register("rt_colored_emissive_light", ColoredEmissiveLightNode::new);
        register("rt_ssr_reflections", RaytracedSSRNode::new);
        register("rt_contact_shadows", RaytracedContactShadowsNode::new);
        register("fx_block_outlines", BlockOutlinesNode::new);
        register("fx_block_direction", BlockSurfaceDirectionNode::new);

        // Atmosphere & Sky
        register("atmosphere_custom_sun", CustomSunNode::new);
        register("atmosphere_sky_gradient", CustomSkyGradientNode::new);
        register("atmosphere_clouds", ProceduralCloudsNode::new);
        register("atmosphere_stars_aurora", NightStarsAuroraNode::new);
        register("atmosphere_milkyway_nebula", MilkyWayNebulaNode::new);
        register("atmosphere_rainbow", RainbowNode::new);
        register("atmosphere_ground_mist", GroundMistNode::new);
        register("atmosphere_dimension_sky", DimensionSkyNode::new);
        register("atmosphere_fog", VolumetricFogNode::new);
        register("fx_waving_foliage", WavingFoliageNode::new);
        register("fx_rain_style", RainStyleNode::new);
        register("fx_ambient_particles", AmbientParticlesNode::new);
        register("fx_world_curvature", WorldCurvatureNode::new);

        // Water & Fluids
        register("fx_water_surface", WaterSurfaceNode::new);
        register("fx_water_absorption", WaterAbsorptionNode::new);
        register("fx_water_shoreline_foam", WaterShorelineFoamNode::new);
        register("fx_water_caustics", WaterCausticsNode::new);
        register("fx_lava_surface", LavaSurfaceNode::new);
        register("fx_underwater_wobble", UnderwaterDistortionNode::new);
        register("fx_godrays", GodraysNode::new);
        register("fx_rain_puddles", RainPuddlesNode::new);

        // Post-Processing & Camera Effects
        register("post_vignette", VignetteNode::new);
        register("post_bloom", BloomNode::new);
        register("post_halation", HalationNode::new);
        register("post_lens_flare", SunLensFlareNode::new);
        register("post_auto_exposure", AutoExposureNode::new);
        register("post_anti_aliasing", AntiAliasingNode::new);
        register("post_sharpen", CasSharpenNode::new);
        register("post_motion_blur", MotionBlurNode::new);
        register("post_action_feedback", ActionFeedbackNode::new);
        register("post_chromatic_aberration", ChromaticAberrationNode::new);
        register("post_glitch_vhs", GlitchVhsNode::new);
        register("post_kuwahara_paint", KuwaharaPaintNode::new);
        register("post_sketch_blueprint", SketchBlueprintNode::new);
        register("post_tilt_shift", TiltShiftNode::new);
        register("post_retro_palette", RetroPaletteNode::new);
        register("post_film_grain", FilmGrainNode::new);
        register("fx_pixelate", PixelateNode::new);
        register("post_dof", DepthOfFieldNode::new);
        register("post_blur", BlurNode::new);
        register("post_distortion", DistortionNode::new);
        register("post_screen_droplets", ScreenDropletsNode::new);
        register("post_crt_scanlines", ScanlinesCRTNode::new);

        // Noise & Procedural
        register("noise_simplex", SimplexNoiseNode::new);
        register("noise_voronoi", VoronoiNoiseNode::new);
        register("noise_fbm", FBMNoiseNode::new);
        register("noise_world_3d", WorldNoise3DNode::new);
        register("fx_block_overlay", BlockDetailOverlayNode::new);

        // Utility & Masks
        register("mask_surface", SurfaceMaskNode::new);
        register("mask_block_material", BlockMaterialMaskNode::new);
        register("mask_depth_range", DepthMaskNode::new);
        register("mask_terrain_zone", SlopeHeightShoreMaskNode::new);
        register("mask_shape_2d", ProceduralShapesNode::new);
        register("util_surface_geometry", SurfaceGeometryNode::new);
        register("uv_transform", UVTransformNode::new);
        register("util_custom_glsl", CustomGlslNode::new);
    }
}
