package com.ambiantica.core.graph;

import java.util.Objects;

/**
 * A link connecting an output pin of one node to an input pin of another node.
 */
public class Connection {
    private final String id;
    private final String fromNodeId;
    private final String fromPinId;
    private final String toNodeId;
    private final String toPinId;

    public Connection(String fromNodeId, String fromPinId, String toNodeId, String toPinId) {
        this.id = fromNodeId + ":" + fromPinId + "->" + toNodeId + ":" + toPinId;
        this.fromNodeId = fromNodeId;
        this.fromPinId = fromPinId;
        this.toNodeId = toNodeId;
        this.toPinId = toPinId;
    }

    public String getId() {
        return id;
    }

    public String getFromNodeId() {
        return fromNodeId;
    }

    public String getFromPinId() {
        return fromPinId;
    }

    public String getToNodeId() {
        return toNodeId;
    }

    public String getToPinId() {
        return toPinId;
    }

    @Override
    public boolean equals(Object o) {
        if (this == o) return true;
        if (o == null || getClass() != o.getClass()) return false;
        Connection that = (Connection) o;
        return Objects.equals(id, that.id);
    }

    @Override
    public int hashCode() {
        return Objects.hash(id);
    }
}
