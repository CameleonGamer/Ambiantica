package com.ambiantica.core.graph;

/**
 * Data types supported by pins in the Ambiantica Node Graph.
 */
public enum PinType {
    FLOAT("float", 0xFFA1A1A1),       // Blender Value Gray
    INT("int", 0xFF598C5C),           // Blender Int Sage Green
    VEC2("vec2", 0xFF6363C7),         // Blender Vector Indigo
    VEC3("vec3", 0xFF7A6BE0),         // Blender Vector Blue-Purple
    VEC4("vec4", 0xFF9B6BE0),         // Blender Vector Violet
    COLOR("vec4", 0xFFC7C729),        // Blender Color Yellow
    SAMPLER2D("sampler2D", 0xFF63C763), // Blender Shader/Sampler Green
    BOOLEAN("bool", 0xFFCCA6D6);      // Blender Boolean Lavender

    private final String glslType;
    private final int colorRgba;

    PinType(String glslType, int colorRgba) {
        this.glslType = glslType;
        this.colorRgba = colorRgba;
    }

    public String getGlslType() {
        return glslType;
    }

    public int getColorRgba() {
        return colorRgba;
    }

    /**
     * Checks if this pin type can be automatically cast/converted to another type in GLSL.
     */
    public boolean canConnectTo(PinType target) {
        if (target == null) return false;
        if (this == target) return true;
        if (this == SAMPLER2D || target == SAMPLER2D) return false;
        return true;
    }

    /**
     * Formats a raw value conversion in GLSL if types mismatch but are compatible.
     */
    public String castTo(PinType target, String expression) {
        if (this == target || target == null) return expression;
        if ((this == VEC4 || this == COLOR) && (target == VEC4 || target == COLOR)) return expression;

        if (this == FLOAT) {
            return switch (target) {
                case INT -> "int(" + expression + ")";
                case VEC2 -> "vec2(" + expression + ")";
                case VEC3 -> "vec3(" + expression + ")";
                case VEC4, COLOR -> "vec4(vec3(" + expression + "), 1.0)";
                case BOOLEAN -> "((" + expression + ") > 0.5)";
                default -> expression;
            };
        }
        if (this == INT) {
            return switch (target) {
                case FLOAT -> "float(" + expression + ")";
                case VEC2 -> "vec2(float(" + expression + "))";
                case VEC3 -> "vec3(float(" + expression + "))";
                case VEC4, COLOR -> "vec4(vec3(float(" + expression + ")), 1.0)";
                case BOOLEAN -> "((" + expression + ") != 0)";
                default -> expression;
            };
        }
        if (this == BOOLEAN) {
            return switch (target) {
                case FLOAT -> "((" + expression + ") ? 1.0 : 0.0)";
                case INT -> "((" + expression + ") ? 1 : 0)";
                case VEC2 -> "vec2((" + expression + ") ? 1.0 : 0.0)";
                case VEC3 -> "vec3((" + expression + ") ? 1.0 : 0.0)";
                case VEC4, COLOR -> "vec4(vec3((" + expression + ") ? 1.0 : 0.0), 1.0)";
                default -> expression;
            };
        }
        if (this == VEC2) {
            return switch (target) {
                case FLOAT -> "dot((" + expression + "), vec2(0.5))";
                case INT -> "int(dot((" + expression + "), vec2(0.5)))";
                case BOOLEAN -> "(dot((" + expression + "), vec2(0.5)) > 0.5)";
                case VEC3 -> "vec3((" + expression + "), 0.0)";
                case VEC4, COLOR -> "vec4((" + expression + "), 0.0, 1.0)";
                default -> expression;
            };
        }
        if (this == VEC3) {
            return switch (target) {
                case FLOAT -> "dot((" + expression + "), vec3(0.299, 0.587, 0.114))";
                case INT -> "int(dot((" + expression + "), vec3(0.299, 0.587, 0.114)))";
                case BOOLEAN -> "(dot((" + expression + "), vec3(0.299, 0.587, 0.114)) > 0.5)";
                case VEC2 -> "(" + expression + ").xy";
                case VEC4, COLOR -> "vec4(" + expression + ", 1.0)";
                default -> expression;
            };
        }
        if (this == VEC4 || this == COLOR) {
            return switch (target) {
                case FLOAT -> "dot((" + expression + ").rgb, vec3(0.299, 0.587, 0.114))";
                case INT -> "int(dot((" + expression + ").rgb, vec3(0.299, 0.587, 0.114)))";
                case BOOLEAN -> "(dot((" + expression + ").rgb, vec3(0.299, 0.587, 0.114)) > 0.5)";
                case VEC2 -> "(" + expression + ").xy";
                case VEC3 -> "(" + expression + ").rgb";
                default -> expression;
            };
        }
        return expression;
    }
}
