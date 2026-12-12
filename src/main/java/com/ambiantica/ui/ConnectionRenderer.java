package com.ambiantica.ui;

import com.ambiantica.core.ProjectManager;
import com.ambiantica.core.graph.Connection;
import com.ambiantica.core.graph.Node;
import com.ambiantica.core.graph.NodeGraph;
import com.ambiantica.core.graph.Pin;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.render.RenderLayer;
import net.minecraft.client.render.VertexConsumer;
import org.joml.Matrix4f;

/**
 * Renders Blender-style smooth anti-aliased Bezier / Straight / Circuit noodles
 * with zero per-frame heap allocations inside {@link #render}.
 */
public final class ConnectionRenderer {

    private final float[] bufX = new float[DrawUtils.BEZIER_SEGMENTS + 1];
    private final float[] bufY = new float[DrawUtils.BEZIER_SEGMENTS + 1];
    private final float[] bufNx = new float[DrawUtils.BEZIER_SEGMENTS + 1];
    private final float[] bufNy = new float[DrawUtils.BEZIER_SEGMENTS + 1];
    private int lastPointCount = 0;

    public void render(DrawContext ctx, NodeGraphCanvas canvas, NodeGraph graph) {
        Matrix4f mat = ctx.getMatrices().peek().getPositionMatrix();
        VertexConsumer vc = ctx.getVertexConsumers().getBuffer(RenderLayer.getGui());
        ProjectManager pm = ProjectManager.getInstance();
        String wireStyle = pm.getWireStyle();
        float wireThickness = (float) Math.max(0.9, Math.min(3.2, 2.0 * Math.sqrt(Math.max(0.05, canvas.getZoom()))))
                * UITheme.currentWireThickness().scale;
        boolean animateFlow = pm.isWireFlowAnimation()
                && UITheme.currentAnimationPreset() != UITheme.AnimationPreset.OFF
                && canvas.getZoom() >= 0.45;
        long nowMs = animateFlow ? System.currentTimeMillis() : 0L;

        int connIdx = 0;
        for (Connection conn : graph.getConnections()) {
            Node fromNode = graph.getNode(conn.getFromNodeId());
            Node toNode = graph.getNode(conn.getToNodeId());
            if (fromNode == null || toNode == null) continue;
            Pin fromPin = fromNode.getOutputPin(conn.getFromPinId());
            Pin toPin = toNode.getInputPin(conn.getToPinId());
            if (fromPin == null || toPin == null) continue;

            float x1 = (float) canvas.worldToScreenX(fromNode.getX() + fromNode.getDisplayWidth());
            float y1 = (float) canvas.worldToScreenY(fromNode.getY() + fromNode.getPinLocalY(fromPin));
            float x2 = (float) canvas.worldToScreenX(toNode.getX());
            float y2 = (float) canvas.worldToScreenY(toNode.getY() + toNode.getPinLocalY(toPin));

            boolean mutedWire = fromNode.isMuted() || toNode.isMuted();
            int baseCol = mutedWire ? 0x88707888 : fromPin.getType().getColorRgba();
            emitStyledWire(vc, mat, x1, y1, x2, y2, wireThickness, baseCol, wireStyle);

            if (animateFlow && !mutedWire) {
                float phase = ((nowMs + connIdx * 317L) % 1900L) / 1900.0f;
                emitWirePulseBead(vc, mat, bufX, bufY, lastPointCount, phase, wireThickness, baseCol);
            }
            connIdx++;
        }
    }

    /**
     * Renders active interactive overlays (live wire drag & knife cut line) above node cards.
     */
    public void renderForeground(DrawContext ctx, NodeGraphCanvas canvas) {
        if (canvas.isConnecting() && canvas.getConnectingPin() != null) {
            Matrix4f mat = ctx.getMatrices().peek().getPositionMatrix();
            VertexConsumer vc = ctx.getVertexConsumers().getBuffer(RenderLayer.getGui());
            String wireStyle = ProjectManager.getInstance().getWireStyle();
            Pin pin = canvas.getConnectingPin();
            Node node = pin.getParentNode();
            float startWorldX = (float) (pin.isInput() ? node.getX() : (node.getX() + node.getDisplayWidth()));
            float startWorldY = (float) (node.getY() + node.getPinLocalY(pin));
            float px = (float) canvas.worldToScreenX(startWorldX);
            float py = (float) canvas.worldToScreenY(startWorldY);

            Pin snapTarget = canvas.getSnapTargetPin();
            float cx;
            float cy;
            if (snapTarget != null && snapTarget.getParentNode() != null) {
                double[] snapCoords = canvas.getPinWorldCoords(snapTarget.getParentNode(), snapTarget);
                cx = (float) canvas.worldToScreenX(snapCoords[0]);
                cy = (float) canvas.worldToScreenY(snapCoords[1]);
            } else {
                cx = (float) canvas.getWireCursorX();
                cy = (float) canvas.getWireCursorY();
            }

            float thickness = snapTarget != null ? 2.4f : 2.0f;
            if (pin.isOutput()) {
                emitStyledWire(vc, mat, px, py, cx, cy, thickness, pin.getType().getColorRgba(), wireStyle);
            } else {
                emitStyledWire(vc, mat, cx, cy, px, py, thickness, pin.getType().getColorRgba(), wireStyle);
            }
        }

        if (canvas.isKnifeCutting()) {
            DrawUtils.drawSegment(ctx,
                    (float) canvas.getKnifeStartX(), (float) canvas.getKnifeStartY(),
                    (float) canvas.getKnifeEndX(), (float) canvas.getKnifeEndY(),
                    1.8f, 0xFFEF4444);
        }
    }

    private void emitStyledWire(VertexConsumer vc, Matrix4f mat,
                                float x1, float y1, float x2, float y2,
                                float thickness, int color, String wireStyle) {
        if ("STRAIGHT".equals(wireStyle)) {
            bufX[0] = x1;
            bufY[0] = y1;
            bufX[1] = x2;
            bufY[1] = y2;
            lastPointCount = 2;
            DrawUtils.drawPolyline(vc, mat, bufX, bufY, bufNx, bufNy, 2, thickness, color);
        } else if ("STEP".equals(wireStyle)) {
            float midX = (x1 + x2) * 0.5f;
            float r = Math.min(12.0f, Math.min(Math.abs(x2 - x1) * 0.25f, Math.abs(y2 - y1) * 0.45f));
            if (r < 2.0f || Math.abs(y2 - y1) < 2.0f) {
                bufX[0] = x1;   bufY[0] = y1;
                bufX[1] = midX; bufY[1] = y1;
                bufX[2] = midX; bufY[2] = y2;
                bufX[3] = x2;   bufY[3] = y2;
                lastPointCount = 4;
                DrawUtils.drawPolyline(vc, mat, bufX, bufY, bufNx, bufNy, 4, thickness, color);
            } else {
                float sx = x2 >= x1 ? 1.0f : -1.0f;
                float sy = y2 >= y1 ? 1.0f : -1.0f;
                bufX[0] = x1;          bufY[0] = y1;
                bufX[1] = midX - sx*r; bufY[1] = y1;
                bufX[2] = midX;        bufY[2] = y1 + sy*r;
                bufX[3] = midX;        bufY[3] = y2 - sy*r;
                bufX[4] = midX + sx*r; bufY[4] = y2;
                bufX[5] = x2;          bufY[5] = y2;
                lastPointCount = 6;
                DrawUtils.drawPolyline(vc, mat, bufX, bufY, bufNx, bufNy, 6, thickness, color);
            }
        } else {
            lastPointCount = DrawUtils.BEZIER_SEGMENTS + 1;
            DrawUtils.drawBezier(vc, mat, x1, y1, x2, y2, thickness, color, bufX, bufY, bufNx, bufNy);
        }
    }

    private static void emitWirePulseBead(VertexConsumer vc, Matrix4f mat,
                                          float[] px, float[] py, int count, float phase,
                                          float thickness, int baseCol) {
        if (count < 2) return;
        float pos = Math.max(0.0f, Math.min(1.0f, phase)) * (count - 1);
        int idx = Math.min(count - 2, (int) pos);
        float frac = pos - idx;
        float bx = px[idx] + (px[idx + 1] - px[idx]) * frac;
        float by = py[idx] + (py[idx + 1] - py[idx]) * frac;
        float edgeFade = Math.min(1.0f, Math.min(phase * 5.0f, (1.0f - phase) * 5.0f));
        int alpha = Math.round(190.0f * edgeFade);
        if (alpha <= 12) return;
        int brightCol = DrawUtils.withAlpha(DrawUtils.blendArgb(baseCol, 0xFFFFFFFF, 0.72f), alpha);
        float r = Math.max(1.5f, thickness * 1.15f);
        vc.vertex(mat, bx, by - r, 0f).color(brightCol);
        vc.vertex(mat, bx - r, by, 0f).color(brightCol);
        vc.vertex(mat, bx, by + r, 0f).color(brightCol);
        vc.vertex(mat, bx + r, by, 0f).color(brightCol);
    }
}
