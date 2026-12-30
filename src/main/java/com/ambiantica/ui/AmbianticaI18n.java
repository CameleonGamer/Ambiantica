/*
 * Modified with the assistance of an AI (Claude): interface redesign.
 * Original implementation, architecture and source: https://github.com/CameleonGamer/Ambiantica
 */
package com.ambiantica.ui;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.resource.language.I18n;
import net.minecraft.text.MutableText;
import net.minecraft.text.Style;
import net.minecraft.text.Text;

import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.Collections;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Localization helper supporting standard Text.translatable in Auto mode,
 * live FR/EN switching in Studio Settings, and zero-allocation cached Text
 * instances stamped with Ambiantica's DejaVu Sans / DejaVu Sans Mono TTF fonts.
 */
public final class AmbianticaI18n {

    private static volatile String languageMode = "auto";
    private static final Map<String, String> EN_MAP = loadLangMap("assets/ambiantica/lang/en_us.json");
    private static final Map<String, String> FR_MAP = loadLangMap("assets/ambiantica/lang/fr_fr.json");
    private static final Map<String, Text> STATIC_TEXT_CACHE = new ConcurrentHashMap<>();
    private static final Map<String, Text> LITERAL_CACHE = new ConcurrentHashMap<>();

    private AmbianticaI18n() {}

    public static String getLanguageMode() {
        return languageMode;
    }

    public static void setLanguageMode(String mode) {
        String next;
        if ("fr_fr".equalsIgnoreCase(mode)) {
            next = "fr_fr";
        } else if ("en_us".equalsIgnoreCase(mode)) {
            next = "en_us";
        } else {
            next = "auto";
        }
        if (!next.equals(languageMode)) {
            languageMode = next;
            STATIC_TEXT_CACHE.clear();
        }
    }

    /** Drops cached texts after a font rasterization change. */
    public static void clearTextCaches() {
        STATIC_TEXT_CACHE.clear();
        LITERAL_CACHE.clear();
    }

    public static String tr(String key, String fallback, Object... args) {
        String mode = languageMode;
        if ("fr_fr".equals(mode)) {
            String raw = FR_MAP.getOrDefault(key, EN_MAP.getOrDefault(key, fallback));
            return formatSafe(raw, fallback, args);
        }
        if ("en_us".equals(mode)) {
            String raw = EN_MAP.getOrDefault(key, fallback);
            return formatSafe(raw, fallback, args);
        }

        try {
            if (MinecraftClient.getInstance() != null && I18n.hasTranslation(key)) {
                return I18n.translate(key, args);
            }
        } catch (Throwable ignored) {
            // Headless JUnit runtime
        }
        String bundled = EN_MAP.getOrDefault(key, fallback);
        return formatSafe(bundled, fallback, args);
    }

    /**
     * Returns a cached Text styled with the DejaVu Sans TTF studio font (zero allocation in render()).
     */
    public static Text text(String key, String fallback) {
        return STATIC_TEXT_CACHE.computeIfAbsent(languageMode + "|" + key, k -> buildStyledText(key, fallback));
    }

    public static MutableText styledText(String key, String fallback, Object... args) {
        if ("auto".equals(languageMode) && args.length == 0) {
            return Text.translatable(key).setStyle(UITheme.studioStyle());
        }
        if ("auto".equals(languageMode)) {
            return Text.translatable(key, args).setStyle(UITheme.studioStyle());
        }
        return Text.literal(tr(key, fallback, args)).setStyle(UITheme.studioStyle());
    }

    public static Text cachedLiteral(String raw) {
        if (raw == null || raw.isEmpty()) return Text.empty();
        if (LITERAL_CACHE.size() > 512) {
            LITERAL_CACHE.clear();
        }
        return LITERAL_CACHE.computeIfAbsent(raw, s -> Text.literal(s).setStyle(UITheme.studioStyle()));
    }

    public static MutableText studioLiteral(String raw) {
        return Text.literal(raw != null ? raw : "").setStyle(UITheme.studioStyle());
    }

    public static MutableText monoLiteral(String raw) {
        return Text.literal(raw != null ? raw : "").setStyle(UITheme.monoStyle());
    }

    public static MutableText styledLiteral(String raw, Style base) {
        return Text.literal(raw != null ? raw : "").setStyle(base.withFont(UITheme.studioStyle().getFont()));
    }

    private static Text buildStyledText(String key, String fallback) {
        if ("auto".equals(languageMode)) {
            return Text.translatableWithFallback(key, fallback).setStyle(UITheme.studioStyle());
        }
        return Text.literal(tr(key, fallback)).setStyle(UITheme.studioStyle());
    }

    private static String formatSafe(String template, String fallback, Object... args) {
        String base = template != null ? template : fallback;
        if (args != null && args.length > 0 && base != null) {
            try {
                return String.format(Locale.ROOT, base, args);
            } catch (Exception ignored) {
                return base;
            }
        }
        return base;
    }

    private static Map<String, String> loadLangMap(String resourcePath) {
        Map<String, String> map = new HashMap<>();
        try (InputStream is = AmbianticaI18n.class.getClassLoader().getResourceAsStream(resourcePath)) {
            if (is != null) {
                JsonObject obj = JsonParser.parseReader(new InputStreamReader(is, StandardCharsets.UTF_8)).getAsJsonObject();
                for (Map.Entry<String, JsonElement> e : obj.entrySet()) {
                    if (e.getValue().isJsonPrimitive()) {
                        map.put(e.getKey(), e.getValue().getAsString());
                    }
                }
            }
        } catch (Throwable ignored) {
        }
        return Collections.unmodifiableMap(map);
    }
}
