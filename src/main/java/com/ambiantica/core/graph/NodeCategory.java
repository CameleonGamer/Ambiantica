package com.ambiantica.core.graph;

import com.ambiantica.ui.AmbianticaI18n;

import java.util.Locale;

public enum NodeCategory {
    INPUT("Input", 0xFF8C3B3B),
    MATH("Math", 0xFF3B5F8C),
    LOGIC("Conditions & Logic", 0xFF366E7D),
    COLOR("Color", 0xFF8C7228),
    LIGHTING("Lighting & PBR", 0xFF945929),
    ATMOSPHERE("Atmosphere & Sky", 0xFF2F6F4E),
    WATER("Water & Fluids", 0xFF295B7A),
    POST_PROCESSING("Post-Processing", 0xFF8C4759),
    NOISE("Noise & Procedural", 0xFF6E4B8C),
    OUTPUT("Output / Master", 0xFF7A283B),
    UTILITY("Utility", 0xFF595959);

    private final String displayName;
    private final int headerColor;

    NodeCategory(String displayName, int headerColor) {
        this.displayName = displayName;
        this.headerColor = headerColor;
    }

    public String getDisplayName() {
        return AmbianticaI18n.tr("category.ambiantica." + name().toLowerCase(Locale.ROOT), displayName);
    }

    public int getHeaderColor() {
        return headerColor;
    }
}
