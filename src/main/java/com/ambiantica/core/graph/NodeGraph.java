package com.ambiantica.core.graph;

import java.util.*;

/**
 * Manages the collection of nodes and connections that define a shader.
 */
public class NodeGraph {
    private final Map<String, Node> nodes = new LinkedHashMap<>();
    private final List<Connection> connections = new ArrayList<>();
    private String masterOutputNodeId;

    public void addNode(Node node) {
        nodes.put(node.getId(), node);
        if (node.getCategory() == NodeCategory.OUTPUT && masterOutputNodeId == null) {
            masterOutputNodeId = node.getId();
        }
    }

    public void removeNode(String nodeId) {
        nodes.remove(nodeId);
        // Remove all connections attached to this node
        connections.removeIf(c -> c.getFromNodeId().equals(nodeId) || c.getToNodeId().equals(nodeId));
        if (Objects.equals(masterOutputNodeId, nodeId)) {
            masterOutputNodeId = null;
        }
    }

    public Node getNode(String nodeId) {
        return nodes.get(nodeId);
    }

    public Collection<Node> getNodes() {
        return Collections.unmodifiableCollection(nodes.values());
    }

    public List<Connection> getConnections() {
        return Collections.unmodifiableList(connections);
    }

    public String getMasterOutputNodeId() {
        return masterOutputNodeId;
    }

    public void setMasterOutputNodeId(String masterOutputNodeId) {
        this.masterOutputNodeId = masterOutputNodeId;
    }

    /**
     * Attempts to create and add a connection between two pins.
     * Validates type compatibility, input uniqueness, and cycle prevention.
     */
    public boolean connect(String fromNodeId, String fromPinId, String toNodeId, String toPinId) {
        Node fromNode = nodes.get(fromNodeId);
        Node toNode = nodes.get(toNodeId);
        if (fromNode == null || toNode == null) return false;
        if (fromNodeId.equals(toNodeId)) return false; // Self-connections disallowed

        Pin fromPin = fromNode.getOutputPin(fromPinId);
        Pin toPin = toNode.getInputPin(toPinId);
        if (fromPin == null || toPin == null) return false;

        // Type check
        if (!fromPin.getType().canConnectTo(toPin.getType())) {
            return false;
        }

        // Check if replacing an existing input connection would create a cycle before discarding it
        List<Connection> previousInputConns = new ArrayList<>();
        for (Connection c : connections) {
            if (c.getToNodeId().equals(toNodeId) && c.getToPinId().equals(toPinId)) {
                previousInputConns.add(c);
            }
        }
        connections.removeAll(previousInputConns);

        Connection connection = new Connection(fromNodeId, fromPinId, toNodeId, toPinId);
        connections.add(connection);

        // Check if connection created a cycle
        if (detectCycle()) {
            connections.remove(connection);
            connections.addAll(previousInputConns);
            return false;
        }

        return true;
    }

    public void disconnect(String connectionId) {
        connections.removeIf(c -> c.getId().equals(connectionId));
    }

    public void disconnectInput(String toNodeId, String toPinId) {
        connections.removeIf(c -> c.getToNodeId().equals(toNodeId) && c.getToPinId().equals(toPinId));
    }

    /**
     * Detects if the graph contains any cycle using Kahn's algorithm.
     */
    public boolean detectCycle() {
        try {
            topologicalSort();
            return false;
        } catch (IllegalStateException e) {
            return true;
        }
    }

    /**
     * Computes topological order of nodes based on directed connections.
     * Nodes with no incoming dependencies come first.
     */
    public List<Node> topologicalSort() {
        Map<String, Integer> inDegree = new HashMap<>();
        Map<String, List<String>> adj = new HashMap<>();

        for (String id : nodes.keySet()) {
            inDegree.put(id, 0);
            adj.put(id, new ArrayList<>());
        }

        for (Connection c : connections) {
            if (nodes.containsKey(c.getFromNodeId()) && nodes.containsKey(c.getToNodeId())) {
                adj.get(c.getFromNodeId()).add(c.getToNodeId());
                inDegree.put(c.getToNodeId(), inDegree.get(c.getToNodeId()) + 1);
            }
        }

        Queue<String> queue = new ArrayDeque<>();
        for (Map.Entry<String, Integer> entry : inDegree.entrySet()) {
            if (entry.getValue() == 0) {
                queue.add(entry.getKey());
            }
        }

        List<Node> sorted = new ArrayList<>();
        while (!queue.isEmpty()) {
            String u = queue.poll();
            sorted.add(nodes.get(u));

            for (String v : adj.get(u)) {
                int degree = inDegree.get(v) - 1;
                inDegree.put(v, degree);
                if (degree == 0) {
                    queue.add(v);
                }
            }
        }

        if (sorted.size() != nodes.size()) {
            throw new IllegalStateException("Cyclic dependency detected in shader node graph!");
        }

        return sorted;
    }

    public void clear() {
        nodes.clear();
        connections.clear();
        masterOutputNodeId = null;
    }
}
