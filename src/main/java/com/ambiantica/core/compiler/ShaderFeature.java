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
    WORLD_CURVATURE
}
