// Modified by AI (Claude) for Ambiantica bug fixes. Original source: https://github.com/CameleonGamer/Ambiantica
package com.ambiantica.core.compiler;

import com.ambiantica.core.graph.*;
import com.ambiantica.nodes.impl.TextureInputNode;

import java.util.*;

/**
 * Compiles an Ambiantica NodeGraph into a complete, multi-pass standard Iris shaderpack.
 * Automatically prunes disconnected nodes, splits spatial post-process chains across
 * composite passes (composite -> composite1 -> ... -> final), and emits 3D G-Buffer / Shadow
 * passes when world nodes are active.
 */
public class ShaderCompiler {

    public static class CompilationResult {
        private final boolean success;
        private final ShaderPack shaderPack;
        private final List<String> errors;
        private final List<String> warnings;
        private final String generatedGlsl;

        public CompilationResult(boolean success, ShaderPack shaderPack, List<String> errors, List<String> warnings, String generatedGlsl) {
            this.success = success;
            this.shaderPack = shaderPack;
            this.errors = errors;
            this.warnings = warnings;
            this.generatedGlsl = generatedGlsl;
        }

        public boolean isSuccess() {
            return success;
        }

        public ShaderPack getShaderPack() {
            return shaderPack;
        }

        public List<String> getErrors() {
            return errors;
        }

        public List<String> getWarnings() {
            return warnings;
        }

        public String getGeneratedGlsl() {
            return generatedGlsl;
        }
    }

    public CompilationResult compile(NodeGraph graph, String shaderpackName) {
        return compile(graph, shaderpackName, null);
    }

    /**
     * Compiles the graph into an Iris ShaderPack. If previewNodeId is non-null (used by
     * Ctrl+Shift+Click isolate preview), compilation treats that node's primary color/output
     * as the Master Output directly.
     */
    public CompilationResult compile(NodeGraph graph, String shaderpackName, String previewNodeId) {
        CompilerContext ctx = new CompilerContext(graph.getNodes(), graph.getConnections());

        // 1. Cycle Check via topological sort
        List<Node> sortedNodes;
        try {
            sortedNodes = graph.topologicalSort();
        } catch (IllegalStateException e) {
            ctx.addError("Error: Shader graph contains cyclic connections! " + e.getMessage());
            return new CompilationResult(false, null, ctx.getErrors(), ctx.getWarnings(), null);
        }

        // 2. Identify Target Output Node (or Preview Node if isolating)
        Node outputNode = null;
        if (previewNodeId != null) {
            outputNode = graph.getNode(previewNodeId);
        }
        if (outputNode == null && graph.getMasterOutputNodeId() != null) {
            outputNode = graph.getNode(graph.getMasterOutputNodeId());
        }
        if (outputNode == null) {
            for (Node n : sortedNodes) {
                if (n.getCategory() == NodeCategory.OUTPUT) {
                    outputNode = n;
                    break;
                }
            }
        }
        if (outputNode == null) {
            ctx.addError("Error: No Master Output Node found in graph. Please add an Output Node.");
            return new CompilationResult(false, null, ctx.getErrors(), ctx.getWarnings(), null);
        }

        // 3. Reachability Pruning: only keep nodes feeding outputNode
        Set<String> reachableIds = collectReachableNodes(graph, outputNode.getId());
        List<Node> activeNodes = new ArrayList<>();
        for (Node n : sortedNodes) {
            if (reachableIds.contains(n.getId())) {
                activeNodes.add(n);
            }
        }

        // 4. Partition activeNodes into composite passes whenever a spatial sampling node
        //    depends on modified upstream color in the current pass.
        List<List<Node>> passes = new ArrayList<>();
        Map<String, Integer> nodePassMap = new HashMap<>();
        List<String> passPrimaryHandoffPin = new ArrayList<>(); // nodeId:pinId feeding next pass's colortex0

        passes.add(new ArrayList<>());
        int currentPass = 0;

        for (Node node : activeNodes) {
            if (!node.isMuted() && node.requiresIsolatedPass()) {
                Connection primaryColorConn = findPrimaryColorConnection(ctx, node);
                if (primaryColorConn != null) {
                    Integer srcPass = nodePassMap.get(primaryColorConn.getFromNodeId());
                    Node srcNode = graph.getNode(primaryColorConn.getFromNodeId());
                    boolean isUntouchedRawTexture = isUntouchedRawTexture(ctx, srcNode);
                    if (srcPass != null && srcPass == currentPass && !isUntouchedRawTexture) {
                        // Commit primary handoff for currentPass before splitting
                        passPrimaryHandoffPin.add(primaryColorConn.getFromNodeId() + ":" + primaryColorConn.getFromPinId());
                        currentPass++;
                        passes.add(new ArrayList<>());
                    }
                }
            }
            passes.get(currentPass).add(node);
            nodePassMap.put(node.getId(), currentPass);
        }

        // 5. Discover cross-pass auxiliary pin dependencies (edges spanning pass p -> pass q where p < q)
        Map<Integer, List<CrossPassOutput>> auxOutputsByPass = new HashMap<>();
        int nextAuxSlot = 3; // colortex3, colortex4, colortex5, colortex6 (0=scene, 1=material/lm, 2=normals)
        Map<String, AuxBinding> crossPassPinBindings = new HashMap<>();

        // Identify pins consumed at >= pFrom + 2 so they aren't lost when pass pFrom + 1 overwrites colortex0
        Set<String> pinsNeededBeyondNextPass = new HashSet<>();
        for (Connection c : graph.getConnections()) {
            Integer pFrom = nodePassMap.get(c.getFromNodeId());
            Integer pTo = nodePassMap.get(c.getToNodeId());
            if (pFrom != null && pTo != null && pTo > pFrom + 1) {
                pinsNeededBeyondNextPass.add(c.getFromNodeId() + ":" + c.getFromPinId());
            }
        }

        for (Connection c : graph.getConnections()) {
            Integer pFrom = nodePassMap.get(c.getFromNodeId());
            Integer pTo = nodePassMap.get(c.getToNodeId());
            if (pFrom == null || pTo == null || pFrom >= pTo) continue;

            String pinKey = c.getFromNodeId() + ":" + c.getFromPinId();
            if (pFrom < passPrimaryHandoffPin.size()
                    && pinKey.equals(passPrimaryHandoffPin.get(pFrom))
                    && !pinsNeededBeyondNextPass.contains(pinKey)) {
                // Only consumed in the immediate next pass via main colortex0 -> baseColor
                continue;
            }
            if (!crossPassPinBindings.containsKey(pinKey)) {
                int slot = nextAuxSlot++;
                if (slot > 6) {
                    ctx.addWarning("Too many simultaneous cross-pass branches (limit 4 auxiliary buffers); sharing colortex6.");
                    slot = 6;
                }
                Node fromNode = graph.getNode(c.getFromNodeId());
                Pin fromPin = fromNode != null ? fromNode.getOutputPin(c.getFromPinId()) : null;
                PinType pinType = fromPin != null ? fromPin.getType() : PinType.COLOR;
                String sampler = "colortex" + slot;
                crossPassPinBindings.put(pinKey, new AuxBinding(c.getFromNodeId(), c.getFromPinId(), sampler, pinType));
                auxOutputsByPass.computeIfAbsent(pFrom, k -> new ArrayList<>())
                        .add(new CrossPassOutput(c.getFromNodeId(), c.getFromPinId(), slot, pinType));
            }
        }

        // 6. Compile each composite pass into shaders/composite[N].fsh
        ShaderPack pack = new ShaderPack(shaderpackName);
        String vshContent = """
                /* Generated by Ambiantica Shader Studio */
                #version 330 compatibility

                varying vec4 texcoord;

                void main() {
                    gl_Position = ftransform();
                    texcoord = gl_MultiTexCoord0;
                }
                """;

        String primaryCombinedGlsl = "";
        for (int p = 0; p < passes.size(); p++) {
            ctx.beginPass();

            // Bind cross-pass reads from earlier passes into current pass expressions
            if (p > 0) {
                for (AuxBinding b : crossPassPinBindings.values()) {
                    Integer prodPass = nodePassMap.get(b.fromNodeId);
                    if (prodPass != null && prodPass < p) {
                        ctx.requireUniform("uniform sampler2D " + b.sampler + ";");
                        ctx.setPinExpression(b.fromNodeId, b.fromPinId, buildUnpackExpr(b.sampler, b.type));
                    }
                }
                // Bind immediate prior pass primary handoff last so pass p uses colortex0 directly
                String prevMainPin = passPrimaryHandoffPin.get(p - 1);
                String[] parts = prevMainPin.split(":", 2);
                ctx.setPinExpression(parts[0], parts[1], "baseColor");
            }

            for (Node node : passes.get(p)) {
                if (node.isMuted()) {
                    compileMutedPassthrough(ctx, node);
                } else {
                    node.compile(ctx);
                }
            }

            if (ctx.hasErrors()) {
                return new CompilationResult(false, null, ctx.getErrors(), ctx.getWarnings(), null);
            }

            // Determine primary output of this pass
            String primaryOutExpr;
            if (p == passes.size() - 1) {
                primaryOutExpr = resolveFinalOutputExpr(ctx, outputNode);
            } else {
                String[] parts = passPrimaryHandoffPin.get(p).split(":", 2);
                String resolved = ctx.getPinExpression(parts[0], parts[1]);
                primaryOutExpr = resolved != null && !resolved.isBlank() ? resolved : "baseColor";
            }

            List<CrossPassOutput> auxOuts = auxOutputsByPass.getOrDefault(p, Collections.emptyList());
            String fshContent = buildCompositeFragmentShader(shaderpackName, p, passes.size(), ctx, primaryOutExpr, auxOuts);
            if (p == 0) {
                primaryCombinedGlsl = fshContent;
            } else {
                primaryCombinedGlsl += "\n// ================= PASS " + p + " (composite" + p + ".fsh) =================\n" + fshContent;
            }

            String suffix = p == 0 ? "" : String.valueOf(p);
            pack.addFile("shaders/composite" + suffix + ".vsh", vshContent);
            pack.addFile("shaders/composite" + suffix + ".fsh", fshContent);
        }

        // 7. Generate final pass & world shaders if active
        String finalFshContent = """
                /* Generated by Ambiantica Shader Studio */
                #version 330 compatibility

                /* DRAWBUFFERS:0 */

                uniform sampler2D colortex0;
                varying vec4 texcoord;

                void main() {
                    gl_FragData[0] = texture2D(colortex0, texcoord.st);
                }
                """;
        pack.addFile("shaders/final.vsh", vshContent);
        pack.addFile("shaders/final.fsh", finalFshContent);

        WorldShaderGenerator.populateWorldFiles(pack, ctx);
        pack.addFile("shaders/shaders.properties", generateShadersProperties(ctx));
        if (!ctx.getExposedOptions().isEmpty()) {
            String langFile = generateIrisOptionsLang(ctx);
            pack.addFile("shaders/lang/en_us.lang", langFile);
            pack.addFile("shaders/lang/fr_fr.lang", langFile);
        }

        return new CompilationResult(true, pack, ctx.getErrors(), ctx.getWarnings(), primaryCombinedGlsl);
    }

    private Set<String> collectReachableNodes(NodeGraph graph, String targetNodeId) {
        Set<String> visited = new HashSet<>();
        Deque<String> stack = new ArrayDeque<>();
        stack.push(targetNodeId);
        while (!stack.isEmpty()) {
            String cur = stack.pop();
            if (!visited.add(cur)) continue;
            for (Connection c : graph.getConnections()) {
                if (c.getToNodeId().equals(cur)) {
                    stack.push(c.getFromNodeId());
                }
            }
        }
        return visited;
    }

    private Connection findPrimaryColorConnection(CompilerContext ctx, Node node) {
        Connection c = ctx.getIncomingConnection(node.getId(), "color");
        if (c == null) c = ctx.getIncomingConnection(node.getId(), "baseColor");
        if (c == null && !node.getInputs().isEmpty()) {
            for (Pin pin : node.getInputs()) {
                if (pin.getType() == PinType.COLOR || pin.getType() == PinType.VEC4) {
                    c = ctx.getIncomingConnection(node.getId(), pin.getId());
                    if (c != null) break;
                }
            }
        }
        return c;
    }

    private boolean isUntouchedRawTexture(CompilerContext ctx, Node node) {
        if (!(node instanceof TextureInputNode)) return false;
        String sampler = node.getProperty("sampler", "colortex0");
        return "colortex0".equals(sampler) && ctx.getIncomingConnection(node.getId(), "uv") == null;
    }

    private void compileMutedPassthrough(CompilerContext ctx, Node node) {
        Pin inColor = node.getInputPin("color");
        if (inColor == null) inColor = node.getInputPin("baseColor");
        if (inColor == null) inColor = node.getInputPin("base");
        if (inColor == null) inColor = node.getInputPin("falseColor");
        if (inColor == null && !node.getInputs().isEmpty()) inColor = node.getInputs().get(0);

        String passExpr = inColor != null ? ctx.getInputExpression(node, inColor.getId()) : "baseColor";
        for (Pin out : node.getOutputs()) {
            if (inColor != null && inColor.getType().canConnectTo(out.getType())) {
                ctx.setPinExpression(node.getId(), out.getId(), inColor.getType().castTo(out.getType(), passExpr));
            } else {
                ctx.setPinExpression(node.getId(), out.getId(), Pin.getDefaultLiteral(out.getType()));
            }
        }
    }

    private String resolveFinalOutputExpr(CompilerContext ctx, Node outputNode) {
        if (outputNode.getCategory() == NodeCategory.OUTPUT) {
            String expr = ctx.getInputExpression(outputNode, "color");
            return (expr != null && !expr.isBlank()) ? expr : "baseColor";
        }
        // Previewing an intermediate node (Ctrl+Shift+Click)
        if (!outputNode.getOutputs().isEmpty()) {
            Pin outPin = outputNode.getOutputs().get(0);
            String expr = ctx.getPinExpression(outputNode.getId(), outPin.getId());
            if (expr != null && !expr.isBlank()) {
                return outPin.getType().castTo(PinType.COLOR, expr);
            }
        }
        return "baseColor";
    }

    private String buildCompositeFragmentShader(String shaderpackName, int passIdx, int totalPasses, CompilerContext ctx,
                                                String primaryOutExpr, List<CrossPassOutput> auxOuts) {
        StringBuilder fsh = new StringBuilder();
        fsh.append("/*\n");
        fsh.append(" * Generated by Ambiantica Shader Studio for Iris / Minecraft\n");
        fsh.append(" * Shader: ").append(shaderpackName).append(" (Pass ").append(passIdx + 1).append("/").append(totalPasses).append(")\n");
        fsh.append(" */\n\n");
        fsh.append("#version 330 compatibility\n\n");

        // Build DRAWBUFFERS directive: always 0 first, plus any auxiliary colortex3..6 slots
        StringBuilder drawBufs = new StringBuilder("0");
        for (CrossPassOutput aux : auxOuts) {
            drawBufs.append(aux.colortexIndex);
        }
        fsh.append("/* DRAWBUFFERS:").append(drawBufs).append(" */\n\n");

        if (ctx.hasWorldGbuffers()) {
            // Iris defaults colortex1's clearColor to (1,1,1,1), which leaks false torchLight onto sky/clouds unless cleared to 0
            fsh.append("const bool colortex1Clear = true;\n");
            fsh.append("const vec4 colortex1ClearColor = vec4(0.0, 0.0, 0.0, 0.0);\n");
            fsh.append("const bool colortex2Clear = true;\n");
            fsh.append("const vec4 colortex2ClearColor = vec4(0.5, 1.0, 0.5, 1.0);\n");
        }
        if (ctx.hasFeature(ShaderFeature.PBR_TEXTURES)) {
            fsh.append("const bool colortex7Clear = true;\n");
            fsh.append("const vec4 colortex7ClearColor = vec4(0.0, 0.0, 0.0, 0.0);\n");
        }
        if (passIdx == 0) {
            String sunRot = ctx.getWorldSetting("sunPathRotation", null);
            if (sunRot != null && !sunRot.isBlank()) {
                fsh.append("const float sunPathRotation = ").append(sunRot).append(";\n");
            }
        }
        if (ctx.hasFeature(ShaderFeature.SHADOW_MAP)) {
            fsh.append("const int shadowMapResolution = 3072;\n");
            fsh.append("const float shadowDistance = 256.0;\n");
            // Iris' default depth range (-100..156) clips casters/receivers far away along the light direction
            fsh.append("const float shadowNearPlane = -300.0;\n");
            fsh.append("const float shadowFarPlane = 300.0;\n");
        }
        for (String c : ctx.getRequiredConstants()) {
            fsh.append(c).append("\n");
        }
        for (String optDef : ctx.getExposedOptionDefines()) {
            fsh.append(optDef).append("\n");
        }
        if (ctx.hasWorldGbuffers() || ctx.hasFeature(ShaderFeature.PBR_TEXTURES)
                || !ctx.getRequiredConstants().isEmpty() || !ctx.getExposedOptionDefines().isEmpty()) {
            fsh.append("\n");
        }

        // Standard Iris Uniforms
        fsh.append("// --- Iris / Minecraft Standard Uniforms ---\n");
        fsh.append("uniform sampler2D colortex0;\n");
        if (ctx.hasWorldGbuffers()) {
            fsh.append("uniform sampler2D colortex1;\n");
            fsh.append("uniform sampler2D colortex2;\n");
        }
        if (ctx.hasFeature(ShaderFeature.PBR_TEXTURES)) {
            fsh.append("uniform sampler2D colortex7;\n");
        }
        fsh.append("uniform sampler2D depthtex0;\n");
        fsh.append("uniform float viewWidth;\n");
        fsh.append("uniform float viewHeight;\n");
        fsh.append("uniform float aspectRatio;\n");
        fsh.append("uniform float near;\n");
        fsh.append("uniform float far;\n");
        fsh.append("uniform float frameTimeCounter;\n");
        fsh.append("uniform int worldTime;\n");
        fsh.append("uniform vec3 sunPosition;\n");
        fsh.append("uniform vec3 moonPosition;\n");
        fsh.append("uniform vec3 upPosition;\n");
        fsh.append("uniform vec3 cameraPosition;\n");
        fsh.append("uniform float rainStrength;\n");
        fsh.append("uniform mat4 gbufferProjection;\n");
        fsh.append("uniform mat4 gbufferProjectionInverse;\n");
        fsh.append("uniform mat4 gbufferModelView;\n");
        fsh.append("uniform mat4 gbufferModelViewInverse;\n");

        for (String uniform : ctx.getRequiredUniforms()) {
            if (!isStandardUniformAlreadyDeclared(uniform, ctx)) {
                fsh.append(uniform).append("\n");
            }
        }
        fsh.append("\n");
        fsh.append("varying vec4 texcoord;\n\n");

        if (!ctx.getRequiredFunctions().isEmpty()) {
            fsh.append("// --- Helper Functions ---\n");
            for (String func : ctx.getRequiredFunctions()) {
                fsh.append(func).append("\n\n");
            }
        }

        fsh.append("void main() {\n");
        fsh.append("    vec2 uv = texcoord.st;\n");
        fsh.append("    vec4 baseColor = texture2D(colortex0, uv);\n");
        fsh.append("    float rawDepth = texture2D(depthtex0, uv).r;\n\n");

        fsh.append("    // --- Node Evaluations ---\n");
        for (String stmt : ctx.getStatements()) {
            fsh.append("    ").append(stmt).append("\n");
        }

        fsh.append("\n    // --- Pass Output ---\n");
        fsh.append("    gl_FragData[0] = ").append(primaryOutExpr).append(";\n");
        for (int i = 0; i < auxOuts.size(); i++) {
            CrossPassOutput aux = auxOuts.get(i);
            String expr = ctx.getPinExpression(aux.fromNodeId, aux.fromPinId);
            if (expr == null) expr = Pin.getDefaultLiteral(aux.type);
            fsh.append("    gl_FragData[").append(i + 1).append("] = ").append(buildPackExpr(expr, aux.type)).append(";\n");
        }
        fsh.append("}\n");
        return fsh.toString();
    }

    private boolean isStandardUniformAlreadyDeclared(String decl, CompilerContext ctx) {
        if (decl.contains("colortex0;") || decl.contains("depthtex0;")) return true;
        if (ctx.hasWorldGbuffers() && (decl.contains("colortex1;") || decl.contains("colortex2;"))) {
            return true;
        }
        if (ctx.hasFeature(ShaderFeature.PBR_TEXTURES) && decl.contains("colortex7;")) {
            return true;
        }
        return false;
    }

    private String buildPackExpr(String expr, PinType type) {
        return switch (type) {
            case FLOAT -> "vec4(" + expr + ", 0.0, 0.0, 1.0)";
            case INT -> "vec4(float(" + expr + "), 0.0, 0.0, 1.0)";
            case BOOLEAN -> "vec4((" + expr + ") ? 1.0 : 0.0, 0.0, 0.0, 1.0)";
            case VEC2 -> "vec4(" + expr + ", 0.0, 1.0)";
            case VEC3 -> "vec4(" + expr + ", 1.0)";
            default -> expr;
        };
    }

    private String buildUnpackExpr(String sampler, PinType type) {
        return switch (type) {
            case FLOAT -> "texture2D(" + sampler + ", uv).r";
            case INT -> "int(texture2D(" + sampler + ", uv).r)";
            case BOOLEAN -> "(texture2D(" + sampler + ", uv).r > 0.5)";
            case VEC2 -> "texture2D(" + sampler + ", uv).rg";
            case VEC3 -> "texture2D(" + sampler + ", uv).rgb";
            default -> "texture2D(" + sampler + ", uv)";
        };
    }

    private String generateShadersProperties(CompilerContext ctx) {
        StringBuilder sb = new StringBuilder();
        sb.append("# Ambiantica Shaderpack Configuration\n");
        sb.append("# Built for Iris Shaders & OptiFine\n");
        if (ctx.hasWorldGbuffers()) {
            sb.append("colortex1.clear=true\n");
            sb.append("colortex2.clear=true\n");
        }
        if (ctx.hasFeature(ShaderFeature.PBR_TEXTURES)) {
            sb.append("colortex7.clear=true\n");
            // colortex7 alpha holds emission, not opacity: alpha blending would drop translucent surfaces' material.
            // colortex8 keeps blending so emitters seen through water or glass still cast light.
            for (String program : List.of("gbuffers_water", "gbuffers_entities", "gbuffers_hand", "gbuffers_hand_water")) {
                sb.append("blend.").append(program).append(".colortex7=off\n");
            }
        }
        if (ctx.hasFeature(ShaderFeature.CUSTOM_SUN)) {
            sb.append("sun=false\n");
        }
        if (ctx.hasFeature(ShaderFeature.CUSTOM_MOON)) {
            sb.append("moon=false\n");
        }
        if (ctx.hasFeature(ShaderFeature.NO_VANILLA_CLOUDS)) {
            sb.append("clouds=off\n");
        }
        for (Map.Entry<String, String> custom : ctx.getCustomFloatUniforms().entrySet()) {
            sb.append("uniform.float.").append(custom.getKey()).append("=").append(custom.getValue()).append("\n");
        }
        if (!ctx.getExposedOptions().isEmpty()) {
            sb.append("screen=");
            boolean first = true;
            for (String macro : ctx.getExposedOptions().keySet()) {
                if (!first) sb.append(" ");
                sb.append(macro);
                first = false;
            }
            sb.append("\nscreen.columns=2\n");
            if (!ctx.getSliderOptionMacros().isEmpty()) {
                sb.append("sliders=");
                boolean firstSlider = true;
                for (String macro : ctx.getSliderOptionMacros()) {
                    if (!firstSlider) sb.append(" ");
                    sb.append(macro);
                    firstSlider = false;
                }
                sb.append("\n");
            }
        }
        return sb.toString();
    }

    private String generateIrisOptionsLang(CompilerContext ctx) {
        StringBuilder sb = new StringBuilder();
        for (Map.Entry<String, String> entry : ctx.getExposedOptions().entrySet()) {
            sb.append("option.").append(entry.getKey()).append("=").append(entry.getValue()).append("\n");
        }
        return sb.toString();
    }

    private record CrossPassOutput(String fromNodeId, String fromPinId, int colortexIndex, PinType type) {}
    private record AuxBinding(String fromNodeId, String fromPinId, String sampler, PinType type) {}
}
