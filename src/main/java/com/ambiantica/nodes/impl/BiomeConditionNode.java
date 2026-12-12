package com.ambiantica.nodes.impl;

import com.ambiantica.core.compiler.CompilerContext;
import com.ambiantica.core.graph.Node;
import com.ambiantica.core.graph.NodeCategory;
import com.ambiantica.core.graph.PinType;

/**
 * Detects the player's current Minecraft biome category, precipitation regime,
 * temperature, and rainfall via real Iris BiomeUniforms.
 */
public class BiomeConditionNode extends Node {

    public enum BiomeOption {
        DESERT(12, "Desert"),
        ICY(7, "Icy / Frozen"),
        TAIGA(1, "Taiga / Snowy Forest"),
        JUNGLE(3, "Jungle"),
        FOREST(10, "Forest"),
        PLAINS(5, "Plains"),
        SAVANNA(6, "Savanna"),
        MESA(4, "Badlands / Mesa"),
        OCEAN(11, "Ocean"),
        RIVER(13, "River"),
        SWAMP(14, "Swamp"),
        MOUNTAIN(17, "Mountain"),
        BEACH(9, "Beach"),
        MUSHROOM(15, "Mushroom"),
        NETHER(16, "Nether"),
        THE_END(8, "The End"),
        UNDERGROUND(18, "Underground / Caves"),
        EXTREME_HILLS(2, "Windswept Hills");

        private final int irisCategoryId;
        private final String label;

        BiomeOption(int irisCategoryId, String label) {
            this.irisCategoryId = irisCategoryId;
            this.label = label;
        }

        public int getIrisCategoryId() {
            return irisCategoryId;
        }

        public String getLabel() {
            return label;
        }
    }

    private static final SelectorSpec SPEC = enumSelectorSpec(
            "Target Biome:", "Change Target Biome", "biome", BiomeOption.values(), BiomeOption::getLabel);

    public BiomeConditionNode(String id) {
        super(id, "cond_biome", "Biome & Climate Condition", NodeCategory.LOGIC);
        setProperty("biome", "DESERT");
        setProperty("transition", "1.5");

        addOutput("inSelectedBiome", "Selected Biome (0/1)", PinType.FLOAT);
        addOutput("isSnowyBiome", "Snow Biome (0/1)", PinType.FLOAT);
        addOutput("isDryBiome", "Dry / Arid Biome", PinType.FLOAT);
        addOutput("isNether", "In Nether (0/1)", PinType.FLOAT);
        addOutput("isEnd", "In The End (0/1)", PinType.FLOAT);
        addOutput("temperature", "Temperature", PinType.FLOAT);
        addOutput("rainfall", "Humidity / Rain", PinType.FLOAT);
    }

    @Override
    public SelectorSpec getSelectorSpec() {
        return SPEC;
    }

    public BiomeOption getSelectedBiome() {
        String key = getProperty("biome", "DESERT");
        try {
            return BiomeOption.valueOf(key.toUpperCase(java.util.Locale.ROOT));
        } catch (IllegalArgumentException e) {
            return BiomeOption.DESERT;
        }
    }

    public float getTransitionSeconds() {
        float parsed = NodeGlslUtil.parseFloatSafe(getProperty("transition", "1.5"), 1.5f);
        return Math.max(0.0f, Math.min(10.0f, parsed));
    }

    @Override
    public void compile(CompilerContext ctx) {
        ctx.requireUniform("uniform int biome_category;");
        ctx.requireUniform("uniform int biome_precipitation;");
        ctx.requireUniform("uniform float temperature;");
        ctx.requireUniform("uniform float rainfall;");

        BiomeOption selected = getSelectedBiome();
        String idSan = getId().replaceAll("[^A-Za-z0-9_]", "_");
        String varPrefix = "bio_" + idSan;
        float transSec = getTransitionSeconds();

        if (transSec > 0.001f) {
            // Iris SmoothFloat multiplies half-life param by 0.1s; 2.5x gives ~94% transition at transSec
            String hl = String.format(java.util.Locale.US, "%.2f", transSec * 2.5f);
            String uSel = varPrefix + "_sel";
            String uSnow = varPrefix + "_snow";
            String uDry = varPrefix + "_dry";
            String uNether = varPrefix + "_nether";
            String uEnd = varPrefix + "_end";
            String uTemp = varPrefix + "_temp";
            String uRain = varPrefix + "_rain";

            ctx.registerCustomFloatUniform(uSel, "smooth(if(biome_category == " + selected.getIrisCategoryId() + ", 1.0, 0.0), " + hl + ")");
            ctx.registerCustomFloatUniform(uSnow, "smooth(if(biome_precipitation == 2, 1.0, 0.0), " + hl + ")");
            ctx.registerCustomFloatUniform(uDry, "smooth(if(biome_precipitation == 0, 1.0, 0.0), " + hl + ")");
            ctx.registerCustomFloatUniform(uNether, "smooth(if(biome_category == 16, 1.0, 0.0), " + hl + ")");
            ctx.registerCustomFloatUniform(uEnd, "smooth(if(biome_category == 8, 1.0, 0.0), " + hl + ")");
            ctx.registerCustomFloatUniform(uTemp, "smooth(temperature, " + hl + ")");
            ctx.registerCustomFloatUniform(uRain, "smooth(rainfall, " + hl + ")");

            ctx.setPinExpression(getId(), "inSelectedBiome", uSel);
            ctx.setPinExpression(getId(), "isSnowyBiome", uSnow);
            ctx.setPinExpression(getId(), "isDryBiome", uDry);
            ctx.setPinExpression(getId(), "isNether", uNether);
            ctx.setPinExpression(getId(), "isEnd", uEnd);
            ctx.setPinExpression(getId(), "temperature", uTemp);
            ctx.setPinExpression(getId(), "rainfall", uRain);
        } else {
            ctx.addStatement("float " + varPrefix + "_sel = (biome_category == " + selected.getIrisCategoryId() + ") ? 1.0 : 0.0;");
            ctx.addStatement("float " + varPrefix + "_snow = (biome_precipitation == 2) ? 1.0 : 0.0;");
            ctx.addStatement("float " + varPrefix + "_dry = (biome_precipitation == 0) ? 1.0 : 0.0;");
            ctx.addStatement("float " + varPrefix + "_nether = (biome_category == 16) ? 1.0 : 0.0;");
            ctx.addStatement("float " + varPrefix + "_end = (biome_category == 8) ? 1.0 : 0.0;");

            ctx.setPinExpression(getId(), "inSelectedBiome", varPrefix + "_sel");
            ctx.setPinExpression(getId(), "isSnowyBiome", varPrefix + "_snow");
            ctx.setPinExpression(getId(), "isDryBiome", varPrefix + "_dry");
            ctx.setPinExpression(getId(), "isNether", varPrefix + "_nether");
            ctx.setPinExpression(getId(), "isEnd", varPrefix + "_end");
            ctx.setPinExpression(getId(), "temperature", "temperature");
            ctx.setPinExpression(getId(), "rainfall", "rainfall");
        }
    }

    @Override
    public Node cloneNode(String newId) {
        BiomeConditionNode node = new BiomeConditionNode(newId);
        node.setProperty("biome", getProperty("biome", "DESERT"));
        node.setProperty("transition", getProperty("transition", "1.5"));
        return node;
    }
}
