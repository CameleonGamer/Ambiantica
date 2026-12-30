// Modified by AI (Claude) for Ambiantica bug fixes. Original source: https://github.com/CameleonGamer/Ambiantica
package com.ambiantica.ui;

import com.ambiantica.core.graph.Node;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Beginner-friendly plain-language documentation and wiring tips for every Ambiantica shader node.
 * Localized via {@link AmbianticaI18n} using {@code node.ambiantica.<typeId>.desc} and {@code .tip}.
 */
public final class NodeDocumentation {

    public record Entry(String description, String tip) {}

    private static final Map<String, Entry> FALLBACK_ENTRIES = new LinkedHashMap<>();

    static {
        // Output / Master
        reg("output_master",
                "The final exit of your shader: everything wired into 'Screen Color' is what appears on your screen in Minecraft.",
                "Always connect your last effect into 'Screen Color'. You can also drive Foliage Wind, Water Waves, or Block Tint globally here.");

        // Inputs
        reg("input_texture",
                "Reads the raw image of the game before your effects are applied (either screen colors or stored depth/data layers).",
                "Leave 'colortex0' to get the normal Minecraft screen image, or pick a 'depthtex' to view distance in grayscale (0 = everything, 1 = without water/glass, 2 = also without the hand). Alpha holds the raw depth.");
        reg("input_time",
                "Outputs a timer that keeps ticking while you play, plus oscillating Sine/Cosine waves from -1 to 1.",
                "Great for pulsing lights, moving textures, or glowing spells: connect 'Sin(Time)' into brightness or size.");
        reg("input_screen",
                "Gives the exact position of each pixel on your monitor (from 0.0 on the left/bottom to 1.0 on the right/top), plus screen size.",
                "Plug 'UV (0..1)' into noise or vignette effects, or multiply noise scale by 'Aspect Ratio' so circles don't stretch.");
        reg("input_depth",
                "Measures how far away every pixel is from the camera, in meters (blocks) or raw 0-to-1 buffer scale.",
                "Use 'Linear Depth (Meters)' when you want effects like distance fog, fading out near objects, or measuring horizon distance.");
        reg("input_sun_cycle",
                "Follows the Minecraft sky clock: tells you if it is day (1.0), night (1.0), sunset/sunrise, or raining, plus sun color and angle.",
                "Use 'Is Night' or 'Sunset Factor' to turn warm evening colors, moon tint, or night mist on automatically.");
        reg("input_world_pos",
                "Finds each visible block's exact 3D position (X, Y, Z) in the Minecraft world so textures stay anchored to the world instead of sliding with your camera.",
                "To paint horizontal ground mist or puddles without vertical stripes, wire 'World X' -> X and 'World Z' -> Y of Combine Vector.");
        reg("input_camera_info",
                "Gives player & camera info: your XYZ position, eye height (Y), rain strength, screen dimensions, and whether your head is underwater.",
                "Plug 'Rain Strength' or 'Is Underwater' into a Mix or If/Else node to adapt colors when it rains or you dive.");

        // Math & Vector Operations
        reg("math_op",
                "A simple calculator that adds, subtracts, multiplies, divides, finds min/max, or raises value A by B.",
                "Use Multiply to soften or amplify an effect (e.g., multiply Rain Strength by 0.5 to halve intensity).");
        reg("math_lerp",
                "Blends smoothly between input A and input B using Factor t (0.0 = 100% A, 0.5 = half-and-half, 1.0 = 100% B).",
                "One of the most useful nodes! Wire a Night/Biome/Mask 0..1 signal into Factor (t) to cross-fade two colors or effects.");
        reg("math_smoothstep",
                "Converts any number range into a clean 0.0 to 1.0 switch, either with a soft fade (Smoothstep) or a sharp cutoff (Step).",
                "For example, with Min=60 and Max=80 on World Y Altitude, output goes smoothly from 0 below Y=60 to 1 above Y=80.");
        reg("math_trig",
                "Applies wave or rounding math (Sin, Cos, Abs, Fract, Floor, Square Root) to a single number.",
                "Useful for repeating stripes ('Fract' repeats 0..1 forever), waves ('Sin'), or keeping values positive ('Abs').");
        reg("vec_split",
                "Separates a Color or 3D point into four individual sliders: Red/X, Green/Y, Blue/Z, and Alpha.",
                "Use this if you want to modify only the Blue channel or read just the Y height of a 3D vector.");
        reg("vec_combine",
                "Packs up to four individual numbers back into a 2D coordinate (Vec2), 3D point (Vec3), or Color (RGBA).",
                "Important: the 'Result (Vec2)' pin always uses X and Y. Plug World X -> X and World Z -> Y for flat ground coordinates!");
        reg("const_float",
                "Stores a single reusable number that you can adjust with a slider instead of typing the same value in multiple places.",
                "Check 'Expose in Iris Options' to turn this number into a live setting slider inside Minecraft's Shader Settings menu.");
        reg("const_color",
                "Picks a fixed RGBA color tint that you can wire into fog, lights, shadows, or blend nodes.",
                "You can expose its Red, Green, and Blue sliders directly into Iris Shader Options.");

        // Conditions & Logic
        reg("cond_biome",
                "Detects the biome where the player is currently standing (Plains, Desert, Jungle, Snowy, Swamp, Nether, End...) with configurable smooth fading.",
                "Pick your biome and Transition (s) in Properties, then wire 'Selected Biome (0/1)' into an 'If / Else Branch' (SMOOTH mode) for gradual fades.");
        reg("cond_world_env",
                "Detects world conditions around you: day, night, rain, thunder, inside a dark cave, full moon night, or high altitude (> Y120).",
                "Wire 'Is Night' or 'In Cave / Dark' directly into an 'If / Else Branch' Condition or Fog Density so mist appears only at night.");
        reg("cond_player_state",
                "Reacts to your character's state: underwater, in lava, sneaking, sprinting, low health (<= 30%), Night Vision, or Blindness/Darkness.",
                "Wire 'Low Health' into a red Vignette or 'Is Sprinting' into Chromatic Aberration for dynamic RPG feedback.");
        reg("logic_compare",
                "Compares two numbers A and B (>, >=, <, <=, equal, not equal) and outputs 1.0 when true or 0.0 when false.",
                "Great for threshold rules, such as checking if 'Altitude Y > 100' or 'Distance < 20' before applying an effect.");
        reg("logic_gate",
                "Combines two 0/1 conditions using logic rules: AND (both true), OR (at least one true), XOR (only one), NAND, NOR.",
                "Example: plug 'Is Night' and 'In Swamp' into an AND gate so eerie fog only activates at night inside swamps.");
        reg("logic_if_branch",
                "Chooses between 'Then' and 'Else' based on Condition (0..1). In SMOOTH mode it fades gradually; in HARD mode it switches sharply.",
                "Wire a condition into 'If Condition'. Put your normal look into 'Else' and your special effect (or fog density) into 'Then'.");

        // Color & Grading
        reg("color_correction",
                "Adjusts overall Brightness (Exposure), Contrast, Colorfulness (Saturation), and multiplies a global Color Tint.",
                "Slight tweaks go a long way: Contrast 1.1 + Saturation 1.15 gives a richer vanilla+ look in seconds.");
        reg("tone_mapping",
                "Prevents very bright lights, lava, or glow from clipping to flat white, preserving cinematic highlight detail like a camera film.",
                "Place Tone Mapping near the end of your graph (just before Vignette/Master Output); 'ACES' gives balanced cinematic contrast.");
        reg("color_posterize",
                "Reduces smooth color gradients down to a fixed number of flat steps per channel, creating a retro console or comic feel.",
                "Try 4 to 8 Color Levels paired with 'Block Outlines' for a stylized hand-painted look.");
        reg("color_blend",
                "Mixes two images/colors like Photoshop layers: Multiply (darkens), Screen (brightens), Overlay (boosts contrast), Soft Light, or Add.",
                "Plug a noise color or colored tint into 'Blend Color' and lower 'Opacity' around 0.2..0.4 to stylize lighting.");
        reg("color_ramp",
                "Remaps a 0.0-to-1.0 number into a smooth 3-stop color gradient going from Start Color -> Mid Color -> End Color.",
                "Plug 'Factor' from FBM Noise or Depth to turn gray numbers into custom palettes like sunset gold -> purple -> night blue.");

        // Lighting & Shading
        reg("lighting_cel_shading",
                "Flattens lighting into stepped cartoon bands instead of smooth shading, tinting shadows and highlights separately.",
                "Combine with 'Block Outlines' to achieve a Borderlands or anime cel-shaded Minecraft style.");
        reg("lighting_fresnel",
                "Adds a subtle rim glow along silhouettes and edges viewed at a grazing angle against the sky or background.",
                "Higher 'Falloff Power' makes the rim thinner and sharper; cyan or warm gold rim tint works great on blocks and mobs.");
        reg("lighting_specular",
                "Adds shiny sunlight/moonlight glints to surfaces facing the sun or moon, like wet stone or glossy blocks.",
                "Higher 'Shininess' makes tight mirror-like glints; lower values create softer sheen across blocks.");
        reg("lighting_shadow_map",
                "Casts real-time sun and moon shadows across the Minecraft world using Iris shadow maps (automatically enables 3D shadow pass).",
                "Raise 'PCF Softness' to blur sharp shadow edges; tint shadows slightly cool blue so shaded areas stay lively instead of muddy gray.");
        reg("fx_block_outlines",
                "Draws crisp ink borders along 3D depth edges of blocks, trees, and mobs (like comic ink lines).",
                "Keep 'Line Thickness' around 1.0..1.5 and increase 'Edge Sensitivity' only if distant ridges need outlines.");
        reg("fx_block_direction",
                "Detects whether each block face points Up (roof/grass tops) or Sideways (walls/cliffs), letting you tint tops and walls differently.",
                "Output 'Top Face Mask' can also mask moss, snow, or highlights only onto upward-facing block tops.");

        // Atmosphere & Sky
        reg("atmosphere_fog",
                "Blends distant blocks and the horizon smoothly into atmospheric mist based on real 3D distance, without turning overhead clouds into solid fog.",
                "Keep 'Start Distance' >= 10..20m so nearby blocks stay crisp, and pick a dark sky-matched 'Fog Color' for night scenes.");
        reg("fx_waving_foliage",
                "Makes grass, flowers, crops, and tree leaves sway gently in the wind inside Minecraft's 3D geometry pass.",
                "Set 'Wind Strength' around 0.8..1.2 for calm breeze; wire 'Rain Strength' into Wind Strength so storms blow foliage harder.");
        reg("fx_rain_style",
                "Customizes 3D falling rain and snow in Minecraft (gbuffers_weather): tint/color, opacity, diagonal wind slant, fall speed, and visual style.",
                "Set 'Wind Slant Angle' around 0.15..0.35 for windy storm gusts, or pick 'Stylized / Colored' for custom neon or magic rain.");

        // Water & Fluids
        reg("fx_water_surface",
                "Animates 3D water waves, deepens aquatic tint, and casts real-time screen-space reflections (SSR) of terrain, trees, buildings, sky, and sun sparkles on water.",
                "Set 'World SSR Mix' near 0.9 for mirror reflections of blocks and trees, and adjust 'Reflection Strength' for shallow vs reflective lakes.");
        reg("fx_water_caustics",
                "Projects shimmering underwater light ripples onto submerged blocks in 3D world space (staying anchored as you swim).",
                "Only affects pixels with water/submerged terrain; tune 'Intensity' around 0.4..0.7 for natural sunlit shallows.");
        reg("fx_underwater_wobble",
                "Applies wavy heat-haze or underwater screen distortion plus optional aquatic blue tint when active.",
                "Wire 'Camera -> Is Underwater' or 'Player -> In Water' into Strength/Tint Mix so the screen wobbles only while submerged.");
        reg("fx_godrays",
                "Casts real 3D volumetric sunbeams (godrays) through water and sunlit gaps using shadow raymarching and shimmering surface streaks.",
                "Leave on 'Underwater Only' and place it before 'Tone Mapping' for automatic sunlit underwater rays during daytime.");
        reg("fx_rain_puddles",
                "Forms reflective rain puddles with animated raindrop ripple rings and wet darkening across outdoor ground blocks.",
                "Leave on 'During Rain (Auto)' so ground stays dry in sunshine and builds shiny puddles during rain while keeping roofs and caves dry.");

        // Post-Processing & Camera Effects
        reg("post_vignette",
                "Softly darkens or tints the outer corners of the screen like a camera lens to draw focus toward the center.",
                "Place it at the very end right before 'Master Output' so corner darkening frames the whole scene cleanly.");
        reg("post_bloom",
                "Makes bright pixels (torches, lava, glowstone, sun, beacons) radiate a soft luminous halo across neighboring pixels.",
                "Keep 'Brightness Threshold' around 0.75..0.90 so normal grass doesn't glow while lights shine warmly.");
        reg("post_chromatic_aberration",
                "Slightly separates red and blue color channels near screen edges, mimicking real camera glass imperfections.",
                "Very subtle values (0.002..0.006) look cinematic; higher values give an intense glitch, sprint, or hit effect.");
        reg("post_film_grain",
                "Adds subtle animated cinema film texture across the screen so dark gradients feel organic instead of banded.",
                "Keep 'Grain Strength' low (0.03..0.10) for subtle polish and place it near the end after Tone Mapping.");
        reg("fx_pixelate",
                "Turns the game into chunky retro pixel blocks by grouping screen pixels together cleanly.",
                "Works nicely at 'Pixel Block Size' 3..6 paired with 'Posterize' for a PS1 / GameBoy aesthetic.");
        reg("post_dof",
                "Simulates camera lens focus (Depth of Field): objects at 'Focal Distance' stay sharp while closer or farther scenes blur softly.",
                "Lower 'Max Blur Radius' (1.5..3.0) keeps gameplay readable while still giving strong cinematic depth.");
        reg("post_blur",
                "Applies smooth blur in 6 modes: Gaussian Soft, Radial/Zoom streaks, Directional motion, Edge softness, edge-preserving Surface Blur, or 3D Retro Surface (N64/PS2 bilinear texture softening directly on blocks, water, and mobs).",
                "Choose 'Retro Surface (N64/PS2)' at Radius 5..12 for nostalgic blurry old-game textures locked to blocks without smearing silhouettes, or 'Surface Blur' for post-process smoothing.");
        reg("post_distortion",
                "Warps the screen or custom UV coordinates using Heat Haze, Fluid Wave, Circular Shockwave, Lens Barrel/Fisheye, or Vortex Swirl.",
                "Keep 'Distortion Strength' subtle (0.005..0.02), wire 'Mask / Mix (0..1)' to 'Is Underwater' or 'Is Sprinting', or chain 'Distorted UV' into textures.");
        reg("post_screen_droplets",
                "Renders refractive water droplets sliding down the camera lens outdoors during rain, fading naturally under roofs or underwater.",
                "Place near the end before Master Output; 'Outdoor Rain (Auto)' activates outside in rain and turns off indoors or underwater.");
        reg("post_crt_scanlines",
                "Simulates an old curved CRT television monitor with subtle horizontal scanlines and screen barrel curvature.",
                "Keep 'Screen Curve' low (0.02..0.05) and 'Scanline Darkness' light (~0.25) so text and blocks remain readable.");

        // Noise & Procedural
        reg("noise_simplex",
                "Generates smooth, organic cloud-like black-and-white noise between 0.0 and 1.0 using 2D coordinates.",
                "For world-locked noise instead of screen-stuck patterns, feed '3D World Position -> Combine Vector (X, Z)' into Coordinates.");
        reg("noise_voronoi",
                "Generates geometric cell / cobblestone / water-ripple patterns with Cell Distance (0..1) and per-cell random IDs.",
                "Try using 'Edge Distance' for glowing cellular webs or animated heat/water patterns.");
        reg("noise_fbm",
                "Layers multiple octaves of smooth noise together into rich mist, clouds, smoke, or marble textures.",
                "Lower 'Persistence / Gain' (0.2..0.4) makes soft billowy fog; higher values add crisp fine detail. Wire World X/Z into UV!");
        reg("fx_block_overlay",
                "Sprinkles fine procedural world-locked surface detail (moss, frost, speckles) onto blocks, optionally only on top faces.",
                "Great for snow/frost biomes: enable 'Top Faces Only = 1.0' with a white/ice tint and drive Density from 'Snow Biome'.");

        // Utility & Masks
        reg("mask_surface",
                "Splits your screen into two masks: solid world surfaces (blocks, mobs, water) versus empty sky/horizon background.",
                "Use this when you want an effect (like cel shading or grading) to modify blocks WITHOUT touching the sky, or vice versa.");
        reg("mask_block_material",
                "Identifies Minecraft block types directly from the world shader: Foliage, Water, Emissive (torches/lava/ores), and Glass/Ice, plus torch & sky light levels.",
                "Use 'Torch Light (0..1)' to tint cave torches warm orange, or 'Ores / Lava / Torches' to brighten glowing blocks cleanly.");
        reg("mask_depth_range",
                "Creates a 0.0-to-1.0 depth band isolating objects between Near Distance and Far Distance (e.g. only close objects or only far mountains).",
                "Wire its 'Mask' into a 'Mix / Lerp' factor to restrict color tints, blur, or highlights to a specific distance zone.");
        reg("uv_transform",
                "Moves, scales (tiles), and rotates 2D coordinates over time before passing them into Noise or Texture nodes.",
                "Use 'Scroll Speed' to make procedural clouds, mist, or water patterns drift smoothly without manual Time math.");

        // Added Extended Math, PBR, Raytracing, Sky, Grading, Post, and Geometry Nodes
        reg("math_random",
                "Generates deterministic random numbers and colors per screen pixel, per 3D block grid, or from a scalar seed.",
                "Choose 'World Block Grid (3D)' for fixed per-block randomness, or raise 'Animate Speed' for flickering noise.");
        reg("math_map_range",
                "Remaps an input value from [From Min..From Max] into [To Min..To Max] using linear or Smoothstep interpolation.",
                "Ideal to convert block distance or height (e.g. Y=64..128) cleanly into a 0.0..1.0 factor.");
        reg("math_extended",
                "Provides extra scalar math operations not in Math Operator: 1-x (Invert), Modulo, Ceil, Round, Sign, Exp, Log, Tan, Atan2.",
                "Use '1 - A' to invert any 0..1 mask cleanly, or 'Modulo' to build repeating stripes and rings.");
        reg("math_vector",
                "Performs 3D Vec3 operations (Dot Product, Cross Product, Normalize, Length, Distance, Reflect, Add/Sub/Scale).",
                "Connect two surface or sun normals into 'Dot Product' to build custom directional lighting masks.");

        reg("pbr_material_reader",
                "Reads LabPBR resource pack normal (_n) and specular (_s) textures in 3D geometry passes, with automatic relief bump fallback.",
                "Place upstream or wire its Roughness/Metalness/Normal outputs; 'LabPBR + Auto Fallback' works even without a PBR pack.");
        reg("pbr_parallax_pom",
                "Enables tangent-space raymarched Parallax Occlusion Mapping (POM) with self-shadowing from LabPBR heightmaps.",
                "Works with LabPBR resource packs that include height data in normal maps; keep Relief Depth around 0.04..0.08.");
        reg("pbr_surface_lighting",
                "Applies Cook-Torrance GGX specular highlights, Fresnel reflections, and LabPBR emissive lighting in a single plug-and-play node.",
                "Automatically reads LabPBR channels when active and pairs seamlessly with PBR Material & Normals.");
        reg("rt_global_illumination",
                "Real-time Screen-Space Global Illumination (SSGI): bounces colored indirect light from lit surfaces, lava, and sky into shadows.",
                "Keep 'Bounce Strength' around 0.5..1.0 and use 'Fast (4 Rays)' if you want higher FPS.");
        reg("rt_ssr_reflections",
                "Raymarched Screen-Space Reflections (SSR) reflecting terrain and sky across PBR smooth surfaces, ice, glass, or wet ground.",
                "Use 'PBR / Smoothness Auto' with PBR textures or 'Wet / Shiny Top Faces' for sleek wet stone.");
        reg("rt_contact_shadows",
                "Casts short screen-space rays toward the sun or moon to add crisp contact shadows under grass, slabs, and details.",
                "Works great alongside 'Realtime Sun Shadows' to ground small blocks and tall grass.");
        reg("lighting_ssao",
                "Adds soft Screen-Space Ambient Occlusion (SSAO) darkening corners, caves, and block crevices.",
                "Keep Radius around 1.0..1.8m and AO Strength near 0.7..1.0 for clean vanilla+ depth.");
        reg("lighting_torch_emissive",
                "Warms placed torchlight, casts dynamic handheld torch glow around you, and boosts emissive ores and lava.",
                "Raise 'Held Torch Range' to light caves when holding a torch or lantern in either hand.");
        reg("lighting_subsurface",
                "Simulates translucent sunlight passing through leaves, grass, flowers, and ice when facing the sun.",
                "Plug in right before shadows or bloom to make dense forests glow vibrantly at sunrise and sunset.");

        reg("atmosphere_custom_sun",
                "Replaces the default square sun (and optionally moon) with realistic, corona, eclipse, binary, or stylized suns plus orbit tilt.",
                "Adjust 'Orbit Tilt (Deg)' around -35 for dramatic diagonal shadows and sunset angles.");
        reg("atmosphere_sky_gradient",
                "Overrides the sky background with customizable day zenith/horizon, sunset glow, and night colors without touching terrain.",
                "Place before 'Custom Sun & Orbit' and 'Procedural Clouds' so suns and clouds composite cleanly over your sky.");
        reg("atmosphere_clouds",
                "Renders multi-layered animated FBM clouds in the sky while automatically hiding vanilla blocky clouds.",
                "Try 'Volumetric Layers' for soft realistic skies or 'High Wispy Cirrus' for lightweight subtle clouds.");
        reg("atmosphere_stars_aurora",
                "Draws twinkling night stars and flowing Aurora Borealis ribbons across clear night skies.",
                "Place after 'Custom Sky Gradient' and before 'Procedural Clouds' so clouds naturally pass in front of stars.");

        reg("color_hsv_vibrance",
                "Adjusts Hue shift, smart Vibrance (saturates muted colors gently), Saturation, Brightness Value, and Color Invert.",
                "Use 'Vibrance' (~0.25..0.45) instead of high Saturation to make greenery pop without oversaturating reds.");
        reg("color_split_toning",
                "Controls Warm/Cool White Balance and tints shadows and highlights separately for cinematic color grading.",
                "Cool blue Shadows Tint + warm golden Highlights Tint creates an instant filmic atmosphere.");
        reg("color_dither",
                "Applies 4x4 ordered Bayer dithering to remove sky/fog color banding or create a retro quantized palette.",
                "Use 'Anti-Banding' at the very end before Master Output to smooth dark night skies.");

        reg("post_sharpen",
                "Contrast Adaptive Sharpening (CAS) crisps up Minecraft block textures while preventing bright edge halos.",
                "Keep 'Sharpness' around 0.4..0.75 for crisp Vanilla+ clarity without graininess.");
        reg("post_lens_flare",
                "Adds cinematic sun glare, horizontal streaks, and lens ghost rings automatically blocked by terrain.",
                "Place before 'Tone Mapping' or keep Intensity around 0.5..0.8 for subtle optical polish.");
        reg("post_auto_exposure",
                "Smoothly adapts screen brightness when walking between dark caves and bright sunlit exteriors.",
                "Place before 'Tone Mapping' so highlights recover naturally instead of clipping white.");
        reg("post_motion_blur",
                "Adds directional motion blur driven by camera movement while keeping first-person hands sharp.",
                "Keep 'Blur Strength' moderate (0.4..0.8) and place right before Vignette / Master Output.");

        reg("mask_terrain_zone",
                "Generates world-space masks for upward block faces, altitude bands, shoreline wetness, and snow zones.",
                "Wire 'Top Faces' or 'High + Top Snow Mask' into Mix/Lerp or Frost/Puddle effects.");
        reg("mask_shape_2d",
                "Creates 2D screen masks (Circle, Box, Linear X/Y gradients, Checkerboard, Ring) with adjustable softness.",
                "Useful to frame cinematic overlays, scopes, vignettes, or split-screen shader comparisons.");
        reg("util_surface_geometry",
                "Reconstructs View Position, View/World View Directions, edge-aware View/World Normals, and Facing Ratio (NdotV).",
                "Power-user node: works anywhere (including mobs and hands) without extra math nodes.");

        // 31 Extended Community & Pro Nodes
        reg("input_world_dynamics",
                "Reads live Iris dynamics: post-rain Wetness (lingers cleanly after rain), Thunder, Moon Phase/Dir, Night Vision, Blindness, Warden Darkness, and Eye Light.",
                "Wire Wetness into Rain Puddles or Rainbow so effects fade gradually as the ground dries.");
        reg("math_lerp_float",
                "Blends smoothly between two Float numbers (A and B) using a 0..1 interpolation factor.",
                "Essential for smoothly transitioning parameters between day, night, rain, or underwater states.");
        reg("math_clamp",
                "Bounds or loops scalar float values using Clamp [Min..Max], Saturate [0..1], Repeat Wrap, or Ping-Pong mirror.",
                "Connect before shader sliders whenever a math chain could exceed 0..1.");
        reg("logic_switch",
                "Selects cleanly among 4 Color and Float branches using an integer index (0, 1, 2, or 3).",
                "Replaces nested If/Else chains when choosing moods per dimension, weather, or biome.");
        reg("noise_world_3d",
                "Evaluates true 3D Value, FBM, Ridged, or Voronoi noise directly in world block coordinates without sliding when rotating your head.",
                "Great for anchoring clouds, moss patterns, or magical veins to world XYZ coordinates.");
        reg("util_custom_glsl",
                "Advanced programmable GLSL expression node with instant built-in presets plus editable Color and Float GLSL expressions.",
                "Select 'Custom GLSL Expression' and write GLSL using col, a, b, v, uv, and t directly in the inspector.");

        reg("fx_water_absorption",
                "Computes real optical Beer-Lambert water depth (depthtex1 vs depthtex0) so shallow shorelines look crystal clear while deep water turns rich ocean blue.",
                "Place right before or after Water 3D Reflections for clear tropical reefs and deep oceans.");
        reg("fx_water_shoreline_foam",
                "Draws animated frothy seafoam along shallow shoreline transitions where water meets sand, gravel, or rock.",
                "Keep Foam Width around 0.6..1.1m for crisp coastal surf without flooding deep water.");
        reg("fx_lava_surface",
                "Enhances Minecraft lava and magma blocks with flowing molten convection patterns, glowing yellow-white hot cores, and dark cooled crust cracks.",
                "Chain before Bloom so molten lava veins glow softly in Nether caverns.");

        reg("atmosphere_milkyway_nebula",
                "Adds a tilted 3D Milky Way galactic core band, cosmic dust rifts, and subtle colored nebula clouds across clear night skies.",
                "Place right after Night Stars & Aurora and before Procedural Clouds for breathtaking night vistas.");
        reg("atmosphere_rainbow",
                "Renders a physically opposite antisolar Rainbow (plus optional fainter secondary arc) automatically during/after rain when the sun shines.",
                "Pair with Wetness or leave default triggers so rainbows appear organically as storms clear.");
        reg("atmosphere_ground_mist",
                "Generates creeping 3D drifting valley and river mist hugging terrain below a chosen Y altitude.",
                "Set Ceiling Altitude around Y=68..78 to drape early-morning fog cleanly over oceans, swamps, and lowlands.");
        reg("atmosphere_dimension_sky",
                "Transforms The End's flat sky into a swirling Cosmic Vortex, Star Nebula, or Eclipse Ring, and deepens Nether volcanic cavern heat haze.",
                "Drop right onto your sky/atmosphere chain so End & Nether visits look custom-crafted automatically.");
        reg("fx_ambient_particles",
                "Renders 3D depth-occluded atmospheric motes: glowing Fireflies on summer nights, swirling Snowflakes in snowy storms, or volcanic Nether Embers.",
                "Default 'Auto' switches seamlessly between forest fireflies, falling snowflakes, and Nether embers.");
        reg("fx_world_curvature",
                "Curves Minecraft world chunks, water, entities, and shadows with distance (Spherical Planet, Rolling Cylinder, or Wobbly Acid World).",
                "Small values like 0.0008..0.0020 look cozy and planetary; higher values feel surreal.");

        reg("shadow_colored_glass",
                "Samples translucent shadow color buffers (shadowcolor0) so sunlight passing through stained glass paints colored light onto shadows behind windows.",
                "Place right after Realtime Sun Shadows so cathedrals and stained-glass windows cast vivid colored sunbeams.");
        reg("rt_colored_emissive_light",
                "Screen-space colored radiance from nearby Soul Torches, Redstone, Sea Lanterns, Portals, and Lava onto nearby dark walls and floors.",
                "Gives every luminous block its own authentic colored bounce light in caves and builds.");
        reg("lighting_ambient_darkness",
                "Sets the minimum light floor inside unlit caves alongside night sky moon-ambient tinting.",
                "Lower Cave Brightness Floor (~0.10) for intense horror caverns or raise (~0.65) for cozy exploration.");
        reg("lighting_player_flashlight",
                "Projects a smooth forward spotlight cone from your camera viewpoint onto nearby blocks and cave walls.",
                "Wire an item/condition mask or toggle intensity freely for caving and horror shaderpacks.");

        reg("post_anti_aliasing",
                "Fast single-pass Luma FXAA smoothing jagged diagonal edges along leaves, stairs, and block horizons without blurring textures.",
                "Place near the end of your pipeline before Tone Mapping / Master Output for crisp smooth edges.");
        reg("post_halation",
                "Simulates warm red-orange celluloid film emulsion scatter bleeding gently around bright highlights.",
                "Subtle intensity (0.25..0.45) adds rich vintage 35mm movie warmth alongside Bloom.");
        reg("post_action_feedback",
                "Reacts dynamically to player gameplay state: radial speed streaks while sprinting, low-HP heartbeat vignette, snowy frost edges, and Warden darkness.",
                "Zero extra wiring needed—all triggers activate automatically from Iris player state.");
        reg("post_glitch_vhs",
                "Cyberpunk VHS tape tear, chroma split, and horizontal tracking noise—completely inactive when Mask / Mix is 0.",
                "Connect Is In Lava, Low Health, or Blindness into Mask / Mix so glitches appear only under hazard conditions.");
        reg("post_kuwahara_paint",
                "Edge-preserving 4-quadrant Kuwahara Oil-Painting filter creating Ghibli/hand-painted brush strokes cleanly.",
                "Radius 2..4 gives crisp painterly blocks while preserving silhouettes.");
        reg("post_sketch_blueprint",
                "Stylizes Minecraft into a hand-drawn Pencil Sketch, Ink Cross-Hatch illustration, or Architectural Blueprint grid.",
                "Architect Blueprint mode is especially awesome for showcasing redstone builds and bases.");
        reg("post_tilt_shift",
                "Miniature diorama camera lens blurring top/bottom screen bands with vibrant toy-world color saturation.",
                "Lower Focus Line Y (~0.45) when looking slightly downward over villages for a tabletop model look.");
        reg("post_retro_palette",
                "Quantizes screen colors cleanly to authentic GameBoy DMG, PICO-8, C64, Cyber Neon, or Noir palettes with Bayer dithering.",
                "Pair with Pixelate for full retro handheld or 8-bit console aesthetics.");

        reg("color_lift_gamma_gain",
                "Classic 3-way DaVinci-style color grading wheels controlling Shadow Lift, Midtone Gamma, and Highlight Gain independently.",
                "Nudge Shadows slightly cool and Highlights warm without crushing midtone contrast.");
        reg("color_channel_mixer",
                "Remixes R/G/B weights with curated presets like Dramatic Noir B&W, Infrared Pink Foliage, Channel Swap, or Teal bias.",
                "Try 'Infrared Pink Foliage' in a forest biome for striking Kodak Aerochrome photography.");
        reg("color_cinematic_look",
                "Applies instant filmic LUT grades (Teal & Orange, Kodak Golden Film, Nordic Winter, Autumn, Cyber Green, Vintage Sepia) in one node.",
                "Dial Look Mix around 0.45..0.75 for tasteful film grading.");
        reg("color_gradient_map",
                "Maps scene brightness smoothly across 4 customizable color stops (Thermal, Duotone, Golden Etching, or Neon Ink).",
                "Blend gently at 0.25..0.45 for stylized tinting or 1.0 for pure duotone/thermal imaging.");
    }

    private NodeDocumentation() {}

    private static void reg(String typeId, String description, String tip) {
        FALLBACK_ENTRIES.put(typeId, new Entry(description, tip));
    }

    public static Entry get(Node node) {
        return node == null ? new Entry("", "") : get(node.getTypeId());
    }

    public static Entry get(String typeId) {
        Entry fallback = FALLBACK_ENTRIES.get(typeId);
        if (fallback == null) {
            return new Entry(
                    AmbianticaI18n.tr("node.ambiantica.generic.desc", "Processes shader inputs and passes results to connected nodes."),
                    AmbianticaI18n.tr("node.ambiantica.generic.tip", "Connect compatible pin colors from left outputs into right inputs.")
            );
        }
        String desc = AmbianticaI18n.tr("node.ambiantica." + typeId + ".desc", fallback.description());
        String tip = AmbianticaI18n.tr("node.ambiantica." + typeId + ".tip", fallback.tip());
        return new Entry(desc, tip);
    }

    public static boolean hasEntry(String typeId) {
        return FALLBACK_ENTRIES.containsKey(typeId);
    }

    public static Map<String, Entry> getFallbackEntries() {
        return Collections.unmodifiableMap(FALLBACK_ENTRIES);
    }
}
