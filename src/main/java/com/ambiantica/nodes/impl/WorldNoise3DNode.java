package com.ambiantica.nodes.impl;

import com.ambiantica.core.compiler.CompilerContext;
import com.ambiantica.core.graph.Node;
import com.ambiantica.core.graph.NodeCategory;
import com.ambiantica.core.graph.PinType;

/**
 * True 3D world-space noise anchored to block geometry (camera rotation invariant).
 */
public class WorldNoise3DNode extends Node {

    public enum Mode {
        SMOOTH_VALUE("3D Smooth Value", 0),
        FBM_3D("3D Multi-Octave FBM", 1),
        RIDGED_CLOUDS("3D Ridged / Veins", 2),
        CELLULAR_3D("3D Voronoi / Cellular", 3);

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
        return new SelectorSpec("3D Noise Type:", "Change 3D Noise Type", "mode", vals, labs);
    }

    public WorldNoise3DNode(String id) {
        super(id, "noise_world_3d", "World 3D Noise", NodeCategory.NOISE);
        addInput("scale", "World Scale", PinType.FLOAT, "0.35").withRange(0.02f, 8.0f, 0.02f);
        addInput("octaves", "FBM Octaves", PinType.FLOAT, "3.0").withRange(1.0f, 5.0f, 1.0f);
        addInput("speed", "Drift Speed", PinType.FLOAT, "0.20").withRange(0.0f, 4.0f, 0.05f);

        addOutput("noise", "Noise (0..1)", PinType.FLOAT);
        addOutput("color", "Noise Color", PinType.COLOR);
        addOutput("worldPos", "3D World Coords", PinType.VEC3);
        setProperty("mode", "FBM_3D");
    }

    @Override
    public SelectorSpec getSelectorSpec() {
        return SPEC;
    }

    public Mode getMode() {
        try {
            return Mode.valueOf(getProperty("mode", "FBM_3D"));
        } catch (IllegalArgumentException e) {
            return Mode.FBM_3D;
        }
    }

    @Override
    public void compile(CompilerContext ctx) {
        ctx.requireFunction(NodeGlslUtil.reconstructFeetPosFn("wn3dFeetPos"));
        ctx.requireFunction("""
                float wn3dHash13(vec3 p) {
                    p = fract(p * 0.1031);
                    p += dot(p, p.zyx + 31.32);
                    return fract((p.x + p.y) * p.z);
                }
                vec3 wn3dHash33(vec3 p) {
                    p = fract(p * vec3(0.1031, 0.1030, 0.0973));
                    p += dot(p, p.yxz + 33.33);
                    return fract((p.xxy + p.yxx) * p.zyx);
                }
                float wn3dValue(vec3 x) {
                    vec3 i = floor(x);
                    vec3 f = fract(x);
                    vec3 u = f * f * (3.0 - 2.0 * f);
                    return mix(
                        mix(mix(wn3dHash13(i + vec3(0.0, 0.0, 0.0)), wn3dHash13(i + vec3(1.0, 0.0, 0.0)), u.x),
                            mix(wn3dHash13(i + vec3(0.0, 1.0, 0.0)), wn3dHash13(i + vec3(1.0, 1.0, 0.0)), u.x), u.y),
                        mix(mix(wn3dHash13(i + vec3(0.0, 0.0, 1.0)), wn3dHash13(i + vec3(1.0, 0.0, 1.0)), u.x),
                            mix(wn3dHash13(i + vec3(0.0, 1.0, 1.0)), wn3dHash13(i + vec3(1.0, 1.0, 1.0)), u.x), u.y),
                        u.z
                    );
                }
                float evalWorldNoise3D(vec3 wp, int mode, float scale, float octF, float speed) {
                    vec3 p = wp * max(scale, 0.005) + vec3(frameTimeCounter * speed * 0.25);
                    if (mode == 0) return wn3dValue(p);
                    if (mode == 3) {
                        vec3 ip = floor(p);
                        vec3 fp = fract(p);
                        float md = 4.0;
                        for (int z = -1; z <= 1; z++) {
                            for (int y = -1; y <= 1; y++) {
                                for (int x = -1; x <= 1; x++) {
                                    vec3 g = vec3(float(x), float(y), float(z));
                                    vec3 o = wn3dHash33(ip + g);
                                    vec3 r = g + o - fp;
                                    md = min(md, dot(r, r));
                                }
                            }
                        }
                        return clamp(sqrt(md), 0.0, 1.0);
                    }
                    int octs = int(clamp(octF, 1.0, 5.0));
                    float sum = 0.0, amp = 0.5, norm = 0.0;
                    for (int i = 0; i < 5; i++) {
                        if (i >= octs) break;
                        float n = wn3dValue(p);
                        if (mode == 2) n = 1.0 - abs(n * 2.0 - 1.0);
                        sum += n * amp;
                        norm += amp;
                        p = p * 2.03 + vec3(13.1, 7.7, 19.3);
                        amp *= 0.5;
                    }
                    return (norm > 0.0001) ? clamp(sum / norm, 0.0, 1.0) : 0.0;
                }
                """);

        String scale = ctx.getInputExpression(this, "scale");
        String oct = ctx.getInputExpression(this, "octaves");
        String spd = ctx.getInputExpression(this, "speed");

        String idSan = getId().replace("-", "_");
        String vWp = "wn3d_wp_" + idSan;
        String vN = "wn3d_n_" + idSan;

        ctx.addStatement("vec3 " + vWp + " = (rawDepth < 0.999995) ? (wn3dFeetPos(uv, rawDepth) + cameraPosition) : (normalize(wn3dFeetPos(uv, 0.999)) * 64.0 + cameraPosition);");
        ctx.addStatement("float " + vN + " = evalWorldNoise3D(" + vWp + ", " + getMode().getCode() + ", " + scale + ", " + oct + ", " + spd + ");");

        ctx.setPinExpression(getId(), "noise", vN);
        ctx.setPinExpression(getId(), "color", "vec4(vec3(" + vN + "), 1.0)");
        ctx.setPinExpression(getId(), "worldPos", vWp);
    }

    @Override
    public Node cloneNode(String newId) {
        WorldNoise3DNode node = new WorldNoise3DNode(newId);
        node.setProperty("mode", getProperty("mode", "FBM_3D"));
        return node;
    }
}
