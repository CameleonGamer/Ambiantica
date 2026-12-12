package com.ambiantica.nodes.impl;

import com.ambiantica.core.compiler.CompilerContext;
import com.ambiantica.core.graph.Node;
import com.ambiantica.core.graph.NodeCategory;
import com.ambiantica.core.graph.PinType;

/**
 * Exposes reusable 3D view-space and world-space surface geometry vectors
 * (ViewPos, ViewDir, WorldViewDir, edge-aware ViewNormal, WorldNormal, and NdotV)
 * works seamlessly even without terrain G-Buffer dependencies.
 */
public class SurfaceGeometryNode extends Node {

    public SurfaceGeometryNode(String id) {
        super(id, "util_surface_geometry", "Surface Geometry & View", NodeCategory.UTILITY);
        addInput("uv", "Screen Coords", PinType.VEC2, "uv");

        addOutput("viewPos", "View Pos (Vec3)", PinType.VEC3);
        addOutput("viewDir", "View Dir (Vec3)", PinType.VEC3);
        addOutput("worldViewDir", "World View Dir", PinType.VEC3);
        addOutput("viewNormal", "View Normal (Vec3)", PinType.VEC3);
        addOutput("worldNormal", "World Normal (Vec3)", PinType.VEC3);
        addOutput("ndotv", "Facing Ratio (NdotV)", PinType.FLOAT);
    }

    @Override
    public void compile(CompilerContext ctx) {
        ctx.requireFunction(NodeGlslUtil.reconstructViewPosFn("geomViewPos"));
        ctx.requireFunction(NodeGlslUtil.edgeAwareViewNormalFn("geomEdgeViewNormal"));

        String uv = ctx.getInputExpression(this, "uv");
        String idSan = getId().replace("-", "_");
        String vDepth = "g_d_" + idSan;
        String vVp = "g_vp_" + idSan;
        String vVd = "g_vd_" + idSan;
        String vWvd = "g_wvd_" + idSan;
        String vVn = "g_vn_" + idSan;
        String vWn = "g_wn_" + idSan;
        String vNdotv = "g_ndv_" + idSan;

        ctx.addStatement("float " + vDepth + " = texture2D(depthtex0, " + uv + ").r;");
        ctx.addStatement("vec3 " + vVp + " = geomViewPos(" + uv + ", " + vDepth + ");");
        ctx.addStatement("vec3 " + vVd + " = (dot(" + vVp + ", " + vVp + ") > 1e-8) ? normalize(" + vVp + ") : vec3(0.0, 0.0, -1.0);");
        ctx.addStatement("vec3 " + vWvd + "_raw = mat3(gbufferModelViewInverse) * " + vVd + ";");
        ctx.addStatement("vec3 " + vWvd + " = (dot(" + vWvd + "_raw, " + vWvd + "_raw) > 1e-8) ? normalize(" + vWvd + "_raw) : vec3(0.0, 0.0, -1.0);");
        ctx.addStatement("vec3 " + vVn + " = geomEdgeViewNormal(" + uv + ", " + vDepth + ");");
        ctx.addStatement("vec3 " + vWn + "_raw = mat3(gbufferModelViewInverse) * " + vVn + ";");
        ctx.addStatement("vec3 " + vWn + " = (dot(" + vWn + "_raw, " + vWn + "_raw) > 1e-8) ? normalize(" + vWn + "_raw) : vec3(0.0, 1.0, 0.0);");
        ctx.addStatement("float " + vNdotv + " = clamp(abs(dot(" + vVn + ", -" + vVd + ")), 0.0, 1.0) * step(" + vDepth + ", 0.999995);");

        ctx.setPinExpression(getId(), "viewPos", vVp);
        ctx.setPinExpression(getId(), "viewDir", vVd);
        ctx.setPinExpression(getId(), "worldViewDir", vWvd);
        ctx.setPinExpression(getId(), "viewNormal", vVn);
        ctx.setPinExpression(getId(), "worldNormal", vWn);
        ctx.setPinExpression(getId(), "ndotv", vNdotv);
    }

    @Override
    public Node cloneNode(String newId) {
        return new SurfaceGeometryNode(newId);
    }
}
