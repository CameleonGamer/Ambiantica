package com.ambiantica.fabric.gui;

import com.ambiantica.core.graph.NodeGraph;

/**
 * Compatibility entry point extending the refactored Blender-style {@link NodeEditorScreen}.
 */
public class AmbianticaStudioScreen extends NodeEditorScreen {

    public AmbianticaStudioScreen() {
        super();
    }

    public AmbianticaStudioScreen(NodeGraph initialGraph) {
        super(initialGraph);
    }
}
