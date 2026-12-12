package com.ambiantica.core.graph;

import com.ambiantica.core.compiler.CompilerContext;

import java.util.*;

/**
 * Base abstract class for every visual shader node in Ambiantica.
 */
public abstract class Node {
    private final String id;
    private final String typeId;
    private String title;
    private final NodeCategory category;
    private double x;
    private double y;
    private double width = 195.0;
    private double height = 92.0;
    private boolean muted = false;
    private boolean collapsed = false;

    protected final List<Pin> inputs = new ArrayList<>();
    protected final List<Pin> outputs = new ArrayList<>();
    protected final Map<String, String> properties = new LinkedHashMap<>();

    public Node(String id, String typeId, String title, NodeCategory category) {
        this.id = id;
        this.typeId = typeId;
        this.title = title;
        this.category = category;
    }

    /**
     * Computes the minimum node height required to contain headers and all pins without clipping.
     */
    public double computeAutoHeight() {
        int maxPins = Math.max(inputs.size(), outputs.size());
        return Math.max(88.0, 42.0 + maxPins * 22.0);
    }

    public String getId() {
        return id;
    }

    public String getTypeId() {
        return typeId;
    }

    public String getTitle() {
        return title;
    }

    public void setTitle(String title) {
        this.title = title;
    }

    public NodeCategory getCategory() {
        return category;
    }

    public double getX() {
        return x;
    }

    public void setX(double x) {
        this.x = x;
    }

    public double getY() {
        return y;
    }

    public void setY(double y) {
        this.y = y;
    }

    public double getWidth() {
        return width;
    }

    public void setWidth(double width) {
        this.width = width;
    }

    public double getHeight() {
        return height;
    }

    public void setHeight(double height) {
        this.height = height;
    }

    public boolean isMuted() {
        return muted;
    }

    public void setMuted(boolean muted) {
        this.muted = muted;
    }

    public boolean isCollapsed() {
        return collapsed;
    }

    public void setCollapsed(boolean collapsed) {
        this.collapsed = collapsed;
    }

    /**
     * Effective world width in the node editor (slightly narrower when collapsed).
     */
    public double getDisplayWidth() {
        return collapsed ? 156.0 : width;
    }

    /** Metadata describing an optional inline/inspector enum dropdown on a node. */
    public record SelectorSpec(String inspectorLabel, String undoLabel, String propertyKey, String[] values, String[] labels) {}

    /** Builds a {@link SelectorSpec} from any enum type and display-label mapper. */
    public static <E extends Enum<E>> SelectorSpec enumSelectorSpec(
            String inspectorLabel, String undoLabel, String propertyKey,
            E[] enumValues, java.util.function.Function<E, String> labelMapper) {
        String[] vals = new String[enumValues.length];
        String[] labs = new String[enumValues.length];
        for (int i = 0; i < enumValues.length; i++) {
            vals[i] = enumValues[i].name();
            labs[i] = labelMapper.apply(enumValues[i]);
        }
        return new SelectorSpec(inspectorLabel, undoLabel, propertyKey, vals, labs);
    }

    /** Returns inline/inspector dropdown metadata if this node exposes a discrete mode/operator selector. */
    public SelectorSpec getSelectorSpec() {
        return null;
    }

    /** Optional secondary dropdown selector in the Properties Inspector (e.g. target surface scope). */
    public SelectorSpec getSecondarySelectorSpec() {
        return null;
    }

    /** Optional additional dropdown selectors rendered in the Properties Inspector below the primary selector. */
    public List<SelectorSpec> getExtraSelectorSpecs() {
        SelectorSpec sec = getSecondarySelectorSpec();
        return sec != null ? List.of(sec) : List.of();
    }

    /**
     * Effective world height accounting for collapsed header mode and inline Blender controls.
     */
    public double getDisplayHeight() {
        int maxPins = Math.max(inputs.size(), outputs.size());
        if (collapsed) {
            if (maxPins <= 1) {
                return 28.0;
            }
            return 30.0 + maxPins * 14.0;
        }
        double basePinsH = 36.0 + maxPins * 22.0;
        double inlineExtra = switch (typeId) {
            case "const_color" -> 64.0;
            case "const_float" -> 28.0;
            default -> getSelectorSpec() != null ? 28.0 : 0.0;
        };
        return Math.max(height, basePinsH + inlineExtra);
    }

    public double getPinLocalY(Pin pin) {
        List<Pin> side = pin.isInput() ? inputs : outputs;
        int idx = side.indexOf(pin);
        if (idx < 0) idx = 0;
        if (collapsed) {
            int maxPins = Math.max(inputs.size(), outputs.size());
            if (side.size() <= 1) {
                return maxPins <= 1 ? getDisplayHeight() * 0.5 : 24.0 + (getDisplayHeight() - 24.0) * 0.5;
            }
            return 36.0 + idx * 14.0;
        }
        return 35.0 + idx * 22.0;
    }

    public List<Pin> getInputs() {
        return Collections.unmodifiableList(inputs);
    }

    public List<Pin> getOutputs() {
        return Collections.unmodifiableList(outputs);
    }

    public Map<String, String> getProperties() {
        return properties;
    }

    public Pin addInput(String pinId, String name, PinType type, String defaultValue) {
        Pin pin = new Pin(pinId, name, type, PinDirection.INPUT, defaultValue);
        pin.setParentNode(this);
        inputs.add(pin);
        this.height = computeAutoHeight();
        return pin;
    }

    public Pin addOutput(String pinId, String name, PinType type) {
        Pin pin = new Pin(pinId, name, type, PinDirection.OUTPUT, null);
        pin.setParentNode(this);
        outputs.add(pin);
        this.height = computeAutoHeight();
        return pin;
    }

    public Pin getInputPin(String pinId) {
        for (Pin pin : inputs) {
            if (pin.getId().equals(pinId)) return pin;
        }
        return null;
    }

    public Pin getOutputPin(String pinId) {
        for (Pin pin : outputs) {
            if (pin.getId().equals(pinId)) return pin;
        }
        return null;
    }

    public String getProperty(String key, String defaultValue) {
        return properties.getOrDefault(key, defaultValue);
    }

    public void setProperty(String key, String value) {
        properties.put(key, value);
    }

    /**
     * Returns true if this node performs multi-pixel spatial UV sampling (e.g. Bloom, DoF blur, Pixelate)
     * and therefore requires upstream color modifications to be finalized into a prior Iris pass.
     */
    public boolean requiresIsolatedPass() {
        return false;
    }

    /**
     * Called during GLSL compilation to emit functions, variables, and expressions.
     */
    public abstract void compile(CompilerContext ctx);

    /**
     * Creates a fresh instance with a new ID for node cloning or instantiation from registry.
     */
    public abstract Node cloneNode(String newId);
}
