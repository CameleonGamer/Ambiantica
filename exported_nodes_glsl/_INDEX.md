# Exported Nodes GLSL Index

- **Total nodes exported**: 117
- **Mode/property variants tested**: 348
- **Compile errors**: 0
- **GLSL parse/audit issues**: 0
- Shared passthrough templates (`composite.vsh`, `final.vsh`, `final.fsh`): [`_STANDARD_TEMPLATES.glsl`](_STANDARD_TEMPLATES.glsl)
- Full audit report: [`_AUDIT_SUMMARY.txt`](_AUDIT_SUMMARY.txt)

## OUTPUT (1)

| Type ID | Title | GLSL File | Java Class | Pass Iso | World Files | Variants | Status |
|---|---|---|---|---|---|---|---|
| `output_master` | Master Output | [`output/output_master.glsl`](output/output_master.glsl) | `OutputNode.java` | no | 0 | 0 | OK |

## INPUT (8)

| Type ID | Title | GLSL File | Java Class | Pass Iso | World Files | Variants | Status |
|---|---|---|---|---|---|---|---|
| `input_texture` | Texture Sampler | [`input/input_texture.glsl`](input/input_texture.glsl) | `TextureInputNode.java` | no | 0 | 5 | OK |
| `input_time` | Time & Animation | [`input/input_time.glsl`](input/input_time.glsl) | `TimeInputNode.java` | no | 0 | 0 | OK |
| `input_screen` | Screen & UV | [`input/input_screen.glsl`](input/input_screen.glsl) | `ScreenCoordsNode.java` | no | 0 | 0 | OK |
| `input_depth` | Depth & Distance | [`input/input_depth.glsl`](input/input_depth.glsl) | `DepthInputNode.java` | no | 0 | 0 | OK |
| `input_sun_cycle` | Sun & Day/Night Cycle | [`input/input_sun_cycle.glsl`](input/input_sun_cycle.glsl) | `SunDayNightNode.java` | no | 0 | 0 | OK |
| `input_world_pos` | 3D World Position & Distance | [`input/input_world_pos.glsl`](input/input_world_pos.glsl) | `WorldPositionNode.java` | no | 0 | 0 | OK |
| `input_camera_info` | Camera & Player State | [`input/input_camera_info.glsl`](input/input_camera_info.glsl) | `CameraInfoNode.java` | no | 0 | 0 | OK |
| `input_world_dynamics` | World & Player Dynamics | [`input/input_world_dynamics.glsl`](input/input_world_dynamics.glsl) | `WorldDynamicsInputNode.java` | no | 0 | 0 | OK |

## MATH (13)

| Type ID | Title | GLSL File | Java Class | Pass Iso | World Files | Variants | Status |
|---|---|---|---|---|---|---|---|
| `math_op` | Math Operator | [`math/math_op.glsl`](math/math_op.glsl) | `MathOpNode.java` | no | 0 | 7 | OK |
| `math_lerp` | Mix / Lerp | [`math/math_lerp.glsl`](math/math_lerp.glsl) | `LerpNode.java` | no | 0 | 0 | OK |
| `math_lerp_float` | Float Lerp / Mix | [`math/math_lerp_float.glsl`](math/math_lerp_float.glsl) | `FloatLerpNode.java` | no | 0 | 0 | OK |
| `math_clamp` | Clamp & Bounds | [`math/math_clamp.glsl`](math/math_clamp.glsl) | `MathClampNode.java` | no | 0 | 4 | OK |
| `math_smoothstep` | Smoothstep / Step / Clamp | [`math/math_smoothstep.glsl`](math/math_smoothstep.glsl) | `StepSmoothstepNode.java` | no | 0 | 0 | OK |
| `math_trig` | Trig & Functions (Sin/Cos) | [`math/math_trig.glsl`](math/math_trig.glsl) | `TrigMathNode.java` | no | 0 | 0 | OK |
| `math_extended` | Math Extended (1-x / Mod) | [`math/math_extended.glsl`](math/math_extended.glsl) | `ExtendedMathNode.java` | no | 0 | 9 | OK |
| `math_map_range` | Map Range (Remap) | [`math/math_map_range.glsl`](math/math_map_range.glsl) | `MapRangeNode.java` | no | 0 | 3 | OK |
| `math_random` | Random (White Noise) | [`math/math_random.glsl`](math/math_random.glsl) | `RandomNode.java` | no | 0 | 4 | OK |
| `math_vector` | Vector Math (Vec3) | [`math/math_vector.glsl`](math/math_vector.glsl) | `VectorMathNode.java` | no | 0 | 9 | OK |
| `vec_split` | Split Vector / Color | [`math/vec_split.glsl`](math/vec_split.glsl) | `VectorSplitNode.java` | no | 0 | 0 | OK |
| `vec_combine` | Combine Vector / Color | [`math/vec_combine.glsl`](math/vec_combine.glsl) | `VectorCombineNode.java` | no | 0 | 0 | OK |
| `const_float` | Float Value | [`math/const_float.glsl`](math/const_float.glsl) | `FloatConstantNode.java` | no | 0 | 1 | OK |

## COLOR (12)

| Type ID | Title | GLSL File | Java Class | Pass Iso | World Files | Variants | Status |
|---|---|---|---|---|---|---|---|
| `const_color` | Color Constant | [`color/const_color.glsl`](color/const_color.glsl) | `ColorConstantNode.java` | no | 0 | 1 | OK |
| `color_correction` | Color Grading | [`color/color_correction.glsl`](color/color_correction.glsl) | `ColorCorrectionNode.java` | no | 0 | 7 | OK |
| `color_hsv_vibrance` | HSV & Vibrance Adjust | [`color/color_hsv_vibrance.glsl`](color/color_hsv_vibrance.glsl) | `HsvVibranceNode.java` | no | 0 | 7 | OK |
| `color_split_toning` | White Balance & Split Tone | [`color/color_split_toning.glsl`](color/color_split_toning.glsl) | `WhiteBalanceSplitToneNode.java` | no | 0 | 7 | OK |
| `color_lift_gamma_gain` | Lift / Gamma / Gain Wheels | [`color/color_lift_gamma_gain.glsl`](color/color_lift_gamma_gain.glsl) | `LiftGammaGainNode.java` | no | 0 | 7 | OK |
| `color_channel_mixer` | RGB Channel Mixer | [`color/color_channel_mixer.glsl`](color/color_channel_mixer.glsl) | `ChannelMixerNode.java` | no | 0 | 12 | OK |
| `color_cinematic_look` | Cinematic Look LUT | [`color/color_cinematic_look.glsl`](color/color_cinematic_look.glsl) | `CinematicLookNode.java` | no | 0 | 13 | OK |
| `color_gradient_map` | Luminance Gradient Map | [`color/color_gradient_map.glsl`](color/color_gradient_map.glsl) | `GradientMapNode.java` | no | 0 | 7 | OK |
| `color_dither` | Bayer Dithering | [`color/color_dither.glsl`](color/color_dither.glsl) | `BayerDitherNode.java` | no | 0 | 11 | OK |
| `color_posterize` | Posterize / Palette | [`color/color_posterize.glsl`](color/color_posterize.glsl) | `PosterizeNode.java` | no | 0 | 7 | OK |
| `color_blend` | Color Blend Modes | [`color/color_blend.glsl`](color/color_blend.glsl) | `ColorBlendNode.java` | no | 0 | 7 | OK |
| `color_ramp` | Color Ramp / Gradient | [`color/color_ramp.glsl`](color/color_ramp.glsl) | `ColorRampNode.java` | no | 0 | 0 | OK |

## LOGIC (7)

| Type ID | Title | GLSL File | Java Class | Pass Iso | World Files | Variants | Status |
|---|---|---|---|---|---|---|---|
| `cond_biome` | Biome & Climate Condition | [`logic/cond_biome.glsl`](logic/cond_biome.glsl) | `BiomeConditionNode.java` | no | 0 | 18 | OK |
| `cond_world_env` | Time, Weather & Cave Cond | [`logic/cond_world_env.glsl`](logic/cond_world_env.glsl) | `WorldEnvConditionNode.java` | no | 0 | 0 | OK |
| `cond_player_state` | Player State Condition | [`logic/cond_player_state.glsl`](logic/cond_player_state.glsl) | `PlayerStateConditionNode.java` | no | 0 | 0 | OK |
| `logic_compare` | Compare (A vs B) | [`logic/logic_compare.glsl`](logic/logic_compare.glsl) | `CompareNode.java` | no | 0 | 6 | OK |
| `logic_gate` | Logic Gate (AND/OR) | [`logic/logic_gate.glsl`](logic/logic_gate.glsl) | `LogicGateNode.java` | no | 0 | 6 | OK |
| `logic_if_branch` | If / Else Branch | [`logic/logic_if_branch.glsl`](logic/logic_if_branch.glsl) | `IfBranchNode.java` | no | 0 | 2 | OK |
| `logic_switch` | Multi-Switch (0..3) | [`logic/logic_switch.glsl`](logic/logic_switch.glsl) | `MultiSwitchNode.java` | no | 0 | 0 | OK |

## POST_PROCESSING (23)

| Type ID | Title | GLSL File | Java Class | Pass Iso | World Files | Variants | Status |
|---|---|---|---|---|---|---|---|
| `tone_mapping` | Tone Mapping | [`post_processing/tone_mapping.glsl`](post_processing/tone_mapping.glsl) | `ToneMappingNode.java` | no | 0 | 11 | OK |
| `post_vignette` | Vignette Effect | [`post_processing/post_vignette.glsl`](post_processing/post_vignette.glsl) | `VignetteNode.java` | no | 0 | 9 | OK |
| `post_bloom` | Bloom & Glow | [`post_processing/post_bloom.glsl`](post_processing/post_bloom.glsl) | `BloomNode.java` | yes | 0 | 9 | OK |
| `post_halation` | Film Halation Glow | [`post_processing/post_halation.glsl`](post_processing/post_halation.glsl) | `HalationNode.java` | yes | 0 | 9 | OK |
| `post_lens_flare` | Sun Lens Flare | [`post_processing/post_lens_flare.glsl`](post_processing/post_lens_flare.glsl) | `SunLensFlareNode.java` | no | 0 | 7 | OK |
| `post_auto_exposure` | Auto-Exposure (HDR) | [`post_processing/post_auto_exposure.glsl`](post_processing/post_auto_exposure.glsl) | `AutoExposureNode.java` | no | 0 | 7 | OK |
| `post_anti_aliasing` | Anti-Aliasing (FXAA) | [`post_processing/post_anti_aliasing.glsl`](post_processing/post_anti_aliasing.glsl) | `AntiAliasingNode.java` | yes | 0 | 9 | OK |
| `post_sharpen` | CAS Sharpen | [`post_processing/post_sharpen.glsl`](post_processing/post_sharpen.glsl) | `CasSharpenNode.java` | yes | 0 | 9 | OK |
| `post_motion_blur` | Camera Motion Blur | [`post_processing/post_motion_blur.glsl`](post_processing/post_motion_blur.glsl) | `MotionBlurNode.java` | yes | 0 | 7 | OK |
| `post_action_feedback` | Action & Gameplay FX | [`post_processing/post_action_feedback.glsl`](post_processing/post_action_feedback.glsl) | `ActionFeedbackNode.java` | no | 0 | 7 | OK |
| `post_chromatic_aberration` | Chromatic Aberration | [`post_processing/post_chromatic_aberration.glsl`](post_processing/post_chromatic_aberration.glsl) | `ChromaticAberrationNode.java` | yes | 0 | 9 | OK |
| `post_glitch_vhs` | Glitch & VHS Tear | [`post_processing/post_glitch_vhs.glsl`](post_processing/post_glitch_vhs.glsl) | `GlitchVhsNode.java` | yes | 0 | 9 | OK |
| `post_kuwahara_paint` | Oil Paint / Kuwahara Filter | [`post_processing/post_kuwahara_paint.glsl`](post_processing/post_kuwahara_paint.glsl) | `KuwaharaPaintNode.java` | yes | 0 | 9 | OK |
| `post_sketch_blueprint` | Pencil Sketch & Blueprint | [`post_processing/post_sketch_blueprint.glsl`](post_processing/post_sketch_blueprint.glsl) | `SketchBlueprintNode.java` | yes | 0 | 12 | OK |
| `post_tilt_shift` | Tilt-Shift Miniature | [`post_processing/post_tilt_shift.glsl`](post_processing/post_tilt_shift.glsl) | `TiltShiftNode.java` | yes | 0 | 9 | OK |
| `post_retro_palette` | Retro Console Palette | [`post_processing/post_retro_palette.glsl`](post_processing/post_retro_palette.glsl) | `RetroPaletteNode.java` | no | 0 | 14 | OK |
| `post_film_grain` | Film Grain | [`post_processing/post_film_grain.glsl`](post_processing/post_film_grain.glsl) | `FilmGrainNode.java` | no | 0 | 9 | OK |
| `fx_pixelate` | Pixelate / Mosaic | [`post_processing/fx_pixelate.glsl`](post_processing/fx_pixelate.glsl) | `PixelateNode.java` | yes | 0 | 9 | OK |
| `post_dof` | Depth of Field (DoF) | [`post_processing/post_dof.glsl`](post_processing/post_dof.glsl) | `DepthOfFieldNode.java` | yes | 0 | 7 | OK |
| `post_blur` | Blur Effect | [`post_processing/post_blur.glsl`](post_processing/post_blur.glsl) | `BlurNode.java` | yes | 0 | 15 | OK |
| `post_distortion` | Screen / UV Distortion | [`post_processing/post_distortion.glsl`](post_processing/post_distortion.glsl) | `DistortionNode.java` | yes | 0 | 14 | OK |
| `post_screen_droplets` | Screen Rain Droplets | [`post_processing/post_screen_droplets.glsl`](post_processing/post_screen_droplets.glsl) | `ScreenDropletsNode.java` | yes | 0 | 12 | OK |
| `post_crt_scanlines` | CRT Monitor / Scanlines | [`post_processing/post_crt_scanlines.glsl`](post_processing/post_crt_scanlines.glsl) | `ScanlinesCRTNode.java` | yes | 0 | 9 | OK |

## LIGHTING (19)

| Type ID | Title | GLSL File | Java Class | Pass Iso | World Files | Variants | Status |
|---|---|---|---|---|---|---|---|
| `lighting_cel_shading` | Toon / Cel Shading | [`lighting/lighting_cel_shading.glsl`](lighting/lighting_cel_shading.glsl) | `CelShadingNode.java` | no | 0 | 0 | OK |
| `lighting_fresnel` | Fresnel / Rim Light | [`lighting/lighting_fresnel.glsl`](lighting/lighting_fresnel.glsl) | `FresnelRimNode.java` | no | 0 | 0 | OK |
| `lighting_specular` | Blinn-Phong Specular | [`lighting/lighting_specular.glsl`](lighting/lighting_specular.glsl) | `BlinnPhongSpecularNode.java` | no | 0 | 0 | OK |
| `lighting_shadow_map` | Realtime Sun Shadows | [`lighting/lighting_shadow_map.glsl`](lighting/lighting_shadow_map.glsl) | `ShadowLightNode.java` | no | 13 | 0 | OK |
| `shadow_colored_glass` | Colored Stained-Glass Shadows | [`lighting/shadow_colored_glass.glsl`](lighting/shadow_colored_glass.glsl) | `ColoredGlassShadowsNode.java` | no | 13 | 0 | OK |
| `lighting_ssao` | Ambient Occlusion (SSAO) | [`lighting/lighting_ssao.glsl`](lighting/lighting_ssao.glsl) | `SsaoNode.java` | no | 0 | 0 | OK |
| `lighting_torch_emissive` | Torch & Emissive Light | [`lighting/lighting_torch_emissive.glsl`](lighting/lighting_torch_emissive.glsl) | `TorchEmissiveLightNode.java` | no | 11 | 0 | OK |
| `lighting_subsurface` | Subsurface Scattering (Foliage) | [`lighting/lighting_subsurface.glsl`](lighting/lighting_subsurface.glsl) | `SubsurfaceScatteringNode.java` | no | 11 | 0 | OK |
| `lighting_ambient_darkness` | Cave & Night Ambient Controller | [`lighting/lighting_ambient_darkness.glsl`](lighting/lighting_ambient_darkness.glsl) | `AmbientDarknessNode.java` | no | 11 | 0 | OK |
| `lighting_player_flashlight` | Player Flashlight Beam | [`lighting/lighting_player_flashlight.glsl`](lighting/lighting_player_flashlight.glsl) | `PlayerFlashlightNode.java` | no | 0 | 0 | OK |
| `pbr_material_reader` | PBR Material & Normals | [`lighting/pbr_material_reader.glsl`](lighting/pbr_material_reader.glsl) | `PBRTextureReaderNode.java` | no | 11 | 3 | OK |
| `pbr_parallax_pom` | PBR Parallax Relief (POM) | [`lighting/pbr_parallax_pom.glsl`](lighting/pbr_parallax_pom.glsl) | `ParallaxOcclusionNode.java` | no | 11 | 0 | OK |
| `pbr_surface_lighting` | PBR Surface Lighting | [`lighting/pbr_surface_lighting.glsl`](lighting/pbr_surface_lighting.glsl) | `PbrSurfaceLightingNode.java` | no | 11 | 0 | OK |
| `rt_global_illumination` | Raytraced GI (SSGI) | [`lighting/rt_global_illumination.glsl`](lighting/rt_global_illumination.glsl) | `RaytracedGINode.java` | yes | 11 | 3 | OK |
| `rt_colored_emissive_light` | Colored Emissive Radiance | [`lighting/rt_colored_emissive_light.glsl`](lighting/rt_colored_emissive_light.glsl) | `ColoredEmissiveLightNode.java` | yes | 11 | 0 | OK |
| `rt_ssr_reflections` | Raytraced Reflections (SSR) | [`lighting/rt_ssr_reflections.glsl`](lighting/rt_ssr_reflections.glsl) | `RaytracedSSRNode.java` | yes | 11 | 3 | OK |
| `rt_contact_shadows` | Raytraced Contact Shadows | [`lighting/rt_contact_shadows.glsl`](lighting/rt_contact_shadows.glsl) | `RaytracedContactShadowsNode.java` | no | 0 | 0 | OK |
| `fx_block_outlines` | Block Outlines | [`lighting/fx_block_outlines.glsl`](lighting/fx_block_outlines.glsl) | `BlockOutlinesNode.java` | no | 0 | 0 | OK |
| `fx_block_direction` | Block Face Direction | [`lighting/fx_block_direction.glsl`](lighting/fx_block_direction.glsl) | `BlockSurfaceDirectionNode.java` | no | 0 | 0 | OK |

## ATMOSPHERE (13)

| Type ID | Title | GLSL File | Java Class | Pass Iso | World Files | Variants | Status |
|---|---|---|---|---|---|---|---|
| `atmosphere_custom_sun` | Custom Sun & Orbit | [`atmosphere/atmosphere_custom_sun.glsl`](atmosphere/atmosphere_custom_sun.glsl) | `CustomSunNode.java` | no | 0 | 5 | OK |
| `atmosphere_sky_gradient` | Custom Sky Gradient | [`atmosphere/atmosphere_sky_gradient.glsl`](atmosphere/atmosphere_sky_gradient.glsl) | `CustomSkyGradientNode.java` | no | 0 | 0 | OK |
| `atmosphere_clouds` | Procedural Clouds | [`atmosphere/atmosphere_clouds.glsl`](atmosphere/atmosphere_clouds.glsl) | `ProceduralCloudsNode.java` | no | 0 | 3 | OK |
| `atmosphere_stars_aurora` | Night Stars & Aurora | [`atmosphere/atmosphere_stars_aurora.glsl`](atmosphere/atmosphere_stars_aurora.glsl) | `NightStarsAuroraNode.java` | no | 0 | 0 | OK |
| `atmosphere_milkyway_nebula` | Milky Way & Nebula Sky | [`atmosphere/atmosphere_milkyway_nebula.glsl`](atmosphere/atmosphere_milkyway_nebula.glsl) | `MilkyWayNebulaNode.java` | no | 0 | 0 | OK |
| `atmosphere_rainbow` | Dynamic Rainbow | [`atmosphere/atmosphere_rainbow.glsl`](atmosphere/atmosphere_rainbow.glsl) | `RainbowNode.java` | no | 0 | 0 | OK |
| `atmosphere_ground_mist` | 3D Ground & Valley Mist | [`atmosphere/atmosphere_ground_mist.glsl`](atmosphere/atmosphere_ground_mist.glsl) | `GroundMistNode.java` | no | 0 | 0 | OK |
| `atmosphere_dimension_sky` | Nether & End Atmosphere | [`atmosphere/atmosphere_dimension_sky.glsl`](atmosphere/atmosphere_dimension_sky.glsl) | `DimensionSkyNode.java` | no | 0 | 3 | OK |
| `atmosphere_fog` | Atmospheric Fog | [`atmosphere/atmosphere_fog.glsl`](atmosphere/atmosphere_fog.glsl) | `VolumetricFogNode.java` | no | 0 | 0 | OK |
| `fx_waving_foliage` | Waving Foliage & Wind | [`atmosphere/fx_waving_foliage.glsl`](atmosphere/fx_waving_foliage.glsl) | `WavingFoliageNode.java` | no | 11 | 0 | OK |
| `fx_rain_style` | Rain & Weather Style | [`atmosphere/fx_rain_style.glsl`](atmosphere/fx_rain_style.glsl) | `RainStyleNode.java` | no | 2 | 4 | OK |
| `fx_ambient_particles` | Ambient Fireflies & Embers | [`atmosphere/fx_ambient_particles.glsl`](atmosphere/fx_ambient_particles.glsl) | `AmbientParticlesNode.java` | no | 0 | 4 | OK |
| `fx_world_curvature` | World Horizon Curvature | [`atmosphere/fx_world_curvature.glsl`](atmosphere/fx_world_curvature.glsl) | `WorldCurvatureNode.java` | no | 11 | 3 | OK |

## WATER (8)

| Type ID | Title | GLSL File | Java Class | Pass Iso | World Files | Variants | Status |
|---|---|---|---|---|---|---|---|
| `fx_water_surface` | Water 3D Reflections & Waves | [`water/fx_water_surface.glsl`](water/fx_water_surface.glsl) | `WaterSurfaceNode.java` | yes | 11 | 0 | OK |
| `fx_water_absorption` | Water Depth Absorption | [`water/fx_water_absorption.glsl`](water/fx_water_absorption.glsl) | `WaterAbsorptionNode.java` | no | 11 | 0 | OK |
| `fx_water_shoreline_foam` | Shoreline Foam & Wet Edges | [`water/fx_water_shoreline_foam.glsl`](water/fx_water_shoreline_foam.glsl) | `WaterShorelineFoamNode.java` | no | 11 | 0 | OK |
| `fx_water_caustics` | Water Caustics | [`water/fx_water_caustics.glsl`](water/fx_water_caustics.glsl) | `WaterCausticsNode.java` | no | 0 | 0 | OK |
| `fx_lava_surface` | Molten Lava & Magma | [`water/fx_lava_surface.glsl`](water/fx_lava_surface.glsl) | `LavaSurfaceNode.java` | no | 11 | 0 | OK |
| `fx_underwater_wobble` | Underwater / Heat Wobble | [`water/fx_underwater_wobble.glsl`](water/fx_underwater_wobble.glsl) | `UnderwaterDistortionNode.java` | yes | 0 | 0 | OK |
| `fx_godrays` | Volumetric Godrays | [`water/fx_godrays.glsl`](water/fx_godrays.glsl) | `GodraysNode.java` | no | 13 | 2 | OK |
| `fx_rain_puddles` | Rain Puddles & Wetness | [`water/fx_rain_puddles.glsl`](water/fx_rain_puddles.glsl) | `RainPuddlesNode.java` | yes | 11 | 2 | OK |

## NOISE (5)

| Type ID | Title | GLSL File | Java Class | Pass Iso | World Files | Variants | Status |
|---|---|---|---|---|---|---|---|
| `noise_simplex` | Procedural Noise | [`noise/noise_simplex.glsl`](noise/noise_simplex.glsl) | `SimplexNoiseNode.java` | no | 0 | 0 | OK |
| `noise_voronoi` | Voronoi Cellular Noise | [`noise/noise_voronoi.glsl`](noise/noise_voronoi.glsl) | `VoronoiNoiseNode.java` | no | 0 | 0 | OK |
| `noise_fbm` | FBM Fractal Noise | [`noise/noise_fbm.glsl`](noise/noise_fbm.glsl) | `FBMNoiseNode.java` | no | 0 | 0 | OK |
| `noise_world_3d` | World 3D Noise | [`noise/noise_world_3d.glsl`](noise/noise_world_3d.glsl) | `WorldNoise3DNode.java` | no | 0 | 4 | OK |
| `fx_block_overlay` | Block Detail Overlay | [`noise/fx_block_overlay.glsl`](noise/fx_block_overlay.glsl) | `BlockDetailOverlayNode.java` | no | 0 | 0 | OK |

## UTILITY (8)

| Type ID | Title | GLSL File | Java Class | Pass Iso | World Files | Variants | Status |
|---|---|---|---|---|---|---|---|
| `mask_surface` | Surface / Sky Mask | [`utility/mask_surface.glsl`](utility/mask_surface.glsl) | `SurfaceMaskNode.java` | no | 0 | 0 | OK |
| `mask_block_material` | Block Material & Lightmap | [`utility/mask_block_material.glsl`](utility/mask_block_material.glsl) | `BlockMaterialMaskNode.java` | no | 11 | 0 | OK |
| `mask_depth_range` | Depth Range Mask | [`utility/mask_depth_range.glsl`](utility/mask_depth_range.glsl) | `DepthMaskNode.java` | no | 0 | 0 | OK |
| `mask_terrain_zone` | Slope, Height & Shore Mask | [`utility/mask_terrain_zone.glsl`](utility/mask_terrain_zone.glsl) | `SlopeHeightShoreMaskNode.java` | no | 11 | 0 | OK |
| `mask_shape_2d` | Procedural Shapes & Gradients | [`utility/mask_shape_2d.glsl`](utility/mask_shape_2d.glsl) | `ProceduralShapesNode.java` | no | 0 | 6 | OK |
| `util_surface_geometry` | Surface Geometry & View | [`utility/util_surface_geometry.glsl`](utility/util_surface_geometry.glsl) | `SurfaceGeometryNode.java` | no | 0 | 0 | OK |
| `uv_transform` | UV Transform & Panning | [`utility/uv_transform.glsl`](utility/uv_transform.glsl) | `UVTransformNode.java` | no | 0 | 0 | OK |
| `util_custom_glsl` | Custom GLSL Code | [`utility/util_custom_glsl.glsl`](utility/util_custom_glsl.glsl) | `CustomGlslNode.java` | no | 0 | 7 | OK |

