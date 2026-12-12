package com.ambiantica.core.graph;

import java.util.Objects;

/**
 * A connection socket (pin) on a node.
 */
public class Pin {
    private final String id;
    private final String name;
    private final PinType type;
    private final PinDirection direction;
    private Node parentNode;
    private String defaultValue;
    private float minValue = Float.NaN;
    private float maxValue = Float.NaN;
    private float stepValue = Float.NaN;

    public Pin(String id, String name, PinType type, PinDirection direction, String defaultValue) {
        this.id = id;
        this.name = name;
        this.type = type;
        this.direction = direction;
        this.defaultValue = defaultValue != null ? defaultValue : getDefaultLiteral(type);
    }

    /**
     * Defines an explicit slider min/max/step range for numeric inspector controls.
     */
    public Pin withRange(float min, float max, float step) {
        this.minValue = min;
        this.maxValue = max;
        this.stepValue = step;
        return this;
    }

    public boolean hasExplicitRange() {
        return !Float.isNaN(minValue) && !Float.isNaN(maxValue) && !Float.isNaN(stepValue);
    }

    public float getMinValue() {
        return minValue;
    }

    public float getMaxValue() {
        return maxValue;
    }

    public float getStepValue() {
        return stepValue;
    }

    public static String getDefaultLiteral(PinType type) {
        return switch (type) {
            case FLOAT -> "0.0";
            case INT -> "0";
            case VEC2 -> "vec2(0.0, 0.0)";
            case VEC3 -> "vec3(0.0, 0.0, 0.0)";
            case VEC4, COLOR -> "vec4(1.0, 1.0, 1.0, 1.0)";
            case SAMPLER2D -> "colortex0";
            case BOOLEAN -> "false";
        };
    }

    public String getId() {
        return id;
    }

    public String getName() {
        return name;
    }

    public PinType getType() {
        return type;
    }

    public PinDirection getDirection() {
        return direction;
    }

    public Node getParentNode() {
        return parentNode;
    }

    public void setParentNode(Node parentNode) {
        this.parentNode = parentNode;
    }

    public String getDefaultValue() {
        return defaultValue;
    }

    public void setDefaultValue(String defaultValue) {
        this.defaultValue = defaultValue;
    }

    public boolean isInput() {
        return direction == PinDirection.INPUT;
    }

    public boolean isOutput() {
        return direction == PinDirection.OUTPUT;
    }

    @Override
    public boolean equals(Object o) {
        if (this == o) return true;
        if (o == null || getClass() != o.getClass()) return false;
        Pin pin = (Pin) o;
        return Objects.equals(id, pin.id) && Objects.equals(parentNode != null ? parentNode.getId() : null, pin.parentNode != null ? pin.parentNode.getId() : null);
    }

    @Override
    public int hashCode() {
        return Objects.hash(id, parentNode != null ? parentNode.getId() : null);
    }
}
