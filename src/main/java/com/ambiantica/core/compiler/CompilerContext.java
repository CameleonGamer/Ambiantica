package com.ambiantica.core.compiler;

import com.ambiantica.core.graph.Connection;
import com.ambiantica.core.graph.Node;
import com.ambiantica.core.graph.Pin;

import java.util.*;

/**
 * Context maintaining GLSL variables, expressions, uniforms, pipeline features,
 * and cross-pass routing during compilation.
 */
public class CompilerContext {
    private final Map<String, String> pinExpressions = new HashMap<>();
    private final List<String> statements = new ArrayList<>();
    private final Set<String> requiredUniforms = new LinkedHashSet<>();
    private final Set<String> requiredFunctions = new LinkedHashSet<>();
    private final Set<String> requiredConstants = new LinkedHashSet<>();
    private final Set<ShaderFeature> requiredFeatures = EnumSet.noneOf(ShaderFeature.class);
    private final Map<String, String> worldSettings = new LinkedHashMap<>();
    private final Map<String, String> exposedOptions = new LinkedHashMap<>();
    private final Map<String, String> exposedOptionDefines = new LinkedHashMap<>();
    private final Set<String> sliderOptionMacros = new LinkedHashSet<>();
    private final Map<String, String> customFloatUniforms = new LinkedHashMap<>();
    private final List<String> errors = new ArrayList<>();
    private final List<String> warnings = new ArrayList<>();
    private final Map<String, Node> nodeMap = new HashMap<>();
    private final Map<String, List<Connection>> incomingConnections = new HashMap<>();

    public CompilerContext(Collection<Node> nodes, Collection<Connection> connections) {
        for (Node node : nodes) {
            nodeMap.put(node.getId(), node);
        }
        for (Connection c : connections) {
            incomingConnections.computeIfAbsent(c.getToNodeId() + ":" + c.getToPinId(), k -> new ArrayList<>()).add(c);
        }
    }

    /**
     * Clears per-pass GLSL statement/uniform/function buffers before compiling the next composite pass,
     * while preserving accumulated pin expressions (including remapped cross-pass buffer reads).
     */
    public void beginPass() {
        statements.clear();
        requiredUniforms.clear();
        requiredFunctions.clear();
        requiredConstants.clear();
    }

    public void requireFeature(ShaderFeature feature) {
        requiredFeatures.add(feature);
    }

    public boolean hasFeature(ShaderFeature feature) {
        return requiredFeatures.contains(feature);
    }

    /** True when at least one active feature generates custom G-Buffers writing colortex1/colortex2. */
    public boolean hasWorldGbuffers() {
        return hasFeature(ShaderFeature.GBUFFERS_TERRAIN)
                || hasFeature(ShaderFeature.GBUFFERS_WATER)
                || hasFeature(ShaderFeature.WAVING_FOLIAGE)
                || hasFeature(ShaderFeature.PBR_TEXTURES)
                || hasFeature(ShaderFeature.PBR_POM)
                || hasFeature(ShaderFeature.SHADOW_MAP)
                || hasFeature(ShaderFeature.WORLD_CURVATURE);
    }

    public Set<ShaderFeature> getRequiredFeatures() {
        return Collections.unmodifiableSet(requiredFeatures);
    }

    public void setWorldSetting(String key, String value) {
        worldSettings.put(key, value);
    }

    public String getWorldSetting(String key, String defaultValue) {
        return worldSettings.getOrDefault(key, defaultValue);
    }

    public void addStatement(String statement) {
        statements.add(statement);
    }

    public List<String> getStatements() {
        return Collections.unmodifiableList(statements);
    }

    public void requireUniform(String uniformDeclaration) {
        requiredUniforms.add(uniformDeclaration);
    }

    public Set<String> getRequiredUniforms() {
        return Collections.unmodifiableSet(requiredUniforms);
    }

    public void requireConstant(String constDeclaration) {
        requiredConstants.add(constDeclaration);
    }

    public Set<String> getRequiredConstants() {
        return Collections.unmodifiableSet(requiredConstants);
    }

    public void registerExposedOption(String macroName, String displayLabel, String defineLine) {
        registerExposedOption(macroName, displayLabel, defineLine, false);
    }

    public void registerExposedOption(String macroName, String displayLabel, String defineLine, boolean asSlider) {
        exposedOptions.put(macroName, displayLabel);
        exposedOptionDefines.put(macroName, defineLine);
        if (asSlider) {
            sliderOptionMacros.add(macroName);
        }
    }

    public Map<String, String> getExposedOptions() {
        return Collections.unmodifiableMap(exposedOptions);
    }

    public Collection<String> getExposedOptionDefines() {
        return Collections.unmodifiableCollection(exposedOptionDefines.values());
    }

    public Set<String> getSliderOptionMacros() {
        return Collections.unmodifiableSet(sliderOptionMacros);
    }

    /**
     * Registers an Iris {@code shaders.properties} custom float uniform ({@code uniform.float.<name>=<expr>})
     * and declares {@code uniform float <name>;} in the current pass.
     */
    public void registerCustomFloatUniform(String uniformName, String irisExpression) {
        customFloatUniforms.put(uniformName, irisExpression);
        requireUniform("uniform float " + uniformName + ";");
    }

    public Map<String, String> getCustomFloatUniforms() {
        return Collections.unmodifiableMap(customFloatUniforms);
    }

    public void requireFunction(String functionCode) {
        requiredFunctions.add(functionCode);
    }

    public Set<String> getRequiredFunctions() {
        return Collections.unmodifiableSet(requiredFunctions);
    }

    public void setPinExpression(String nodeId, String pinId, String expression) {
        pinExpressions.put(nodeId + ":" + pinId, expression);
    }

    public String getPinExpression(String nodeId, String pinId) {
        return pinExpressions.get(nodeId + ":" + pinId);
    }

    /**
     * Retrieves the GLSL expression feeding into the specified input pin.
     * If connected, evaluates the source output pin (with automatic type casting if needed).
     * If not connected, uses the pin's literal default value.
     */
    public String getInputExpression(Node targetNode, String inputPinId) {
        Pin inputPin = targetNode.getInputPin(inputPinId);
        if (inputPin == null) {
            addError("Input pin not found: " + inputPinId + " on node " + targetNode.getId());
            return "0.0";
        }

        String key = targetNode.getId() + ":" + inputPinId;
        List<Connection> conns = incomingConnections.get(key);
        if (conns != null && !conns.isEmpty()) {
            Connection conn = conns.get(0);
            String sourceExpr = pinExpressions.get(conn.getFromNodeId() + ":" + conn.getFromPinId());
            if (sourceExpr == null) {
                sourceExpr = Pin.getDefaultLiteral(inputPin.getType());
            }
            Node sourceNode = nodeMap.get(conn.getFromNodeId());
            if (sourceNode != null) {
                Pin sourcePin = sourceNode.getOutputPin(conn.getFromPinId());
                if (sourcePin != null) {
                    return sourcePin.getType().castTo(inputPin.getType(), sourceExpr);
                }
            }
            return sourceExpr;
        }

        String def = inputPin.getDefaultValue();
        return def != null ? def : Pin.getDefaultLiteral(inputPin.getType());
    }

    public Connection getIncomingConnection(String nodeId, String pinId) {
        List<Connection> conns = incomingConnections.get(nodeId + ":" + pinId);
        return (conns != null && !conns.isEmpty()) ? conns.get(0) : null;
    }

    /**
     * Resolves a compile-time constant float for G-Buffer/world-stage parameters,
     * supporting both unlinked pin defaults and connected FloatConstantNode sources.
     */
    public Float resolveConstantFloat(Node targetNode, String inputPinId) {
        Pin inputPin = targetNode.getInputPin(inputPinId);
        if (inputPin == null) return null;

        Connection conn = getIncomingConnection(targetNode.getId(), inputPinId);
        String raw = null;
        if (conn == null) {
            raw = inputPin.getDefaultValue();
        } else {
            Node src = nodeMap.get(conn.getFromNodeId());
            if (src != null && !src.isMuted() && "const_float".equals(src.getTypeId())) {
                raw = src.getProperty("value", "1.0");
            }
        }
        if (raw == null) return null;
        try {
            return Float.parseFloat(raw.trim());
        } catch (NumberFormatException e) {
            return null;
        }
    }

    /**
     * Resolves a compile-time constant vec4 expression for G-Buffer shaders,
     * supporting unlinked pin defaults and connected ColorConstantNode sources.
     */
    public String resolveConstantVec4(Node targetNode, String inputPinId) {
        Pin inputPin = targetNode.getInputPin(inputPinId);
        if (inputPin == null) return null;

        Connection conn = getIncomingConnection(targetNode.getId(), inputPinId);
        if (conn == null) {
            return inputPin.getDefaultValue();
        }
        Node src = nodeMap.get(conn.getFromNodeId());
        if (src != null && !src.isMuted() && "const_color".equals(src.getTypeId())) {
            String r = src.getProperty("r", "1.0");
            String g = src.getProperty("g", "1.0");
            String b = src.getProperty("b", "1.0");
            String a = src.getProperty("a", "1.0");
            return "vec4(" + r + ", " + g + ", " + b + ", " + a + ")";
        }
        return null;
    }

    public void addError(String message) {
        errors.add(message);
    }

    public void addWarning(String message) {
        warnings.add(message);
    }

    public List<String> getErrors() {
        return errors;
    }

    public List<String> getWarnings() {
        return warnings;
    }

    public boolean hasErrors() {
        return !errors.isEmpty();
    }
}
