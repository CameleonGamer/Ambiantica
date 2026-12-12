package com.ambiantica.nodes.impl;

import com.ambiantica.core.compiler.CompilerContext;
import com.ambiantica.core.compiler.ShaderFeature;
import com.ambiantica.core.graph.Node;
import com.ambiantica.core.graph.NodeCategory;
import com.ambiantica.core.graph.PinType;

/**
 * Enables LabPBR resource-pack reading (normals + specular maps + tangent-space normal mapping)
 * with optional procedural luminance-bump fallback when no PBR resource pack is installed.
 */
public class PBRTextureReaderNode extends Node {

    public enum Mode {
        HYBRID("LabPBR + Auto Fallback", 0),
        LABPBR_ONLY("LabPBR Pack Only", 1),
        PROCEDURAL_AUTO("Auto Relief Only", 2);

        private final String label;
        private final int code;

        Mode(String label, int code) {
            this.label = label;
            this.code = code;
        }

        public String getLabel() { return label; }
        public int getCode() { return code; }
    }

    private static final SelectorSpec SPEC = buildSpec();

    private static SelectorSpec buildSpec() {
        Mode[] m = Mode.values();
        String[] vals = new String[m.length], labs = new String[m.length];
        for (int i = 0; i < m.length; i++) {
            vals[i] = m[i].name();
            labs[i] = m[i].getLabel();
        }
        return new SelectorSpec("PBR Source:", "Change PBR Source Mode", "mode", vals, labs);
    }

    public PBRTextureReaderNode(String id) {
        super(id, "pbr_material_reader", "PBR Material & Normals", NodeCategory.LIGHTING);
        addInput("color", "Base Color", PinType.COLOR, "baseColor");
        addInput("normalStrength", "Normal Strength", PinType.FLOAT, "1.0").withRange(0.0f, 2.0f, 0.05f);
        addInput("autoBump", "Fallback Auto-Bump", PinType.FLOAT, "0.35").withRange(0.0f, 1.5f, 0.05f);
        addInput("aoStrength", "PBR Micro-AO", PinType.FLOAT, "0.50").withRange(0.0f, 1.0f, 0.05f);

        addOutput("out", "Result (Color)", PinType.COLOR);
        addOutput("worldNormal", "PBR World Normal", PinType.VEC3);
        addOutput("smoothness", "Smoothness (0..1)", PinType.FLOAT);
        addOutput("roughness", "Roughness (0..1)", PinType.FLOAT);
        addOutput("metalness", "Metalness (0/1)", PinType.FLOAT);
        addOutput("f0", "Reflectance F0", PinType.FLOAT);
        addOutput("emissive", "PBR Emissive", PinType.FLOAT);
        addOutput("sss", "SSS / Porosity", PinType.FLOAT);
        setProperty("mode", "HYBRID");
    }

    @Override
    public SelectorSpec getSelectorSpec() {
        return SPEC;
    }

    public Mode getMode() {
        try {
            return Mode.valueOf(getProperty("mode", "HYBRID"));
        } catch (IllegalArgumentException e) {
            return Mode.HYBRID;
        }
    }

    @Override
    public void compile(CompilerContext ctx) {
        ctx.requireFeature(ShaderFeature.GBUFFERS_TERRAIN);
        ctx.requireFeature(ShaderFeature.PBR_TEXTURES);

        Mode mode = getMode();
        ctx.setWorldSetting("pbrMode", String.valueOf(mode.getCode()));
        Float normStr = ctx.resolveConstantFloat(this, "normalStrength");
        if (normStr != null) ctx.setWorldSetting("pbrNormalStrength", String.valueOf(Math.max(0.0f, normStr)));
        Float bumpStr = ctx.resolveConstantFloat(this, "autoBump");
        if (bumpStr != null) ctx.setWorldSetting("pbrAutoBump", String.valueOf(Math.max(0.0f, bumpStr)));
        Float aoStr = ctx.resolveConstantFloat(this, "aoStrength");
        if (aoStr != null) ctx.setWorldSetting("pbrAoStrength", String.valueOf(Math.max(0.0f, Math.min(1.0f, aoStr))));

        String col = ctx.getInputExpression(this, "color");
        String idSan = getId().replace("-", "_");
        String vSpec = "pbrs_" + idSan;
        String vNorm = "pbrn_" + idSan;
        String vRough = "pbrr_" + idSan;
        String vMetal = "pbrm_" + idSan;
        String vF0 = "pbrf0_" + idSan;

        ctx.addStatement("float " + vSpec + "_surf = step(rawDepth, 0.999995);");
        ctx.addStatement("vec4 " + vSpec + " = texture2D(colortex7, uv) * " + vSpec + "_surf;");
        ctx.addStatement("vec3 " + vNorm + "_raw = texture2D(colortex2, uv).rgb * 2.0 - 1.0;");
        ctx.addStatement("vec3 " + vNorm + " = (dot(" + vNorm + "_raw, " + vNorm + "_raw) > 1e-6) ? normalize(" + vNorm + "_raw) : vec3(0.0, 1.0, 0.0);");
        ctx.addStatement("float " + vRough + " = pow(clamp(1.0 - " + vSpec + ".r, 0.0001, 1.0), 2.0);");
        ctx.addStatement("float " + vMetal + " = step(229.5 / 255.0, " + vSpec + ".g);");
        ctx.addStatement("float " + vF0 + " = mix(max(" + vSpec + ".g, 0.04), 0.92, " + vMetal + ");");

        ctx.setPinExpression(getId(), "out", col);
        ctx.setPinExpression(getId(), "worldNormal", vNorm);
        ctx.setPinExpression(getId(), "smoothness", vSpec + ".r");
        ctx.setPinExpression(getId(), "roughness", vRough);
        ctx.setPinExpression(getId(), "metalness", vMetal);
        ctx.setPinExpression(getId(), "f0", vF0);
        ctx.setPinExpression(getId(), "emissive", vSpec + ".a");
        ctx.setPinExpression(getId(), "sss", vSpec + ".b");
    }

    @Override
    public Node cloneNode(String newId) {
        PBRTextureReaderNode node = new PBRTextureReaderNode(newId);
        node.setProperty("mode", getProperty("mode", "HYBRID"));
        return node;
    }
}
