/*
 * Modified with the assistance of an AI (Claude): interface redesign.
 * Original implementation, architecture and source: https://github.com/CameleonGamer/Ambiantica
 */
package com.ambiantica.ui;

import com.ambiantica.core.ProjectManager;
import net.minecraft.text.Style;
import net.minecraft.util.Identifier;

/**
 * Complete Blender Shader Editor styling constants, fonts, socket/category palette, and studio themes.
 */
public final class UITheme {

    private UITheme() {}

    // --- Custom Sans-Serif TTF Fonts (assets/ambiantica/font/studio.json & mono.json) ---
    // Glyphs are sampled without filtering, so each GUI scale gets its own rasterization (1x to 4x).
    private static final Style[] STUDIO_STYLES = fontStyles("studio");
    private static final Style[] MONO_STYLES = fontStyles("mono");
    private static int fontScale = 4;

    private static Style[] fontStyles(String family) {
        Style[] styles = new Style[4];
        for (int i = 0; i < styles.length; i++) {
            styles[i] = Style.EMPTY.withFont(Identifier.of("ambiantica", family + "_" + (i + 1)));
        }
        return styles;
    }

    /** Selects the font rasterization matching the GUI scale. Returns true when cached texts must be rebuilt. */
    public static boolean syncFontScale(double guiScale) {
        int next = Math.max(1, Math.min(4, (int) Math.ceil(guiScale)));
        if (next == fontScale) return false;
        fontScale = next;
        return true;
    }

    public static Style studioStyle() {
        return STUDIO_STYLES[fontScale - 1];
    }

    /** Font for zoomed canvas text: rasterized close to the size it ends up on screen. */
    public static Style canvasStyle(float textScale) {
        int raster = Math.max(1, Math.min(4, Math.round(fontScale * textScale)));
        return STUDIO_STYLES[raster - 1];
    }

    public static Style monoStyle() {
        return MONO_STYLES[fontScale - 1];
    }

    // --- Core Blender Shader Editor Hex Constants ---
    public static final int BLENDER_CANVAS_RGB = 0x00262626;
    public static final int BLENDER_CANVAS_BG = 0xFF262626;
    public static final int BLENDER_GRID_MINOR = 0xFF2D2D2D;
    public static final int BLENDER_GRID_MAJOR = 0xFF1C1C1C;

    public static final int BLENDER_PANEL_BG = 0xF0212121;
    public static final int BLENDER_PANEL_HEADER = 0xFF1C1C1C;
    public static final int BLENDER_PANEL_CARD = 0xFF2A2A2A;
    public static final int BLENDER_BORDER_DARK = 0xFF141414;

    public static final int BLENDER_NODE_BODY = 0xF5323232;
    public static final int BLENDER_NODE_BODY_SELECTED = 0xFA3A3A3A;
    public static final int BLENDER_NODE_MUTED = 0xD82A2A2E;
    public static final int BLENDER_NODE_BORDER = 0xFF181818;
    public static final int BLENDER_NODE_SELECTED_ORANGE = 0xFFE8913A;
    public static final int BLENDER_NODE_SELECTED_WHITE = 0xFFF2F2F2;

    public static final int BLENDER_CONTROL_BG = 0xFF353535;
    public static final int BLENDER_CONTROL_HOVER = 0xFF434343;
    public static final int BLENDER_CONTROL_FIELD = 0xFF181818;
    public static final int BLENDER_CONTROL_BORDER = 0xFF343434;
    public static final int BLENDER_SLIDER_FILL = 0xFF4772B3;

    public static final int BLENDER_TEXT_PRIMARY = 0xFFDCDCDC;
    public static final int BLENDER_TEXT_BRIGHT = 0xFFF4F4F4;
    public static final int BLENDER_TEXT_MUTED = 0xFF9A9A9A;

    // --- Socket Colors (Blender Shader Node Data Types) ---
    public static final int SOCKET_FLOAT = 0xFFA1A1A1;
    public static final int SOCKET_INT = 0xFF598C5C;
    public static final int SOCKET_VEC2 = 0xFF6363C7;
    public static final int SOCKET_VEC3 = 0xFF7A6BE0;
    public static final int SOCKET_VEC4 = 0xFF9B6BE0;
    public static final int SOCKET_COLOR = 0xFFC7C729;
    public static final int SOCKET_SAMPLER2D = 0xFF63C763;
    public static final int SOCKET_BOOLEAN = 0xFFCCA6D6;

    // --- Category Header Colors ---
    public static final int CAT_INPUT = 0xFF8C3B3B;
    public static final int CAT_MATH = 0xFF3B5F8C;
    public static final int CAT_LOGIC = 0xFF366E7D;
    public static final int CAT_COLOR = 0xFF8C7228;
    public static final int CAT_LIGHTING = 0xFF945929;
    public static final int CAT_ATMOSPHERE = 0xFF2F6F4E;
    public static final int CAT_WATER = 0xFF295B7A;
    public static final int CAT_POST = 0xFF8C4759;
    public static final int CAT_NOISE = 0xFF6E4B8C;
    public static final int CAT_OUTPUT = 0xFF7A283B;
    public static final int CAT_UTILITY = 0xFF595959;

    // --- Geometry Constants ---
    public static final int PIN_RADIUS = 4;              // 8 px Blender socket diameter
    public static final int NODE_CORNER_RADIUS = 4;      // 3-5 px crisp Blender corners
    public static final int PANEL_CORNER_RADIUS = 4;
    public static final int CONTROL_CORNER_RADIUS = 3;
    public static final int GRID_STEP_MINOR = 20;
    public static final int GRID_MAJOR_MULTIPLIER = 5;   // Major line every 5N (100 px)

    public enum StudioTheme {
        BLENDER_DARK("Blender Dark",
                BLENDER_CANVAS_RGB, 0xFF474747, BLENDER_GRID_MINOR, BLENDER_GRID_MAJOR,
                BLENDER_PANEL_BG, BLENDER_PANEL_HEADER, BLENDER_PANEL_CARD, BLENDER_CONTROL_FIELD, BLENDER_CONTROL_BORDER,
                BLENDER_NODE_BODY, BLENDER_NODE_BODY_SELECTED, BLENDER_NODE_BORDER, BLENDER_NODE_SELECTED_ORANGE,
                BLENDER_SLIDER_FILL, 0xFF7FA6DB, 0xFF6DAE84, 0xFFD9A54A, 0xFFDC6B64,
                BLENDER_CONTROL_BG, BLENDER_CONTROL_HOVER, 0xFF2D2D2D,
                BLENDER_TEXT_PRIMARY, BLENDER_TEXT_MUTED, BLENDER_TEXT_BRIGHT),
        OBSIDIAN("Obsidian Cyan",
                0x001E2124, 0xFF3C4247, 0xFF25292C, 0xFF16181A,
                0xF01C1F22, 0xFF181A1D, 0xFF26292D, 0xFF141618, 0xFF31353A,
                0xF52B2F33, 0xFA33383D, 0xFF111315, 0xFF6FB4CC,
                0xFF24728F, 0xFF6FB4CC, 0xFF6DAE84, 0xFFD9A54A, 0xFFDC6B64,
                0xFF30353A, 0xFF3D434A, 0xFF292D31,
                0xFFDADDE0, 0xFF979DA3, 0xFFF3F5F6),
        NORD_SLATE("Nord Slate",
                0x002B303B, 0xFF4C566A, 0xFF323845, 0xFF222630,
                0xF22E3440, 0xFF292E39, 0xFF373E4C, 0xFF232833, 0xFF414959,
                0xF53B4252, 0xFA434C5E, 0xFF1D2129, 0xFFEBCB8B,
                0xFF4F719C, 0xFF88C0D0, 0xFFA3BE8C, 0xFFEBCB8B, 0xFFD98088,
                0xFF434C5E, 0xFF4F5A6F, 0xFF383F4D,
                0xFFE5E9F0, 0xFFAEB6C5, 0xFFF4F6F9),
        AMBER_GRAPHITE("Amber Graphite",
                0x00252321, 0xFF474340, 0xFF2C2A27, 0xFF1B1918,
                0xF2211F1D, 0xFF1C1A18, 0xFF2B2926, 0xFF171614, 0xFF37342F,
                0xF5312E2B, 0xFA3A3632, 0xFF141311, 0xFFDDA04A,
                0xFF94601C, 0xFFD9A760, 0xFF7DAE84, 0xFFD9A54A, 0xFFDC6B64,
                0xFF37342F, 0xFF45413B, 0xFF2E2B28,
                0xFFDFDCD7, 0xFF9F9991, 0xFFF6F4F1),
        MIDNIGHT_VIOLET("Midnight Violet",
                0x00232228, 0xFF43414B, 0xFF2A2930, 0xFF19181D,
                0xF2201F24, 0xFF1B1A1F, 0xFF2A292F, 0xFF161519, 0xFF36343D,
                0xF5302E36, 0xFA393740, 0xFF131216, 0xFFA99BDB,
                0xFF6A5CA8, 0xFFA99BDB, 0xFF6DAE84, 0xFFD9A54A, 0xFFDC6B64,
                0xFF35333C, 0xFF434049, 0xFF2D2C33,
                0xFFDDDCE1, 0xFF9C99A4, 0xFFF4F3F7),
        EMERALD_NOIR("Emerald Noir",
                0x00202422, 0xFF3E4541, 0xFF272B29, 0xFF171A18,
                0xF21D211F, 0xFF191C1A, 0xFF272B29, 0xFF141715, 0xFF323835,
                0xF52C312E, 0xFA353B37, 0xFF121413, 0xFF7DB898,
                0xFF2F7657, 0xFF7DB898, 0xFF7DB898, 0xFFD9A54A, 0xFFDC6B64,
                0xFF313733, 0xFF3F4642, 0xFF2A2F2C,
                0xFFDADFDC, 0xFF979E9A, 0xFFF3F6F4);

        public final String label;
        public final int canvasBgRgb;
        public final int gridDotColor;
        public final int gridMinorColor;
        public final int gridMajorColor;
        public final int panelBg;
        public final int panelHeaderBg;
        public final int cardBg;
        public final int fieldBg;
        public final int borderColor;
        public final int nodeBg;
        public final int nodeSelectedBg;
        public final int nodeBorder;
        public final int nodeSelectedBorder;
        public final int accentPrimary;
        public final int accentHighlight;
        public final int accentSuccess;
        public final int accentWarning;
        public final int accentDanger;
        public final int buttonBg;
        public final int buttonHover;
        public final int sliderTrack;
        public final int textPrimary;
        public final int textMuted;
        public final int textBright;

        StudioTheme(String label, int canvasBgRgb, int gridDotColor, int gridMinorColor, int gridMajorColor,
                    int panelBg, int panelHeaderBg, int cardBg, int fieldBg, int borderColor,
                    int nodeBg, int nodeSelectedBg, int nodeBorder, int nodeSelectedBorder,
                    int accentPrimary, int accentHighlight, int accentSuccess, int accentWarning, int accentDanger,
                    int buttonBg, int buttonHover, int sliderTrack,
                    int textPrimary, int textMuted, int textBright) {
            this.label = label;
            this.canvasBgRgb = canvasBgRgb;
            this.gridDotColor = gridDotColor;
            this.gridMinorColor = gridMinorColor;
            this.gridMajorColor = gridMajorColor;
            this.panelBg = panelBg;
            this.panelHeaderBg = panelHeaderBg;
            this.cardBg = cardBg;
            this.fieldBg = fieldBg;
            this.borderColor = borderColor;
            this.nodeBg = nodeBg;
            this.nodeSelectedBg = nodeSelectedBg;
            this.nodeBorder = nodeBorder;
            this.nodeSelectedBorder = nodeSelectedBorder;
            this.accentPrimary = accentPrimary;
            this.accentHighlight = accentHighlight;
            this.accentSuccess = accentSuccess;
            this.accentWarning = accentWarning;
            this.accentDanger = accentDanger;
            this.buttonBg = buttonBg;
            this.buttonHover = buttonHover;
            this.sliderTrack = sliderTrack;
            this.textPrimary = textPrimary;
            this.textMuted = textMuted;
            this.textBright = textBright;
        }

        public static StudioTheme fromName(String name) {
            if (name == null) return BLENDER_DARK;
            for (StudioTheme t : values()) {
                if (t.name().equalsIgnoreCase(name)) return t;
            }
            return BLENDER_DARK;
        }
    }

    public enum AccentPreset {
        THEME_DEFAULT("Default", 0, 0),
        BLUE("Blue", 0xFF3A6DB5, 0xFF7FA6DB),
        ORANGE("Orange", 0xFFA35A1E, 0xFFE0A06A),
        EMERALD("Emerald", 0xFF2F7657, 0xFF7DB898),
        VIOLET("Violet", 0xFF6A5CA8, 0xFFA99BDB),
        ROSE("Rose", 0xFFB03A56, 0xFFE08A9E),
        GOLD("Gold", 0xFF85691A, 0xFFD3B65C),
        CYAN("Cyan", 0xFF24728F, 0xFF6FB4CC);

        public final String label;
        public final int primary;
        public final int highlight;

        AccentPreset(String label, int primary, int highlight) {
            this.label = label;
            this.primary = primary;
            this.highlight = highlight;
        }

        public static AccentPreset fromName(String name) {
            if (name == null) return THEME_DEFAULT;
            for (AccentPreset p : values()) {
                if (p.name().equalsIgnoreCase(name)) return p;
            }
            return THEME_DEFAULT;
        }
    }

    public enum CornerPreset {
        SHARP("Sharp", 2, 2, 1),
        BALANCED("Balanced", 4, 4, 3),
        SOFT("Soft", 7, 6, 5);

        public final String label;
        public final int nodeRadius;
        public final int panelRadius;
        public final int controlRadius;

        CornerPreset(String label, int nodeRadius, int panelRadius, int controlRadius) {
            this.label = label;
            this.nodeRadius = nodeRadius;
            this.panelRadius = panelRadius;
            this.controlRadius = controlRadius;
        }

        public static CornerPreset fromName(String name) {
            if (name == null) return BALANCED;
            for (CornerPreset c : values()) {
                if (c.name().equalsIgnoreCase(name)) return c;
            }
            return BALANCED;
        }
    }

    public enum WireThickness {
        THIN("Thin", 0.68f),
        NORMAL("Normal", 1.0f),
        BOLD("Bold", 1.45f);

        public final String label;
        public final float scale;

        WireThickness(String label, float scale) {
            this.label = label;
            this.scale = scale;
        }

        public static WireThickness fromName(String name) {
            if (name == null) return NORMAL;
            for (WireThickness w : values()) {
                if (w.name().equalsIgnoreCase(name)) return w;
            }
            return NORMAL;
        }
    }

    public enum AnimationPreset {
        SNAPPY("Snappy", 1.0f),
        SMOOTH("Smooth", 0.62f),
        OFF("Off", 0.0f);

        public final String label;
        public final float speedScale;

        AnimationPreset(String label, float speedScale) {
            this.label = label;
            this.speedScale = speedScale;
        }

        public static AnimationPreset fromName(String name) {
            if (name == null) return SNAPPY;
            for (AnimationPreset a : values()) {
                if (a.name().equalsIgnoreCase(name)) return a;
            }
            return SNAPPY;
        }
    }

    public static StudioTheme current() {
        return StudioTheme.fromName(ProjectManager.getInstance().getStudioTheme());
    }

    public static AccentPreset currentAccent() {
        return AccentPreset.fromName(ProjectManager.getInstance().getAccentPreset());
    }

    public static CornerPreset currentCorners() {
        return CornerPreset.fromName(ProjectManager.getInstance().getCornerPreset());
    }

    public static WireThickness currentWireThickness() {
        return WireThickness.fromName(ProjectManager.getInstance().getWireThickness());
    }

    public static AnimationPreset currentAnimationPreset() {
        return AnimationPreset.fromName(ProjectManager.getInstance().getAnimationPreset());
    }

    public static int effectiveAccentPrimary(StudioTheme theme) {
        AccentPreset p = currentAccent();
        return p == AccentPreset.THEME_DEFAULT ? theme.accentPrimary : p.primary;
    }

    public static int effectiveAccentHighlight(StudioTheme theme) {
        AccentPreset p = currentAccent();
        return p == AccentPreset.THEME_DEFAULT ? theme.accentHighlight : p.highlight;
    }

    public static int effectiveSelectedBorder(StudioTheme theme) {
        AccentPreset p = currentAccent();
        return p == AccentPreset.THEME_DEFAULT ? theme.nodeSelectedBorder : p.highlight;
    }

    public static int effectivePanelBg(StudioTheme theme) {
        float op = ProjectManager.getInstance().getPanelOpacity();
        int alpha = Math.max(96, Math.min(255, Math.round(op * 255.0f)));
        return (alpha << 24) | (theme.panelBg & 0x00FFFFFF);
    }

    public static int nodeCornerRadius() {
        return currentCorners().nodeRadius;
    }

    public static int panelCornerRadius() {
        return currentCorners().panelRadius;
    }

    public static int controlCornerRadius() {
        return currentCorners().controlRadius;
    }

    // Legacy compatibility aliases
    public static final int BG_CANVAS = BLENDER_CANVAS_BG;
    public static final int BG_CANVAS_GRID_MAJOR = BLENDER_GRID_MAJOR;
    public static final int BG_CANVAS_GRID_MINOR = BLENDER_GRID_MINOR;
    public static final int BG_PANEL = BLENDER_PANEL_BG;
    public static final int BG_PANEL_HEADER = BLENDER_PANEL_HEADER;
    public static final int BORDER_PANEL = BLENDER_CONTROL_BORDER;
    public static final int BORDER_PANEL_FOCUS = BLENDER_SLIDER_FILL;
    public static final int BG_NODE = BLENDER_NODE_BODY;
    public static final int BG_NODE_SELECTED = BLENDER_NODE_BODY_SELECTED;
    public static final int BORDER_NODE = BLENDER_NODE_BORDER;
    public static final int BORDER_NODE_SELECTED = BLENDER_NODE_SELECTED_ORANGE;
    public static final int PIN_HOVER_GLOW = 0x80FFFFFF;
    public static final int WIRE_ACTIVE = 0xFF6A9CE8;
    public static final int WIRE_SHADOW = 0x55000000;
    public static final int TEXT_PRIMARY = BLENDER_TEXT_PRIMARY;
    public static final int TEXT_MUTED = BLENDER_TEXT_MUTED;
    public static final int TEXT_HIGHLIGHT = 0xFF7FA6DB;
    public static final int ACCENT_PRIMARY = BLENDER_SLIDER_FILL;
    public static final int ACCENT_SUCCESS = 0xFF3D9A6B;
    public static final int ACCENT_WARNING = 0xFFE5A032;
    public static final int ACCENT_DANGER = 0xFFD94A4A;
    public static final int BUTTON_HOVER = BLENDER_CONTROL_HOVER;
}
