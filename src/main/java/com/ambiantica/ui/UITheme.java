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
    public static final Identifier FONT_STUDIO = Identifier.of("ambiantica", "studio");
    public static final Identifier FONT_MONO = Identifier.of("ambiantica", "mono");
    public static final Style STUDIO_STYLE = Style.EMPTY.withFont(FONT_STUDIO);
    public static final Style MONO_STYLE = Style.EMPTY.withFont(FONT_MONO);

    // --- Core Blender Shader Editor Hex Constants ---
    public static final int BLENDER_CANVAS_RGB = 0x00282828;
    public static final int BLENDER_CANVAS_BG = 0xFF282828;
    public static final int BLENDER_GRID_MINOR = 0xFF313131;
    public static final int BLENDER_GRID_MAJOR = 0xFF1A1A1A;

    public static final int BLENDER_PANEL_BG = 0xF0232323;
    public static final int BLENDER_PANEL_HEADER = 0xFF1D1D1D;
    public static final int BLENDER_PANEL_CARD = 0xFF303030;
    public static final int BLENDER_BORDER_DARK = 0xFF141414;

    public static final int BLENDER_NODE_BODY = 0xF53A3A3A;
    public static final int BLENDER_NODE_BODY_SELECTED = 0xFA444444;
    public static final int BLENDER_NODE_MUTED = 0xD82A2A2E;
    public static final int BLENDER_NODE_BORDER = 0xFF181818;
    public static final int BLENDER_NODE_SELECTED_ORANGE = 0xFFE8913A;
    public static final int BLENDER_NODE_SELECTED_WHITE = 0xFFF2F2F2;

    public static final int BLENDER_CONTROL_BG = 0xFF545454;
    public static final int BLENDER_CONTROL_HOVER = 0xFF656565;
    public static final int BLENDER_CONTROL_FIELD = 0xFF262626;
    public static final int BLENDER_CONTROL_BORDER = 0xFF242424;
    public static final int BLENDER_SLIDER_FILL = 0xFF4772B3;

    public static final int BLENDER_TEXT_PRIMARY = 0xFFE6E6E6;
    public static final int BLENDER_TEXT_BRIGHT = 0xFFFFFFFF;
    public static final int BLENDER_TEXT_MUTED = 0xFF9D9D9D;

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
                BLENDER_SLIDER_FILL, 0xFF6A9CE8, 0xFF3D9A6B, 0xFFE5A032, 0xFFD94A4A,
                BLENDER_CONTROL_BG, BLENDER_CONTROL_HOVER, BLENDER_CONTROL_BG,
                BLENDER_TEXT_PRIMARY, BLENDER_TEXT_MUTED, BLENDER_TEXT_BRIGHT),
        OBSIDIAN("Obsidian Cyan",
                0x00151821, 0xFF394155, 0xFF202532, 0xFF10131A,
                0xF0181B24, 0xFF141720, 0xFF212634, 0xFF13161F, 0xFF2C3344,
                0xF5262B38, 0xFA2F3545, 0xFF0E1016, 0xFF38BDF8,
                0xFF3B82F6, 0xFF38BDF8, 0xFF10B981, 0xFFF59E0B, 0xFFEF4444,
                0xFF2E3545, 0xFF3C4559, 0xFF242936,
                0xFFF1F5F9, 0xFF94A3B8, 0xFFFFFFFF),
        NORD_SLATE("Nord Slate",
                0x00242933, 0xFF4C566A, 0xFF2E3440, 0xFF1B1F27,
                0xF22E3440, 0xFF272C36, 0xFF373E4D, 0xFF232831, 0xFF434C5E,
                0xF53B4252, 0xFA434C5E, 0xFF1D2129, 0xFFEBCB8B,
                0xFF5E81AC, 0xFF88C0D0, 0xFFA3BE8C, 0xFFEBCB8B, 0xFFBF616A,
                0xFF434C5E, 0xFF4C566A, 0xFF353C4A,
                0xFFECEFF4, 0xFFD8DEE9, 0xFFFFFFFF),
        AMBER_GRAPHITE("Amber Graphite",
                0x001D1B18, 0xFF4A443D, 0xFF2A2723, 0xFF151311,
                0xF21F1D1A, 0xFF181614, 0xFF2B2824, 0xFF1E1B18, 0xFF3D3730,
                0xF52D2925, 0xFA38332E, 0xFF13110F, 0xFFF59E0B,
                0xFFD97706, 0xFFFBBF24, 0xFF34D399, 0xFFF59E0B, 0xFFEF4444,
                0xFF3D3730, 0xFF4F473E, 0xFF312C27,
                0xFFF5EFE6, 0xFFA89F91, 0xFFFFFFFF),
        MIDNIGHT_VIOLET("Midnight Violet",
                0x00151321, 0xFF3F3859, 0xFF211D33, 0xFF100E1B,
                0xF2171424, 0xFF12101D, 0xFF221E34, 0xFF151221, 0xFF362F52,
                0xF5242036, 0xFA2E2945, 0xFF0E0C17, 0xFFC084FC,
                0xFF7C3AED, 0xFFA78BFA, 0xFF10B981, 0xFFF59E0B, 0xFFF43F5E,
                0xFF302A47, 0xFF40385E, 0xFF27223B,
                0xFFF3EFFB, 0xFFA69DC4, 0xFFFFFFFF),
        EMERALD_NOIR("Emerald Noir",
                0x00131B18, 0xFF344A40, 0xFF1D2924, 0xFF0E1412,
                0xF2161F1C, 0xFF111815, 0xFF202D28, 0xFF131C18, 0xFF2D4038,
                0xF523302B, 0xFA2C3D36, 0xFF0D1210, 0xFF34D399,
                0xFF059669, 0xFF34D399, 0xFF10B981, 0xFFFBBF24, 0xFFEF4444,
                0xFF293A33, 0xFF364D43, 0xFF212E28,
                0xFFECFDF5, 0xFF94B0A3, 0xFFFFFFFF);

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
        BLUE("Blue", 0xFF3B82F6, 0xFF60A5FA),
        ORANGE("Orange", 0xFFD97706, 0xFFF59E0B),
        EMERALD("Emerald", 0xFF10B981, 0xFF34D399),
        VIOLET("Violet", 0xFF8B5CF6, 0xFFA78BFA),
        ROSE("Rose", 0xFFE11D48, 0xFFFB7185),
        GOLD("Gold", 0xFFCA8A04, 0xFFFACC15),
        CYAN("Cyan", 0xFF0891B2, 0xFF22D3EE);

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
    public static final int TEXT_HIGHLIGHT = 0xFF6A9CE8;
    public static final int ACCENT_PRIMARY = BLENDER_SLIDER_FILL;
    public static final int ACCENT_SUCCESS = 0xFF3D9A6B;
    public static final int ACCENT_WARNING = 0xFFE5A032;
    public static final int ACCENT_DANGER = 0xFFD94A4A;
    public static final int BUTTON_HOVER = BLENDER_CONTROL_HOVER;
}
