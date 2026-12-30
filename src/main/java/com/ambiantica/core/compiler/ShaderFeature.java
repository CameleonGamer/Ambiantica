// Modified by AI (Claude) for Ambiantica bug fixes. Original source: https://github.com/CameleonGamer/Ambiantica
package com.ambiantica.core.compiler;

/**
 * Pipeline features dynamically enabled based on which nodes exist in the active shader graph.
 */
public enum ShaderFeature {
    GBUFFERS_TERRAIN,
    GBUFFERS_WATER,
    WAVING_FOLIAGE,
    SHADOW_MAP,
    GBUFFERS_WEATHER,
    PBR_TEXTURES,
    PBR_POM,
    RETRO_SURFACE_FILTER,
    CUSTOM_SUN,
    CUSTOM_MOON,
    NO_VANILLA_CLOUDS,
    WORLD_CURVATURE,
    /** Writes light-emitting surfaces to colortex8 (rgb = radiance, a = view distance * (r+g+b)). */
    EMISSIVE_BUFFER,
    /** Writes the unlit surface color to colortex9, so lights can brighten surfaces the game left black. */
    ALBEDO_BUFFER
}
