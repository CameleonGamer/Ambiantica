package com.ambiantica.ui;

import com.ambiantica.core.graph.*;

import java.util.*;

/**
 * Manages canvas navigation (pan, zoom, frame), multi-selection, marquee box selection,
 * group node dragging, wire knife cutting, duplication, mute, and connection wiring.
 */
public class NodeGraphCanvas {
    public static final double MIN_ZOOM = 0.05;
    public static final double MAX_ZOOM = 3.0;

    private final NodeGraph graph;
    private final UndoRedoManager undoManager;

    private double panX = 100.0;
    private double panY = 100.0;
    private double zoom = 1.0;
    private boolean snapToGrid = true;
    private double gridSnapSize = 10.0;

    private Node selectedNode = null;
    private final Set<String> multiSelection = new LinkedHashSet<>();

    // Dragging / Panning state
    private boolean isPanning = false;
    private boolean isPendingEmptyDrag = false;
    private double dragStartX, dragStartY;
    private double panStartX, panStartY;

    private boolean isDraggingNode = false;
    private double nodeDragWorldStartX, nodeDragWorldStartY;
    private final Map<String, double[]> dragStartPositions = new LinkedHashMap<>();
    private String pendingSnapshotJson = null;
    private String pendingActionLabel = null;

    // Marquee Box Selection state (Shift + drag on empty canvas)
    private boolean isBoxSelecting = false;
    private double boxStartX, boxStartY, boxEndX, boxEndY;

    // Knife Wire Cut state (Ctrl + drag on canvas)
    private boolean isKnifeCutting = false;
    private double knifeStartX, knifeStartY, knifeEndX, knifeEndY;

    // Wiring state
    private boolean isConnecting = false;
    private Pin connectingPin = null;
    private double wireCursorX, wireCursorY;
    private String lastConnectionError = null;

    private static class GraphSnapshotCommand implements UndoRedoManager.Command {
        private final NodeGraph graph;
        private final String beforeJson;
        private final String afterJson;
        private final String name;
        private final Runnable afterRestore;

        GraphSnapshotCommand(NodeGraph graph, String beforeJson, String afterJson, String name, Runnable afterRestore) {
            this.graph = graph;
            this.beforeJson = beforeJson;
            this.afterJson = afterJson;
            this.name = name;
            this.afterRestore = afterRestore;
        }

        @Override
        public void execute() {
            GraphSerializer.restoreInto(afterJson, graph);
            if (afterRestore != null) afterRestore.run();
        }

        @Override
        public void undo() {
            GraphSerializer.restoreInto(beforeJson, graph);
            if (afterRestore != null) afterRestore.run();
        }

        @Override
        public String getName() {
            return name;
        }
    }

    public void resyncSelection() {
        if (selectedNode != null) {
            selectedNode = graph.getNode(selectedNode.getId());
        }
        multiSelection.removeIf(id -> graph.getNode(id) == null);
        if (selectedNode == null && !multiSelection.isEmpty()) {
            String firstId = multiSelection.iterator().next();
            selectedNode = graph.getNode(firstId);
        }
    }

    /**
     * Executes a discrete graph mutation and pushes an Undo/Redo snapshot if the graph changed.
     */
    public void recordMutation(String label, Runnable mutation) {
        String before = GraphSerializer.serialize(graph);
        mutation.run();
        String after = GraphSerializer.serialize(graph);
        if (!before.equals(after)) {
            undoManager.record(new GraphSnapshotCommand(graph, before, after, label, this::resyncSelection));
        }
    }

    public void recordSnapshot(String beforeJson, String label) {
        String afterJson = GraphSerializer.serialize(graph);
        if (beforeJson != null && !beforeJson.equals(afterJson)) {
            undoManager.record(new GraphSnapshotCommand(graph, beforeJson, afterJson, label, this::resyncSelection));
        }
    }

    public NodeGraphCanvas(NodeGraph graph, UndoRedoManager undoManager) {
        this.graph = graph;
        this.undoManager = undoManager;
    }

    public NodeGraph getGraph() {
        return graph;
    }

    public UndoRedoManager getUndoManager() {
        return undoManager;
    }

    // Smooth camera glide state (optional UI animation target)
    private boolean hasCameraGlide = false;
    private double targetPanX = 100.0;
    private double targetPanY = 100.0;
    private double targetZoom = 1.0;
    private boolean glideHasPivot = false;
    private double glidePivotWorldX, glidePivotWorldY;
    private double glidePivotScreenX, glidePivotScreenY;

    public double getPanX() {
        return panX;
    }

    public void setPanX(double panX) {
        this.panX = panX;
        cancelCameraGlide();
    }

    public double getPanY() {
        return panY;
    }

    public void setPanY(double panY) {
        this.panY = panY;
        cancelCameraGlide();
    }

    public double getZoom() {
        return zoom;
    }

    public void setZoom(double zoom) {
        this.zoom = Math.max(MIN_ZOOM, Math.min(MAX_ZOOM, zoom));
        cancelCameraGlide();
    }

    public void cancelCameraGlide() {
        hasCameraGlide = false;
        glideHasPivot = false;
    }

    public void animateToPan(double dstPanX, double dstPanY) {
        this.targetPanX = dstPanX;
        this.targetPanY = dstPanY;
        this.targetZoom = this.zoom;
        this.glideHasPivot = false;
        this.hasCameraGlide = true;
    }

    public void animateZoomCentered(double mouseX, double mouseY, double factor) {
        double baseZoom = hasCameraGlide ? targetZoom : this.zoom;
        double nextZoom = Math.max(MIN_ZOOM, Math.min(MAX_ZOOM, baseZoom * factor));
        this.glidePivotWorldX = (mouseX - (hasCameraGlide && !glideHasPivot ? targetPanX : panX)) / (hasCameraGlide && !glideHasPivot ? targetZoom : zoom);
        this.glidePivotWorldY = (mouseY - (hasCameraGlide && !glideHasPivot ? targetPanY : panY)) / (hasCameraGlide && !glideHasPivot ? targetZoom : zoom);
        this.glidePivotScreenX = mouseX;
        this.glidePivotScreenY = mouseY;
        this.targetZoom = nextZoom;
        this.targetPanX = mouseX - glidePivotWorldX * nextZoom;
        this.targetPanY = mouseY - glidePivotWorldY * nextZoom;
        this.glideHasPivot = true;
        this.hasCameraGlide = true;
    }

    public void animateFrameGraph(int viewLeft, int viewTop, int viewWidth, int viewHeight) {
        double[] cam = computeFrameTarget(viewLeft, viewTop, viewWidth, viewHeight);
        this.targetPanX = cam[0];
        this.targetPanY = cam[1];
        this.targetZoom = cam[2];
        this.glideHasPivot = false;
        this.hasCameraGlide = true;
    }

    public boolean stepCameraAnimation(double dtSeconds, double speedScale) {
        if (!hasCameraGlide) return false;
        if (speedScale <= 0.001) {
            this.zoom = Math.max(MIN_ZOOM, Math.min(MAX_ZOOM, targetZoom));
            this.panX = targetPanX;
            this.panY = targetPanY;
            cancelCameraGlide();
            return true;
        }
        double speed = 15.0 * speedScale;
        double oldZoom = this.zoom;
        this.zoom = Math.max(MIN_ZOOM, Math.min(MAX_ZOOM, UiAnimator.stepTowards(this.zoom, targetZoom, speed, dtSeconds)));
        if (glideHasPivot) {
            this.panX = glidePivotScreenX - glidePivotWorldX * this.zoom;
            this.panY = glidePivotScreenY - glidePivotWorldY * this.zoom;
        } else {
            this.panX = UiAnimator.stepTowards(this.panX, targetPanX, speed, dtSeconds);
            this.panY = UiAnimator.stepTowards(this.panY, targetPanY, speed, dtSeconds);
        }
        boolean done = Math.abs(this.zoom - targetZoom) < 0.001
                && Math.abs(this.panX - targetPanX) < 0.25
                && Math.abs(this.panY - targetPanY) < 0.25;
        if (done) {
            this.zoom = Math.max(MIN_ZOOM, Math.min(MAX_ZOOM, targetZoom));
            this.panX = targetPanX;
            this.panY = targetPanY;
            cancelCameraGlide();
        }
        return oldZoom != this.zoom || !done;
    }

    public boolean isSnapToGrid() {
        return snapToGrid;
    }

    public void setSnapToGrid(boolean snapToGrid) {
        this.snapToGrid = snapToGrid;
    }

    public double snapCoord(double val) {
        if (!snapToGrid || gridSnapSize <= 1.0) return Math.round(val);
        return Math.round(val / gridSnapSize) * gridSnapSize;
    }

    public Node getSelectedNode() {
        return selectedNode;
    }

    public void setSelectedNode(Node selectedNode) {
        this.selectedNode = selectedNode;
        this.multiSelection.clear();
        if (selectedNode != null) {
            this.multiSelection.add(selectedNode.getId());
        }
    }

    public Set<String> getMultiSelection() {
        return Collections.unmodifiableSet(multiSelection);
    }

    public boolean isNodeSelected(Node node) {
        if (node == null) return false;
        return node == selectedNode || multiSelection.contains(node.getId());
    }

    public void clearSelection() {
        selectedNode = null;
        multiSelection.clear();
    }

    public boolean isBoxSelecting() {
        return isBoxSelecting;
    }

    public double getBoxStartX() { return boxStartX; }
    public double getBoxStartY() { return boxStartY; }
    public double getBoxEndX() { return boxEndX; }
    public double getBoxEndY() { return boxEndY; }

    public boolean isKnifeCutting() {
        return isKnifeCutting;
    }

    public double getKnifeStartX() { return knifeStartX; }
    public double getKnifeStartY() { return knifeStartY; }
    public double getKnifeEndX() { return knifeEndX; }
    public double getKnifeEndY() { return knifeEndY; }

    public boolean isConnecting() {
        return isConnecting;
    }

    public Pin getConnectingPin() {
        return connectingPin;
    }

    public double getWireCursorX() {
        return wireCursorX;
    }

    public double getWireCursorY() {
        return wireCursorY;
    }

    // --- Coordinate Transforms ---
    public double screenToWorldX(double screenX) {
        return (screenX - panX) / zoom;
    }

    public double screenToWorldY(double screenY) {
        return (screenY - panY) / zoom;
    }

    public double worldToScreenX(double worldX) {
        return worldX * zoom + panX;
    }

    public double worldToScreenY(double worldY) {
        return worldY * zoom + panY;
    }

    // --- Mouse & Pan/Zoom handling ---
    public void onMouseScroll(double mouseX, double mouseY, double scrollDelta) {
        double oldZoom = zoom;
        double factor = scrollDelta > 0 ? 1.12 : 0.88;
        setZoom(zoom * factor);

        // Zoom centered on cursor
        panX = mouseX - (mouseX - panX) * (zoom / oldZoom);
        panY = mouseY - (mouseY - panY) * (zoom / oldZoom);
    }

    public boolean onMouseDown(double mouseX, double mouseY, int button) {
        return onMouseDown(mouseX, mouseY, button, false, false, false);
    }

    public boolean onMouseDown(double mouseX, double mouseY, int button, boolean shiftHeld, boolean ctrlHeld, boolean spaceHeld) {
        double worldX = screenToWorldX(mouseX);
        double worldY = screenToWorldY(mouseY);

        if (button == 2 || (button == 0 && spaceHeld)) { // Middle-drag or Space+Left-drag Pan
            isPanning = true;
            dragStartX = mouseX;
            dragStartY = mouseY;
            panStartX = panX;
            panStartY = panY;
            return true;
        }

        if (button == 0) { // Left Click
            if (ctrlHeld && !shiftHeld) {
                // Knife cut starts anywhere on canvas
                isKnifeCutting = true;
                knifeStartX = mouseX;
                knifeStartY = mouseY;
                knifeEndX = mouseX;
                knifeEndY = mouseY;
                return true;
            }

            // 1. Check if clicking on any visible socket pin (closest non-occluded pin wins)
            Pin hitPin = findStartPin(worldX, worldY);
            if (hitPin != null) {
                lastConnectionError = null;
                pendingSnapshotJson = GraphSerializer.serialize(graph);
                pendingActionLabel = "Connect Wire";
                if (hitPin.isInput()) {
                    graph.disconnectInput(hitPin.getParentNode().getId(), hitPin.getId());
                }
                isConnecting = true;
                connectingPin = hitPin;
                wireCursorX = mouseX;
                wireCursorY = mouseY;
                return true;
            }

            // 2. Check if clicking on any node body (top-most first)
            Node hitNode = getHitNode(worldX, worldY);
            if (hitNode != null) {
                if (shiftHeld) {
                    if (multiSelection.contains(hitNode.getId())) {
                        multiSelection.remove(hitNode.getId());
                        if (selectedNode == hitNode) {
                            selectedNode = multiSelection.isEmpty() ? null : graph.getNode(multiSelection.iterator().next());
                        }
                        return true;
                    } else {
                        multiSelection.add(hitNode.getId());
                        selectedNode = hitNode;
                    }
                } else {
                    if (!multiSelection.contains(hitNode.getId())) {
                        multiSelection.clear();
                        multiSelection.add(hitNode.getId());
                    }
                    selectedNode = hitNode;
                }

                beginGroupDrag(worldX, worldY, hitNode);
                return true;
            }

            // 3. Empty space: Shift+drag -> marquee box selection, otherwise click-deselect or drag-to-pan
            if (shiftHeld) {
                isBoxSelecting = true;
                boxStartX = mouseX;
                boxStartY = mouseY;
                boxEndX = mouseX;
                boxEndY = mouseY;
                return true;
            }

            isPendingEmptyDrag = true;
            dragStartX = mouseX;
            dragStartY = mouseY;
            panStartX = panX;
            panStartY = panY;
            return false;
        }

        return false;
    }

    private void beginGroupDrag(double worldX, double worldY, Node anchorNode) {
        isDraggingNode = true;
        nodeDragWorldStartX = worldX;
        nodeDragWorldStartY = worldY;
        dragStartPositions.clear();
        for (String id : multiSelection) {
            Node n = graph.getNode(id);
            if (n != null) {
                dragStartPositions.put(id, new double[]{n.getX(), n.getY()});
            }
        }
        if (!dragStartPositions.containsKey(anchorNode.getId())) {
            dragStartPositions.put(anchorNode.getId(), new double[]{anchorNode.getX(), anchorNode.getY()});
        }
        pendingSnapshotJson = GraphSerializer.serialize(graph);
        pendingActionLabel = dragStartPositions.size() > 1
                ? "Move " + dragStartPositions.size() + " Nodes"
                : "Move " + anchorNode.getTitle();
    }

    public void onMouseMove(double mouseX, double mouseY) {
        if (isPendingEmptyDrag && !isPanning && Math.hypot(mouseX - dragStartX, mouseY - dragStartY) > 3.0) {
            isPanning = true;
            isPendingEmptyDrag = false;
        }
        if (isPanning) {
            cancelCameraGlide();
            panX = panStartX + (mouseX - dragStartX);
            panY = panStartY + (mouseY - dragStartY);
        } else if (isBoxSelecting) {
            boxEndX = mouseX;
            boxEndY = mouseY;
        } else if (isKnifeCutting) {
            knifeEndX = mouseX;
            knifeEndY = mouseY;
        } else if (isDraggingNode && !dragStartPositions.isEmpty()) {
            double worldX = screenToWorldX(mouseX);
            double worldY = screenToWorldY(mouseY);
            double dx = worldX - nodeDragWorldStartX;
            double dy = worldY - nodeDragWorldStartY;
            for (Map.Entry<String, double[]> entry : dragStartPositions.entrySet()) {
                Node n = graph.getNode(entry.getKey());
                if (n != null) {
                    n.setX(snapCoord(entry.getValue()[0] + dx));
                    n.setY(snapCoord(entry.getValue()[1] + dy));
                }
            }
        } else if (isConnecting) {
            wireCursorX = mouseX;
            wireCursorY = mouseY;
        }
    }

    public void onMouseUp(double mouseX, double mouseY, int button) {
        if (button == 2) {
            isPanning = false;
        }
        if (button == 0) {
            if (isPendingEmptyDrag && !isPanning) {
                // Stationary click on empty canvas -> clear selection
                clearSelection();
            }
            isPendingEmptyDrag = false;

            if (isBoxSelecting) {
                applyMarqueeSelection();
                isBoxSelecting = false;
            }

            if (isKnifeCutting) {
                applyKnifeCut();
                isKnifeCutting = false;
            }

            boolean finishedDragOrWire = isDraggingNode || (isConnecting && connectingPin != null);
            isDraggingNode = false;
            dragStartPositions.clear();
            isPanning = false;

            if (isConnecting && connectingPin != null) {
                double worldX = screenToWorldX(mouseX);
                double worldY = screenToWorldY(mouseY);
                lastConnectionError = finishWireConnection(worldX, worldY);
                isConnecting = false;
                connectingPin = null;
            }

            if (finishedDragOrWire && pendingSnapshotJson != null) {
                String afterJson = GraphSerializer.serialize(graph);
                if (!pendingSnapshotJson.equals(afterJson)) {
                    undoManager.record(new GraphSnapshotCommand(graph, pendingSnapshotJson, afterJson,
                            pendingActionLabel != null ? pendingActionLabel : "Edit Graph", this::resyncSelection));
                }
                pendingSnapshotJson = null;
                pendingActionLabel = null;
            }
        }
    }

    private void applyMarqueeSelection() {
        double x1 = screenToWorldX(Math.min(boxStartX, boxEndX));
        double y1 = screenToWorldY(Math.min(boxStartY, boxEndY));
        double x2 = screenToWorldX(Math.max(boxStartX, boxEndX));
        double y2 = screenToWorldY(Math.max(boxStartY, boxEndY));
        if (Math.hypot(boxEndX - boxStartX, boxEndY - boxStartY) < 4.0) {
            return;
        }
        multiSelection.clear();
        selectedNode = null;
        for (Node n : graph.getNodes()) {
            boolean overlaps = n.getX() + n.getDisplayWidth() >= x1 && n.getX() <= x2
                    && n.getY() + n.getDisplayHeight() >= y1 && n.getY() <= y2;
            if (overlaps) {
                multiSelection.add(n.getId());
                selectedNode = n;
            }
        }
    }

    /**
     * Cuts any wire intersected by the Knife drag line (Ctrl + Left-drag) in one undoable step.
     */
    public int applyKnifeCut() {
        if (Math.hypot(knifeEndX - knifeStartX, knifeEndY - knifeStartY) < 6.0) {
            return 0;
        }
        List<String> toDisconnect = new ArrayList<>();
        for (Connection conn : graph.getConnections()) {
            Node fromNode = graph.getNode(conn.getFromNodeId());
            Node toNode = graph.getNode(conn.getToNodeId());
            if (fromNode == null || toNode == null) continue;
            Pin fromPin = fromNode.getOutputPin(conn.getFromPinId());
            Pin toPin = toNode.getInputPin(conn.getToPinId());
            if (fromPin == null || toPin == null) continue;

            double[] fromW = getPinWorldCoords(fromNode, fromPin);
            double[] toW = getPinWorldCoords(toNode, toPin);
            double x1 = worldToScreenX(fromW[0]);
            double y1 = worldToScreenY(fromW[1]);
            double x2 = worldToScreenX(toW[0]);
            double y2 = worldToScreenY(toW[1]);

            if (doesBezierIntersectSegment(x1, y1, x2, y2, knifeStartX, knifeStartY, knifeEndX, knifeEndY)) {
                toDisconnect.add(conn.getId());
            }
        }
        if (toDisconnect.isEmpty()) return 0;
        recordMutation("Cut " + toDisconnect.size() + " Wire(s)", () -> {
            for (String connId : toDisconnect) {
                graph.disconnect(connId);
            }
        });
        return toDisconnect.size();
    }

    private boolean doesBezierIntersectSegment(double x1, double y1, double x2, double y2,
                                               double kx1, double ky1, double kx2, double ky2) {
        int steps = 20;
        double handle = Math.max(35.0, Math.abs(x2 - x1) / 2.0);
        double p1x = x1 + handle;
        double p2x = x2 - handle;
        double prevX = x1, prevY = y1;
        for (int i = 1; i <= steps; i++) {
            double t = (double) i / steps;
            double it = 1.0 - t;
            double cx = it * it * it * x1 + 3 * it * it * t * p1x + 3 * it * t * t * p2x + t * t * t * x2;
            double cy = it * it * it * y1 + 3 * it * it * t * y1 + 3 * it * t * t * y2 + t * t * t * y2;
            if (segmentsIntersect(prevX, prevY, cx, cy, kx1, ky1, kx2, ky2)) {
                return true;
            }
            prevX = cx;
            prevY = cy;
        }
        return false;
    }

    private boolean segmentsIntersect(double ax, double ay, double bx, double by,
                                      double cx, double cy, double dx, double dy) {
        double d1 = cross(cx, cy, dx, dy, ax, ay);
        double d2 = cross(cx, cy, dx, dy, bx, by);
        double d3 = cross(ax, ay, bx, by, cx, cy);
        double d4 = cross(ax, ay, bx, by, dx, dy);
        return ((d1 > 0 && d2 < 0) || (d1 < 0 && d2 > 0))
                && ((d3 > 0 && d4 < 0) || (d3 < 0 && d4 > 0));
    }

    private double cross(double ox, double oy, double ax, double ay, double bx, double by) {
        return (ax - ox) * (by - oy) - (ay - oy) * (bx - ox);
    }

    public void deleteSelectedNode() {
        deleteSelectedNodes();
    }

    public int deleteSelectedNodes() {
        Set<String> idsToDelete = new LinkedHashSet<>(multiSelection);
        if (selectedNode != null) {
            idsToDelete.add(selectedNode.getId());
        }
        List<String> removable = new ArrayList<>();
        for (String id : idsToDelete) {
            Node n = graph.getNode(id);
            if (n != null && n.getCategory() != NodeCategory.OUTPUT) {
                removable.add(id);
            }
        }
        if (removable.isEmpty()) return 0;

        String label = removable.size() > 1 ? "Delete " + removable.size() + " Nodes" : "Delete Node";
        recordMutation(label, () -> {
            for (String id : removable) {
                graph.removeNode(id);
                multiSelection.remove(id);
                if (selectedNode != null && selectedNode.getId().equals(id)) {
                    selectedNode = null;
                }
            }
        });
        return removable.size();
    }

    /**
     * Duplicates all currently selected non-OUTPUT nodes, preserving properties, pin defaults,
     * mute state, and any internal connections among them.
     */
    public List<Node> duplicateSelection() {
        Set<String> sourceIds = new LinkedHashSet<>(multiSelection);
        if (selectedNode != null) sourceIds.add(selectedNode.getId());
        List<Node> templates = new ArrayList<>();
        for (String id : sourceIds) {
            Node n = graph.getNode(id);
            if (n != null && n.getCategory() != NodeCategory.OUTPUT) {
                templates.add(n);
            }
        }
        if (templates.isEmpty()) return Collections.emptyList();

        List<Node> created = new ArrayList<>();
        recordMutation(templates.size() > 1 ? "Duplicate " + templates.size() + " Nodes" : "Duplicate " + templates.get(0).getTitle(), () -> {
            Map<String, String> idMap = new HashMap<>();
            for (Node src : templates) {
                String newId = "n_" + UUID.randomUUID().toString().substring(0, 6);
                Node copy = src.cloneNode(newId);
                copy.setTitle(src.getTitle());
                copy.setX(src.getX() + 36);
                copy.setY(src.getY() + 36);
                copy.setWidth(src.getWidth());
                copy.setHeight(src.getHeight());
                copy.setMuted(src.isMuted());
                copy.setCollapsed(src.isCollapsed());
                for (Map.Entry<String, String> prop : src.getProperties().entrySet()) {
                    copy.setProperty(prop.getKey(), prop.getValue());
                }
                for (Pin srcIn : src.getInputs()) {
                    Pin dstIn = copy.getInputPin(srcIn.getId());
                    if (dstIn != null) {
                        dstIn.setDefaultValue(srcIn.getDefaultValue());
                    }
                }
                graph.addNode(copy);
                idMap.put(src.getId(), newId);
                created.add(copy);
            }
            for (Connection c : new ArrayList<>(graph.getConnections())) {
                String newFrom = idMap.get(c.getFromNodeId());
                String newTo = idMap.get(c.getToNodeId());
                if (newFrom != null && newTo != null) {
                    graph.connect(newFrom, c.getFromPinId(), newTo, c.getToPinId());
                }
            }
            multiSelection.clear();
            for (Node c : created) {
                multiSelection.add(c.getId());
                selectedNode = c;
            }
        });
        return created;
    }

    /**
     * Toggles mute on all selected non-OUTPUT nodes. Returns the number of affected nodes.
     */
    public int toggleMuteSelection() {
        Set<String> ids = new LinkedHashSet<>(multiSelection);
        if (selectedNode != null) ids.add(selectedNode.getId());
        List<Node> targets = new ArrayList<>();
        for (String id : ids) {
            Node n = graph.getNode(id);
            if (n != null && n.getCategory() != NodeCategory.OUTPUT) {
                targets.add(n);
            }
        }
        if (targets.isEmpty()) return 0;

        boolean allMuted = targets.stream().allMatch(Node::isMuted);
        boolean nextMuted = !allMuted;
        recordMutation(nextMuted ? "Mute Node(s)" : "Unmute Node(s)", () -> {
            for (Node n : targets) {
                n.setMuted(nextMuted);
            }
        });
        return targets.size();
    }

    /**
     * Toggles collapsed state on all selected nodes (like Blender H shortcut).
     */
    public int toggleCollapseSelection() {
        Set<String> ids = new LinkedHashSet<>(multiSelection);
        if (selectedNode != null) ids.add(selectedNode.getId());
        List<Node> targets = new ArrayList<>();
        for (String id : ids) {
            Node n = graph.getNode(id);
            if (n != null) targets.add(n);
        }
        if (targets.isEmpty()) return 0;

        boolean allCollapsed = targets.stream().allMatch(Node::isCollapsed);
        boolean nextCollapsed = !allCollapsed;
        recordMutation(nextCollapsed ? "Collapse Node(s)" : "Expand Node(s)", () -> {
            for (Node n : targets) {
                n.setCollapsed(nextCollapsed);
            }
        });
        return targets.size();
    }

    /**
     * Fits zoom and pan to frame the entire node graph centered inside the given screen rectangle.
     */
    public void frameGraph(int viewLeft, int viewTop, int viewWidth, int viewHeight) {
        double[] cam = computeFrameTarget(viewLeft, viewTop, viewWidth, viewHeight);
        cancelCameraGlide();
        this.zoom = Math.max(MIN_ZOOM, Math.min(MAX_ZOOM, cam[2]));
        this.panX = cam[0];
        this.panY = cam[1];
    }

    private double[] computeFrameTarget(int viewLeft, int viewTop, int viewWidth, int viewHeight) {
        Collection<Node> nodes = graph.getNodes();
        if (nodes.isEmpty()) {
            return new double[]{viewLeft + viewWidth * 0.25, viewTop + viewHeight * 0.25, 1.0};
        }
        double minX = Double.POSITIVE_INFINITY, minY = Double.POSITIVE_INFINITY;
        double maxX = Double.NEGATIVE_INFINITY, maxY = Double.NEGATIVE_INFINITY;
        for (Node n : nodes) {
            minX = Math.min(minX, n.getX());
            minY = Math.min(minY, n.getY());
            maxX = Math.max(maxX, n.getX() + n.getDisplayWidth());
            maxY = Math.max(maxY, n.getY() + n.getDisplayHeight());
        }
        double gw = Math.max(100.0, maxX - minX);
        double gh = Math.max(100.0, maxY - minY);
        double availW = Math.max(120.0, viewWidth - 80.0);
        double availH = Math.max(120.0, viewHeight - 80.0);
        double dstZoom = Math.max(MIN_ZOOM, Math.min(1.25, Math.min(availW / gw, availH / gh)));
        double centerWX = (minX + maxX) * 0.5;
        double centerWY = (minY + maxY) * 0.5;
        double dstPanX = viewLeft + viewWidth * 0.5 - centerWX * dstZoom;
        double dstPanY = viewTop + viewHeight * 0.5 - centerWY * dstZoom;
        return new double[]{dstPanX, dstPanY, dstZoom};
    }

    /**
     * Automatically organizes all nodes left-to-right by dataflow depth, pulls local inputs close
     * to their consumers, orders rows by pin/wire barycenter to minimize crossings, and stacks
     * completely disconnected scratch nodes neatly beneath the main graph.
     */
    public void autoArrangeGraph() {
        Collection<Node> allNodes = graph.getNodes();
        if (allNodes.isEmpty()) return;

        List<Node> sorted;
        try {
            sorted = graph.topologicalSort();
        } catch (IllegalStateException e) {
            return;
        }

        recordMutation("Auto-Arrange Graph", () -> {
            Map<String, List<Connection>> outEdges = new HashMap<>();
            Map<String, List<Connection>> inEdges = new HashMap<>();
            for (Node n : sorted) {
                outEdges.put(n.getId(), new ArrayList<>());
                inEdges.put(n.getId(), new ArrayList<>());
            }
            for (Connection c : graph.getConnections()) {
                if (outEdges.containsKey(c.getFromNodeId()) && inEdges.containsKey(c.getToNodeId())) {
                    outEdges.get(c.getFromNodeId()).add(c);
                    inEdges.get(c.getToNodeId()).add(c);
                }
            }

            List<Node> connected = new ArrayList<>();
            List<Node> loose = new ArrayList<>();
            for (Node n : sorted) {
                if (inEdges.get(n.getId()).isEmpty() && outEdges.get(n.getId()).isEmpty()
                        && n.getCategory() != NodeCategory.OUTPUT) {
                    loose.add(n);
                } else {
                    connected.add(n);
                }
            }

            double nextLooseTop = 0.0;
            if (!connected.isEmpty()) {
                Map<String, Integer> rank = new HashMap<>();
                for (Node n : connected) {
                    int r = 0;
                    for (Connection in : inEdges.get(n.getId())) {
                        r = Math.max(r, rank.getOrDefault(in.getFromNodeId(), 0) + 1);
                    }
                    rank.put(n.getId(), r);
                }
                int maxRank = 0;
                for (int r : rank.values()) maxRank = Math.max(maxRank, r);
                for (Node n : connected) {
                    if (n.getCategory() == NodeCategory.OUTPUT) {
                        rank.put(n.getId(), maxRank);
                    }
                }
                // Pull inputs/constants rightward closer to their earliest consumer so local helpers don't stretch across the graph
                for (int i = connected.size() - 1; i >= 0; i--) {
                    Node n = connected.get(i);
                    List<Connection> outs = outEdges.get(n.getId());
                    if (!outs.isEmpty() && n.getCategory() != NodeCategory.OUTPUT) {
                        int minNext = Integer.MAX_VALUE;
                        for (Connection out : outs) {
                            minNext = Math.min(minNext, rank.getOrDefault(out.getToNodeId(), maxRank));
                        }
                        if (minNext != Integer.MAX_VALUE) {
                            rank.put(n.getId(), Math.max(rank.get(n.getId()), minNext - 1));
                        }
                    }
                }

                // Compact used column indices densely while preserving rank order
                TreeSet<Integer> usedRanks = new TreeSet<>(rank.values());
                Map<Integer, Integer> compactCol = new HashMap<>();
                int numCols = 0;
                for (int r : usedRanks) {
                    compactCol.put(r, numCols++);
                }
                List<List<Node>> columns = new ArrayList<>(numCols);
                for (int c = 0; c < numCols; c++) columns.add(new ArrayList<>());
                for (Node n : connected) {
                    columns.get(compactCol.get(rank.get(n.getId()))).add(n);
                }

                // Initial ordering preserving vertical proximity so already-sensible layouts stay intuitive
                for (List<Node> col : columns) {
                    col.sort(Comparator.comparingDouble(Node::getY).thenComparingDouble(Node::getX));
                }
                Map<String, Double> tempY = new HashMap<>();
                for (List<Node> col : columns) {
                    double curY = 0.0;
                    for (Node n : col) {
                        tempY.put(n.getId(), curY + n.getDisplayHeight() * 0.5);
                        curY += n.getDisplayHeight() + 36.0;
                    }
                }

                // Barycenter sweeps to untangle wire crossings
                for (int pass = 0; pass < 3; pass++) {
                    for (int c = 1; c < numCols; c++) {
                        columns.get(c).sort((a, b) -> Double.compare(
                                computeIncomingBarycenter(a, inEdges.get(a.getId()), tempY),
                                computeIncomingBarycenter(b, inEdges.get(b.getId()), tempY)));
                        assignTempCenters(columns.get(c), tempY);
                    }
                    for (int c = numCols - 2; c >= 0; c--) {
                        columns.get(c).sort((a, b) -> Double.compare(
                                computeOutgoingBarycenter(a, outEdges.get(a.getId()), graph, tempY),
                                computeOutgoingBarycenter(b, outEdges.get(b.getId()), graph, tempY)));
                        assignTempCenters(columns.get(c), tempY);
                    }
                }

                // Assign X positions with clean per-column spacing
                double gapX = 90.0;
                double gapY = 36.0;
                double curX = 0.0;
                double[] colX = new double[numCols];
                for (int c = 0; c < numCols; c++) {
                    colX[c] = curX;
                    double maxW = 0.0;
                    for (Node n : columns.get(c)) {
                        maxW = Math.max(maxW, n.getDisplayWidth());
                    }
                    curX += maxW + gapX;
                }

                double[] colHeights = new double[numCols];
                for (int c = 0; c < numCols; c++) {
                    double h = 0.0;
                    List<Node> col = columns.get(c);
                    for (int i = 0; i < col.size(); i++) {
                        h += col.get(i).getDisplayHeight();
                        if (i + 1 < col.size()) h += gapY;
                    }
                    colHeights[c] = h;
                }

                double maxConnectedBottom = Double.NEGATIVE_INFINITY;
                for (int c = 0; c < numCols; c++) {
                    List<Node> col = columns.get(c);
                    double curY = snapCoord(-colHeights[c] * 0.5);
                    double snappedX = snapCoord(colX[c]);
                    for (Node n : col) {
                        n.setX(snappedX);
                        n.setY(snapCoord(curY));
                        double bottom = n.getY() + n.getDisplayHeight();
                        maxConnectedBottom = Math.max(maxConnectedBottom, bottom);
                        curY = bottom + gapY;
                    }
                }
                if (maxConnectedBottom > Double.NEGATIVE_INFINITY) {
                    nextLooseTop = maxConnectedBottom + 70.0;
                }
            }

            if (!loose.isEmpty()) {
                loose.sort(Comparator.comparing(n -> n.getCategory().ordinal()));
                int perRow = 4;
                double gapX = 50.0;
                double gapY = 36.0;
                double curX = 0.0;
                double curY = snapCoord(nextLooseTop);
                double rowMaxH = 0.0;
                for (int i = 0; i < loose.size(); i++) {
                    if (i > 0 && i % perRow == 0) {
                        curX = 0.0;
                        curY = snapCoord(curY + rowMaxH + gapY);
                        rowMaxH = 0.0;
                    }
                    Node n = loose.get(i);
                    n.setX(snapCoord(curX));
                    n.setY(snapCoord(curY));
                    curX += n.getDisplayWidth() + gapX;
                    rowMaxH = Math.max(rowMaxH, n.getDisplayHeight());
                }
            }
        });
    }

    private static void assignTempCenters(List<Node> col, Map<String, Double> tempY) {
        double curY = 0.0;
        for (Node n : col) {
            tempY.put(n.getId(), curY + n.getDisplayHeight() * 0.5);
            curY += n.getDisplayHeight() + 36.0;
        }
    }

    private static double computeIncomingBarycenter(Node node, List<Connection> ins, Map<String, Double> tempY) {
        if (ins.isEmpty()) return tempY.getOrDefault(node.getId(), 0.0);
        double sum = 0.0;
        for (Connection c : ins) {
            sum += tempY.getOrDefault(c.getFromNodeId(), 0.0);
        }
        return sum / ins.size();
    }

    private static double computeOutgoingBarycenter(Node node, List<Connection> outs, NodeGraph graph, Map<String, Double> tempY) {
        if (outs.isEmpty()) return tempY.getOrDefault(node.getId(), 0.0);
        double sum = 0.0;
        for (Connection c : outs) {
            Node target = graph.getNode(c.getToNodeId());
            double base = tempY.getOrDefault(c.getToNodeId(), 0.0);
            if (target != null) {
                Pin inPin = target.getInputPin(c.getToPinId());
                if (inPin != null) {
                    // Slight pin-order offset preserves vertical pin order when multiple nodes feed the same target
                    base += target.getPinLocalY(inPin) - target.getDisplayHeight() * 0.5;
                }
            }
            sum += base;
        }
        return sum / outs.size();
    }

    public String getLastConnectionError() {
        return lastConnectionError;
    }

    public String consumeLastConnectionError() {
        String err = lastConnectionError;
        lastConnectionError = null;
        return err;
    }

    public static boolean isWireCompatible(Pin a, Pin b) {
        if (a == null || b == null) return false;
        if (a.getParentNode() == null || b.getParentNode() == null) return false;
        if (a.getParentNode() == b.getParentNode()) return false;
        if (a.getDirection() == b.getDirection()) return false;
        return a.isOutput()
                ? a.getType().canConnectTo(b.getType())
                : b.getType().canConnectTo(a.getType());
    }

    public Pin getSnapTargetPin() {
        if (!isConnecting || connectingPin == null) return null;
        return findSnapTargetPin(connectingPin, screenToWorldX(wireCursorX), screenToWorldY(wireCursorY));
    }

    public double getPinHitRadiusWorld(boolean targetSnap) {
        double base = targetSnap ? 17.0 : 14.0;
        double scaled = (targetSnap ? 11.0 : 9.0) / Math.max(zoom, 0.22);
        double max = targetSnap ? 30.0 : 26.0;
        return Math.min(max, Math.max(base, scaled));
    }

    // Helper queries
    public Node getHitNodeAtScreen(double screenX, double screenY) {
        return getHitNode(screenToWorldX(screenX), screenToWorldY(screenY));
    }

    public Node getHitNode(double worldX, double worldY) {
        List<Node> list = new ArrayList<>(graph.getNodes());
        for (int i = list.size() - 1; i >= 0; i--) {
            Node node = list.get(i);
            if (worldX >= node.getX() && worldX <= node.getX() + node.getDisplayWidth()
                    && worldY >= node.getY() && worldY <= node.getY() + node.getDisplayHeight()) {
                return node;
            }
        }
        return null;
    }

    public Pin getHitPin(Node node, double worldX, double worldY) {
        return findClosestPinOnNode(node, worldX, worldY, getPinHitRadiusWorld(false), null, false);
    }

    /**
     * Finds the best socket pin to grab on mouse-down: ignores pins occluded beneath a higher node's interior
     * and picks the closest pin (never letting earlier pins in iteration order steal adjacent socket clicks).
     */
    public Pin findStartPin(double worldX, double worldY) {
        List<Node> list = new ArrayList<>(graph.getNodes());
        double radius = getPinHitRadiusWorld(false);
        Pin bestPin = null;
        double bestDist = Double.POSITIVE_INFINITY;

        for (int i = list.size() - 1; i >= 0; i--) {
            Node node = list.get(i);
            if (isPointOccludedByUpperNode(list, i, worldX, worldY)) continue;

            Pin candidate = findClosestPinOnNode(node, worldX, worldY, radius, null, false);
            if (candidate != null) {
                double[] coords = getPinWorldCoords(node, candidate);
                double dist = Math.hypot(worldX - coords[0], worldY - coords[1]);
                // Keep collapse chevron accessible on tiny 1-pin collapsed headers unless clicking near the socket itself
                boolean nearChevron = node.isCollapsed() && Math.max(node.getInputs().size(), node.getOutputs().size()) <= 1
                        && candidate.isInput() && worldX > node.getX() + 5.0 && dist > 6.0;
                if (!nearChevron && dist < bestDist - 0.5) {
                    bestDist = dist;
                    bestPin = candidate;
                }
            }
        }
        return bestPin;
    }

    /**
     * Finds the closest compatible opposite-direction socket on another visible node within snap range.
     */
    public Pin findSnapTargetPin(Pin sourcePin, double worldX, double worldY) {
        if (sourcePin == null) return null;
        List<Node> list = new ArrayList<>(graph.getNodes());
        double radius = getPinHitRadiusWorld(true);
        Pin bestPin = null;
        double bestDist = Double.POSITIVE_INFINITY;

        for (int i = list.size() - 1; i >= 0; i--) {
            Node node = list.get(i);
            if (node == sourcePin.getParentNode()) continue;
            if (isPointOccludedByUpperNode(list, i, worldX, worldY)) continue;

            Pin candidate = findClosestPinOnNode(node, worldX, worldY, radius, sourcePin, true);
            if (candidate != null) {
                double[] coords = getPinWorldCoords(node, candidate);
                double dist = Math.hypot(worldX - coords[0], worldY - coords[1]);
                if (dist < bestDist - 0.5) {
                    bestDist = dist;
                    bestPin = candidate;
                }
            }
        }
        return bestPin;
    }

    private String finishWireConnection(double worldX, double worldY) {
        Pin targetPin = findSnapTargetPin(connectingPin, worldX, worldY);
        if (targetPin != null) {
            Pin fromPin = connectingPin.isOutput() ? connectingPin : targetPin;
            Pin toPin = connectingPin.isInput() ? connectingPin : targetPin;
            boolean ok = graph.connect(fromPin.getParentNode().getId(), fromPin.getId(),
                    toPin.getParentNode().getId(), toPin.getId());
            if (!ok) {
                return AmbianticaI18n.tr("gui.ambiantica.toast.wire_cycle", "Cannot connect: cycle detected");
            }
            return null;
        }

        // Report specific reason if the user dropped directly on an invalid socket rather than empty canvas
        Pin anyPin = findClosestAnyPin(connectingPin, worldX, worldY, getPinHitRadiusWorld(true));
        if (anyPin == null) {
            return null;
        }
        if (anyPin.getParentNode() == connectingPin.getParentNode()) {
            return AmbianticaI18n.tr("gui.ambiantica.toast.wire_self", "Cannot connect a node to itself");
        }
        if (anyPin.getDirection() == connectingPin.getDirection()) {
            return connectingPin.isOutput()
                    ? AmbianticaI18n.tr("gui.ambiantica.toast.wire_dir_out", "Connect an Output socket to an Input socket")
                    : AmbianticaI18n.tr("gui.ambiantica.toast.wire_dir_in", "Connect an Input socket to an Output socket");
        }
        return AmbianticaI18n.tr("gui.ambiantica.toast.wire_incompatible", "Incompatible pin types (%s -> %s)",
                connectingPin.getType().getGlslType(), anyPin.getType().getGlslType());
    }

    private Pin findClosestAnyPin(Pin excludePin, double worldX, double worldY, double radius) {
        List<Node> list = new ArrayList<>(graph.getNodes());
        Pin best = null;
        double bestDist = Double.POSITIVE_INFINITY;
        for (int i = list.size() - 1; i >= 0; i--) {
            Node node = list.get(i);
            if (isPointOccludedByUpperNode(list, i, worldX, worldY)) continue;
            Pin candidate = findClosestPinOnNode(node, worldX, worldY, radius, excludePin, false);
            if (candidate == excludePin) continue;
            if (candidate != null) {
                double[] coords = getPinWorldCoords(node, candidate);
                double dist = Math.hypot(worldX - coords[0], worldY - coords[1]);
                if (dist < bestDist - 0.5) {
                    bestDist = dist;
                    best = candidate;
                }
            }
        }
        return best;
    }

    private Pin findClosestPinOnNode(Node node, double worldX, double worldY, double maxDistWorld,
                                     Pin sourceForFilter, boolean requireCompatible) {
        double dispW = node.getDisplayWidth();
        Pin bestPin = null;
        double bestDist = Double.POSITIVE_INFINITY;

        if (!requireCompatible || sourceForFilter == null || sourceForFilter.isOutput()) {
            for (int i = 0; i < node.getInputs().size(); i++) {
                Pin pin = node.getInputs().get(i);
                if (pin == sourceForFilter) continue;
                if (requireCompatible && !isWireCompatible(sourceForFilter, pin)) continue;
                double pinY = node.getY() + node.getPinLocalY(pin);
                double dist = Math.hypot(worldX - node.getX(), worldY - pinY);
                if (dist <= maxDistWorld && dist < bestDist) {
                    bestDist = dist;
                    bestPin = pin;
                }
            }
        }
        if (!requireCompatible || sourceForFilter == null || sourceForFilter.isInput()) {
            for (int i = 0; i < node.getOutputs().size(); i++) {
                Pin pin = node.getOutputs().get(i);
                if (pin == sourceForFilter) continue;
                if (requireCompatible && !isWireCompatible(sourceForFilter, pin)) continue;
                double pinX = node.getX() + dispW;
                double pinY = node.getY() + node.getPinLocalY(pin);
                double dist = Math.hypot(worldX - pinX, worldY - pinY);
                if (dist <= maxDistWorld && dist < bestDist) {
                    bestDist = dist;
                    bestPin = pin;
                }
            }
        }
        return bestPin;
    }

    private static boolean isPointOccludedByUpperNode(List<Node> orderedNodes, int index, double worldX, double worldY) {
        for (int j = orderedNodes.size() - 1; j > index; j--) {
            Node upper = orderedNodes.get(j);
            double ux = upper.getX();
            double uy = upper.getY();
            double uw = upper.getDisplayWidth();
            double uh = upper.getDisplayHeight();
            if (worldX > ux + 5.0 && worldX < ux + uw - 5.0 && worldY >= uy && worldY <= uy + uh) {
                return true;
            }
        }
        return false;
    }

    public double[] getPinWorldCoords(Node node, Pin pin) {
        double pinX = pin.isInput() ? node.getX() : (node.getX() + node.getDisplayWidth());
        double pinY = node.getY() + node.getPinLocalY(pin);
        return new double[]{pinX, pinY};
    }
}
