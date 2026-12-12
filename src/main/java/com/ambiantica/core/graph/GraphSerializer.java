package com.ambiantica.core.graph;

import com.google.gson.*;

import java.util.Map;

/**
 * Serializes and deserializes Ambiantica Node Graphs to and from JSON format (.ambiantica).
 */
public class GraphSerializer {
    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();

    public static String serialize(NodeGraph graph) {
        JsonObject root = new JsonObject();
        root.addProperty("version", "1.0.0");
        root.addProperty("masterOutputNodeId", graph.getMasterOutputNodeId());

        // Nodes array
        JsonArray nodesArray = new JsonArray();
        for (Node node : graph.getNodes()) {
            JsonObject nodeObj = new JsonObject();
            nodeObj.addProperty("id", node.getId());
            nodeObj.addProperty("typeId", node.getTypeId());
            nodeObj.addProperty("title", node.getTitle());
            nodeObj.addProperty("x", node.getX());
            nodeObj.addProperty("y", node.getY());
            nodeObj.addProperty("width", node.getWidth());
            nodeObj.addProperty("height", node.getHeight());
            if (node.isMuted()) {
                nodeObj.addProperty("muted", true);
            }
            if (node.isCollapsed()) {
                nodeObj.addProperty("collapsed", true);
            }

            // Properties
            JsonObject propsObj = new JsonObject();
            for (Map.Entry<String, String> entry : node.getProperties().entrySet()) {
                propsObj.addProperty(entry.getKey(), entry.getValue());
            }
            nodeObj.add("properties", propsObj);

            // Input pin defaults
            JsonObject defaultsObj = new JsonObject();
            for (Pin pin : node.getInputs()) {
                defaultsObj.addProperty(pin.getId(), pin.getDefaultValue());
            }
            nodeObj.add("inputDefaults", defaultsObj);

            nodesArray.add(nodeObj);
        }
        root.add("nodes", nodesArray);

        // Connections array
        JsonArray connsArray = new JsonArray();
        for (Connection conn : graph.getConnections()) {
            JsonObject connObj = new JsonObject();
            connObj.addProperty("fromNodeId", conn.getFromNodeId());
            connObj.addProperty("fromPinId", conn.getFromPinId());
            connObj.addProperty("toNodeId", conn.getToNodeId());
            connObj.addProperty("toPinId", conn.getToPinId());
            connsArray.add(connObj);
        }
        root.add("connections", connsArray);

        return GSON.toJson(root);
    }

    public static NodeGraph deserialize(String json) {
        JsonObject root = JsonParser.parseString(json).getAsJsonObject();
        NodeGraph graph = new NodeGraph();
        NodeRegistry registry = NodeRegistry.getInstance();

        if (root.has("nodes")) {
            JsonArray nodesArray = root.getAsJsonArray("nodes");
            for (JsonElement elem : nodesArray) {
                JsonObject nodeObj = elem.getAsJsonObject();
                String id = nodeObj.get("id").getAsString();
                String typeId = nodeObj.get("typeId").getAsString();

                Node node = registry.createNode(typeId, id);
                if (nodeObj.has("title")) node.setTitle(nodeObj.get("title").getAsString());
                if (nodeObj.has("x")) node.setX(nodeObj.get("x").getAsDouble());
                if (nodeObj.has("y")) node.setY(nodeObj.get("y").getAsDouble());
                if (nodeObj.has("width")) node.setWidth(Math.max(195.0, nodeObj.get("width").getAsDouble()));
                double minH = node.computeAutoHeight();
                if (nodeObj.has("height")) {
                    node.setHeight(Math.max(minH, nodeObj.get("height").getAsDouble()));
                } else {
                    node.setHeight(minH);
                }
                if (nodeObj.has("muted")) {
                    node.setMuted(nodeObj.get("muted").getAsBoolean());
                }
                if (nodeObj.has("collapsed")) {
                    node.setCollapsed(nodeObj.get("collapsed").getAsBoolean());
                }

                if (nodeObj.has("properties")) {
                    JsonObject propsObj = nodeObj.getAsJsonObject("properties");
                    for (Map.Entry<String, JsonElement> prop : propsObj.entrySet()) {
                        node.setProperty(prop.getKey(), prop.getValue().getAsString());
                    }
                }

                if (nodeObj.has("inputDefaults")) {
                    JsonObject defaultsObj = nodeObj.getAsJsonObject("inputDefaults");
                    for (Map.Entry<String, JsonElement> def : defaultsObj.entrySet()) {
                        Pin pin = node.getInputPin(def.getKey());
                        if (pin != null) {
                            pin.setDefaultValue(def.getValue().getAsString());
                        }
                    }
                }

                graph.addNode(node);
            }
        }

        if (root.has("masterOutputNodeId") && !root.get("masterOutputNodeId").isJsonNull()) {
            graph.setMasterOutputNodeId(root.get("masterOutputNodeId").getAsString());
        }

        if (root.has("connections")) {
            JsonArray connsArray = root.getAsJsonArray("connections");
            for (JsonElement elem : connsArray) {
                JsonObject cObj = elem.getAsJsonObject();
                String fromNode = cObj.get("fromNodeId").getAsString();
                String fromPin = cObj.get("fromPinId").getAsString();
                String toNode = cObj.get("toNodeId").getAsString();
                String toPin = cObj.get("toPinId").getAsString();
                graph.connect(fromNode, fromPin, toNode, toPin);
            }
        }

        return graph;
    }

    /**
     * Replaces target graph contents in-place from serialized JSON (used for Undo/Redo & project loading).
     */
    public static void restoreInto(String json, NodeGraph target) {
        NodeGraph restored = deserialize(json);
        target.clear();
        for (Node n : restored.getNodes()) {
            target.addNode(n);
        }
        target.setMasterOutputNodeId(restored.getMasterOutputNodeId());
        for (Connection c : restored.getConnections()) {
            target.connect(c.getFromNodeId(), c.getFromPinId(), c.getToNodeId(), c.getToPinId());
        }
    }
}
